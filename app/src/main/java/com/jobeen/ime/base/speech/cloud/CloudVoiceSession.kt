package com.jobeen.ime.base.speech.cloud

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.inputmethod.InputConnection
import com.jobeen.ime.base.speech.VoiceRecorder
import com.jobeen.ime.input.ImeInputMethodService
import java.util.concurrent.atomic.AtomicLong
import timber.log.Timber

/** 云端会话失败原因（只作原因码，不携带识别文本与密钥）。 */
enum class CloudSessionFailure { GENERIC, NETWORK, BUDGET }

/** 录音采集抽象：生产用 VoiceRecorder 适配，单测用内存假实现。 */
interface CloudRecorder {
    fun start()
    fun stop()
}

/** 插件脚本要求 16kHz：录音器固定 16kHz（见 SpeechIpc），与契约一致。 */
class VoiceRecorderAdapter(
    context: Context,
    onChunk: (ByteArray) -> Unit,
    onAmplitude: (Float) -> Unit,
    onInitFailed: () -> Unit,
    onCaptureFailed: () -> Unit,
    onFocusLost: () -> Unit,
) : CloudRecorder {
    private val recorder = VoiceRecorder(
        context = context,
        onChunk = { _, chunk -> onChunk(chunk) },
        onAmplitude = { _, amp -> onAmplitude(amp) },
        onInitFailed = { onInitFailed() },
        onCaptureFailed = { onCaptureFailed() },
        onFocusLost = { onFocusLost() },
    )

    override fun start() = recorder.start()
    override fun stop() = recorder.stop()
}

/**
 * 输入连接写入口：启动时捕获的连接对象是唯一合法写入目标。
 * 结算时当前连接已换（切了输入框）则丢弃写入，绝不把云端文本
 * 写进新的输入框。写入只在主线程发生。
 */
class ServiceTextSink(
    private val service: ImeInputMethodService,
    private val captured: InputConnection?,
    private val onCommitted: () -> Unit = {},
) : CloudTextSink {
    private fun live(): InputConnection? {
        val current = service.activeInputConnection()
        if (current !== captured) {
            Timber.w("cloudVoice sink dropped connection changed")
            return null
        }
        return current
    }

    override fun setPreview(text: String) {
        live()?.setComposingText(text, 1)
    }

    override fun commit(text: String) {
        val committed = live()?.let {
            runCatching { it.commitText(text, 1) }.getOrDefault(false)
        } ?: false
        if (committed && text.isNotEmpty()) {
            com.jobeen.ime.base.speech.VoiceUndoLedger
                .recordCommittedSegment(text)
            onCommitted()
        }
    }

    override fun clearPreview() {
        live()?.setComposingText("", 1)
    }
}

/**
 * 云端会话世代门：窗口持有单例，每次启动新会话递增。
 * 旧会话在新会话开始后到达的任何结果（文本提交、完成／失败通知、
 * 幅度）一律丢弃，不串入新会话；宽限本身的结算语义不受影响——
 * 无新会话时旧会话仍按 .7 宽限走完。杀旧宿主等清理动作不设门，
 * 旧宿主到期仍正常释放。无门（旧调用方）时恒真，行为不变。
 */
class CloudVoiceGeneration {
    private val current = AtomicLong(0)

    fun next(): Long = current.incrementAndGet()

    fun isCurrent(gen: Long): Boolean = current.get() == gen
}

/**
 * 云端语音会话：录音采集 → 插件宿主 → 文本收尾。
 *
 * 时序：会话启动瞬间即开始采集（与界面浮层同刻，麦克风开
 * 的时机与用户所见一致）；宿主就绪前的音频由宿主预录缓冲
 * 存下、就绪后按序回放（见 PluginHost 预录缓冲），按下
 * 即说不丢开头。就绪通知（onStarted）仍在宿主就绪时发，
 * 失败回落本地的判定口径不变。
 * 插件自结束／失败／超时停用时先停采集、再结算、再通知视图；
 * 视图显式停止时视图自己负责界面收尾，会话只结算文本。
 * 停止后一切宿主与采集回调一律丢弃，不串入下一会话；
 * 世代门进一步保证：已被新会话取代的旧会话，其宽限内迟到
 * 结果与超时结算也不落屏（杀旧宿主的清理动作不受门影响）。
 */
class CloudVoiceSession(
    private val plugin: PluginStore.InstalledPlugin,
    private val settings: Map<String, String>,
    private val secrets: SecretStore,
    private val sink: CloudTextSink,
    private val listener: Listener,
    private val markBudgetDisabled: () -> Unit,
    private val recorderFactory: (
        onChunk: (ByteArray) -> Unit,
        onAmplitude: (Float) -> Unit,
        onInitFailed: () -> Unit,
        onCaptureFailed: () -> Unit,
        onFocusLost: () -> Unit,
    ) -> CloudRecorder,
    private val networkAvailable: () -> Boolean,
    private val transport: NetworkTransport = OkHttpNetworkTransport(),
    private val codec: Base64Codec = AndroidBase64Codec,
    private val displayTransform: (String) -> String = { it },
    private val graceTimeoutMs: Long = GRACE_TIMEOUT_MS,
    private val graceScheduler: ((Long, () -> Unit) -> (() -> Unit))? = null,
    private val generationGate: CloudVoiceGeneration? = null,
    private val generation: Long = 0L,
) {
    companion object {
        /**
         * 显式停止后的宽限：服务端收到 stop 指令后回 final／ended
         * 通常数百毫秒；宽限内到的尾巴照常结算，超时则按已到
         * partial 结算，不无限等（2026-10-31 一句话末尾丢字：
         * 旧语义停录即杀 socket，服务端在途尾巴必丢）。
         */
        const val GRACE_TIMEOUT_MS = 1500L
    }
    interface Listener {
        fun onStarted()
        fun onAmplitude(amp: Float)
        fun onDone()
        fun onFailed(reason: CloudSessionFailure)
    }

    private val settle = CloudVoiceSettle(sink, displayTransform)

    @Volatile
    private var stopped = false

    /** 宽限收尾中：已停采集、已发 stop 指令，未结算、未杀会话。 */
    @Volatile
    private var stopping = false

    /** 宽限超时取消句柄（注入调度器时由调用方提供，默认走主线程 Handler）。 */
    private var graceCancel: (() -> Unit)? = null

    private var host: PluginHost? = null
    private var recorder: CloudRecorder? = null

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /** 是否已出过 partial（窗口层空探针 discard 的判断依据）。 */
    val hasPartial: Boolean get() = settle.hasPartial

    /** 测试可读：宿主是否仍被持有（终结后应为 null）。 */
    internal val hasLiveHost: Boolean get() = host != null

    /**
     * 世代门：无门时恒真；有门时仅当本会话仍是窗口当前会话才真。
     * 只门文本提交与完成／失败通知，不门杀旧宿主等清理动作。
     */
    private fun isCurrentGeneration(): Boolean =
        generationGate?.isCurrent(generation) ?: true

    fun start() {
        if (stopped) return
        if (!networkAvailable()) {
            Timber.w("cloudVoice session no network plugin=%s", plugin.meta.id)
            listener.onFailed(CloudSessionFailure.NETWORK)
            return
        }
        val created = PluginHost(
            plugin = plugin,
            settings = settings,
            secrets = secrets,
            transport = transport,
            listener = object : PluginHost.Listener {
                override fun onReady() {
                    if (stopped) return
                    postMain { listener.onStarted() }
                }

                override fun onPartial(text: String, sentenceId: Long?) {
                    if (stopped) return
                    postMain {
                        if (!isCurrentGeneration()) return@postMain
                        Timber.i(
                            "cloudVoice partial plugin=%s len=%d",
                            plugin.meta.id, text.length,
                        )
                        settle.onPartial(text, sentenceId)
                    }
                }

                override fun onFinal(text: String, sentenceId: Long?) {
                    if (stopped) return
                    postMain {
                        if (!isCurrentGeneration()) return@postMain
                        Timber.i(
                            "cloudVoice final plugin=%s len=%d",
                            plugin.meta.id, text.length,
                        )
                        settle.onFinal(text, sentenceId)
                    }
                }

                override fun onError() {
                    if (stopped) return
                    stopRecorder()
                    postMain {
                        if (stopping) {
                            // 宽限中服务端报错：不再清预览（用户已松手，
                            // 预览即已说出的话），按已到 partial 结算收尾。
                            // 世代门只门结算，杀旧宿主的清理照常跑。
                            if (isCurrentGeneration()) settle.stop(discard = false)
                            finalizeGrace()
                        } else {
                            if (!isCurrentGeneration()) return@postMain
                            settle.onError()
                            terminateHost()
                            listener.onFailed(CloudSessionFailure.GENERIC)
                        }
                    }
                }

                override fun onEnded() {
                    if (stopped) return
                    stopRecorder()
                    postMain {
                        if (stopping) {
                            if (isCurrentGeneration()) settle.onEnded()
                            finalizeGrace()
                        } else {
                            if (!isCurrentGeneration()) return@postMain
                            settle.onEnded()
                            terminateHost()
                            listener.onDone()
                        }
                    }
                }

                override fun onBudgetDisabled() {
                    if (stopped) return
                    // 宽限中 stop 指令本身超预算：旧语义下 stop 后回调
                    // 本就被 stopped 门丢弃，故此处同样不标记禁用、
                    // 不通知失败，只按已到 partial 结算收尾。
                    if (stopping) {
                        postMain {
                            if (isCurrentGeneration()) settle.stop(discard = false)
                            finalizeGrace()
                        }
                        return
                    }
                    markBudgetDisabled()
                    stopRecorder()
                    postMain {
                        if (!isCurrentGeneration()) return@postMain
                        settle.onError()
                        terminateHost()
                        listener.onFailed(CloudSessionFailure.BUDGET)
                    }
                }
            },
            base64 = codec,
        )
        host = created
        // 预录：宿主启动前先开录音，就绪前的音频进宿主预录
        // 缓冲、就绪后按序回放。录音器先于宿主 start 建立，
        // 首块音频到达时 host 已赋值、不会丢。
        recorder = recorderFactory(
            { chunk -> onRecorderChunk(chunk) },
            { amp ->
                if (!stopping) {
                    postMain { if (isCurrentGeneration()) listener.onAmplitude(amp) }
                }
            },
            { onRecorderInitFailed() },
            { onRecorderCaptureFailed() },
            { onRecorderFocusLost() },
        )
        recorder?.start()
        created.start()
    }

    /**
     * 显式停止：界面收尾归视图，会话只结算文本。
     * discard=true（探针／主动丢弃）：旧语义不变，立即清预览并杀会话。
     * discard=false（正常松手）：优雅停止——停采集、发 stop 指令但
     * 不立即结算、不杀会话；宽限内到的 final／ended 照常结算，
     * 宽限超时或服务端终结时再按已到 partial 结算并杀会话。
     * 宽限中再调 stop(discard=true)，丢弃胜出：取消宽限、清预览、杀会话。
     */
    fun stop(discard: Boolean) {
        if (stopped) return
        if (stopping) {
            if (!discard) return
            runCatching { graceCancel?.invoke() }
            graceCancel = null
            stopping = false
            stopped = true
            stopRecorder()
            settle.stop(discard = true)
            host?.kill()
            host = null
            return
        }
        if (discard) {
            stopped = true
            stopRecorder()
            settle.stop(discard = true)
            // 丢弃即杀：预录缓冲随 kill 清空，绝不把已丢弃的
            // 音频再回放给脚本／发往云端（旧 stop 会排在 start
            // 任务后，先回放预录再调 stop，与丢弃语义相悖）。
            host?.kill()
            host = null
            return
        }
        stopping = true
        stopRecorder()
        val currentHost = host
        if (currentHost == null) {
            stopping = false
            stopped = true
            settle.stop(discard = false)
            return
        }
        currentHost.requestStop()
        val scheduler = graceScheduler ?: { delay, task -> defaultGraceScheduler(delay, task) }
        graceCancel = runCatching { scheduler(graceTimeoutMs) { finalizeGraceFromTimeout() } }.getOrNull()
        if (graceCancel == null) {
            // 调度失败：不等宽限，立即按超时结算，避免 stopping 永久为真、
            // 宿主永不释放；结算语义与超时一致，只是提前。
            finalizeGraceFromTimeout()
        }
    }

    /** 默认宽限调度：主线程 Handler 延时＋可取消（与注入调度器同口径）。 */
    private fun defaultGraceScheduler(delay: Long, task: () -> Unit): () -> Unit {
        val runnable = Runnable { task() }
        runCatching { mainHandler.postDelayed(runnable, delay) }
        return { runCatching { mainHandler.removeCallbacks(runnable) } }
    }

    /** 宽限收尾：结算已由各终结分支完成，此处只杀会话、关宽限门。 */
    private fun finalizeGrace() {
        if (!stopping) return
        stopping = false
        stopped = true
        runCatching { graceCancel?.invoke() }
        graceCancel = null
        host?.kill()
        host = null
    }

    /** 宽限超时：按已到 partial 结算，再走宽限收尾。 */
    private fun finalizeGraceFromTimeout() {
        if (!stopping) return
        if (isCurrentGeneration()) settle.stop(discard = false)
        finalizeGrace()
    }

    private fun stopRecorder() {
        runCatching { recorder?.stop() }
        recorder = null
    }

    private fun onRecorderChunk(chunk: ByteArray) {
        if (stopped || stopping) return
        val encoded = runCatching { codec.encodeToString(chunk) }.getOrNull() ?: return
        host?.audio(encoded)
    }

    private fun onRecorderInitFailed() {
        // 宽限中录音器迟到失败不提前结算，只等服务端终结／宽限超时。
        if (stopped || stopping) return
        stopped = true
        stopRecorder()
        postMain {
            if (!isCurrentGeneration()) return@postMain
            settle.onError()
            terminateHost()
            listener.onFailed(CloudSessionFailure.GENERIC)
        }
    }

    /** 采集中途失败：已录部分按正常松手结算（与离线口径一致）。 */
    private fun onRecorderCaptureFailed() {
        if (stopped || stopping) return
        stopped = true
        stopRecorder()
        postMain {
            if (!isCurrentGeneration()) return@postMain
            settle.stop(discard = false)
            terminateHost()
            listener.onDone()
        }
    }

    /** 焦点被抢：停采集、按正常松手结算。 */
    private fun onRecorderFocusLost() {
        if (stopped || stopping) return
        stopped = true
        stopRecorder()
        postMain {
            if (!isCurrentGeneration()) return@postMain
            settle.stop(discard = false)
            terminateHost()
            listener.onDone()
        }
    }

    /**
     * 非宽限终结统一收尾：杀宿主、置空、标 stopped（置于通知之前，
     * 使终结可观测；停采集仍由各路径到达时立即做，块里再停会多录
     * 音频）。宽限路径不走这里，继续走 finalizeGrace。
     */
    private fun terminateHost() {
        host?.kill()
        host = null
        stopped = true
    }

    /**
     * 回主线程投递：已在主线程直接跑，否则经 Handler。
     * JVM 单测里 Looper 是未 mock 的空桩（调用即抛），此时
     * 直接跑——测试替身本就与调用线程同处，不存在线程问题。
     */
    private fun postMain(task: () -> Unit) {
        val onMain = runCatching {
            Looper.myLooper() == Looper.getMainLooper()
        }.getOrDefault(true)
        if (onMain) {
            task()
        } else {
            mainHandler.post(task)
        }
    }
}
