package com.jobeen.ime.input.pinner

import android.content.Context
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.jobeen.ime.engine.data.EngineMessage
import com.jobeen.ime.input.panel.panelColorScheme

/**
 * 药丸位置钳制（纯函数，可单测）：面板被拉高贴近屏顶时药丸在
 * 锚点上方、y 可为负，FLAG_LAYOUT_NO_LIMITS 下会画到屏外；
 * 一律钳进屏幕内（贴边显示，不出屏）。
 */
internal fun clampPillPosition(
    x: Int,
    y: Int,
    pillW: Int,
    pillH: Int,
    screenW: Int,
    screenH: Int,
): Pair<Int, Int> =
    x.coerceIn(0, (screenW - pillW).coerceAtLeast(0)) to
        y.coerceIn(0, (screenH - pillH).coerceAtLeast(0))

/**
 * 药丸窗口标志（纯函数，可单测）：不可横滚时 NOT_TOUCHABLE，
 * 点按穿透回宿主、不吃触摸；可横滚时保留触摸供滚动，窗口外
 * 触摸靠 NOT_TOUCH_MODAL 穿透。
 */
internal fun pillWindowFlags(scrollable: Boolean): Int {
    var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (!scrollable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    return flags
}

class PreeditPinner(context: Context) : IPinner {

    override val view: PreeditPinnerView = PreeditPinnerView(context)

    /**
     * 面板按类型刷新用（G2）：窗口层在键盘变化时设置当前类型，
     * refreshTheme 按此取 preedit 高度与药丸配色；null = 包级。
     */
    var panelType: String? = null

    /**
     * 常驻窗口：addView 只在首次 show 时发生一次，之后 hide() 只把 view 设为 GONE
     * （窗口仍在 WindowManager 里），真正 removeView 只在 [detach]（键盘 view detach 时）。
     * 每次 show 若布局参数无变化则跳过 measure / updateViewLayout（Binder IPC）。
     */
    private var attached = false

    // 上次实际应用的布局参数，用于"无变化跳过 update"
    private var lastX = Int.MIN_VALUE
    private var lastY = Int.MIN_VALUE
    private var lastW = Int.MIN_VALUE
    private var lastH = Int.MIN_VALUE
    private var lastFlags = 0
    private var lastToken: IBinder? = null

    /** 药丸是否正显示（窗口层面板顶边变化时据此重定位跟随）。 */
    val isShowing: Boolean
        get() = attached && view.visibility == View.VISIBLE && view.preeditItems.isNotEmpty()

    // 上次 measure 的输入与结果：items + maxWidth 都不变才跳过 measure
    //（maxWidth 随屏幕方向/锚点位置变化，onMeasure 会用它做缩放，不能只看 items）
    private var lastMeasuredItems: List<EngineMessage.DynamicPreedit.DynamicPreeditItem>? = null
    private var lastMeasuredMaxWidth: Int = -1
    private var lastPillW = 0
    private var lastPillH = 0

    init {
        refreshTheme(context)
    }

    override fun refreshTheme(context: Context) {
        val pinner = panelColorScheme(context, panelType).pinner
        val textSize = 15f * context.resources.displayMetrics.density
        view.applyTheme(pinner.background, pinner.textColor, pinner.secondaryTextColor, textSize)
        // 药丸高度（审计 B 项）：顶层 preeditHeight 优先（vh 按
        // 屏幕高度换算），其次 preeditStyle.heightDp，缺失回落旧 30dp；
        // 样式其余项在 applyTheme 之后覆盖令牌值。
        val density = context.resources.displayMetrics.density
        val screenHeightDp = context.resources.displayMetrics.heightPixels / density
        view.applySkinStyle(null)
        view.pillHeightDp = 30f
        // 主题变化可能改变尺寸，失效 measure 缓存
        lastMeasuredItems = null
    }

    override fun updateDynamicPreedit(items: List<EngineMessage.DynamicPreedit.DynamicPreeditItem>) {
        view.preeditItems = items
        view.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        if (items.isEmpty()) lastMeasuredItems = null
    }

    /** 行内联想（2026-10-29 批量第 5 项）：换幽灵文本即换宽度，
     *  测宽缓存必须失效，否则下次 show 会沿用不含幽灵文本的旧宽度 */
    fun setInlineSuggestion(text: String?) {
        if (view.inlineSuggestion != text) {
            view.inlineSuggestion = text
            lastMeasuredItems = null
        }
    }

    fun show(context: Context, windowManager: WindowManager, anchorView: View, hPad: Int) {
        val items = view.preeditItems
        if (items.isEmpty()) {
            hide()
            return
        }
        val pinnerView = view
        pinnerView.visibility = View.VISIBLE
        val density = context.resources.displayMetrics.density
        val screenWidth = context.resources.displayMetrics.widthPixels
        val rightMargin = (8f * density).toInt()

        val loc = IntArray(2)
        anchorView.getLocationOnScreen(loc)
        val x = loc[0] + hPad
        val availableWidth = screenWidth - rightMargin - x
        val maxWidth = availableWidth.coerceAtLeast(0)
        pinnerView.maxWidth = maxWidth

        val pillW: Int
        val pillH: Int
        if (items == lastMeasuredItems && maxWidth == lastMeasuredMaxWidth) {
            pillW = lastPillW
            pillH = lastPillH
        } else {
            // 先强制重排再测：items 或主题字号变化后若无强制标记，手动
            // measure 会因规格与上次相同被 View 跳过，measuredWidth 沿用
            // 上一批内容的值（设置器的 requestLayout 是第一道，这里兜底
            // 覆盖不经设置器的变化，如 applyTheme 改字号）
            pinnerView.forceLayout()
            val measureCountBefore = pinnerView.measureCount
            pinnerView.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            pillW = pinnerView.measuredWidth
            pillH = pinnerView.measuredHeight
            // 只缓存 onMeasure 真正为这批 items 执行过的结果：测宽被跳过时
            // 宽度不属于当前内容，写进缓存会让错误宽度被后续同内容下发
            // 长期复用且无自愈（截断持续数秒的主因）；不写缓存则下一次
            // show 必然重测，自行恢复
            if (pinnerView.measureCount > measureCountBefore) {
                lastMeasuredItems = items
                lastMeasuredMaxWidth = maxWidth
                lastPillW = pillW
                lastPillH = pillH
            }
        }
        if (pillW <= 0 || pillH <= 0) {
            // 无可用宽度：隐藏，不留上一帧药丸窗口残显。
            pinnerView.visibility = View.GONE
            return
        }

        val screenHeight = context.resources.displayMetrics.heightPixels
        val (clampedX, clampedY) = clampPillPosition(
            x, loc[1] - pillH, pillW, pillH, screenWidth, screenHeight,
        )
        val token = anchorView.windowToken
        val flags = pillWindowFlags(pinnerView.isContentScrollable)

        if (attached
            && clampedX == lastX && clampedY == lastY && pillW == lastW && pillH == lastH
            && flags == lastFlags && token === lastToken
        ) {
            // 布局无变化：跳过 updateViewLayout
            return
        }

        val params = WindowManager.LayoutParams().apply {
            width = pillW
            height = pillH
            this.x = clampedX
            this.y = clampedY
            gravity = Gravity.TOP or Gravity.START
            format = PixelFormat.TRANSLUCENT
            this.flags = flags
            this.token = token
            type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
        }

        try {
            if (attached) {
                windowManager.updateViewLayout(pinnerView, params)
            } else {
                windowManager.addView(pinnerView, params)
                attached = true
            }
            lastX = clampedX
            lastY = clampedY
            lastW = pillW
            lastH = pillH
            lastFlags = flags
            lastToken = token
        } catch (_: Exception) {
            attached = false
        }
    }

    /**
     * 组字结束：只隐藏，不 removeView（窗口常驻）。
     * 调用方（updateDynamicPreedit 空 items、onDetachedFromWindow 之前）无需改动签名。
     */
    fun hide(windowManager: WindowManager) {
        hide()
    }

    private fun hide() {
        view.preeditItems = emptyList()
        view.visibility = View.GONE
        lastMeasuredItems = null
    }

    /**
     * 键盘 view detach 时调用：真正 removeView，下次 show 重新 add。
     * 调用方需把 onDetachedFromWindow 里的 preeditPinner.hide(wm) 改为 detach(wm)。
     */
    fun detach(windowManager: WindowManager) {
        hide()
        if (!attached) return
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
        attached = false
        lastX = Int.MIN_VALUE
        lastY = Int.MIN_VALUE
        lastW = Int.MIN_VALUE
        lastH = Int.MIN_VALUE
        lastFlags = 0
        lastToken = null
    }
}
