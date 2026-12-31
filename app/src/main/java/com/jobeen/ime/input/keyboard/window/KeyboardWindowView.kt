package com.jobeen.ime.input.keyboard.window

import android.annotation.SuppressLint
import android.Manifest
import android.content.Context
import android.content.SharedPreferences
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Choreographer
import android.graphics.Outline
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import java.io.File
import com.jobeen.ime.input.keyboard.impl.IKeyboard
import com.jobeen.ime.input.keyboard.impl.ISubCollectionPageable
import com.jobeen.ime.input.keyboard.impl.ISidePanelKeyboard
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import com.jobeen.ime.R
import com.jobeen.ime.data.keyboard.theme.GlobalFonts
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.skin.layout.CompactLayoutGenerator
import com.jobeen.ime.skin.symbolbar.AppSymbolBarTypeStore
import com.jobeen.ime.skin.symbolbar.SymbolBarConfig
import com.jobeen.ime.skin.symbolbar.SymbolBarConfigLoader
import com.jobeen.ime.skin.symbolbar.SymbolBarLoadResult
import com.jobeen.ime.skin.symbolbar.resolveCurrentType
import com.jobeen.ime.data.manager.CandidateLinePolicy
import com.jobeen.ime.data.manager.CandidateManager
import com.jobeen.ime.data.manager.SchemaManager
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.input.panel.toolbar.ToolbarUserStore
import com.jobeen.ime.engine.data.CandidateFrameGate
import com.jobeen.ime.engine.data.CandidatePinYin
import com.jobeen.ime.engine.data.EngineMessage
import com.jobeen.ime.engine.data.candidatesContentEqual
import com.jobeen.ime.skin.model.DynamicTextSource
import com.jobeen.ime.input.keyboard.impl.EmojiKeyboard
import com.jobeen.ime.skin.diag.DiagLog
import com.jobeen.ime.input.keyboard.impl.FloatPanelKeyboard
import com.jobeen.ime.input.keyboard.impl.LayoutSwitchKeyboard
import com.jobeen.ime.input.keyboard.impl.NumberKeyboard
import com.jobeen.ime.input.keyboard.impl.PanelKeyboard
import com.jobeen.ime.input.keyboard.impl.QwertyKeyboard
import com.jobeen.ime.input.keyboard.impl.ReturnPathKeyboard
import com.jobeen.ime.input.keyboard.impl.SymbolKeyboard
import com.jobeen.ime.input.keyboard.impl.T9Keyboard
import com.jobeen.ime.input.keyboard.key.KeyActionListener
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.input.panel.KawaiiPanel
import com.jobeen.ime.input.pinner.PreeditPinner
import com.jobeen.ime.input.speech.SpeechOverlayView
import com.jobeen.ime.base.speech.SherpaSpeechClient
import com.jobeen.ime.base.speech.SpeechUiBridge
import com.jobeen.ime.base.speech.VoiceInputSwitchStore
import com.jobeen.ime.base.speech.cloud.BuiltinPlugins
import com.jobeen.ime.base.speech.cloud.CloudSessionFailure
import com.jobeen.ime.base.speech.cloud.CloudVoiceGate
import com.jobeen.ime.base.speech.cloud.CloudVoiceGateResult
import com.jobeen.ime.base.speech.cloud.CloudVoiceGeneration
import com.jobeen.ime.base.speech.cloud.CloudVoiceSession
import com.jobeen.ime.base.speech.cloud.KeystoreSecretStore
import com.jobeen.ime.base.speech.cloud.PluginStore
import com.jobeen.ime.base.speech.cloud.ServiceTextSink
import com.jobeen.ime.base.speech.cloud.SharedPrefsStore
import com.jobeen.ime.base.speech.cloud.VoiceRecorderAdapter
import com.jobeen.ime.base.util.TraditionalConverter
import com.jobeen.ime.input.ImeInputMethodService
import com.jobeen.ime.input.TypedUndoLedger
import com.jobeen.ime.input.ImeInputConnection
import com.jobeen.ime.input.dialog.SchemaPickerDialog
import com.jobeen.ime.input.keyboard.impl.GenericLayoutKeyboard
import com.jobeen.ime.skin.model.OptionLabelResolver
import com.jobeen.ime.skin.model.OptionStateMapper
import com.jobeen.ime.skin.runtime.BuiltinFallbackLayout
import com.jobeen.ime.skin.runtime.LayoutTypeRouting
import com.jobeen.ime.skin.runtime.SkinColorMode
import com.jobeen.ime.base.util.appScope
import com.jobeen.ime.engine.EngineFactory
import com.jobeen.ime.engine.rime.core.IRimeJob
import com.jobeen.ime.engine.rime.core.RimeSchema
import com.jobeen.ime.engine.rime.util.OptionsApplier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.jobeen.ime.input.keyboard.impl.T14Keyboard
import com.jobeen.ime.input.keyboard.impl.T15Keyboard
import com.jobeen.ime.input.keyboard.impl.T18Keyboard
import com.jobeen.ime.input.panel.PanelListener
import kotlin.math.roundToInt

/**
 * 内嵌输入模式：组字串直送应用输入框的纯函数（供 JVM 测试）。
 * 把多段组字拼成一串（与药丸显示的拼接口径一致）；直送时恒调
 * setComposingText（空串即清组字区，绝不用 finishComposingText——
 * 后者在部分编辑器里是把组字提交为正文，删空组字时会误上屏）。
 * 只传纯文本，不带任何视觉 span，编辑器按自身默认渲染；
 * IC 调用与药丸显隐本身走真机验证。
 */
internal fun inlinePreeditJoined(
    items: List<EngineMessage.DynamicPreedit.DynamicPreeditItem>,
): String = items.joinToString("") { it.text }

/**
 * 追加页版本号放行判定（纯函数，可单测；I-S2）：追加页 revision
 * 与已应用首屏同源（引擎侧批次号＝首屏 requestId）。
 * - revision 0（未版本化合成帧）恒放行；
 * - 尚未应用任何版本化首屏（lastApplied < 0）时版本化追加页无处可合，丢弃；
 * - 版本号与已应用首屏不等（迟到旧页）丢弃；相等才合入。
 */
internal fun shouldApplyCandidateAppend(revision: Long, lastAppliedRevision: Long): Boolean =
    revision <= 0L || (lastAppliedRevision >= 0L && revision == lastAppliedRevision)

/**
 * 全屏透明窗下面板顶边（纯函数，可单测）：IME 窗口铺满全屏、背景透明，
 * 键盘内容贴底，面板顶边 = 窗口高 - 内容高（内容不矮于窗口时为 0）。
 * 服务侧 onComputeInsets 以此报告 contentTopInsets/visibleTopInsets 与
 * 触摸区，宿主据此贴合输入框，不再按默认窗口尺寸猜键盘顶边——猜高
 * 露出的白底即键盘与输入框之间的白缝。
 */
internal fun panelTopOffset(windowHeight: Int, contentHeight: Int): Int =
    (windowHeight - contentHeight).coerceAtLeast(0)

/**
 * 窗口触摸门（纯函数，可单测）：面板顶边以上是透明区，只挡新落指的
 * DOWN（靠 onComputeInsets 触摸区穿透回宿主，此处再挡一层防误触）。
 * 已在面板内开始的手势滑出顶边后，MOVE/UP/CANCEL 必须继续送达
 * 按键——此前一律按 ev.y 拦截，长按退格滑出顶边松手时 UP 被吞、
 * 连发摘除走不到，连发不停。多指时 actionY 取 actionIndex 指针的
 * 坐标，不取首指（首指在面板内、第二指落顶边以上时不得整流拦截，
 * 第二指由子视图按坐标命中判定）。
 */
internal fun shouldBlockWindowTouch(actionMasked: Int, actionY: Float, panelTopPx: Int): Boolean =
    actionMasked == android.view.MotionEvent.ACTION_DOWN && actionY < panelTopPx

/** 底部 inset 取值来源（纯函数，可单测）：见 resolveBottomInset。 */
internal enum class BottomInsetSource { ZERO, CACHED, COMPUTED }

internal fun bottomInsetSource(ignoreInsets: Boolean, listenerKnown: Boolean): BottomInsetSource =
    when {
        ignoreInsets -> BottomInsetSource.ZERO
        listenerKnown -> BottomInsetSource.CACHED
        else -> BottomInsetSource.COMPUTED
    }

/**
 * 底部条带高（纯函数，可单测）：手势导航上报的 inset 小于系统
 * 底栏帧高，条带按上报值留高则太矮，系统切换/收起两图标贴
 * 条带顶边偏上（2026-12-23 真机图）；上报大于 0 时垫到帧高，
 * 图标回到条带居中。上报 0＝窗口未压导航栏，保持 0 防双垫。
 */
internal fun bottomInsetPx(reportedPx: Int, navBarFrameHeightPx: Int): Int =
    if (reportedPx > 0) maxOf(reportedPx, navBarFrameHeightPx) else 0

@SuppressLint("ViewConstructor")
class KeyboardWindowView(
    context: Context,
    private val keyboardStateManager: KeyboardStateManager,
    private val panelListener: PanelListener? = null,
) : FrameLayout(context), IManagedView {

    companion object {
        /** 选项态刷新竞态重试上限（切方案/会话未就绪时重读次数）。 */
        private const val OPTION_REFRESH_RETRIES = 3

        /** 选项态刷新竞态重试间隔（毫秒）。 */
        private const val OPTION_REFRESH_RETRY_DELAY_MS = 200L

        /**
         * 键盘高度百分比决议（纯函数，可单测）：
         * 布局专用 > 皮肤横屏专属（仅横屏） > 皮肤通用 > App 竖/横屏设置。
         * 调用方只负责取值，方向与回退口径全在此。
         */
        fun resolveHeightPercent(
            layoutPercent: Int?,
            skinPercent: Int?,
            skinLandscapePercent: Int?,
            isLandscape: Boolean,
            appPortraitPercent: Int,
            appLandscapePercent: Int,
        ): Int = layoutPercent
            ?: (if (isLandscape) skinLandscapePercent ?: skinPercent else skinPercent)
            ?: (if (isLandscape) appLandscapePercent else appPortraitPercent)


        const val PANEL_HEIGHT_DP = 48

        /**
         * 退格左拖快照上限（UTF-16 码元）：一屏横拖至多约二十档，
         * 1024 足够覆盖待删段＋撤销锚点，不整段拉全文。
         */
        private const val SWIPE_DELETE_SNAPSHOT_CHARS = 1024

        /** 退格左拖待删段在宿主输入框内的红色。 */
        private const val SWIPE_DELETE_RED: Int = 0xFFFF2D55.toInt()

        /** 配色刷新防抖窗口：窗口内的多次设置变更合并为一次全量刷新 */
        const val REFRESH_COLORS_DEBOUNCE_MS = 200L
    }

    private var cachedColors: KeyboardColors.ColorScheme = KeyboardColors.resolve(context)

    /**
     * 面板顶边（窗口坐标）：全屏透明窗下内容贴底，顶边以上透明透出宿主。
     * onMeasure/onLayout 同步更新，服务侧 onComputeInsets 读此值报告。
     */
    private var panelTopPx: Int = 0

    /** 上次已通知系统重查 insets 的面板顶边（与 onMeasure 先行写入的
     * panelTopPx 分开记，否则 onLayout 里恒相等、通知永不触发）。 */
    private var lastNotifiedPanelTopPx: Int = -1

    fun panelTopPx(): Int = panelTopPx

    /** 键盘底色：服务侧 navigationBarColor 与此同色，纯色场景不断色。 */
    fun keyboardBackgroundColor(): Int = cachedColors.background

    private val panelBackgroundPaint = android.graphics.Paint()

    /**
     * 内联自动填充条区覆盖层（Android 11+）：密码管理器胶囊的宿主，覆盖在
     * 条区矩形上；默认 GONE。条区视图本身从不 GONE，隐藏本层即恢复正常条区。
     */
    private val inlineAutofillBar = InlineAutofillBar(context)

    /** 进行中的退格左拖会话（快照字素簇＋已删字数）；null＝未在拖删。 */
    private var swipeDeleteSession: SwipeDeleteSession? = null

    /** 左拖进行中：面板／文本编辑／候选／引擎提交等入口据此门控。 */
    val isSwipeDeleteActive: Boolean get() = swipeDeleteSession != null

    /**
     * 选区变化：非折叠选区，或待删组字 span 已消失（applied>0 但
     * 无 composing span）说明宿主已被外部改动，只清会话、不向新
     * 位置恢复。自身红色组字的 span 仍在时不打断。
     */
    fun onSwipeDeleteSelectionUpdate(
        selStart: Int,
        selEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        val session = swipeDeleteSession ?: return
        if (!swipeDeleteSelectionPoisoned(
                selStart, selEnd, candidatesStart, candidatesEnd, session.applied,
            )
        ) {
            return
        }
        swipeDeleteSession = null
    }

    /** 内联自动填充会话有效标志：onStartInput 置真，onFinishInputView 置假。 */
    private var inlineFieldActive: Boolean = false

    /**
     * 内联自动填充待重放缓存（R-2）：组字中到达被门控拦掉的建议暂存于此，
     * 组字结束时由 updateDynamicPreedit 重放一次。主线程独占：showInlineAutofill
     * （服务经 mainHandler post）、updateDynamicPreedit（引擎消息流跑在服务
     * Main 作用域）、onStartInput／onFinishInputView（输入法生命周期回调）、
     * onDetach（窗口回调）全在主线程，故不加同步。
     */
    private var pendingInlineAutofill: Pair<List<View>, List<View>>? = null

    /** 当前窗口背景 GIF 动图（SDK≥28 时解原文件；无 GIF 时 null）。 */
    private var gifDrawable: android.graphics.drawable.AnimatedImageDrawable? = null

    /**
     * 键盘顶角（2026-10-29 外观轮全局样式）：贴底键盘只论顶角——
     * 上方两角按全局值倒圆，下方两角保持直角；未设为直角（现行行为）。
     * 轮廓提供器常驻（半径 0 时路径即矩形），裁剪只在半径＞0 时开。
     */
    private var windowTopCornerRadiusPx: Float = 0f
    @Suppress("DEPRECATION")
    private val topCornerOutlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) return
            val r = windowTopCornerRadiusPx.coerceIn(0f, minOf(w / 2f, h / 2f))
            val path = Path().apply {
                moveTo(0f, h.toFloat())
                lineTo(0f, r)
                quadTo(0f, 0f, r, 0f)
                lineTo(w - r, 0f)
                quadTo(w.toFloat(), 0f, w.toFloat(), r)
                lineTo(w.toFloat(), h.toFloat())
                close()
            }
            outline.setConvexPath(path)
        }
    }

    private fun applyWindowCorners() {
        // 全局样式已删：顶部圆角无主题／皮肤来源，恒为 0（直角）。
        windowTopCornerRadiusPx = 0f
        if (outlineProvider !== topCornerOutlineProvider) {
            outlineProvider = topCornerOutlineProvider
        }
        clipToOutline = windowTopCornerRadiusPx > 0f
        invalidateOutline()
    }

    // 实测：语音拖拽时 UP 事件到不了空格按键的 onTouchUpListener（MOVE 能到，
    // UP/CANCEL 都到不了）。在父容器直接拦截，触发语音拖拽松手逻辑。
    // 只认启动语音的那根手指（voicePointerId，长按触发瞬间由
    // VoiceInputAction 穿线带入，录音开始即已认领，不再等首次 MOVE）：
    // 其他手指的抬起不得结束本次录音。id 未知（工具栏锁定启动等无指针
    // 场景）时保持旧行为，任意 UP 可结束。
    // ACTION_CANCEL 无条件结束：手势是被系统打断的，事件里的指针 id
    // 不可靠（可能取不到或不是启动手指），再做 id 比对会漏掉收尾。
    // 锁定录音时不拦截：浮层空白处点按不应结束录音。
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // 先分发给按键：空格抬手判定 cancelVoice 时语音已被丢弃，
        // 窗口层再补 VoiceDragUp 会把丢弃变正常上屏。分发后仍在
        // 录音才说明 UP 没到按键，此时补发收尾（旧实测路径）。
        val voiceUpPending = isVoiceRecording && !voiceOverlay.isLocked &&
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_CANCEL -> true
                android.view.MotionEvent.ACTION_UP,
                android.view.MotionEvent.ACTION_POINTER_UP -> {
                    val upPointerId =
                        runCatching { ev.getPointerId(ev.actionIndex) }.getOrDefault(-1)
                    voicePointerId == -1 || upPointerId == voicePointerId
                }
                else -> false
            }
        // 面板顶边以上是透明区（宿主可见）：只挡新落指的 DOWN，
        // 靠 onComputeInsets 的触摸区穿透回宿主，此处再挡一层防
        // 触摸区未被系统采纳时误触条区。手势中途滑出顶边的
        // MOVE/UP/CANCEL 放行（见 shouldBlockWindowTouch），否则
        // 长按连发松手被吞、连发不停。判定坐标取 actionIndex
        // 指针，不取首指 ev.y。
        val actionY = runCatching { ev.getY(ev.actionIndex) }.getOrDefault(ev.y)
        if (shouldBlockWindowTouch(ev.actionMasked, actionY, panelTopPx)) return false
        val handled = super.dispatchTouchEvent(ev)
        if (voiceUpPending && isVoiceRecording && !voiceOverlay.isLocked) {
            transformed(KeyboardAction.VoiceDragUp)
        }
        return handled
    }

    val panel = KawaiiPanel(
        context = context,
        listener = panelListener,
    )

    // 接线轮 R1/R2：选项偏好监听与运行态变化监听（init 内注册，
    // 故声明必须在 init 之前；onDetachedFromWindow 内注销）。
    private val optionPrefs =
        context.getSharedPreferences(CandidateManager.PREFS_NAME, Context.MODE_PRIVATE)
    private val optionPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            // 菜单开关改偏好 → 引擎偏好监听同批应用选项；本刷新经
            // 引擎作业队列读值，天然排在应用作业之后，不读到旧值。
            if (key != null && OptionsApplier.isOptionDependency(key)) refreshOptionStateAsync()
        }

    init {
        // 选项偏好监听。
        optionPrefs.registerOnSharedPreferenceChangeListener(optionPrefsListener)
        panel.onRecordingStop = {
            if (cloudVoiceActive) {
                stopCloudVoice(discard = true)
            } else {
                isVoiceRecording = false
                panel.recording = false
                SherpaSpeechClient.stopHoldSession(discard = true)
                voiceOverlay.hide()
            }
        }
    }

    private val preeditPinner = PreeditPinner(context)

    /**
     * 面板顶边变化后组字药丸重定位（符号栏开合/高度变化/拉高态
     * 切换时锚点 panel.view 随 panelTop 移动，药丸是独立窗口、
     * 不自动跟随）。onLayout 内锚点尚未落位，post 到布局后按
     * 新锚点坐标重显；同帧多次变化只排一次。
     */
    private var pinnerRelocatePending = false
    private val pinnerRelocateRunnable = Runnable {
        pinnerRelocatePending = false
        if (preeditPinner.isShowing) {
            val hPad = dpToPx(KeyboardManager.Keyboard.Padding.getHorizontalDp(context))
            preeditPinner.show(context, wm, panel.view, hPad)
        }
    }

    private fun schedulePinnerRelocate() {
        if (pinnerRelocatePending || !preeditPinner.isShowing) return
        pinnerRelocatePending = true
        post(pinnerRelocateRunnable)
    }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private val voiceOverlay = SpeechOverlayView(context).apply {
        onSpeechActionListener = object : SpeechOverlayView.OnSpeechActionListener {
            override fun onClose() {
                stopVoiceInput()
            }

            override fun onLockStateChanged(isLocked: Boolean) {
                // 点击解锁 = 免提录音结束：没有手指再按着，继续录下去只能靠关按钮收尾，
                // 语义上等同松手——结束并上屏。锁定（点锁）时不做处理，录音继续。
                if (!isLocked && isVoiceRecording) {
                    stopVoiceInput(discard = false)
                }
            }
        }
    }

    // 云端语音会话（严格可选）：与离线共用 isVoiceRecording 旗标与
    // 浮层，退出一律经 stopCloudVoice；离线路径不受任何影响。
    private var cloudVoiceSession: CloudVoiceSession? = null

    /** 云端会话世代门：每次启动新会话递增，旧会话迟到结果凭此丢弃。 */
    private val cloudVoiceGeneration = CloudVoiceGeneration()
    private var cloudVoiceActive = false

    /**
     * 云端会话是否已开始录音（onStarted 到达）：中途失败回落本地的
     * 判定依据——已开始录音才回落；启动失败（无网络／录音器初始化
     * 失败，onStarted 未到）不回落，只提示。
     */
    private var cloudVoiceStarted = false

    private var isVoiceRecording = false
        set(value) {
            field = value
            // 录音一结束，启动手势令牌随之失效，下次录音重新认领；
            // 同时扫查全键盘按压残影（浮层期间 UP 丢失的键无收尾）。
            if (!value) {
                voicePointerId = -1
                (currentKeyboard as? com.jobeen.ime.input.keyboard.impl.BaseKeyboard)
                    ?.resetPressedVisuals()
            }
        }

    /** 启动本次语音的指针 id（长按触发瞬间经 VoiceInputAction 穿线带入）；
     * -1 表示未知（工具栏锁定启动等无指针场景），松手判定回退为任意 UP */
    private var voicePointerId = -1

    private val addPhraseLayer = InputBoxLayerView(context).apply {
        visibility = View.GONE
    }

    private val imeToastView = ImeToastView(context)

    // 应用级符号栏：打开态只存于视图（键盘切换/收起即关闭），类型由
    // AppSymbolBarTypeStore 记住；与皮肤内符号条的类型记忆分开。
    private var symbolBarView: SymbolBarView? = null
    private val symbolBarTypeStore by lazy { AppSymbolBarTypeStore(context) }
    private val symbolBarHeightPx: Int get() = symbolBarView?.barHeightPx ?: 0

    fun toggleSymbolBar() {
        if (symbolBarView != null) closeSymbolBar() else openSymbolBar()
    }

    private fun openSymbolBar() {
        // 走应用级 symbol-bar.yaml 路径。
        val loaded: Pair<SymbolBarConfig, String> =
            when (val result = SymbolBarConfigLoader.load(SymbolBarConfigLoader.defaultFile(context))) {
                SymbolBarLoadResult.Missing -> {
                    showImeToast(context.getString(R.string.symbol_bar_not_configured))
                    return
                }
                SymbolBarLoadResult.Invalid -> {
                    showImeToast(context.getString(R.string.symbol_bar_config_invalid))
                    return
                }
                is SymbolBarLoadResult.Ok -> {
                    val config = result.config
                    val type = resolveCurrentType(config.types, symbolBarTypeStore.load())
                        ?: run {
                            showImeToast(context.getString(R.string.symbol_bar_config_invalid))
                            return
                        }
                    config to type
                }
            }
        val (config, type) = loaded
        symbolBarTypeStore.save(type)
        val bar = SymbolBarView(
            context,
            cachedColors,
            onAction = { keyActionListener.onKeyAction(it) },
            onClose = { closeSymbolBar() },
            onTypeSelected = { selected ->
                symbolBarTypeStore.save(selected)
                symbolBarView?.bind(config, config.panelFor(selected), selected)
                requestLayout()
            },
        )
        bar.bind(config, config.panelFor(type), type)
        symbolBarView = bar
        // 插入覆盖层之下（候选网格起均为覆盖层）：符号栏与覆盖层
        // 同占 y0 起的矩形，后加画在上会盖住覆盖层顶行并吃其触摸
        // （2026-12-16 核查）。键盘键区在栏下方、不重叠，层序无碍。
        addView(bar, indexOfChild(panel.candidateGrid).coerceAtLeast(0))
        requestLayout()
    }


    private fun closeSymbolBar() {
        val bar = symbolBarView ?: return
        removeView(bar)
        symbolBarView = null
        requestLayout()
    }

    /**
     * 横竖屏切换：符号栏打开态不记住，须关闭（指南口径；视图在
     * 配置变化时复用，不随窗口重建而消失，故须显式关闭）。
     */
    fun onOrientationChanged() {
        closeSymbolBar()
    }

    var keyActionListener: KeyActionListener
        get() = keyboardStateManager.keyActionListener
        set(value) {
            keyboardStateManager.keyActionListener = KeyActionListener { action ->
                // 组合动作（审计 E：combine）：窗口路径先展开——子动作
                // 各经 transformed（布局切换/返回/语音等拦截照常生效），
                // 再交下游分发；嵌套 combine 由下游递归处理。
                if (action is KeyboardAction.CombineAction) {
                    for (sub in action.actions) {
                        transformed(sub)?.let { value.onKeyAction(it) }
                    }
                } else {
                    transformed(action)?.let { value.onKeyAction(it) }
                }
            }
        }

    fun transformed(action: KeyboardAction): KeyboardAction? {
        // 退格左拖进行中：其余动作一律吞掉（另一指点键会改动
        // 宿主文字、毒化拖删快照）；拖删自身分相动作照常处理。
        if (swipeDeleteSession != null &&
            action !is KeyboardAction.SwipeDeleteCharsAction
        ) {
            return null
        }
        val transformed: KeyboardAction? = when (action) {
            is KeyboardAction.RotateSchema -> {
                val schemeId = keyboardStateManager.rotateSchema()
                return KeyboardAction.SelectSchema(schemeId)
            }

            is KeyboardAction.SwitchSchemaByValue -> {
                val resolved = SchemaTargetResolver.resolve(
                    action.value,
                    keyboardStateManager.getSchemas().map {
                        SchemaTargetResolver.SchemaRef(it.id, it.name)
                    },
                )
                if (resolved == null) {
                    DiagLog.w(
                        "keymap", "switch_schema_unresolved",
                        mapOf("target" to action.value),
                    )
                    return null
                }
                return KeyboardAction.SelectSchema(resolved)
            }

            is KeyboardAction.LayoutSwitchAction -> {
                // Wave-4 类型一致：布局切换键同步类型状态——表内绑定
                // 或内置名可反查类型时走类型切换（类型解析含内置回
                // 退，永不空白）；查不到时沿用旧按名切换（类型不动，
                // 语义与旧路径一致）。
                val type = LayoutTypeRouting.typeForLayoutName(action.target)
                if (type != null) {
                    keyboardStateManager.switchKeyboardType(type)
                } else {
                    keyboardStateManager.switchTo(action.target)
                }
                null
            }

            is KeyboardAction.ResumeAction -> {
                // Wave-4：显式返回键 = 回主键盘（returnPrimary 口径）；
                // 主类型未确立时退旧按方案布局返回。
                keyboardStateManager.resumeToPrimary()
                null
            }

            // 收起键盘（审计 E：dismissKeyboard）：此前 HideKeyboardAction
            // 无任何接应（transformed 直通、分发层 else 吞掉），此处拦截。
            is KeyboardAction.HideKeyboardAction -> {
                (context as ImeInputMethodService).requestHideSelf(0)
                null
            }

            // 候选序号选择（审计 E：#次选/#三选）：凭窗口上一帧候选
            // 表解析，表外序号或无候选帧时丢弃（不下发引擎）。
            is KeyboardAction.SelectCandidateIndexAction -> {
                lastCandidateList?.getOrNull(action.index)?.let { candidate ->
                    EngineFactory.current()?.selectCandidate(candidate)
                }
                null
            }

            // 打开常用语（审计 E：#showPhraseView）：复用面板加词层
            // 入口（桥接输入连接，与面板 AddPhrase 同源）。
            is KeyboardAction.ShowPhraseViewAction -> {
                enterAddPhraseMode((context as ImeInputMethodService).virtualInputConnection)
                null
            }

            // 候选栏展开/收起切换（审计 E：#candidatesBarStateToggle）。
            is KeyboardAction.CandidatesBarToggleAction -> {
                panel.view.setExpanded(!panel.view.isExpanded)
                null
            }

            // 打开剪贴板面板（P1-4：#showPasteboardView）：与菜单
            // 剪贴板入口同目的地；面板不在前台时亦可达（按键路径）。
            is KeyboardAction.ShowPasteboardAction -> {
                panel.showClipboard()
                null
            }

            // 打开性能面板（P2-10：#keyboardPerformance）：与菜单
            // 性能入口同目的地。
            is KeyboardAction.ShowPerformanceAction -> {
                panel.showPerformance()
                null
            }

            // 二级集合翻页（P1-5：#subCollectionPageUp/Down）：
            // 只在符号／表情板上翻当前子类；其他键盘或页内无更多
            // 时空操作（不换键盘、不下发引擎）。
            is KeyboardAction.SubCollectionPageUpAction -> {
                (currentKeyboard as? ISubCollectionPageable)?.pageSubCollection(true)
                null
            }

            is KeyboardAction.SubCollectionPageDownAction -> {
                (currentKeyboard as? ISubCollectionPageable)?.pageSubCollection(false)
                null
            }

            // 键盘菜单开关（#keyboardMenu）：面板菜单态与空闲态往返。
            is KeyboardAction.KeyboardMenuAction -> {
                panel.toggleMenu()
                null
            }

            // 应用级符号栏开关（#toggleSymbolBar）：首次打开、再次关闭；
            // 打开态不记住（键盘切换/收起即关，见 onShowKeyboard 与
            // onKeyboardChanged），类型由存储记住。
            is KeyboardAction.ToggleSymbolBarAction -> {
                toggleSymbolBar()
                null
            }

            // 命令面板开关：打开键盘命令面板（指令列表态）。
            is KeyboardAction.ToggleCommandViewAction -> {
                panel.showCommandPanel()
                null
            }

            is KeyboardAction.BoardCommitReturnAction -> {
                keyboardStateManager.returnFromBoardAfterCommit()
                null
            }

            is KeyboardAction.ShowInputMethodPickerAction -> {
                val dialog = SchemaPickerDialog.build(
                    context = context,
                    schemas = keyboardStateManager.getSchemas(),
                    currentSchemaId = keyboardStateManager.getCurrentSchema()?.id,
                    colors = cachedColors,
                    onSchemaSelected = { schemaId -> keyboardStateManager.selectSchema(schemaId) })
                // 关闭收尾经 showDialog 注册给服务侧单一监听转调，不再
                // 由弹窗自己 setOnDismissListener（会被服务侧覆盖）；
                // 方案弹窗不压暗非弹层区域，dim 传 false
                (context as ImeInputMethodService).showDialog(dialog, dim = false) {
                    SchemaPickerDialog.handleDismiss(dialog)
                }
                null
            }

            is KeyboardAction.StopVoiceInputAction -> {
                stopVoiceInput(discard = action.discard)
                null
            }

            // 退格左拖按字删除：窗口层就地执行（门控／快照／差量
            // 删恢复／松手登记撤销账本），不下发引擎。
            is KeyboardAction.SwipeDeleteCharsAction -> {
                handleSwipeDeleteChars(action)
                null
            }

            is KeyboardAction.VoiceDragPosition -> {
                if (isVoiceRecording) {
                    // 启动指针已在长按触发时经 VoiceInputAction 认领；这里仅
                    // 兜底旧路径（id 仍未知时以首次 MOVE 上报的指针补认领）
                    if (voicePointerId == -1) voicePointerId = action.pointerId
                    voiceOverlay.onDragPosition(action.rawX, action.rawY)
                }
                null
            }

            is KeyboardAction.VoiceDragUp -> {
                if (isVoiceRecording) {
                    when (voiceOverlay.currentDragTarget) {
                        SpeechOverlayView.DragTarget.CLOSE -> {
                            stopVoiceInput(discard = true)
                        }

                        SpeechOverlayView.DragTarget.LOCK -> {
                            voiceOverlay.setDragLocked()
                        }

                        SpeechOverlayView.DragTarget.NONE -> {
                            stopVoiceInput(discard = false)
                        }
                    }
                }
                null
            }

            is KeyboardAction.VoiceInputAction -> {
                if (isVoiceRecording) {
                    stopVoiceInput()
                } else {
                    // 穿线带入的启动指针 id 随启动一并记下（见 startVoiceInput）
                    startVoiceInput(action.pointerId)
                }
                null
            }

            else -> action
        }
        return transformed
    }

    /** 退格左拖会话：快照字素簇＋待删字数，绑定进入时的连接与字段。 */
    private class SwipeDeleteSession(
        val clusters: List<String>,
        val ic: android.view.inputmethod.InputConnection,
        val fieldKey: com.jobeen.ime.input.InputFieldKey?,
    ) {
        var applied: Int = 0
    }

    /** 会话绑定的连接／字段是否仍是当前：变了只清会话，不碰新字段。 */
    private fun swipeDeleteSessionCurrent(session: SwipeDeleteSession): Boolean {
        val service = context as? ImeInputMethodService ?: return false
        if (service.currentInputConnection !== session.ic) return false
        val currentKey = com.jobeen.ime.input.InputFieldKey.of(
            service.currentInputEditorInfo,
        )
        return session.fieldKey == null || currentKey == null ||
            session.fieldKey == currentKey
    }

    /**
     * 退格左拖分相处理：BEGIN 门控＋快照（组字中、密码框、有选区、
     * 光标前无字一律回拒，退格原行为照旧）；UPDATE 差量调整宿主
     * 红色组字（加深扩大、拖回恢复）；COMMIT 真删待删段并登记清字
     * 账本供下滑撤销；CANCEL 全恢复不删。
     */
    private fun handleSwipeDeleteChars(action: KeyboardAction.SwipeDeleteCharsAction) {
        when (action.phase) {
            KeyboardAction.SwipeDeleteCharsAction.Phase.BEGIN -> {
                if (swipeDeleteSession != null || passwordField ||
                    lastComposing != null || KeyboardStateManager.isComposingNow ||
                    panel.clipSearchActive || panel.clipEditActive || addPhraseActive
                ) {
                    rejectSwipeDeleteBegin()
                    return
                }
                val ic = (context as? ImeInputMethodService)?.currentInputConnection
                val selected = ic?.let {
                    runCatching { it.getSelectedText(0) }.getOrNull()
                }
                val before = ic?.let {
                    runCatching {
                        it.getTextBeforeCursor(SWIPE_DELETE_SNAPSHOT_CHARS, 0)?.toString()
                    }.getOrNull()
                }
                if (ic == null || !selected.isNullOrEmpty() || before.isNullOrEmpty()) {
                    rejectSwipeDeleteBegin()
                    return
                }
                var clusters = com.jobeen.ime.input.keyboard.key.graphemeClusters(before)
                if (before.length >= SWIPE_DELETE_SNAPSHOT_CHARS && clusters.size > 1) {
                    // 快照被截断时首簇可能是半个字素，丢弃防写回坏字；
                    // 锚点只用其后完整部分。
                    clusters = clusters.drop(1)
                }
                if (clusters.isEmpty()) {
                    rejectSwipeDeleteBegin()
                    return
                }
                hideInlineAutofill()
                swipeDeleteSession = SwipeDeleteSession(
                    clusters,
                    ic,
                    com.jobeen.ime.input.InputFieldKey.of(
                        (context as? ImeInputMethodService)?.currentInputEditorInfo,
                    ),
                )
                (currentKeyboard as? com.jobeen.ime.input.keyboard.impl.BaseKeyboard)
                    ?.limitSwipeDeleteChars(clusters.size)
                applySwipeDeleteCount(action.count)
            }
            KeyboardAction.SwipeDeleteCharsAction.Phase.UPDATE ->
                applySwipeDeleteCount(action.count)
            KeyboardAction.SwipeDeleteCharsAction.Phase.COMMIT -> {
                val session = swipeDeleteSession ?: return
                if (!swipeDeleteSessionCurrent(session)) {
                    swipeDeleteSession = null
                    return
                }
                applySwipeDeleteCount(action.count)
                if (swipeDeleteSession !== session) return
                if (session.applied > 0) {
                    // 松手才真删：清掉红色组字待删段；清成功才入账
                    // 与记统计，清失败不记账（文字还在宿主里）。
                    val cleared = runCatching {
                        session.ic.setComposingText("", 1)
                    }.getOrDefault(false)
                    if (cleared) {
                        val (remaining, pending) =
                            com.jobeen.ime.input.keyboard.key.splitPendingDelete(
                                session.clusters, session.applied,
                            )
                        com.jobeen.ime.input.ClearedTextLedger.record(
                            pending, remaining, session.ic,
                        )
                        com.jobeen.ime.input.stats.InputStats.noteSwipeDelete()
                    }
                }
                swipeDeleteSession = null
            }
            KeyboardAction.SwipeDeleteCharsAction.Phase.CANCEL ->
                cancelSwipeDeleteSession(restore = true)
        }
    }

    private fun rejectSwipeDeleteBegin() {
        (currentKeyboard as? com.jobeen.ime.input.keyboard.impl.BaseKeyboard)
            ?.rejectSwipeDeleteChars()
    }

    /**
     * 把待删调整到 [target] 字：待删段留在宿主输入框内以红色
     * 组字显示（候选栏不显示预览与字数），拖动中不真删；拖回
     * 逐字恢复普通文字。宿主恒为「剩余＋红色组字待删段」：
     * 先清旧组字，再差量删／写回，最后把新待删段以红色组字
     * 写回，整批 batch 防闪烁。
     */
    private fun applySwipeDeleteCount(target: Int) {
        val session = swipeDeleteSession ?: return
        if (!swipeDeleteSessionCurrent(session)) {
            swipeDeleteSession = null
            return
        }
        val clamped = target.coerceIn(0, session.clusters.size)
        if (clamped == session.applied) return
        val ic = session.ic
        val host = object :
            com.jobeen.ime.input.keyboard.key.SwipeDeleteHostApplier.Host {
            override fun clearComposing(): Boolean = ic.setComposingText("", 1)
            override fun deleteBefore(charLength: Int): Boolean =
                ic.deleteSurroundingText(charLength, 0)

            override fun commit(text: String): Boolean = ic.commitText(text, 1)
            override fun setRedComposing(text: String): Boolean {
                val red = SpannableString(text).apply {
                    setSpan(
                        ForegroundColorSpan(SWIPE_DELETE_RED),
                        0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                return ic.setComposingText(red, 1)
            }
        }
        val result = runCatching {
            ic.beginBatchEdit()
            try {
                com.jobeen.ime.input.keyboard.key.SwipeDeleteHostApplier.apply(
                    host, session.clusters, session.applied, clamped,
                )
            } finally {
                ic.endBatchEdit()
            }
        }.getOrNull()
        if (result == null) {
            // 宿主状态不可知：清会话，不假装 applied 准确。
            swipeDeleteSession = null
            return
        }
        if (result > 0) {
            // 红色组字已送入宿主：置污染标记，下滑撤销不走直删账本。
            com.jobeen.ime.input.TypedUndoLedger.markComposingSent()
        }
        session.applied = result
    }

    /** 取消拖删：[restore] 时把待删段恢复普通文字；清会话。 */
    private fun cancelSwipeDeleteSession(restore: Boolean) {
        if (swipeDeleteSession == null) return
        if (restore) applySwipeDeleteCount(0)
        swipeDeleteSession = null
    }

    // 新设置键规矩：进配色解析的走 else 普通路自动生效；只改
    // 显示、不进配色解析的必须登记进 force 路（普通路会被配色
    // 相等门控挡下）。
    fun onConfigChanged(key: String) {
        when (key) {
            SchemaManager.KEY_ENABLED_IDS -> keyboardStateManager.onConfigChanged(key)
            KeyboardManager.Keyboard.KEY_HEIGHT, KeyboardManager.Keyboard.KEY_HEIGHT_LANDSCAPE, KeyboardManager.Keyboard.Padding.KEY_HORIZONTAL, KeyboardManager.Keyboard.Padding.KEY_BOTTOM, KeyboardManager.Keyboard.KEY_IGNORE_INSETS -> post {
                panel.view.updateHorizontalPadding(
                    KeyboardManager.Keyboard.Padding.getHorizontalDp(context).toFloat()
                )
                requestLayout()
            }

            KeyboardManager.Keyboard.KeyRadius.KEY, KeyboardManager.Keyboard.KEY_THEME, KeyboardManager.Keyboard.KEY_LIGHT_THEME, KeyboardManager.Keyboard.KEY_DARK_THEME, KeyboardManager.Keyboard.Gap.KEY_HORIZONTAL, KeyboardManager.Keyboard.Gap.KEY_VERTICAL, SkinColorMode.KEY -> scheduleRefreshColors()

            KeyboardManager.Keyboard.RippleEffect.KEY -> post {
                keyboardStateManager.setRippleEnabled(
                    KeyboardManager.Keyboard.RippleEffect.isEnabled(context)
                )
            }

            KeyboardManager.Keyboard.KeyBorderStroke.KEY,
            KeyboardManager.Keyboard.ExpandBorder.KEY,
            KeyboardManager.Keyboard.Mnemonic.KEY,
            KeyboardManager.Keyboard.Decoration.KEY,
            CandidateManager.KEY_BORDER,
            CandidateManager.KEY_SHOW_INDEX,
            CandidateManager.KEY_SHOW_COMMENT,
                -> scheduleRefreshDisplaySettings()

            // 外观轮全局字体：版本＋1 时解析缓存已清，强制刷新
            // 重建按键与面板画笔（字体不在配色内，普通路会被挡下）。
            in GlobalFonts.ALL_KEYS -> scheduleRefreshDisplaySettings()

            else -> {
                DiagLog.d("config", "unregistered_key", mapOf("key" to key))
                scheduleRefreshColors()
            }
        }
    }

    private var cachedBottomInset = 0

    /**
     * insets 监听是否已分发过：分发过的 0 是真值（窗口未压导航栏），
     * 与「尚未分发」分开记——此前 0 兼作未缓存哨兵，监听报 0 时
     * resolveBottomInset 仍走显示级回落垫一层，窗口已在导航栏
     * 之上时即双垫。几何失效（刷新/配置变化/detach）时一并重置。
     */
    private var bottomInsetKnown = false

    fun addKeyboardView(keyboard: IKeyboard) {
        val view = keyboard as View
        (view.parent as? ViewGroup)?.removeView(view)
        if (view.parent == null) {
            addView(
                view, 0, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    fun removeKeyboardView(keyboard: IKeyboard) {
        val view = keyboard as View
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun createKeyboard(name: String): IKeyboard {
        val b = try {
            when {
                // 自创布局在 else 兜底之前显式认领（B3 §3.3）：认领失败
                // 走 buildCustomKeyboard 的回退链，绝不静默变 Qwerty 而不留痕
                name.startsWith(LayoutTypeRouting.PREFIX) -> buildCustomKeyboard(name)
                else -> when (name) {
                    T14Keyboard.NAME -> T14Keyboard(context, cachedColors)
                    T18Keyboard.NAME -> T18Keyboard(context, cachedColors)
                    T15Keyboard.NAME -> T15Keyboard(context, cachedColors)
                    T9Keyboard.NAME -> T9Keyboard(context, cachedColors)
                    SymbolKeyboard.NAME -> SymbolKeyboard(context, cachedColors)
                    EmojiKeyboard.NAME -> EmojiKeyboard(context, cachedColors)
                    NumberKeyboard.NAME -> NumberKeyboard(context, cachedColors)
                    LayoutSwitchKeyboard.NAME -> LayoutSwitchKeyboard(context, cachedColors)
                    ReturnPathKeyboard.NAME -> ReturnPathKeyboard(context, cachedColors)
                    FloatPanelKeyboard.NAME -> FloatPanelKeyboard(context, cachedColors)
                    PanelKeyboard.NAME -> PanelKeyboard(context, cachedColors)
                    else -> QwertyKeyboard(context, cachedColors)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 内置最后一层（K-M4，fcitx 式 builtin）：出厂键盘构建失败时
            // （默认布局本身缺失／无效，如皮肤覆写装配、偏好读取抛错）
            // 回退硬编码内置布局，键盘仍可用，绝不空白／崩溃。
            DiagLog.e(
                "layout", "layout_keyboard_build_failed",
                mapOf(
                    "layout" to name,
                    "stage" to "builtin_fallback",
                    "error" to "${e.javaClass.simpleName}: ${e.message}",
                ),
            )
            GenericLayoutKeyboard(
                context, cachedColors,
                BuiltinFallbackLayout.NAME, BuiltinFallbackLayout.layout(),
            )
        }
        b.setRippleEnabled(
            runCatching {
                KeyboardManager.Keyboard.RippleEffect.isEnabled(context)
            }.getOrDefault(false),
        )
        return b
    }

    /**
     * 自创布局键盘构建（B3 §3.5 第 3 项回退链）：自创布局恒
     * 解析失败，记 ERROR 并回退方案默认键盘，绝不空白。
     */
    private fun buildCustomKeyboard(name: String): IKeyboard {
        DiagLog.e(
            "layout", "layout_keyboard_build_failed",
            mapOf("layout" to name, "stage" to "factory_resolve"),
        )
        val schemaDefault = keyboardStateManager.getCurrentSchema()?.layout
        val fallback = schemaDefault?.takeIf {
            !it.startsWith(LayoutTypeRouting.PREFIX)
        } ?: QwertyKeyboard.NAME
        return createKeyboard(fallback)
    }


    private val keyboardFactory: (String) -> IKeyboard = { name -> createKeyboard(name) }

    /**
     * 紧凑键盘分组推送（14/18 键侧栏拼音路由）：引擎本身不知道键盘，
     * 切键盘时把当前分组推给引擎；T14/T18 按出厂分组（与键盘自身
     * buildLayout 用的 groupingFor 同值），其他键盘推 null 清除
     * （T9 走 native 表、26 键走全拼，都不走紧凑展开）。
     */
    private fun pushCompactGrouping(keyboard: IKeyboard) {
        val grouping = when (keyboard.name()) {
            T14Keyboard.NAME -> CompactLayoutGenerator.groupingFor(14)
            T18Keyboard.NAME -> CompactLayoutGenerator.groupingFor(18)
            else -> null
        }
        (context as? ImeInputMethodService)?.engine?.setCompactGrouping(grouping)
    }

    fun onShowKeyboard(keyboard: IKeyboard) {
        currentKeyboard = keyboard
        pushCompactGrouping(keyboard)
        pushDynamicTexts()
        addKeyboardView(keyboard)
        feedSchemeAndReturnKeyEvents()
        closeSymbolBar()
    }

    fun onHideKeyboard(keyboard: IKeyboard) {
        removeKeyboardView(keyboard)
        if (currentKeyboard === keyboard) currentKeyboard = null
    }

    fun onKeyboardChanged(keyboard: IKeyboard) {
        currentKeyboard = keyboard
        pushCompactGrouping(keyboard)
        pushDynamicTexts()
        addKeyboardView(keyboard)
        feedSchemeAndReturnKeyEvents()
        closeSymbolBar()
        // G1/G2 面板按类型刷新：键盘按类型切换时面板共享不重建，
        // 此处把当前类型喂给面板（颜色 + 区域按类型样式集/区域集取）。
        val type = keyboardStateManager.currentKeyboardType
        // 配色单源：面板解析一次回传，窗口底色/导航栏与工具栏
        // 同一份，不再窗口与面板各 resolve 一套、时机不一而断色。
        cachedColors = panel.refreshTheme(type)
        invalidate()
        (context as? ImeInputMethodService)?.updateInputWindowColors()
        preeditPinner.panelType = type
        preeditPinner.refreshTheme(context)
    }

    init {
        keyboardStateManager.setKeyboardFactory(keyboardFactory)
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bottom = bottomInsetPx(
                maxOf(
                    insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
                    insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom,
                    insets.getInsets(WindowInsetsCompat.Type.systemGestures()).bottom,
                ),
                navBarFrameHeightPx(),
            )
            bottomInsetKnown = true
            if (bottom != cachedBottomInset) {
                cachedBottomInset = bottom
                view.requestLayout()
            }
            insets
        }

        voiceOverlay.applyColors(
            cachedColors.background,
            cachedColors.specialKeyBackground,
            cachedColors.specialKeyPressed,
            cachedColors.specialKeyText,
            cachedColors.accentKeyBackground,
            cachedColors.accentKeyText
        )

        // 全屏透明窗：本视图不画整窗背景，只在 onDraw 画面板区
        // （panelTopPx 以下，含底部 inset 条带），上方透明透出宿主。
        setWillNotDraw(false)
        background = null

        addView(panel.view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // 内联自动填充行：独占工具栏上方一行，不与工具栏同矩形。
        addView(inlineAutofillBar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        addView(
            panel.candidateGrid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.textEditingView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.clipboardView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.performanceView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.commandPanelView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.menuGridView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(
            panel.confirmOverlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )

        addView(
            addPhraseLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        )
        addView(imeToastView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        addPhraseLayer.onConfirm = { panelListener?.onAddPhraseSave(it) }
        addPhraseLayer.onClose = { panelListener?.onAddPhraseCancel() }
    }

    fun toggleMenu() {
        panel.toggleMenu()
    }

    /**
     * 快捷面板开关（W19-6，工具栏 MENU 槽位）：已在面板上则回主键盘，
     * 否则切到面板。面板由名直达（resolveSwitchTarget 对非主布局名
     * 原样放行，createKeyboard 按名建板）。
     */
    fun toggleShortcutPanel() {
        if (currentKeyboard?.name() == PanelKeyboard.NAME) {
            keyboardStateManager.resumeToPrimary()
        } else {
            switchKeyboard(PanelKeyboard.NAME)
        }
    }

    var addPhraseActive = false
        private set

    fun enterAddPhraseMode(buffer: ImeInputConnection) {
        addPhraseActive = true
        addPhraseLayer.refreshTheme(cachedColors)
        addPhraseLayer.title = context.getString(R.string.phrase_add_title)
        addPhraseLayer.hint = context.getString(R.string.phrase_input_hint)
        addPhraseLayer.bind(buffer)
        addPhraseLayer.show()
        requestLayout()
    }

    fun exitAddPhraseMode() {
        if (!addPhraseActive) return
        addPhraseActive = false
        addPhraseLayer.hide()
        requestLayout()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 重挂后首轮布局必须重报 insets：顶边与上次相同也不得
        // 因 lastNotified 残留漏报（detach 时已重置，此处兜底）。
        lastNotifiedPanelTopPx = -1
        // 全屏窗挂载后主动要一次 insets，底部留白不靠系统何时分发。
        ViewCompat.requestApplyInsets(this)
        refreshToolbarHidden()
        applyWindowCorners()
        // 性能埋点（2026-10-29 item-1 B）：冷启动结算（仅首个
        // 窗口）＋掉帧计数（帧间隔＞100ms 记一次，回调本身只做
        // 一次减法比较，不进热路径）。
        com.jobeen.ime.skin.perf.PerfMonitor.noteFirstFrame()
        lastFrameMs = -1L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    /**
     * 掉帧探针：vsync 回调时间差即帧间隔；超阈值记一次。
     * detach 时注销，挂接期间每帧自续（isAttachedToWindow 门）。
     */
    private var lastFrameMs: Long = -1L
    private val frameCallback: Choreographer.FrameCallback =
        Choreographer.FrameCallback { frameTimeNanos ->
        val ms = frameTimeNanos / 1_000_000L
        if (lastFrameMs > 0L) {
            com.jobeen.ime.skin.perf.PerfMonitor.noteFrameInterval(ms - lastFrameMs)
        }
        // 细化探针（2026-12-09）：vsync 迟到（主线程忙），超 16ms 才记。
        com.jobeen.ime.skin.perf.PerfMonitor.noteFrameLag(ms)
        lastFrameMs = ms
        if (isAttachedToWindow) {
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    override fun onDetachedFromWindow() {
        // 拖删中窗口分离：尽力把待删段恢复普通文字。
        cancelSwipeDeleteSession(restore = true)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        // 输入统计（2026-10-29 item-1 C）：窗口 detach 时落盘一次
        // （平时 5s 防抖写，detach 是兜底 flush）。
        com.jobeen.ime.input.stats.InputStats.flush()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) gifDrawable?.stop()
        gifDrawable = null
        optionPrefs.unregisterOnSharedPreferenceChangeListener(optionPrefsListener)
        panel.onFinishInputView(true)
        // 方案选择弹窗挂在本窗口的 token 上，窗口销毁时一并关掉，
        // 避免弹窗残留在已销毁的窗口上（单例在 build 覆盖前也会自关）
        SchemaPickerDialog.dismiss()
        // 设置变化的配色刷新若还挂在防抖窗口里，销毁后不必再执行
        removeCallbacks(pendingRefresh)
        // 全高缓存随窗口生命周期结束失效，重建/重新挂载时重新查询
        cachedFullScreenHeight = -1
        // insets 记账随窗口失效：重挂后首轮布局重报面板顶边、
        // 底部边距重新等分发（导航模式可能在分离期间已变），
        // 不沿用分离前的 lastNotified/cached 值漏报或误垫。
        lastNotifiedPanelTopPx = -1
        cachedBottomInset = 0
        bottomInsetKnown = false
        removeCallbacks(pinnerRelocateRunnable)
        pinnerRelocatePending = false
        // 语音桥回调在销毁时置空（桥内已是弱引用后备，这里再显式清一遍，双保险）
        SpeechUiBridge.clear()
        preeditPinner.detach(wm)
        super.onDetachedFromWindow()
    }

    // 工具栏隐藏开关缓存：全局偏好（toolbar_user.json 顶层 hideToolbar，
    // 不分皮肤）。文件读只在刷新点，不进 onMeasure 热路径；开关改动
    // 在工具栏下次刷新时生效（与工具栏编辑同口径）。
    private var toolbarHiddenCached: Boolean = false

    private fun refreshToolbarHidden() {
        // 皮肤压制（区域门控）与用户隐藏偏好取或：任一成立即藏
        // 中间按钮区（条区视图本身仍 VISIBLE，候选照常画）。
        // 皮肤压制恒 false。
        val skinSuppressed = false
        val hidden = skinSuppressed || runCatching {
            ToolbarUserStore.load(File(context.filesDir, ToolbarUserStore.FILE_NAME)).data.hideToolbar
        }.getOrDefault(false)
        if (hidden != toolbarHiddenCached) {
            toolbarHiddenCached = hidden
            // 只藏中间按钮区：条区视图常 VISIBLE（组字时同一条区画候选，
            // GONE 会连候选一起藏）；条高也不归零，见 onMeasure/onLayout。
            panel.view.toolbarHidden = hidden
        }
    }

    /**
     * 内联自动填充：新建议到达（服务在主线程回调）。
     * 空列表到达（R-1：新一轮全部膨胀失败）时先清待重放缓存再隐藏，
     * 不让旧胶囊继续显示过期内容；门控通过时显示并清缓存（新一轮取代
     * 旧缓存）；门控拦掉时只缓存组字中的（组字中且会话有效），会话无效
     * 拦掉的直接丢弃；缓存的建议在组字结束时由 updateDynamicPreedit
     * 重放一次。显示时独占工具栏上方一行、窗口拉高，工具栏整条
     * 下移可见；隐藏即收起该行。点击由系统直接填入，不走 commitText。
     */
    fun showInlineAutofill(pinned: List<View>, scrollable: List<View>) {
        when (inlineAutofillArrival(
            pinned.isNotEmpty() || scrollable.isNotEmpty(),
            lastComposing != null,
            inlineFieldActive,
        )) {
            InlineAutofillArrival.HIDE -> {
                pendingInlineAutofill = null
                hideInlineAutofill()
            }
            InlineAutofillArrival.SHOW -> {
                pendingInlineAutofill = null
                inlineAutofillBar.setSuggestions(pinned, scrollable)
                inlineAutofillBar.visibility = View.VISIBLE
                requestLayout()
            }
            InlineAutofillArrival.CACHE -> {
                pendingInlineAutofill = pinned to scrollable
            }
            InlineAutofillArrival.DISCARD -> {
                // 会话无效拦掉的直接丢弃，不缓存。
            }
        }
    }

    /** 内联自动填充隐藏：清空胶囊、收起自动填充行；已隐藏时无操作。 */
    fun hideInlineAutofill() {
        if (inlineAutofillBar.visibility == View.GONE) return
        inlineAutofillBar.clear()
        inlineAutofillBar.visibility = View.GONE
        requestLayout()
    }

    /** 内容总高（面板顶边以下）：onMeasure 与 onLayout 共用一式，防两处漂移。 */
    private fun contentHeightTotal(
        tPad: Int, stripH: Int, barH: Int, clipStripH: Int,
        cHeight: Int, bPad: Int, bottomInset: Int, autofillH: Int,
    ): Int = tPad + stripH + autofillH + barH + clipStripH + cHeight + bPad + bottomInset + symbolBarHeightPx

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        // S5：左右内边距按侧生效（皮肤值优先于全局水平边距）。
        val lPad = dpToPx(effectiveLeftInsetDp())
        val rPad = dpToPx(effectiveRightInsetDp())
        val tPad = dpToPx(effectiveTopInsetDp())
        val bPad = dpToPx(effectiveBottomInsetDp())
        // 隐藏时条高不变：条区仍在，只空中间按钮区（首尾固定槽与候选
        // 仍可显示）；覆盖层（剪贴板／菜单等）不受影响（各自仍按内容高布局）。
        val barH = panelBarHeightPx(density)
        val cHeight = contentHeight()
        val totalWidth = MeasureSpec.getSize(widthMeasureSpec)
        val bottomInset = resolveBottomInset()
        val contentW = (totalWidth - lPad - rPad).coerceAtLeast(0)

        val stripH = if (addPhraseActive) (fullScreenHeight() * 0.20f).roundToInt() else 0

        panel.view.measure(
            MeasureSpec.makeMeasureSpec(totalWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(barH, MeasureSpec.EXACTLY),
        )

        // 搜索态多出一段结果列表区（键盘全尺寸不变，窗口总高相应拉高）
        val autofillHMeasure = if (inlineAutofillBar.isGone) 0 else barH
        val clipStripH = clipSearchStripHeight(
            cHeight, barH, bPad, bottomInset, autofillHMeasure,
        )
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child === panel.view || child === inlineAutofillBar || child === panel.textEditingView || child === panel.clipboardView || child === panel.performanceView || child === panel.commandPanelView || child === panel.menuGridView || child === panel.confirmOverlay || child === addPhraseLayer || child === imeToastView || child === symbolBarView || child.isGone) continue
            child.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        // 应用级符号栏：键盘内容宽 × 配置高；窗口总高相应拉高一栏，
        // 键盘本身全尺寸不变（下移，见 onLayout）。
        symbolBarView?.measure(
            MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(symbolBarHeightPx, MeasureSpec.EXACTLY),
        )

        // 内联自动填充行：全宽×条高，GONE 时不度量、行高为零。
        if (!inlineAutofillBar.isGone) {
            inlineAutofillBar.measure(
                MeasureSpec.makeMeasureSpec(totalWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(barH, MeasureSpec.EXACTLY),
            )
        }

        // 覆盖层大多时候是 GONE 的：旧实现每次 onMeasure 都连 GONE 的一起
        // 全量测一遍，逐个加可见性守卫（布局阶段对 GONE 子视图同样跳过）
        if (!panel.textEditingView.isGone) {
            panel.textEditingView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        if (!panel.clipboardView.isGone) {
            val clipH = if (clipStripH > 0) clipStripH else cHeight
            panel.clipboardView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(clipH, MeasureSpec.EXACTLY),
            )
        }

        if (!panel.menuGridView.isGone) {
            panel.menuGridView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        if (!panel.performanceView.isGone) {
            panel.performanceView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        if (!panel.commandPanelView.isGone) {
            panel.commandPanelView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        if (!panel.confirmOverlay.isGone) {
            panel.confirmOverlay.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.EXACTLY),
            )
        }

        if (addPhraseActive && !addPhraseLayer.isGone) {
            addPhraseLayer.measure(
                MeasureSpec.makeMeasureSpec(totalWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(stripH, MeasureSpec.EXACTLY),
            )
        }

        if (!imeToastView.isGone) {
            imeToastView.measure(
                MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(cHeight, MeasureSpec.AT_MOST),
            )
        }

        // S5：顶部内边距计入内容总高（整块键盘下移，见 onLayout 的 y0）。
        val autofillH = if (inlineAutofillBar.isGone) 0 else barH
        val totalHeight = contentHeightTotal(tPad, stripH, barH, clipStripH, cHeight, bPad, bottomInset, autofillH)
        // 全屏透明窗：父级给满高（EXACTLY）时测量高取满高、内容贴底，
        // 面板顶边即两者之差；非满高规格（旧容器）保持内容高、顶边为 0。
        val specHeight = MeasureSpec.getSize(heightMeasureSpec)
        val measuredHeight = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            maxOf(specHeight, totalHeight)
        } else {
            totalHeight
        }
        panelTopPx = panelTopOffset(measuredHeight, totalHeight)
        setMeasuredDimension(totalWidth, measuredHeight)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        // S5：左右内边距按侧生效，顶部内边距整块下移（与 onMeasure 同值）。
        val lPad = dpToPx(effectiveLeftInsetDp())
        val rPad = dpToPx(effectiveRightInsetDp())
        val tPad = dpToPx(effectiveTopInsetDp())
        val barH = panelBarHeightPx(resources.displayMetrics.density)
        val cHeight = contentHeight()
        val baseLeft = lPad
        val contentW = right - left - lPad - rPad
        val stripH = if (addPhraseActive) (fullScreenHeight() * 0.20f).roundToInt() else 0

        // 搜索态：键盘整体下移一段（结果列表区在上），尺寸与行高不变
        val clipStripH = clipSearchStripHeight(
            cHeight, barH, dpToPx(KeyboardManager.Keyboard.Padding.getBottomDp(context)),
            resolveBottomInset(),
            if (inlineAutofillBar.isGone) 0 else barH,
        )
        // 全屏透明窗：内容贴底，全部子视图 y 坐标加面板顶边偏移；
        // 内容总高与 onMeasure 同式，偏移不改变任何内部几何。
        val autofillH = if (inlineAutofillBar.isGone) 0 else barH
        val totalHeight = contentHeightTotal(
            tPad, stripH, barH, clipStripH, cHeight,
            dpToPx(effectiveBottomInsetDp()), resolveBottomInset(), autofillH,
        )
        val newPanelTopPx = panelTopOffset(bottom - top, totalHeight)
        panelTopPx = newPanelTopPx
        if (newPanelTopPx != lastNotifiedPanelTopPx) {
            lastNotifiedPanelTopPx = newPanelTopPx
            // 面板顶边变了：请系统重查 insets，宿主按新顶边贴合，
            // 不沿用旧值留白缝（2026-12-16 核查 C14）。本轮遍历
            // 内的 requestLayout 只排下一帧，不递归布局。
            (context as? ImeInputMethodService)?.requestInsetsRecompute()
            // 组字药丸锚点随顶边移动，布局后重定位跟随。
            schedulePinnerRelocate()
        }
        val rows = stripRowTops(panelTopPx + tPad + stripH, barH, !inlineAutofillBar.isGone)
        val y0 = rows.keyboardTop

        panel.view.layout(
            baseLeft, rows.toolbarTop,
            baseLeft + contentW, rows.toolbarTop + barH,
        )

        // 内联自动填充行：工具栏上方独占一行，不盖工具栏。
        inlineAutofillBar.layout(
            baseLeft, rows.autofillTop,
            baseLeft + contentW, rows.autofillTop + rows.autofillHeight,
        )

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child === panel.view || child === inlineAutofillBar || child === panel.candidateGrid || child === panel.textEditingView || child === panel.clipboardView || child === panel.performanceView || child === panel.commandPanelView || child === panel.menuGridView || child === panel.confirmOverlay || child === addPhraseLayer || child === imeToastView || child === symbolBarView || child.isGone) continue
            if (clipStripH > 0 && child !== panel.candidateGrid) {
                child.layout(baseLeft, y0 + clipStripH + symbolBarHeightPx, baseLeft + contentW, y0 + clipStripH + symbolBarHeightPx + cHeight)
            } else {
                child.layout(baseLeft, y0 + symbolBarHeightPx, baseLeft + contentW, y0 + symbolBarHeightPx + cHeight)
            }
        }

        // 应用级符号栏：键盘区顶部一栏；覆盖层（候选网格／菜单等）
        // 仍按 y0 布局且画在栏之上（栏插入覆盖层之下，见 openSymbolBar）。
        symbolBarView?.layout(baseLeft, y0, baseLeft + contentW, y0 + symbolBarHeightPx)

        // 候选栏行策略（2026-10-29 批量第 4 项）：展开网格按行策略定高，
        // 内容不足且自动收缩时缩到内容高度，键盘区其余部分照常显示
        val candidateGrid = panel.candidateGrid
        val gridH = CandidateLinePolicy.resolveGridHeight(
            candidateGrid.contentRowCount(), candidateGrid.lineMax,
            candidateGrid.lineLimitEnabled, candidateGrid.lineAutoShrink,
            candidateGrid.naturalRowHeightPx(), cHeight,
        )
        candidateGrid.layout(baseLeft, y0, baseLeft + contentW, y0 + gridH)
        panel.textEditingView.layout(baseLeft, y0, baseLeft + contentW, y0 + cHeight)
        panel.clipboardView.layout(
            baseLeft, y0, baseLeft + contentW,
            y0 + if (clipStripH > 0) clipStripH else cHeight
        )
        panel.menuGridView.layout(baseLeft, y0, baseLeft + contentW, y0 + cHeight)
        panel.performanceView.layout(baseLeft, y0, baseLeft + contentW, y0 + cHeight)
        panel.commandPanelView.layout(baseLeft, y0, baseLeft + contentW, y0 + cHeight)
        panel.confirmOverlay.layout(baseLeft, y0, baseLeft + contentW, y0 + cHeight)
        addPhraseLayer.layout(0, panelTopPx + tPad, right - left, panelTopPx + tPad + stripH)
        val toastLeft = ((right - left) - imeToastView.measuredWidth) / 2
        val bottomPadding = dpToPx(KeyboardManager.Keyboard.Padding.getBottomDp(context))
        val toastBottom = bottom - top - bottomPadding - resolveBottomInset() - dpToPx(12)
        imeToastView.layout(
            toastLeft,
            toastBottom - imeToastView.measuredHeight,
            toastLeft + imeToastView.measuredWidth,
            toastBottom,
        )
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        // 面板区背景（含底部 inset 条带）画键盘底色，顶边以上不画、
        // 透明透出宿主；子视图随后在 dispatchDraw 画在其上。
        panelBackgroundPaint.color = cachedColors.background
        canvas.drawRect(
            0f, panelTopPx.toFloat(), width.toFloat(), height.toFloat(),
            panelBackgroundPaint,
        )
    }

    /**
     * 剪贴板文本输入态（搜索/条目编辑）的结果列表区高度（拉高
     * 形态）：点搜索后整个窗口往上拉高到宿主标题栏下方（顶部预留约
     * 136dp 给状态栏+标题，即「放在名字下面」），工具栏（搜索框）之下、
     * 键盘之上是一段独立的结果列表区，键盘保持全尺寸不变。结果在该区
     * 内滚动看全部，不需要收起键盘。非输入态为 0（列表与键盘同框叠放，
     * 同旧行为）。
     */
    private fun clipSearchStripHeight(
        cHeight: Int, barH: Int, bPad: Int, bottomInset: Int, autofillH: Int,
    ): Int {
        if (!panel.clipSearchActive && !panel.clipEditActive) return 0
        val topReserve = (136f * resources.displayMetrics.density).roundToInt()
        return clipSearchStripHeightPx(
            fullScreenHeight(), topReserve, cHeight, barH, bPad, bottomInset,
            autofillH,
        )
    }

    /** 当前输入框是否为密码框（onStartInput 时更新）：密码框禁用语音与粘贴横幅。 */
    private var passwordField = false

    fun onStartInput(info: EditorInfo, fieldChanged: Boolean = false) {
        // 换框时云端会话须停（I-M3）：restarting 型换框不经任何
        // FINISH 回调，服务侧只停了本地录音；云端会话若继续录，
        // ServiceTextSink 会凭“当前连接已不是捕获的连接”丢弃全部
        // 写入——整段白录。字段未变（同框重启）时会话属于本框，不断。
        // 停会话的条件不只依赖复位门（V-中1）：复位门是 LatinIME
        // 公式（WO32），restarting=true＋同 inputType 时为假；但
        // 四项身份确变的换框（如字段 id／包名变了）仍须停。本处另
        // 吃一路独立信号——onStartInput 锁存的四项身份变化（服务
        // 侧 FieldIdentityChangeLatch）：两路任一为真即停。复位
        // 本身仍只由 fieldChanged 驱动（下行 startInput），本信号
        // 不进复位逻辑。锁存与复位门同限：微信各会话四项全同的
        // restarting 型切换两路都判不变，仍停不到——那是四项口径
        // 本身的盲区（见 FieldIdentityChangeLatch），不是本处漏消费。
        val identityChanged =
            (context as? ImeInputMethodService)?.consumeFieldIdentityChangeForCloudVoice()
                ?: false
        if ((fieldChanged || identityChanged) && cloudVoiceSession != null) {
            stopCloudVoice(discard = true)
        }
        // 新输入会话：旧字段的内联胶囊过期，先清；待重放缓存同属旧会话，一并清；
        // 会话标志随即置真。
        hideInlineAutofill()
        pendingInlineAutofill = null
        inlineFieldActive = true
        // 旧框拖删会话若漏清（finish 未到），此处只清不写回：
        // 写回会落进新框。正常路径已在 onFinishInputView 恢复。
        cancelSwipeDeleteSession(restore = false)
        passwordField = com.jobeen.ime.base.util.InputFieldPolicy.isPasswordField(info)
        panel.suppressCopyBanner = passwordField
        panel.view.setExpanded(false)
        // 隐藏工具栏开关重读点：从设置页回聊天时窗口已挂载、无颜色／
        // 通知变化，旧三个刷新点（挂载／颜色／通知）都不触发，唯有
        // onStartInput 必经；在此重读 hideToolbar，开关当次回聊天即生效。
        refreshToolbarHidden()
        panel.onStartInputView()
        keyboardStateManager.startInput(info, fieldChanged)
    }

    /** 输入结束（服务 finishInputView 转发）。 */
    fun onFinishInputView() {
        // 拖删中离开输入框：先把待删段恢复普通文字，再清会话，
        // 不把半删状态带进下一框。
        cancelSwipeDeleteSession(restore = true)
        // 离开输入框：内联胶囊失效，会话标志置假，迟到的建议回调不再显示；
        // 待重放缓存同属本会话，一并清。
        inlineFieldActive = false
        pendingInlineAutofill = null
        hideInlineAutofill()
    }

    // 设置变化触发的配色刷新走防抖合并（清点 Q4 起两条通道并成一条带
    // force 标志的调度，语义两路不变）：主题类设置常成串变更（主题包
    // 一次写多项、跟随系统切换连带多 key），每次都全量重建键盘纯浪费；
    // 短窗口内只执行最后一次。高度类的即时 requestLayout 分流不在此列。
    // 普通路（force=false）到点后仍要过变化门控：防抖窗口（200ms）盖
    // 不住跨度更长的成串写入，且半径/间距类设置根本不改配色——解析
    // 结果与缓存一致时整轮跳过，不再无条件全量重建。
    // 显示开关（按键描边/展开边框/候选边框/序号/注释）不进配色解析，
    // 走普通路会被「解析结果与缓存一致」的门控整份挡下、改了永不生效
    // （K1 回归）；它们走 force 路直达 refreshColors()——其内的键盘
    // 重建与面板显示设置失效会让各视图重新读取这些开关。窗口内两路
    // 混合调度时 force 取或：任一路要求直达，本轮即直达。
    private var pendingRefreshForce = false

    private val pendingRefresh = Runnable {
        val force = pendingRefreshForce
        pendingRefreshForce = false
        if (force) refreshColors() else refreshColorsIfChanged()
    }

    private fun scheduleRefresh(force: Boolean) {
        pendingRefreshForce = pendingRefreshForce || force
        removeCallbacks(pendingRefresh)
        postDelayed(pendingRefresh, REFRESH_COLORS_DEBOUNCE_MS)
    }

    private fun scheduleRefreshColors() = scheduleRefresh(force = false)

    private fun scheduleRefreshDisplaySettings() = scheduleRefresh(force = true)

    /**
     * 上次全量刷新时记录的方向（2026-10-27 第一组旋转加固）：
     * 纯方向变化不改变配色解析结果，旧 refreshColorsIfChanged
     * 只比配色会把旋转漏掉——自创布局的横屏结构（横屏专属
     * 绑定 / 横屏权重变体）只在键盘重建时选取，旧键盘会一
     * 直沿用竖屏结构。本字段让方向变化本身成为重建触发条件。
     */
    private var lastOrientation: Int = resources.configuration.orientation

    fun refreshColors() {
        // 全量刷新会重建键盘，主题切换又常与系统界面变化（深浅色连带状态
        // 栏/导航栏外观、边距）同时发生：全高与底部边距同属「窗口几何」
        // 缓存，一并失效待下次查询重算（边距 known 一并重置，insets
        // 监听回填前走回落重算，无副作用）。失效点收在本函数内，两个入口
        // （refreshColorsIfChanged 的变化路径、防抖调度的设置项变更路径）
        // 口径一致，不再各挂一份。
        cachedFullScreenHeight = -1
        cachedBottomInset = 0
        bottomInsetKnown = false
        lastOrientation = resources.configuration.orientation
        panel.view.setExpanded(false)
        applyWindowBackground()
        applyWindowCorners()
        // 配色单源：面板解析一次回传（工具栏/覆盖层/性能/命令
        // 面板同刷），窗口底色与导航栏取同一份，不再两套来源断色。
        cachedColors = panel.refreshTheme(keyboardStateManager.currentKeyboardType)
        invalidate()
        // 底色已换：导航栏同色同步（服务侧统一设窗色）。
        (context as? ImeInputMethodService)?.updateInputWindowColors()
        preeditPinner.panelType = keyboardStateManager.currentKeyboardType
        refreshToolbarHidden()
        symbolBarView?.refreshTheme(cachedColors)
        addPhraseLayer.refreshTheme(cachedColors)
        imeToastView.refreshTheme(cachedColors)
        preeditPinner.refreshTheme(context)
        keyboardStateManager.rebuild()
        voiceOverlay.applyColors(
            cachedColors.background,
            cachedColors.specialKeyBackground,
            cachedColors.specialKeyPressed,
            cachedColors.specialKeyText,
            cachedColors.accentKeyBackground,
            cachedColors.accentKeyText
        )
    }

    /**
     * 窗口背景（背景绘制点即本类，无独立背景层）：
     * 有已解码的预处理背景位图时以位图为窗口背景（位图内已含
     * 模糊与色罩合成），否则回退快照/主题的纯色背景（八.3 不空白）。
     */
    private fun applyWindowBackground() {
        // 动画 GIF（SDK≥28）：解原文件成 AnimatedImageDrawable 按
        // 自身帧率重绘；模糊／调节不作用动图帧（见控制器注释）；
        // 解码失败回落制备位图（原有口径）；28 以下静态首帧。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) gifDrawable?.stop()
        gifDrawable = null
        // 无背景位图／渐变／GIF，恒回落主题纯色背景；全屏透明窗下
        // 背景只画面板区（见 onDraw），整窗背景保持透明。
        background = null
        invalidate()
    }

    /** 底部安全间距生效值：皮肤 presence 指定时取皮肤值，否则全局偏好（定稿四.3）。 */
    private fun effectiveBottomInsetDp(): Int {
        return KeyboardManager.Keyboard.Padding.getBottomDp(context)
    }

    /**
     * 容器内边距生效值（S5）：皮肤 presence 指定时取皮肤值，
     * 否则左右沿用全局水平边距、顶部为 0（无皮肤值时布局与旧版一致）。
     */
    private fun effectiveTopInsetDp(): Int {
        return 0
    }

    private fun effectiveLeftInsetDp(): Int {
        return KeyboardManager.Keyboard.Padding.getHorizontalDp(context)
    }

    private fun effectiveRightInsetDp(): Int {
        return KeyboardManager.Keyboard.Padding.getHorizontalDp(context)
    }

    /**
     * 条区高度（审计 B 项）：皮肤 toolbarHeight 优先（数字 = dp；
     * `"Nvh"` 按全屏高度换算），未定义/快照缺失走旧 48dp。
     * onMeasure 与 onLayout 同调本函数，度量与布局不得各算一套。
     */
    private fun panelBarHeightPx(density: Float): Int {
        return (PANEL_HEIGHT_DP * density).roundToInt()
    }


    // 仅当解析出的配色与当前缓存不一致时才全量刷新（主题/跟随系统深浅变化等场景）。
    // 2026-10-27 第一组旋转加固：方向变化同样触发全量刷新——
    // 配色相等不代表布局相等：自创布局横屏结构、键盘高度百分比
    // （竖/横屏分别取）都随方向变，只比配色会漏重建。其他配置
    // 变化（字体缩放/区域等）仍走旧口径：配色不变即不重建。
    // 服务侧 onConfigurationChanged 与本视图 onConfigurationChanged
    // 可能各调一次：首调在 refreshColors() 内更新 lastOrientation，
    // 次调方向已一致、配色已一致，自然 no-op，不重复重建。
    fun refreshColorsIfChanged() {
        val resolved = KeyboardColors.resolve(context)
        val orientationChanged = resources.configuration.orientation != lastOrientation
        if (resolved != cachedColors || orientationChanged) {
            // 几何缓存的失效在 refreshColors() 内统一做，这里只管门控
            refreshColors()
        }
    }

    fun refreshLayout() = requestLayout()

    private var currentKeyboard: IKeyboard? = null

    /** G1 动态文字运行时跟随：最新候选首项与组字串（无值 = null，刷新时回落静态文本）。 */
    private var lastCandidateFirst: String? = null
    private var lastComposing: String? = null

    /** 首候选注释（重点候选 8-8；空注释不推送，键回落静态文本）。 */
    private var lastCandidateComment: String? = null

    /**
     * 选项标签供给钩子（重点候选 8-8）：调用方按当前方案 switches
     * ＋引擎选项值算出（OptionLabelResolver），键为动态键全名
     * （如 `optionLabel$ascii_mode`）；未设置时选项标签键回落
     * 静态 label。本窗口不直接读引擎（避免同步阻塞与异步竞态）。
     */
    var optionLabelValues: Map<String, String> = emptyMap()

    /**
     * 接线轮 R1/R2/R3：通知与条件运行态喂给（去重标记——同值
     * 重复事件不重复喂入；预编辑文本只作变化比较，绝不记日志）。
     */
    private var lastFedSchemaId: String? = null
    private var lastFedReturnKeyType: String? = null
    private var lastFedPreedit: String? = null
    private var lastKnownOptionValues: Map<String, Boolean> = emptyMap()
    private var optionRefreshSeq = 0


    /** 接线轮 R1：方案／回车类型变化时喂给通知状态（变化才喂）。 */
    private fun feedSchemeAndReturnKeyEvents() {
        val schema = keyboardStateManager.getCurrentSchema()
        val schemaId = schema?.id
        if (schemaId != lastFedSchemaId) {
            lastFedSchemaId = schemaId
            refreshOptionStateAsync()
        }
        val returnType = keyboardStateManager.currentReturnKeyType()
        if (returnType != lastFedReturnKeyType) {
            lastFedReturnKeyType = returnType
        }
    }

    /**
     * 接线轮 R2/R3：异步刷新选项态（方案变化／偏好开关／部署
     * 后调用）。经引擎作业队列一次读齐当前方案开关表与条件
     * 选项值；过期结果（中途又切方案）直接丢弃。
     *
     * - 选项值差分喂给 rime_option 通知（值取 "true"/"false"）；
     * - 条件现值写入运行态（rime$* 布尔＋符号锁定态：符号
     *   键盘为活动键盘时为真）；
     * - 选项标签经 OptionLabelResolver 算出填入 optionLabelValues
     *   并原地推送（无值／多选项开关／态标签不足回落静态 label）。
     * 读值失败（引擎未就绪等）静默跳过，不崩不记值。
     */
    fun refreshOptionStateAsync() {
        val seq = ++optionRefreshSeq
        val schemaId = keyboardStateManager.getCurrentSchema()?.id ?: return
        // 条件选项名恒为空。
        val conditionOptionNames = emptyList<String>()
        appScope.launch {
            val engine = EngineFactory.current() as? IRimeJob ?: return@launch
            // 切方案竞态自愈（动态值刷新口径）：引擎切方案走 actions
            // 通道、本刷新读方案走 jobs 通道，两条串行通道之间无
            // 先后保证——首读可能读到旧方案（或会话未就绪读到
            // null）。旧口径此时静默丢弃，且 feed 的 schemaId 已
            // 推进（下次同方案附着不再触发），选项标签就此滞留旧值
            // 直到下次切方案/部署。改有界重试：方案不一致或读空时
            // 最多重读 3 次（间隔 200ms，成功路径零延迟）；期间有
            // 更新的刷新启动（seq 变化）即中止，不与新刷新打架；
            // 3 次仍不一致则放弃（与旧口径同效，等待下次触发）。
            var rimeSchema = engine.awaitJob<RimeSchema?>(null) { currentSchema() }
            var attempts = 0
            while ((rimeSchema == null || rimeSchema.schemaId != schemaId) &&
                seq == optionRefreshSeq && attempts < OPTION_REFRESH_RETRIES
            ) {
                delay(OPTION_REFRESH_RETRY_DELAY_MS)
                if (seq != optionRefreshSeq) return@launch
                rimeSchema = engine.awaitJob<RimeSchema?>(null) { currentSchema() }
                attempts++
            }
            val currentRimeSchema = rimeSchema
            if (currentRimeSchema == null || currentRimeSchema.schemaId != schemaId) return@launch
            val switches = currentRimeSchema.switches.map { sw ->
                OptionLabelResolver.Switch(sw.name, sw.options, sw.states)
            }
            val wanted = (switches.flatMap { it.optionNames } + conditionOptionNames).toSet()
            val values = if (wanted.isEmpty()) {
                emptyMap()
            } else {
                engine.awaitJob(emptyMap<String, Boolean>()) {
                    wanted.associateWith { getRuntimeOption(it) }
                }
            }
            if (seq != optionRefreshSeq) return@launch
            lastKnownOptionValues = values
            // 接线轮 R3：选项标签经纯映射填入钩子并原地推送
            // （无值项缺席，键回落静态 label）。
            optionLabelValues = OptionStateMapper.mapOptionLabels(switches, values)
            pushDynamicTexts()
        }
    }

    /** 把最新动态值推给当前键盘原地刷新（无动态键时调用无影响）。 */
    private fun pushDynamicTexts() {
        val values = buildMap<String, String> {
            lastCandidateFirst?.let { put(DynamicTextSource.CANDIDATE_FIRST.jsonName, it) }
            lastComposing?.let { put(DynamicTextSource.COMPOSING.jsonName, it) }
            keyboardStateManager.getCurrentSchema()?.name?.let {
                put(DynamicTextSource.SCHEME_NAME.jsonName, it)
            }
            put(
                DynamicTextSource.RETURN_KEY_TYPE.jsonName,
                keyboardStateManager.currentReturnKeyType(),
            )
            lastCandidateComment?.let { put(DynamicTextSource.CANDIDATE_COMMENT.jsonName, it) }
            optionLabelValues.forEach { (key, value) -> put(key, value) }
        }
        currentKeyboard?.updateDynamicTexts(values)
    }

    // 上一帧候选（内容拷贝）与 hasMore：无变化帧丢弃的比对基线。
    // score 不参与比对（见 candidatesContentEqual）；组字刷新走独立
    // DynamicPreedit 路径，丢弃候选帧不影响组字显示。
    private var lastCandidateList: List<EngineMessage.Candidate>? = null
    private var lastCandidateHasMore: Boolean = false
    private var lastCandidateHighlightedIndex: Int = 0
    private var lastCandidatePageNo: Int = 0
    private var lastCandidateIsLastPage: Boolean = false

    // 已应用的首屏候选帧代次门（上游模型）：窗口生命周期内 requestId
    // 单调递增；引擎重建后从头计，凭 epoch 检测放行新代次首帧
    // （.2 案），见 CandidateFrameGate。
    private val candidateFrameGate = CandidateFrameGate()

    fun setCandidates(
        list: List<EngineMessage.Candidate>,
        hasMore: Boolean = false,
        revision: Long = 0L,
        highlightedIndex: Int = 0,
        pageNo: Int = 0,
        isLastPage: Boolean = false,
        pagingMode: com.jobeen.ime.engine.CandidatePagingMode =
            com.jobeen.ime.engine.CandidatePagingMode.SWIPE,
    ) {
        // 代次门先行：未版本化恒放行；同代次重投凭帧指纹放行／丢弃；
        // 新引擎 epoch 首帧（revision 小于已应用）放行并复位基线。
        // 版本号通过后再比内容（P2）：内容等价帧同样丢弃。
        if (!candidateFrameGate.shouldApply(revision, pageNo, isLastPage, hasMore, list)) {
            return
        }
        // 无变化帧丢弃：同一候选表重复分发时跳过面板重绘（末尾无条件
        // invalidate）、动态文本推送与行内联想刷新——每键都有的开销。
        // 组字气泡的显隐由 DynamicPreedit 路径负责，本处不另补 show。
        // B-P-1/P-2：页号与末页也是帧身份的一部分——同内容不同页
        // （翻页后候选表相同）必须放行，否则页切换整帧被丢弃。
        val last = lastCandidateList
        if (last != null && hasMore == lastCandidateHasMore &&
            highlightedIndex == lastCandidateHighlightedIndex &&
            pageNo == lastCandidatePageNo &&
            isLastPage == lastCandidateIsLastPage &&
            candidatesContentEqual(last, list)
        ) {
            return
        }
        lastCandidateList = list.toList()
        lastCandidateHasMore = hasMore
        lastCandidateHighlightedIndex = highlightedIndex
        lastCandidatePageNo = pageNo
        lastCandidateIsLastPage = isLastPage
        // 细化探针（2026-12-09）：面板刷新起点；丢弃帧不记（门后才计时）。
        val panelStart = com.jobeen.ime.skin.perf.PerfMonitor.stageStart()
        // 候选恢复 v1.1.20 行为（a408a4d1，tag v1.1.20）：候选恒走
        // 内嵌栏。63a081cd（WO52 1.4）把内嵌开时的候选改道浮动窗并
        // 清空内嵌栏，但浮动窗自引入起就没正常显示过候选（.2 网格
        // 代次门、.3 网格 GONE、.4 位置落到键盘下方），三轮补丁未
        // 根治——改道撤销，候选回内嵌栏；浮动窗本体已随 WO52 1.4
        // 代码整体删除，不再保留。
        val embedded = CandidateManager.isInlineInputModeEnabled(context)
        panel.setCandidates(list, hasMore, highlightedIndex, pageNo, isLastPage, pagingMode)
        lastCandidateFirst = list.firstOrNull()?.text
        lastCandidateComment = list.firstOrNull()?.comment?.takeIf { it.isNotEmpty() }
        pushDynamicTexts()
        // 内嵌输入模式：组字串已直送输入框，悬浮药丸（含行内联想幽灵文本）不显示。
        // （关中药丸半途切开时，候选到达先于下一次组字更新，此门把旧药丸挡下。）
        if (!embedded) {
            // 行内联想：首选到后刷新气泡幽灵文本；气泡正显示时重测宽重显
            refreshInlineSuggestion()
            if (preeditPinner.view.preeditItems.isNotEmpty()) {
                val hPad = dpToPx(KeyboardManager.Keyboard.Padding.getHorizontalDp(context))
                preeditPinner.show(context, wm, panel.view, hPad)
            }
        }
        // 量到下一帧回调（布局/绘制排上帧后），不只量同步段：
        // 同步段之外的面板重排开销此前全漏。未挂接时 postOnAnimation
        // 会等挂接才跑、虚增耗时，此时退回同步记账。
        if (panelStart >= 0L && isAttachedToWindow) {
            postOnAnimation {
                com.jobeen.ime.skin.perf.PerfMonitor.noteStage(
                    com.jobeen.ime.skin.perf.PerfMonitor.Event.CANDIDATE_PANEL, panelStart,
                )
            }
        } else {
            com.jobeen.ime.skin.perf.PerfMonitor.noteStage(
                com.jobeen.ime.skin.perf.PerfMonitor.Event.CANDIDATE_PANEL, panelStart,
            )
        }
    }

    /**
     * 追加页（I-S2）：版本号与首屏同源（引擎侧 revision 取批次号＝
     * 首屏 requestId），只合入与已应用首屏同一批次的页；迟到旧页
     * （新组字首屏已应用、版本号对不上）与无首屏可合的页一律丢弃。
     * 未版本化（revision 0，合成帧）恒放行——与首屏 revision 0
     * 口径一致。
     */
    fun appendCandidates(list: List<EngineMessage.Candidate>, total: Int, revision: Long = 0L) {
        if (!shouldApplyCandidateAppend(revision, candidateFrameGate.lastAppliedRevision)) return
        panel.appendCandidates(list, total)
    }

    fun onPossibleCandidatePinYin(pinyins: List<CandidatePinYin>) {
        panel.onPossibleCandidatePinYin(pinyins)
        (currentKeyboard as? ISidePanelKeyboard)?.onPossibleCandidatePinYin(pinyins)
    }


    /** 行内联想（2026-10-29 批量第 5 项）：开关开且组字非空时，
     *  首选候选（与组字拼接文本不同时才显示，避免重复显示同一文本）
     *  以淡色缀在组字气泡后；仅预览，不改输入、不改上屏。开关即时读偏好，
     *  设置页切换后下一次候选/组字更新即生效，无需重建键盘。 */
    private fun refreshInlineSuggestion() {
        val items = preeditPinner.view.preeditItems
        val ghost = if (CandidateManager.isInlineSuggestionEnabled(context) && items.isNotEmpty()) {
            val joined = items.joinToString("") { it.text }
            lastCandidateFirst?.takeIf { it.isNotEmpty() && it != joined }
        } else {
            null
        }
        preeditPinner.setInlineSuggestion(ghost)
    }

    fun updateDynamicPreedit(items: List<EngineMessage.DynamicPreedit.DynamicPreeditItem>) {
        // 藏 span 复位：任何一次组字呈现刷新都重建编辑器侧组字
        // 状态（内嵌分支重发 setComposingText，药丸分支重显药丸），
        // 藏态至此失效——不清会让下一次组字中下滑跳过藏步直走
        // 账本；重发本身不依赖文本是否变化，故无条件复位。
        TypedUndoLedger.clearComposingSpanHidden()
        // 用户开始组字：内联胶囊隐藏，恢复正常候选；组字中到达的新建议
        // 暂存待重放缓存（R-2），不依赖服务重发。
        if (items.isNotEmpty()) hideInlineAutofill()
        // 内嵌输入模式：组字串直送应用输入框（纯文本、无 span），不显示悬浮药丸；
        // 关时走现有药丸路径。开关即时读偏好，下一次组字更新即生效。
        // （主线程路径：引擎消息流跑在服务 Main 作用域，IC 调用与上屏同线程；
        // 经 activeInputConnection，与上屏走同一连接，桥接态下写虚拟连接。）
        if (CandidateManager.isInlineInputModeEnabled(context)) {
            val joined = inlinePreeditJoined(items)
            // 内嵌组字送进编辑器即污染本会话撤销栈（见 TypedUndoLedger）：
            // 此后组字清除会在编辑器栈里留下一条“清前含组字文本”的
            // 删除记录，下滑撤销绝不能再发 Ctrl+Z 去撤销它。
            if (joined.isNotEmpty()) TypedUndoLedger.markComposingSent()
            val ic = (context as? ImeInputMethodService)?.activeInputConnection()
            ic?.setComposingText(joined, 1)
            preeditPinner.hide(wm)
        } else {
            preeditPinner.updateDynamicPreedit(items)
            // 行内联想：组字变化时先算幽灵文本，再按含幽灵文本的宽度显隐
            refreshInlineSuggestion()
            if (items.isEmpty()) {
                preeditPinner.hide(wm)
            } else {
                val hPad = dpToPx(KeyboardManager.Keyboard.Padding.getHorizontalDp(context))
                preeditPinner.show(context, wm, panel.view, hPad)
            }
        }
        // 接线轮 R1：预编辑变化事件（只比较变化，不记文本内容；
        // A4：事件带空／非空布尔信号，matchKey 仍禁，文本绝不
        // 进入匹配与日志；精确变化检测去重，同空否重复事件不重建）。
        val joined = items.joinToString("") { it.text }
        // 藏 span 校验的比对基线（I-S4）：组字串以此为准，空串即清除。
        TypedUndoLedger.noteComposingText(joined)
        lastFedPreedit = joined
        lastComposing = items.joinToString("") { it.text }.takeIf { it.isNotEmpty() }
        pushDynamicTexts()
        // R-2 重放：组字刚结束（items 为空 → lastComposing 变 null）时，
        // 取出组字中缓存的建议重放一次（先清缓存，只重放一次，不循环）；
        // 会话已失效则丢弃。showInlineAutofill 内会重检门控。
        if (items.isEmpty()) {
            val pending = pendingInlineAutofill
            pendingInlineAutofill = null
            if (inlineAutofillShouldReplay(pending != null, inlineFieldActive) &&
                pending != null
            ) {
                showInlineAutofill(pending.first, pending.second)
            }
        }
    }

    private fun contentHeight(): Int {
        // 高度百分比优先级（2026-10-28 布局专用高度加入；2026-11-01
        // 横屏专属高度加入；多主槽一期加入类型高度）：
        // 0. 当前类型的表项高度（keyboards 表该类型该方向，横屏
        //    无专属值时回落竖屏值；无类型/无表项/无高度时跳过）；
        // 1. 当前布局的布局专用 heightPercent（内置覆盖/自创布局
        //    文件顶层，50–200；横屏取横屏绑定，无则取竖屏绑定）；
        // 2. 皮肤 geometry 横屏专属 heightPercentLandscape（仅横屏，
        //    优先于通用 heightPercent）；
        // 3. 皮肤 geometry heightPercent（竖横屏同值覆盖 App 设置）；
        // 4. 未指定时按方向读原有竖/横屏设置。peek() 不触发快照
        // 加载（应用事务的强制 refreshColors 已先装好快照并重建
        // 键盘，重测时快照必已就位）；快照缺失 = 无皮肤生效，
        // 走原路径。当前键盘为空（尚未显示）时布局项取不到，
        // 安全回退到皮肤级/App 设置，显示后重测即生效。
        // 类型取自状态管理器当前类型：场景键盘（数字/密码直达）
        // 不改类型，故场景键盘高度不受上一个类型高度牵连，仍走
        // 既有链；类型高度只在类型键盘显示时生效。
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        // 全部皮肤级高度恒缺席，走 App 设置。
        val percent = resolveHeightPercent(
            null,
            null,
            null,
            isLandscape,
            KeyboardManager.Keyboard.getHeightPercent(context),
            KeyboardManager.Keyboard.getHeightPercentLandscape(context),
        )
        val fullHeight = fullScreenHeight()
        return (fullHeight * percent / 100).coerceAtLeast(minimumHeight)
    }

    /** 窗口高度缓存：onMeasure/onLayout 一轮内会被多处反复调用，每次都查
     * WindowManager 是纯浪费；同一窗口生命周期内结果不变，缓存复用。
     * -1 表示未缓存；配置变化、窗口销毁、配色实际变化走全量刷新时失效。
     * 注意：这里是「当前窗口」高度（分屏下即分屏窗口高），不是整机最大
     * 高度——键盘高度百分比以此为基准，分屏下才不会被放大。函数名
     * fullScreenHeight 为历史名称，仅保留以减少调用点改动。 */
    private var cachedFullScreenHeight: Int = -1

    private fun fullScreenHeight(): Int {
        cachedFullScreenHeight.takeIf { it > 0 }?.let { return it }
        val height = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getMetrics(
                dm
            )
            dm.heightPixels
        }
        cachedFullScreenHeight = height
        return height
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 旋转/分屏等配置变化后全高可能已变，缓存失效待下次查询重算；
        // 底部边距同属窗口几何缓存一并失效（known 一并重置，resolve
        // 时回落重算，insets 监听也会回填）。注意与 refreshColors()
        // 内的清零不是重复：那是配色全量刷新路径（且服务侧只在配色
        // 实际变化时才走），无配色变化的纯旋转/分屏此前走不到那里，
        // 旧边距会被直接复用。
        cachedFullScreenHeight = -1
        cachedBottomInset = 0
        bottomInsetKnown = false
        // 2026-10-27 第一组旋转加固：视图侧配置变化也走同一门控
        // （方向变化 → 全量重建，取新方向的布局与高度百分比；
        // 服务侧已先调过时本调自然 no-op）。视图是否收到本回调
        // 取决于窗口分发，不可靠——服务侧 onConfigurationChanged
        // 的 refreshColorsIfChanged 仍是主路径，本调只是补位。
        refreshColorsIfChanged()
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics
        ).toInt()
    }

    private fun resolveBottomInset(): Int =
        when (bottomInsetSource(
            KeyboardManager.Keyboard.getIgnoreInsets(context),
            bottomInsetKnown,
        )) {
            BottomInsetSource.ZERO -> 0
            // 监听已分发：以分发值为准（含 0），不再回落垫层。
            BottomInsetSource.CACHED -> cachedBottomInset
            // 监听未分发（首帧/个别机型不分发）：显示级回落兜底，
            // 监听随后分发时以分发值覆盖并重排。
            BottomInsetSource.COMPUTED -> {
                val computed = computeBottomInset()
                if (computed > 0) cachedBottomInset = computed
                computed
            }
        }

    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private fun computeBottomInset(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = WindowInsetsCompat.toWindowInsetsCompat(
                wm.currentWindowMetrics.windowInsets, this
            )
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val mandatory = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())
            val systemGestures = insets.getInsets(WindowInsetsCompat.Type.systemGestures())
            return bottomInsetPx(
                maxOf(navBars.bottom, mandatory.bottom, systemGestures.bottom),
                navBarFrameHeightPx(),
            )
        }
        val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (resId > 0) resources.getDimensionPixelSize(resId) else 0
    }

    /** 系统底栏帧高：两图标按帧高居中绘制，条带不得矮于帧高。 */
    @SuppressLint("DiscouragedApi", "InternalInsetResource")
    private var navBarFrameHeightCache: Int = -1

    private fun navBarFrameHeightPx(): Int {
        if (navBarFrameHeightCache >= 0) return navBarFrameHeightCache
        val resId = resources.getIdentifier(
            "navigation_bar_frame_height", "dimen", "android",
        )
        val height = try {
            if (resId > 0) resources.getDimensionPixelSize(resId) else dpToPx(16)
        } catch (_: android.content.res.Resources.NotFoundException) {
            dpToPx(16)
        }
        navBarFrameHeightCache = height
        return height
    }

    override fun onAttach() = keyboardStateManager.onAttach()

    override fun onDetach() {
        // 窗口隐藏 = 本轮输入结束：动态值清零，动态键回落静态文本。
        lastCandidateFirst = null
        lastComposing = null
        pendingInlineAutofill = null
        pushDynamicTexts()
        if (cloudVoiceActive) {
            stopCloudVoice(discard = true)
        } else if (isVoiceRecording) {
            isVoiceRecording = false
            panel.recording = false
            SherpaSpeechClient.stopHoldSession(discard = true)
            voiceOverlay.hide()
        }
        keyboardStateManager.onDetach()
    }

    private fun ensureRecordAudioPermission(): Boolean {
        if (ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        showMicPermissionPrompt()
        return false
    }

    private fun showMicPermissionPrompt() {
        panel.confirmOverlay.confirm(
            message = context.getString(R.string.voice_permission_message),
            onConfirm = {
                val intent = Intent(
                    context, com.jobeen.ime.base.speech.SpeechPermissionActivity::class.java
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            },
            centerHorizontal = true,
            centerVertical = true,
        )
    }

    private fun showModelDownloadPrompt() {
        // 防御性重置：不依赖异步 onFailed 回调的时序，任何路径下先回到干净状态，
        // 避免工具栏 recording 变暗态残留。
        isVoiceRecording = false
        panel.recording = false
        voiceOverlay.hide()
        panel.confirmOverlay.confirm(
            message = context.getString(R.string.voice_model_missing_message),
            onConfirm = {
                val intent = Intent(
                    context, com.jobeen.ime.ui.VoiceSettingsActivity::class.java
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(
                        com.jobeen.ime.ui.VoiceSettingsActivity.EXTRA_AUTO_DOWNLOAD,
                        true,
                    )
                }
                runCatching { context.startActivity(intent) }
            },
            onCancel = null,
            centerHorizontal = true,
            centerVertical = true,
        )
    }

    // ---- 云端语音路由（严格可选；离线永远默认） ----
    /**
     * 云端路由：返回 true 表示本次按键已被云端侧消费（已启动云端
     * 会话，或已弹不可用提示），调用方不再走离线路径；返回 false
     * 表示未选云端，调用方原样走离线路径。
     *
     * 口径：只开启未选插件＝选择未完成，静默回离线；已选插件但
     * 不可用（缺失／密钥未填／超时停用／无网络）＝选择已破损，
     * 弹提示＋回落入口，不进录音态（绝不静默录离线）。
     */
    private fun tryStartCloudVoice(): Boolean {
        val prefs = SharedPrefsStore(context, PluginStore.PREFS_NAME)
        val store = PluginStore(context.filesDir, prefs)
        val secrets = KeystoreSecretStore(prefs)
        // 内置插件路由前种子安装（缺失即补，失败不阻塞路由判定；
        // 已下架内置一并清除，含其密钥）。
        runCatching {
            BuiltinPlugins.ensure(store, { name ->
                context.assets.open(name).use { it.readBytes() }
            }, secrets, oncePerProcess = true)
        }
        if (!store.isOptIn()) return false
        val preferred = store.getPreferred() ?: return false
        val installed = store.get(preferred)
        val secretsMissing = installed?.meta?.authHeaders
            ?.any { !secrets.has(preferred, it.field) } ?: true
        val gate = CloudVoiceGate.decide(
            optIn = true,
            preferredId = preferred,
            pluginInstalled = installed != null,
            budgetDisabled = store.isBudgetDisabled(preferred),
            secretsMissing = secretsMissing,
            networkAvailable = CloudVoiceGate.networkAvailable(context),
        )
        if (gate != CloudVoiceGateResult.Cloud) {
            showCloudUnavailablePrompt()
            return true
        }
        val plugin = installed ?: return false
        startCloudSession(store, plugin, secrets)
        return true
    }

    private fun startCloudSession(
        store: PluginStore,
        installed: PluginStore.InstalledPlugin,
        secrets: KeystoreSecretStore,
    ) {
        val service = context as ImeInputMethodService
        val session = CloudVoiceSession(
            plugin = installed,
            settings = store.getSettings(installed.meta.id),
            secrets = secrets,
            sink = ServiceTextSink(service, service.activeInputConnection()) {
                post { hideInlineAutofill() }
            },
            listener = object : CloudVoiceSession.Listener {
                override fun onStarted() {
                    cloudVoiceStarted = true
                    voiceOverlay.bringToFront()
                }

                override fun onAmplitude(amp: Float) {
                    voiceOverlay.updateAmplitude(amp)
                }

                override fun onDone() {
                    cloudVoiceActive = false
                    cloudVoiceSession = null
                    cloudVoiceStarted = false
                    isVoiceRecording = false
                    panel.recording = false
                    if (!voiceOverlay.isLocked) {
                        voiceOverlay.hide()
                    }
                }

                override fun onFailed(reason: CloudSessionFailure) {
                    // 先快照后清态：isVoiceRecording=false 会把
                    // voicePointerId 复位为 -1（见其 setter），回落本地
                    // 要用原指针 id，必须在清态前取。
                    val wasRecording = cloudVoiceStarted
                    val wasLocked = voiceOverlay.isLocked
                    val pointerId = voicePointerId
                    cloudVoiceActive = false
                    cloudVoiceSession = null
                    cloudVoiceStarted = false
                    isVoiceRecording = false
                    panel.recording = false
                    voiceOverlay.hide()
                    if (wasRecording) {
                        // 中途失败回落本地：先提示（不静默），再用本地
                        // Zipformer 重新开始本次录音会话（复用本地启动
                        // 路径）；锁定态随 overlay 现状保留。
                        showImeToast(context.getString(R.string.cloud_voice_failed_fallback))
                        startLocalVoiceInput(pointerId, locked = wasLocked)
                    } else {
                        showImeToast(context.getString(R.string.cloud_voice_failed))
                    }
                }
            },
            markBudgetDisabled = { store.setBudgetDisabled(installed.meta.id, true) },
            recorderFactory = { onChunk, onAmplitude, onInitFailed, onCaptureFailed, onFocusLost ->
                VoiceRecorderAdapter(
                    context, onChunk, onAmplitude, onInitFailed, onCaptureFailed, onFocusLost,
                )
            },
            networkAvailable = { CloudVoiceGate.networkAvailable(context) },
            displayTransform = { text ->
                if (CandidateManager.isTraditionalChineseEnabled(context)) {
                    TraditionalConverter.toTraditional(text)
                } else {
                    text
                }
            },
            generationGate = cloudVoiceGeneration,
            generation = cloudVoiceGeneration.next(),
        )
        cloudVoiceSession = session
        cloudVoiceActive = true
        cloudVoiceStarted = false
        isVoiceRecording = true
        panel.recording = true
        voiceOverlay.unlock()
        voiceOverlay.applyColors(
            cachedColors.background,
            cachedColors.specialKeyBackground,
            cachedColors.specialKeyPressed,
            cachedColors.specialKeyText
        )
        if (voiceOverlay.parent == null) {
            addView(voiceOverlay)
        }
        voiceOverlay.show()
        voiceOverlay.bringToFront()
        // 组字中启动语音先清组字态（见 startLocalVoiceInput 同款注释）：
        // 否则 Rime 旧组字残留，语音上屏后下一按键会续进旧组字。
        service.engine?.resetComposition()
        session.start()
    }

    /** 云端退出统一口：文本结算在会话内，界面收尾在这里。 */
    private fun stopCloudVoice(discard: Boolean) {
        cloudVoiceActive = false
        cloudVoiceStarted = false
        isVoiceRecording = false
        panel.recording = false
        cloudVoiceSession?.stop(discard)
        cloudVoiceSession = null
        voiceOverlay.hide()
    }

    private fun showCloudUnavailablePrompt() {
        isVoiceRecording = false
        panel.recording = false
        voiceOverlay.hide()
        panel.confirmOverlay.confirm(
            message = context.getString(R.string.cloud_voice_unavailable_message),
            onConfirm = {
                val intent = Intent(
                    context, com.jobeen.ime.ui.VoiceSettingsActivity::class.java
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            },
            onCancel = null,
            centerHorizontal = true,
            centerVertical = true,
        )
    }

    // 语音桥回调实例：本视图字段强持有，SpeechUiBridge 内部弱引用后备，
    // 视图销毁后桥的槽位自动失效，不会反向强持已销毁的视图
    private val speechRecordingStartedCallback: () -> Unit = {
        // 浮层已在启动瞬间即显示（见 startVoiceInput：音频先行后录音
        // 本地立即开始，冷启动备引擎期间不再留「按了没反应」的空白）；
        // 就绪回调只负责确保浮层在最前。动画本体一律不动
        voiceOverlay.bringToFront()
    }
    private val speechAmplitudeCallback: (Float) -> Unit = { amp ->
        voiceOverlay.updateAmplitude(amp)
    }
    private val speechDoneCallback: () -> Unit = {
        hideInlineAutofill()
        isVoiceRecording = false
        panel.recording = false
        if (!voiceOverlay.isLocked) {
            voiceOverlay.hide()
        }
    }
    private val speechFailedCallback: () -> Unit = {
        isVoiceRecording = false
        panel.recording = false
        voiceOverlay.hide()
        // 失败必须可见（旧实现静默收起，用户无从知道发生了什么）：
        // 客户端留了具体文案用文案，否则用通用文案
        showImeToast(SherpaSpeechClient.consumeStartFailureHint() ?: context.getString(R.string.voice_hint_start_failed))
    }
    private val speechModelMissingCallback: () -> Unit =
        { showModelDownloadPrompt() }

    private fun registerSpeechCallbacks() {
        SpeechUiBridge.clear()
        SpeechUiBridge.onRecordingStarted = speechRecordingStartedCallback
        SpeechUiBridge.onAmplitude = speechAmplitudeCallback
        SpeechUiBridge.onDone = speechDoneCallback
        SpeechUiBridge.onFailed = speechFailedCallback
        SpeechUiBridge.onModelMissing = speechModelMissingCallback
    }

    private fun startVoiceInput(pointerId: Int = -1) {
        if (isVoiceRecording) return
        // 密码框禁用语音输入
        if (passwordField) return
        // 语音总开关关闭时不启动（空格长按与语音键同经此口）。
        if (!VoiceInputSwitchStore.shared(
                File(context.filesDir, VoiceInputSwitchStore.FILE_NAME),
            ).enabled
        ) return
        if (!ensureRecordAudioPermission()) return
        // 云端已选且可用 → 走云端；云端已选但不可用 → 提示＋回落入口，
        // 不进录音态；未选云端 → 离线路径原样。
        if (tryStartCloudVoice()) {
            voicePointerId = pointerId
            return
        }
        startLocalVoiceInput(pointerId)
    }

    /**
     * 本地语音启动（Zipformer）：按住与锁定两入口共用，云端中途失败
     * 回落本地也走这里。调用前须已过全部守门（录音态／密码框／总开关／
     * 权限／云端路由）；模型缺失时弹下载提示、不进录音态。
     * pointerId：启动本次语音的指针 id；locked=true 时锁定浮层
     * （工具栏锁定启动／云端回落时保留锁定态）。
     */
    private fun startLocalVoiceInput(pointerId: Int, locked: Boolean = false) {
        // 模型缺失时直接弹下载提示，不进入录音态：
        // 避免工具栏闪一下变暗、语音动画又永远不出现。
        if (!SherpaSpeechClient.isModelReady(context)) {
            showModelDownloadPrompt()
            return
        }
        // 启动成功才记指针：前面的失败路径没进录音态，不留过期 id；
        // -1（无指针来源）保持父容器的回退语义——任意 UP 可结束
        voicePointerId = pointerId
        isVoiceRecording = true
        panel.recording = true
        voiceOverlay.unlock()
        voiceOverlay.applyColors(
            cachedColors.background,
            cachedColors.specialKeyBackground,
            cachedColors.specialKeyPressed,
            cachedColors.specialKeyText
        )
        if (voiceOverlay.parent == null) {
            addView(voiceOverlay)
        }
        if (locked) voiceOverlay.setDragLocked()

        registerSpeechCallbacks()

        // 组字中启动语音先清组字态：Rime 旧组字（preedit）不随语音
        // 直写 InputConnection 而消失——SherpaSpeechClient 与
        // CloudVoiceSession 均不碰引擎，notifyInputChanged 又只在
        // 文本为空时调 onInputCleared（且 onInputCleared 只清候选／
        // 预测、不清 Rime 组字）。不清的后果：语音上屏后下一按键
        // 无条件续进旧组字（字母进 librime 续拼、空格／退格按旧组字
        // 分流），与用户刚说完的内容错位。用现有 resetComposition
        // （Action.Reset → clearComposition，与 onFinishInputView、
        // MultiReturnAction 同口径）；无组字时为空操作。jobs 串行，
        // 复位一定落在后续按键之前。
        (context as ImeInputMethodService).engine?.resetComposition()
        SherpaSpeechClient.startHoldSession(context as ImeInputMethodService)
        // 启动即显示浮层：录音已在本地开始，引擎冷启动期间浮层先
        // 在（动画本体不变、不加任何文字），就绪后由回调带到最前
        voiceOverlay.show()
        voiceOverlay.bringToFront()
    }

    private fun stopVoiceInput(discard: Boolean = false) {
        com.jobeen.ime.skin.diag.DiagLog.w(
            "voice", "stop", mapOf("discard" to discard, "cloud" to cloudVoiceActive),
        )
        // 云端会话经同一出口收尾（文本结算在会话内，界面收尾在这里）。
        if (cloudVoiceActive) {
            stopCloudVoice(discard = discard)
            return
        }
        // 按箭头撤销时，即使用户松手后录音已结束（isVoiceRecording=false），悬浮层也必须关闭，
        // 否则悬浮层会残留。stopHoldSession 内部有 CAS 保护，重复调用无害。
        isVoiceRecording = false
        panel.recording = false
        SherpaSpeechClient.stopHoldSession(discard = discard)
        voiceOverlay.hide()
    }

    fun toggleVoiceLocked() {
        if (isVoiceRecording) {
            stopVoiceInput()
        } else {
            startVoiceInputLocked()
        }
    }

    private fun startVoiceInputLocked() {
        if (isVoiceRecording) return
        // 密码框禁用语音输入
        if (passwordField) return
        // 语音总开关关闭时不启动（工具栏语音键与自定义语音按钮同经此口）。
        if (!VoiceInputSwitchStore.shared(
                File(context.filesDir, VoiceInputSwitchStore.FILE_NAME),
            ).enabled
        ) return
        if (!ensureRecordAudioPermission()) return
        // 云端路由与按住录音同一口径（见 startVoiceInput）。
        if (tryStartCloudVoice()) return
        // 本地启动与按住共用（锁定浮层）；指针 id 沿用现状（本入口
        // 原本不记指针，传现值即不改）。
        startLocalVoiceInput(voicePointerId, locked = true)
    }

    fun onInputChanged(
        info: EditorInfo?, text: String, virtualInputConnection: Boolean = false,
    ): Any {
        // 空探针 discard 只在本会话已出过 partial 后才成立：未出首个
        // partial 前探到光标前后为空是常态（空编辑器正是最常见的
        // 语音场景），宿主 App 在录音开始阶段发一次选区事件就会
        // 误杀刚起的会话（审计 W1）；已出 partial 后探空才视作
        // 编辑器内容被外部清空
        if (cloudVoiceActive && text.isEmpty() && cloudVoiceSession?.hasPartial == true) {
            stopCloudVoice(discard = true)
        } else if (isVoiceRecording && text.isEmpty() && SherpaSpeechClient.sessionHasPartial) {
            isVoiceRecording = false
            panel.recording = false
            SherpaSpeechClient.stopHoldSession(discard = true)
            voiceOverlay.hide()
        }
        panel.onInputChanged(text)
        keyboardStateManager.onInputChanged(info, text, virtualInputConnection)
        return Unit
    }

    fun showImeToast(message: CharSequence) {
        imeToastView.showToast(message, cachedColors)
        imeToastView.bringToFront()
    }

    fun switchKeyboard(name: String) = keyboardStateManager.switchTo(name)
}


/** 剪贴板搜索结果区高度（纯函数）：键盘块含自动填充行高。 */
internal fun clipSearchStripHeightPx(
    fullHeight: Int,
    topReserve: Int,
    cHeight: Int,
    barH: Int,
    bPad: Int,
    bottomInset: Int,
    autofillH: Int,
): Int {
    val keyboardBlock = barH + autofillH + cHeight + bPad + bottomInset
    val target = fullHeight - topReserve - keyboardBlock
    return target.coerceIn((cHeight * 0.55f).roundToInt(), fullHeight)
}

/** 左拖会话是否被选区变化毒化（纯函数）：选区非折叠，或待删组字 span 消失。 */
internal fun swipeDeleteSelectionPoisoned(
    selStart: Int,
    selEnd: Int,
    candidatesStart: Int,
    candidatesEnd: Int,
    applied: Int,
): Boolean {
    if (selStart >= 0 && selEnd >= 0 && selStart != selEnd) return true
    if (applied > 0 && (candidatesStart < 0 || candidatesEnd <= candidatesStart)) {
        return true
    }
    return false
}
