package com.jobeen.ime.input.keyboard.key.widget

import android.animation.Animator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.base.feedback.InputFeedbacks
import com.jobeen.ime.input.keyboard.key.KEY_RELEASE_FADE_MS
import com.jobeen.ime.input.keyboard.key.KeyDef
import com.jobeen.ime.input.keyboard.key.KeyView
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.input.keyboard.key.StretchBackSpring
import splitties.dimensions.dp
import splitties.views.dsl.core.add
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent
import kotlin.math.abs
import kotlin.math.max

@SuppressLint("ViewConstructor")
abstract class SidePanelView(
    ctx: Context,
    theme: KeyboardColors.ColorScheme,
    def: KeyDef.Appearance,
    private val keepSelection: Boolean = false,
) : KeyView(ctx, theme, def) {

    protected abstract val render: SidePanelRender

    private var rawItems: List<KeyDef> = emptyList()

    private val contentView = SidePanelCanvasView(ctx)

    var selectedIndex: Int = -1
        private set

    fun selectIndex(index: Int) {
        selectedIndex = index
        contentView.applySelection(index)
    }

    init {
        appearanceView.add(contentView, lParams(matchParent, matchParent))
    }

    fun updateItems(items: List<KeyDef>) {
        // 换项先清按压高亮，防淡出中途高亮指到新项。
        contentView.clearVisualPressed()
        rawItems = items
        render.updateItems(items.mapNotNull(render::toItem))
        contentView.resetPosition(true)
    }

    fun refreshTheme(newColors: KeyboardColors.ColorScheme) {
        colors = newColors
        radius = dp(newColors.cornerRadius)
        hMargin = dp(newColors.keyHMargin).toInt()
        vMargin = dp(newColors.keyVMargin).toInt()
        setupBackgroundWithPress()
        render.updateTheme(newColors)
        if (rawItems.isNotEmpty()) {
            render.updateItems(rawItems.mapNotNull(render::toItem))
        }
        contentView.invalidate()
    }

    fun resetPosition() {
        contentView.resetPosition(false)
    }

    var onRippleRequest: ((Float, Float) -> Unit)? = null

    fun setOnItemActionListener(listener: (KeyboardAction) -> Unit) {
        contentView.onItemAction = {
            InputFeedbacks.hapticFeedback(contentView)
            InputFeedbacks.soundEffect(context, InputFeedbacks.SoundEffect.Standard)
            listener.invoke(it)
        }
    }

    // =========================================================
    // Canvas View
    // =========================================================
    private inner class SidePanelCanvasView(ctx: Context) : View(ctx) {

        private val panel = RectF()
        private val scroller = OverScroller(ctx)
        private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
        private val minFlingVelocity = ViewConfiguration.get(ctx).scaledMinimumFlingVelocity
        private val maxFlingVelocity = ViewConfiguration.get(ctx).scaledMaximumFlingVelocity

        private var velocityTracker: VelocityTracker? = null

        private var scrollOffset = 0f
        private var lastY = 0f
        private var downY = 0f

        private var pressedIndex = -1
        private var visualPressedIndex = -1
        private var pressedAlpha = 0
        private var pressAnimator: Animator? = null
        private var dragging = false

        private var stretch = 0f
        private var stretchAnimator: ValueAnimator? = null

        var onItemAction: ((KeyboardAction) -> Unit)? = null

        fun clearVisualPressed() {
            pressAnimator?.removeAllListeners()
            pressAnimator?.cancel()
            pressAnimator = null
            visualPressedIndex = -1
            pressedAlpha = 0
            invalidate()
        }

        fun applySelection(index: Int) {
            pressAnimator?.removeAllListeners()
            pressAnimator?.cancel()
            pressAnimator = null
            visualPressedIndex = index
            pressedAlpha = 255
            invalidate()
        }

        // 原内部自绘 ripple 已删：rippleActive 从无任何置 true 的入口，
        // 整套状态机（drawRipple/updateRipple 及其字段）永不运行；
        // 侧栏按压反馈的实际路径是 onRippleRequest 外发给宿主键盘的
        // KeyboardRippleView，不受影响（死代码清理 L7）

        private val overScrollLimit: Float
            get() = max(panel.height() * 0.45f, 1f)

        init {
            isClickable = true
            isFocusable = false
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            // 填充整个侧边面板容器（panel 之外的外边距区域），避免透明露出底层
            canvas.drawColor(render.style.backgroundColor)

            panel.set(
                hMargin.toFloat(),
                vMargin.toFloat(),
                width - hMargin.toFloat(),
                height - vMargin.toFloat(),
            )

            render.draw(canvas, panel, scrollOffset, visualPressedIndex, stretch, pressedAlpha, selectedIndex)
        }

        override fun computeScroll() {
            if (dragging) return

            if (scroller.computeScrollOffset()) {
                scrollOffset = scroller.currY.toFloat()
                if (scroller.isFinished) clampScroll()
                invalidate()
            }
        }

        override fun onDetachedFromWindow() {
            // 本 View 自有异步资源收尾：待触发的长按投递、按压淡出与
            // 回弹动画在分离后都不应再驱动已脱窗的侧栏
            removeCallbacks(longPressRunnable)
            pressAnimator?.cancel()
            pressAnimator = null
            stretchAnimator?.cancel()
            stretchAnimator = null
            super.onDetachedFromWindow()
        }

        private var longPressTriggered = false

        private val longPressRunnable = Runnable {
            longPressTriggered = true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // P-低3：DOWN 不再急着禁拦截——此前 DOWN 即禁，
                    // 从侧栏起手的横滑永远到不了父板手势处理。竖向
                    // 拖动开始时才禁（见 ACTION_MOVE），点按与竖滚
                    // 行为不变；横滑越过父板翻页阈值（48dp）时父板
                    // 接手（符号板的 onInterceptTouchEvent）。
                    if (!scroller.isFinished) scroller.abortAnimation()

                    velocityTracker = VelocityTracker.obtain()
                    velocityTracker?.addMovement(event)

                    downY = event.y
                    lastY = event.y
                    dragging = false
                    pressAnimator?.cancel()
                    visualPressedIndex = -1
                    pressedAlpha = 0
                    invalidate()
                    postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)

                    val dy = lastY - event.y

                    if (!dragging && shouldStartVerticalDrag(event.y - downY, touchSlop.toFloat())) {
                        dragging = true
                        // P-低3：竖向拖动开始才禁拦截——此前 DOWN 即禁
                        // 的保护仍在，只是挪到起拖这一刻；起拖前父板
                        // 仍有机会接手横滑（只拦横向占优且超 48dp 的，
                        // 见父板 shouldInterceptHorizontalSwipe）。
                        parent.requestDisallowInterceptTouchEvent(true)
                        visualPressedIndex = -1
                        pressedAlpha = 0
                        pressAnimator?.cancel()
                        stretch = 0f
                        if (!scroller.isFinished) scroller.abortAnimation()
                    }

                    if (dragging) {
                        dragBy(dy)
                        invalidate()
                    }

                    lastY = event.y
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())

                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    var index = -1
                    var click = false

                    recycleVelocityTracker()
                    removeCallbacks(longPressRunnable)
                    if (!longPressTriggered) {
                        pressedIndex = render.itemIndexAt(panel, event.y, scrollOffset)
                        val itemHeight = render.itemHeight(panel.height())
                        if (pressedIndex >= 0 && abs(event.y - downY) < itemHeight) {
                            click = true
                            index = pressedIndex
                            if (keepSelection) {
                                selectedIndex = index
                                visualPressedIndex = selectedIndex
                                pressedAlpha = 255
                            } else {
                                visualPressedIndex = index
                                pressedAlpha = 255
                                pressAnimator?.cancel()
                                pressAnimator = ValueAnimator.ofInt(255, 0).apply {
                                    // M6b：去掉 70ms startDelay，淡出直接起步；
                                    // 单段 120ms ease-out，与 KeyView 抬起同口径
                                    // （旧：等 70ms 再淡 180ms，共 250ms）。
                                    duration = KEY_RELEASE_FADE_MS
                                    interpolator = DecelerateInterpolator()
                                    addUpdateListener {
                                        pressedAlpha = animatedValue as Int
                                        invalidate()
                                    }
                                    addListener(object : Animator.AnimatorListener {
                                        override fun onAnimationEnd(a: Animator) { visualPressedIndex = -1; pressedAlpha = 0 }
                                        override fun onAnimationCancel(a: Animator) { visualPressedIndex = -1; pressedAlpha = 0 }
                                        override fun onAnimationStart(a: Animator) {}
                                        override fun onAnimationRepeat(a: Animator) {}
                                    })
                                    start()
                                }
                            }
                        }
                        invalidate()
                    }

                    pressedIndex = -1
                    dragging = false
                    longPressTriggered = false

                    parent.requestDisallowInterceptTouchEvent(false)
                    if (click) {
                        render.items.getOrNull(index)?.action?.let { onItemAction?.invoke(it) }
                    } else if (springBackIfNeeded()) {
                        invalidate()
                    } else if (abs(velocityY) >= minFlingVelocity) {
                        fling(-velocityY.toInt())
                    }

                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    recycleVelocityTracker()
                    removeCallbacks(longPressRunnable)

                    pressAnimator?.cancel()
                    pressedIndex = -1
                    visualPressedIndex = -1
                    pressedAlpha = 0
                    dragging = false
                    longPressTriggered = false

                    springBackIfNeeded()
                    return true
                }
            }
            return true
        }

        fun clampScroll() {
            val maxScroll = render.maxScroll(panel.height())
            scrollOffset = scrollOffset.coerceIn(0f, maxScroll)
        }

        fun resetPosition(immediate: Boolean) {
            if (immediate) {
                if (!scroller.isFinished) scroller.abortAnimation()
                scrollOffset = 0f
                stretch = 0f
                invalidate()
            } else {
                scroller.startScroll(0, scrollOffset.toInt(), 0, -scrollOffset.toInt())
                animateStretchBack()
                postInvalidateOnAnimation()
            }
        }

        private fun fling(velocityY: Int) {
            val maxScroll = render.maxScroll(panel.height()).toInt()
            scroller.fling(0, scrollOffset.toInt(), 0, velocityY, 0, 0, 0, maxScroll)
            postInvalidateOnAnimation()
        }

        private fun dragBy(deltaY: Float) {
            val maxScroll = render.maxScroll(panel.height())
            val proposed = scrollOffset + deltaY

            when {
                proposed < 0f -> {
                    scrollOffset = 0f
                    stretch = rubberBand(-proposed)
                }

                proposed > maxScroll -> {
                    scrollOffset = maxScroll
                    stretch = -rubberBand(proposed - maxScroll)
                }

                else -> {
                    scrollOffset = proposed
                    stretch = 0f
                }
            }
        }

        private fun rubberBand(d: Float): Float {
            val limit = overScrollLimit
            return limit * d / (limit + d)
        }

        private fun springBackIfNeeded(): Boolean {
            val maxScroll = render.maxScroll(panel.height()).toInt()
            val currentScroll = scrollOffset.toInt()

            if (stretch != 0f) {
                animateStretchBack()
                return true
            }

            if (currentScroll < 0 || currentScroll > maxScroll) {
                scroller.springBack(0, currentScroll, 0, 0, 0, maxScroll)
                return true
            }

            clampScroll()
            return false
        }

        private fun animateStretchBack() {
            stretchAnimator?.cancel()
            val start = stretch

            // M6a：与 GridKeyboardView 同口径——临界阻尼弹簧回弹
            // （StretchBackSpring，阻尼比 1.0、无回弹，收敛约 260ms），
            // 不再是 260ms 默认缓动 tween。
            stretchAnimator = ValueAnimator.ofFloat(start, 0f).apply {
                duration = StretchBackSpring.DURATION_MS
                interpolator = StretchBackSpring.interpolator()
                addUpdateListener {
                    stretch = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        private fun recycleVelocityTracker() {
            velocityTracker?.recycle()
            velocityTracker = null
        }
    }
}

/**
 * 侧栏竖向拖动开始判定（P-低3，纯函数，可 JVM 单测）：
 * 只有竖向位移超过 touchSlop 才算起拖。横向位移再大也不触发本
 * 判定——横滑归父板（符号板翻页／切分类），不归子栏
 * 竖滚；竖向未起拖前不禁拦截，父板才有机会在横滑越过翻页阈值
 * 时接手。点按判定（ACTION_UP 的 `|dy| < itemHeight`）不在此
 * 函数内，刻意不动：小于 48dp 的横向小拖动抬手仍按既有口径判
 * 点按提交（保原有行为）。
 */
internal fun shouldStartVerticalDrag(dyPx: Float, touchSlopPx: Float): Boolean =
    abs(dyPx) > touchSlopPx
