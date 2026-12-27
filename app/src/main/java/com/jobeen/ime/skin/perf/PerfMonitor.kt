package com.jobeen.ime.skin.perf

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.jobeen.ime.skin.diag.DiagPrefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 键盘性能埋点与报告（2026-10-29 item-1 B）。
 *
 * - 事件（只记元数据与耗时，绝不记输入内容、候选词、剪贴板）：
 *   COLD_START（进程启动→首个键盘窗口挂接）、KEY_TO_COMMIT
 *   （触发提交的动作→引擎提交上屏，近似值：最近一次按键或候选
 *   点选到其后首次提交的间隔，含引擎异步，仅作趋势参考；
 *   2026-12-09 之前只记按键锚点，候选点选错配到末字母、含决策
 *   时间，现已由 noteCandidateTap 重定锚点）、SKIN_APPLY
 *   （皮肤应用事务耗时）、SLOW_FRAME（帧间隔＞100ms 的掉帧；
 *   间隔＞60s 是后台挂起间隙，另记 FRAME_SUSPEND，不污染最大值）、
 *   MEMORY（进程 PSS，value 字段单位 KB，非耗时）。
 * - 细化探针（2026-12-09，按键全路径分段＋候选刷新＋帧迟到）：
 *   KEY_QUEUE（分发→reduce 执行，actions 通道等待，FIFO 逐键配对）、
 *   KEY_RIME_QUEUE（reduce→rime-main 执行，jobs 通道等待）、
 *   CANDIDATE_RESTORE（restoreCandidates job 耗时）、
 *   CANDIDATE_PANEL（setCandidates 到下一帧回调，面板刷新一次）、
 *   FRAME_LAG（vsync 到回调执行的迟到，主线程忙的信号）、
 *   FRAME_SUSPEND（帧间隔＞60s 的挂起间隙计数）。
 *   排队与候选探针走诊断门控（同 P4）；帧探针与 SLOW_FRAME
 *   同口径常驻（每帧只做一次减法比较）。
 * - 聚合：进程内计数＋均值＋最大值（开发页直接读）。
 * - 落盘：JSONL 按日分文件写 `Logs/performance/perf-<日期>.jsonl`
 *  （filesDir 下），后台单线程追加，不阻塞主线程；诊断 zip
 *   导出时一并打包（见 DiagExporter）。
 * - 自动化基准需真机／CI：本 VM 无模拟器，埋点本身不产生
 *   基准数字；基线数据以真机实测为准，不在此处伪造。
 */
object PerfMonitor {

    enum class Event {
        COLD_START, KEY_TO_COMMIT, SKIN_APPLY, SLOW_FRAME, MEMORY,
        // P4 分段探针（默认关闭的诊断门控之下才记；聚合按事件 pooled，
        // 逐条明细（含 step/stage 名）在 JSONL 里，见 noteStartupStep/noteStage）：
        STARTUP_STEP, KEY_DISPATCH, KEY_ENGINE, KEY_COMMIT, MAIN_LAG,
        // 细化探针（2026-12-09）：排队与候选走诊断门控（同 P4）；
        // 帧探针常驻（与 SLOW_FRAME 同口径，每帧只做减法比较）。
        KEY_QUEUE, KEY_RIME_QUEUE, CANDIDATE_RESTORE, CANDIDATE_PANEL,
        FRAME_LAG, FRAME_SUSPEND,
    }

    data class Aggregate(val count: Long, val avg: Double, val max: Long)

    /** 掉帧阈值：帧间隔超过它记一次 SLOW_FRAME。 */
    const val SLOW_FRAME_THRESHOLD_MS = 100L

    /** 帧回调迟到阈值：vsync 到回调执行的间隔超过它记一次 FRAME_LAG。 */
    const val FRAME_LAG_THRESHOLD_MS = 16L

    /** 帧间隔挂起阈值：超过它不是掉帧，是后台挂起/恢复间隙，记 FRAME_SUSPEND。 */
    const val FRAME_SUSPEND_THRESHOLD_MS = 60_000L

    /** 按键→提交配对窗口：超过它视为无配对（引擎异步滞后，不记）。 */
    const val KEY_COMMIT_WINDOW_MS = 2000L

    /** 排队配对窗口：与 KEY_COMMIT_WINDOW_MS 同口径，超窗视为无配对。 */
    const val KEY_QUEUE_WINDOW_MS = 2000L

    /** 排队锚点队列上限（逐键配对；超限丢最旧）。 */
    const val QUEUE_ANCHOR_CAP = 64

    /** perf JSONL 单文件轮转上限（8 MiB）。 */
    const val MAX_PERF_FILE_BYTES = 8L * 1024 * 1024

    /** perf JSONL 保留文件数（按修改时间留最新，含 .1 轮转件）。 */
    const val MAX_PERF_FILES = 7

    /** 轮转清理：perf-*.jsonl(.1) 只留最新 [MAX_PERF_FILES] 个。 */
    internal fun prunePerfFiles(dir: File) {
        val files = dir.listFiles { f ->
            f.isFile && f.name.startsWith("perf-") &&
                (f.name.endsWith(".jsonl") || f.name.endsWith(".jsonl.1"))
        }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_PERF_FILES).forEach { it.delete() }
    }

    /** 常驻基础五项（诊断重开不清）；其余为探针项。 */
    private val BASE_EVENTS = setOf(
        Event.COLD_START, Event.KEY_TO_COMMIT, Event.SKIN_APPLY,
        Event.SLOW_FRAME, Event.MEMORY,
    )

    internal var clockMs: () -> Long = { SystemClock.elapsedRealtime() }

    /** uptime 时钟（Choreographer 的 frameTimeNanos 与它同基；elapsedRealtime 含深睡，不可混用）。 */
    internal var uptimeMs: () -> Long = { SystemClock.uptimeMillis() }

    /**
     * P4 诊断门控（复用 DiagPrefs.diagnostic_mode，默认关）：
     * 缓存的 @Volatile 标志，热路径只读它——关时探针在读表前即返回，
     * 不读钟、不加锁、不聚合、不落盘（DiagLog 的 DEBUG 是每次读偏好，
     * 热路径照搬会丢“零开销”，故此处用监听刷新缓存）。
     * 注意：本标志只门控 P4 新增探针；既有 record() 调用（COLD_START 等）
     * 行为不变——关掉它们会抹掉已有的常驻诊断，P4 不动。
     */
    @Volatile
    internal var diagnosticEnabled = false

    private val lock = Any()
    private val aggregates = mutableMapOf<Event, Aggregate>()
    private var perfDir: File? = null
    private var processStartMs: Long = -1L
    private var coldStartRecorded = false
    private var lastPressMs: Long = 0L
    /**
     * 排队探针锚点队列（FIFO，快打下逐键配对，不再单槽覆盖）：
     * 入队记分发时刻、出队取最旧一个配对；上限防诊断开着长跑时
     * 无界增长，超限丢最旧（其等待已超配对窗口，无统计意义）。
     */
    private val keyDispatchQueue = ArrayDeque<Long>()
    private val rimeDispatchQueue = ArrayDeque<Long>()

    /** 门控监听强持有（SharedPreferences 弱持有监听，不持有会被 GC 掉）。 */
    private var gateListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private var watchdog: MainThreadWatchdog? = null

    private val defaultWatchdogFactory: ((Long) -> Unit) -> MainThreadWatchdog? = { onLag ->
        runCatching {
            val handler = Handler(Looper.getMainLooper())
            MainThreadWatchdog(
                post = { r -> handler.post(r) },
                postDelayed = { r, delayMs -> handler.postDelayed(r, delayMs) },
                remove = { r -> handler.removeCallbacks(r) },
                // uptime 钟不含深睡：elapsedRealtime 含挂起间隙，
                // 设备睡醒会误报小时级 MAIN_LAG。
                clockMs = { SystemClock.uptimeMillis() },
                freezeChecker = true,
                onLag = onLag,
            )
        }.getOrNull()
    }

    /** 仅测试用：替换看门狗工厂（JVM 单测里默认工厂触 Looper 会抛 stub 异常，被 runCatching 兜成 null）。 */
    internal var watchdogFactory: ((Long) -> Unit) -> MainThreadWatchdog? = defaultWatchdogFactory

    /**
     * 诊断门控开关：开则起主线程看门狗，关则停它。
     * 看门狗只在门控开时跑——关时主线程零附加 runnable。
     */
    fun setDiagnosticEnabled(enabled: Boolean) {
        // 新开一轮诊断先清上一轮探针聚合与排队锚点，历史值不污染
        // 本轮读数；基础五项常驻聚合不动。重复开（已开再开）不清。
        if (enabled && !diagnosticEnabled) {
            synchronized(lock) {
                aggregates.keys.removeAll { it !in BASE_EVENTS }
                keyDispatchQueue.clear()
                rimeDispatchQueue.clear()
            }
        }
        diagnosticEnabled = enabled
        if (enabled) {
            if (watchdog == null) {
                watchdog = watchdogFactory { lag -> record(Event.MAIN_LAG, lag) }
                watchdog?.start()
            }
        } else {
            watchdog?.stop()
            watchdog = null
        }
    }

    /** 绑定诊断门控到偏好：启动时读一次现值，之后键变化经监听刷新缓存。 */
    fun bindDiagnosticGate(context: Context) {
        val prefs = DiagPrefs.prefs(context)
        setDiagnosticEnabled(prefs.getBoolean(DiagPrefs.KEY_DIAGNOSTIC_MODE, false))
        // 幂等：重复 bind 只刷新现值，不重复注册监听（旧监听
        // 无人注销会叠加触发）。
        if (gateListener != null) return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            // key==null 是 clear() 全清回调，门控同样要同步。
            if (key == null || key == DiagPrefs.KEY_DIAGNOSTIC_MODE) {
                setDiagnosticEnabled(changed.getBoolean(DiagPrefs.KEY_DIAGNOSTIC_MODE, false))
            }
        }
        gateListener = listener
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    /**
     * 分段探针起点：门控开时返回当前钟，关时返回 -1（调用方把 -1
     * 原样传给 [noteStage] 即 no-op）。长方法体用这对标记，避免整段
     * 包进 lambda 重缩进；短方法体直接用 [measureStage]。
     */
    internal fun stageStart(): Long = if (diagnosticEnabled) clockMs() else -1L

    /** 分段探针终点：只记阶段名对应的耗时，绝不记按键内容、候选词、剪贴板。 */
    internal fun noteStage(event: Event, startMs: Long) {
        if (!diagnosticEnabled || startMs < 0L) return
        record(event, clockMs() - startMs)
    }

    /**
     * 短方法体的分段探针：门控关时直接跑 block（一次 volatile 读之外零开销）；
     * 开时量 block 的同步耗时并记入事件聚合与 JSONL。函数类型参数放最后，
     * 调用方 trailing-lambda 绑定不变。抛错时 finally 仍记（耗时含异常路径）。
     */
    internal inline fun <T> measureStage(event: Event, block: () -> T): T {
        if (!diagnosticEnabled) return block()
        val start = clockMs()
        try {
            return block()
        } finally {
            record(event, clockMs() - start)
        }
    }

    /** 启动单步耗时（AppStartup.runStep 调）：门控关时直接返回，零聚合零落盘。 */
    internal fun noteStartupStep(name: String, durationMs: Long, ok: Boolean) {
        if (!diagnosticEnabled) return
        record(
            Event.STARTUP_STEP, durationMs,
            mapOf("step" to name, "ok" to ok.toString()),
        )
    }

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "perf-writer").apply { isDaemon = true }
    }

    /** 应用启动时调用一次（filesDir 锚定落盘目录）。 */
    fun configure(filesDir: File) {
        synchronized(lock) {
            perfDir = File(filesDir, "Logs/performance")
        }
    }

    /** 进程启动时刻（调用方传 Process.getStartElapsedRealtime()）。 */
    fun noteProcessStart(startElapsedMs: Long) {
        synchronized(lock) { processStartMs = startElapsedMs }
    }

    /** 首个键盘窗口挂接时调用一次：冷启动耗时只记首个窗口。 */
    fun noteFirstFrame() {
        val now = clockMs()
        val start = synchronized(lock) {
            if (coldStartRecorded) return
            coldStartRecorded = true
            processStartMs
        }
        if (start > 0L) {
            val duration = now - start
            if (duration in 0..60_000L) record(Event.COLD_START, duration)
        }
    }

    /** 按键分发起点（BaseKeyboard.onAction 入口）。 */
    fun noteKeyPress() {
        synchronized(lock) { lastPressMs = clockMs() }
    }

    /**
     * 候选点选起点（RimeEngine.selectCandidate 入口，2026-12-09 根因修测量）：
     * 候选点选不走 onAction、不调 [noteKeyPress]，不记它，KEY_TO_COMMIT
     * 会错配到点选前的最后一个按键、把用户选词的决策时间算进提交耗时。
     * 点选与按键共用同一个单槽锚点 [lastPressMs]——点选覆盖掉陈旧的
     * 按键锚点，提交配对“点选→上屏”。数字键选词（#2）本身走 onAction，
     * 已在按键时设过锚点，点选再设一次是同一时刻（微秒级），无影响。
     */
    fun noteCandidateTap() {
        synchronized(lock) { lastPressMs = clockMs() }
    }

    /** 引擎提交终点（MessageHandler 处理 Commit 前）：首个提交配对一次。 */
    fun noteCommit() {
        val now = clockMs()
        val press = synchronized(lock) {
            val p = lastPressMs
            lastPressMs = 0L
            p
        }
        if (press > 0L) {
            val duration = now - press
            if (duration in 0..KEY_COMMIT_WINDOW_MS) record(Event.KEY_TO_COMMIT, duration)
        }
    }

    /** 帧间隔（Choreographer 回调）：超阈值记一次掉帧；超挂起阈值另记 FRAME_SUSPEND。 */
    fun noteFrameInterval(intervalMs: Long) {
        if (intervalMs > FRAME_SUSPEND_THRESHOLD_MS) {
            // 后台挂起/恢复间隙（实测可达 20 分钟）不是掉帧：另记事件，
            // 不再污染 SLOW_FRAME 的最大值（2026-12-09 设备报告 722077ms 即此物）。
            record(Event.FRAME_SUSPEND, intervalMs)
        } else if (intervalMs > SLOW_FRAME_THRESHOLD_MS) {
            record(Event.SLOW_FRAME, intervalMs)
        }
    }

    /**
     * 帧回调迟到（Choreographer 回调）：vsync 时刻到回调执行的间隔。
     * 主线程正忙时回调被推迟，迟到量即主线程忙的信号；超一帧（16ms）才记。
     * frameTimeMs 与 uptimeMs 同基（elapsedRealtime 含深睡，不可混用）。
     */
    fun noteFrameLag(frameTimeMs: Long) {
        val lag = uptimeMs() - frameTimeMs
        if (lag > FRAME_LAG_THRESHOLD_MS) record(Event.FRAME_LAG, lag)
    }

    /**
     * 按键入队起点（RimeEngine.processKey，dispatchAction 之前，诊断门控）：
     * 记分发时刻，供 [noteKeyDequeued] 配对 actions 通道等待。
     */
    fun noteKeyQueued() {
        if (!diagnosticEnabled) return
        synchronized(lock) { enqueueAnchor(keyDispatchQueue) }
    }

    private fun enqueueAnchor(queue: ArrayDeque<Long>) {
        queue.addLast(clockMs())
        while (queue.size > QUEUE_ANCHOR_CAP) queue.removeFirst()
    }

    private fun dequeueAnchor(queue: ArrayDeque<Long>): Long =
        synchronized(lock) { if (queue.isEmpty()) 0L else queue.removeFirst() }

    /**
     * 动作队列终点（reduce 的 ProcessKey 分支入口，诊断门控）：
     * 分发→reduce 执行的等待（actions 通道排队＋reduce 循环忙）。
     * FIFO 逐键配对（快打下每键各配自己的分发时刻）。
     */
    fun noteKeyDequeued() {
        if (!diagnosticEnabled) return
        val now = clockMs()
        val dispatched = dequeueAnchor(keyDispatchQueue)
        if (dispatched > 0L) {
            val duration = now - dispatched
            if (duration in 0..KEY_QUEUE_WINDOW_MS) record(Event.KEY_QUEUE, duration)
        }
    }

    /**
     * rime 作业入队起点（RimeEngine.processKeyInternal 普通键分支与
     * 序列键分支，dispatchAction Behavior 之前，诊断门控）：记 reduce
     * 分发时刻，供 [noteRimeDequeued] 配对 jobs 通道等待。空格/退格走
     * StatefulKey job，不经此处，不在 KEY_RIME_QUEUE 口径内；分隔符
     * Segmentation 行为是空操作、不入 jobs 队列，也不在口径内。
     */
    fun noteRimeQueued() {
        if (!diagnosticEnabled) return
        synchronized(lock) { enqueueAnchor(rimeDispatchQueue) }
    }

    /**
     * rime 作业终点（InputKey／InputString 行为的 sendJob 体首行，
     * 以及邮箱后缀分支的 sendJob 体首行，rime-main 上，诊断门控）：
     * reduce→rime-main 执行的等待（jobs 通道排队＋rime-main 忙）。
     * FIFO 逐键配对（同 KEY_QUEUE）。
     */
    fun noteRimeDequeued() {
        if (!diagnosticEnabled) return
        val now = clockMs()
        val dispatched = dequeueAnchor(rimeDispatchQueue)
        if (dispatched > 0L) {
            val duration = now - dispatched
            if (duration in 0..KEY_QUEUE_WINDOW_MS) record(Event.KEY_RIME_QUEUE, duration)
        }
    }

    /** 通用记录：聚合＋JSONL 落盘（只记事件名、数值、元数据字符串）。 */
    fun record(event: Event, value: Long, meta: Map<String, String> = emptyMap()) {
        synchronized(lock) {
            val prev = aggregates[event]
            aggregates[event] = if (prev == null) {
                Aggregate(1, value.toDouble(), value)
            } else {
                Aggregate(
                    prev.count + 1,
                    (prev.avg * prev.count + value) / (prev.count + 1),
                    maxOf(prev.max, value),
                )
            }
        }
        val dir = synchronized(lock) { perfDir } ?: return
        val ts = System.currentTimeMillis()
        val line = buildJsonObject {
            put("ts", ts)
            put("event", event.name)
            put("value", value)
            put("meta", JsonObject(meta.mapValues { (_, v) -> kotlinx.serialization.json.JsonPrimitive(v) }))
        }.toString()
        writer.execute {
            runCatching {
                dir.mkdirs()
                val name = "perf-" +
                    SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ts)) + ".jsonl"
                val file = File(dir, name)
                // 单文件轮转上限：超限旧文件改名 .1（覆盖更旧），
                // 当日新文件从头写，诊断开长跑不无界涨盘。
                if (file.length() > MAX_PERF_FILE_BYTES) {
                    val rotated = File(dir, "$name.1")
                    rotated.delete()
                    file.renameTo(rotated)
                }
                file.appendText(line + "\n", Charsets.UTF_8)
                prunePerfFiles(dir)
            }
        }
    }

    /** 开发页读数：各事件聚合快照（MEMORY 的 avg/max 单位为 KB）。 */
    fun aggregates(): Map<Event, Aggregate> = synchronized(lock) { aggregates.toMap() }

    /** 等待后台写盘完成（测试与关机路径用）。 */
    fun flush() {
        runCatching { writer.submit {}.get() }
    }

    /** 仅测试用：清聚合与配对状态（不碰落盘目录配置），并复位诊断门控与看门狗。 */
    internal fun resetForTest() {
        synchronized(lock) {
            aggregates.clear()
            coldStartRecorded = false
            lastPressMs = 0L
            keyDispatchQueue.clear()
            rimeDispatchQueue.clear()
            processStartMs = -1L
        }
        diagnosticEnabled = false
        watchdog?.stop()
        watchdog = null
        watchdogFactory = defaultWatchdogFactory
    }
}
