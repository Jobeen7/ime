package com.jobeen.ime.input.keyboard.key

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.jobeen.ime.base.feedback.InputFeedbacks

open class CustomGestureView(ctx: Context) : FrameLayout(ctx) {

    enum class SwipeAxis { X, Y }

    enum class GestureType { Down, Move, Up, Cancel }

    /**
     * 手势事件：字段可变以便分发时复用同一实例（见 gestureEvent）。
     * 监听方全部在回调内同步消费、不持有事件，复用不改变语义；
     * 因此它不再是 data class（可变实例的 equals/copy 本就无意义）。
     */
    class Event(
        var type: GestureType,
        var consumed: Boolean,
        var x: Float,
        var y: Float,
        var countX: Int,
        var countY: Int,
        var totalX: Int,
        var totalY: Int,
        var cancelVoice: Boolean = false
    )

    fun interface OnGestureListener {
        fun onGesture(view: View, event: Event): Boolean

        companion object {
            val Empty = OnGestureListener { _, _ -> false }
        }
    }

    @Volatile
    private var touchMovedOutside = false

    @Volatile
    private var longPressTriggered = false
    var longPressEnabled = false

    @Volatile
    var longPressFeedbackEnabled = true

    /**
     * 长按取消的位移判据（px）：null＝完全沿用旧口径（滑出边界、滑动
     * 步进消费、手势被消费，任一命中即摘待发长按）。非 null 时待发
     * 长按的取消只由「指针相对 DOWN 点的直线位移超过本值」触发——
     * 空格语音长按专用：旧口径的 24px 步进/出界摘除对拇指落指后的
     * 沉降漂移太敏感（偶发把长按吃成普通空格），而慢滑移光标必然
     * 走出大位移、靠位移判据自然摘除，两边不耽误。
     */
    var longPressCancelSlopPx: Float? = null

    @Volatile
    private var repeatStarted = false
    var repeatEnabled = false
    private val repeatHandler = Handler(Looper.getMainLooper())

    /** MOVE 事件坐标换算复用数组（长按拖动时每事件新建 IntArray 是纯浪费） */
    private val moveLocation = IntArray(2)

    /** 手势事件分发复用实例：每个 MOVE 都新建 Event 是热路径上的纯
     * 分配；监听方（滑动/慢滑移光标）都在回调内同步读字段、不持有，
     * 逐次改写复用安全 */
    private val gestureEvent = Event(GestureType.Down, false, 0f, 0f, 0, 0, 0, 0)
    private val repeatRunnable = Runnable { fireRepeat() }

    /** 长按触发瞬间记下的指针 id：长按动作（如语音）穿线取用，免得等首次
     * MOVE 才认领手指时其他手指的抬起已被漏过；无长按触发时为 -1 */
    var longPressPointerId: Int = -1
        private set

    // 长按计时走 Handler + 复用 Runnable：旧实现每次按键都 launch 一个协程
    // 只为 delay 后触发长按（同文件连发路径早已证明 Handler 足够）
    private val longPressRunnable = Runnable {
        if (longPressFeedbackEnabled) {
            InputFeedbacks.hapticFeedback(this, true)
        }
        // 先记 id 再触发：performLongClick 内同步回调监听方，届时即可取到
        longPressPointerId = activePointerId
        longPressTriggered = performLongClick()
        // 长按／连发互斥（I-L6）：长按动作已触发时连发不再起跑——
        // 两者同键双声明时一次长按不得既发长按动作又开始连发。
        // 长按未触发（监听返回 false）时不摘连发，连发照常接管。
        if (shouldCancelRepeatOnLongPress(longPressTriggered)) {
            repeatHandler.removeCallbacks(repeatRunnable)
        }
    }

    private fun fireRepeat() {
        // 长按已触发时不连发（I-L6 的另一半：与长按 Runnable 的摘除
        // 互为兜底，时序上谁先跑到都不让两者同存）。手势已收尾
        // （activePointerId=-1）时残留回调同样不得再发/续排。
        if (!shouldStartRepeat(longPressTriggered, repeatEnabled, activePointerId)) return
        if (isEnabled) {
            repeatStarted = true
            onRepeatListener?.invoke(this@CustomGestureView)
            repeatHandler.postDelayed(repeatRunnable, repeatIntervalMs)
        }
    }

    var swipeEnabled = false

    /**
     * 空格手势共存（整套判据见 SpaceCursorGesture.kt）：位移超容差立即
     * 取消长按计时（慢拖不误触语音），横向超容差且方向占优进移
     * 光标，步进 18dp/格；长按到点进语音后横移不移光标；移光标后
     * 200ms 内按下的空格不输入空格。仅空格键开启，其他键不变。
     */
    var spaceCursorEnabled = false
    var spaceCursorTolerancePx = 0f
    var spaceCursorStepPx = 0f
    private var spaceMachine: SpaceGestureMachine? = null
    var keyboardGestureEnabled = false
    var swipeRepeatEnabled = false
    var swipeThresholdX = 24f
    var swipeThresholdY = 24f

    /**
     * 手势可调口径（2026-10-29 批量第 4 项）：由按键面按偏好注入，
     * 默认值 = 旧常量（长按 250ms、重复 100ms、双击沿用旧长按口径 250ms、
     * 速度门 0 = 不限制）。速度门按整段手势平均速度判定：未达标的
     * 慢滑段不产生步进（位移不补发，达标后的新位移照常计步）。
     */
    var longPressDelayMs: Long = longPressDelay
    var repeatIntervalMs: Long = RepeatInterval
    var doubleTapTimeoutMs: Long = longPressDelay
    var minSwipeVelocityPxPerSec: Float = 0f
    /** 松开振动参与标记（结构属性）：按键面置 true，实际发振由反馈缓存的开关 gating */
    var releaseFeedbackEnabled: Boolean = false

    private var swipeRepeatTriggered = false
    private var swipeLastX = -1f
    private var swipeLastY = -1f
    private var swipeXUnconsumed = 0f
    private var swipeYUnconsumed = 0f
    private var swipeTotalX = 0
    private var swipeTotalY = 0
    private var gestureConsumed = false

    var doubleTapEnabled = false
    private var lastClickTime = 0L
    private var maybeDoubleTap = false

    // 当前手势的指针 id：只追踪按下本 View 的那根手指。
    // 多指场景下其他指针的 MOVE/UP 不得干扰本手势（坐标串指、提前结束等）。
    private var activePointerId = -1

    // 本次手势的 DOWN 点（视图内坐标）：longPressCancelSlopPx 位移判据的原点
    private var downX = 0f
    private var downY = 0f

    /**
     * 摘除连发（退格左拖专用）：横向小移时调用，待发连发不再起跑、
     * 已起跑的连发不再续排；repeatStarted 标志保留，抬手 click
     * 抑制口径不变。手势收尾的 resetState 仍无条件摘回调。
     */
    fun cancelPendingRepeat() {
        repeatHandler.removeCallbacks(repeatRunnable)
    }

    var onTouchMoveListener: ((pointerId: Int, rawX: Float, rawY: Float) -> Unit)? = null
    var onTouchDownListener: ((View) -> Unit)? = null
    var onTouchUpListener: ((View) -> Unit)? = null
    /**
     * 抬手坐标钩子：与 [onTouchUpListener] 同批触发，另给抬手点坐标
     * （视图内 x/y）。分区键（t9Symbols 集合键）按抬手 Y 落区提交，
     * onTouchUpListener 只给 View、拿不到坐标，故另开一槽。
     */
    var onReleasePointListener: ((view: View, x: Float, y: Float) -> Unit)? = null
    var onDoubleTapListener: ((View) -> Unit)? = null
    var onRepeatListener: ((View) -> Unit)? = null
    var onGestureListener: OnGestureListener? = null
    var soundEffect: InputFeedbacks.SoundEffect = InputFeedbacks.SoundEffect.Standard
    private val touchSlop: Float = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()

    init {
        // disable system sound effect and haptic feedback
        isSoundEffectsEnabled = true
        isHapticFeedbackEnabled = true
        // 按键不可聚焦：语音浮层隐藏后焦点转移到第一个可聚焦键，
        // 系统焦点高亮残留成灰色阴影（分词键实测）。触摸路径不受影响。
        isFocusable = false
        isFocusableInTouchMode = false
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        if (!enabled) {
            isPressed = false
        }
    }

    private fun pointInView(x: Float, y: Float): Boolean {
        return -touchSlop <= x && -touchSlop <= y && x < (width + touchSlop) && y < (height + touchSlop)
    }

    private fun resetState() {
        touchMovedOutside = false
        // 无条件摘回调：开关在手势中途被改时，按开关条件摘会漏摘
        // 已排的长按/连发，收尾后仍迟到触发。
        longPressTriggered = false
        repeatHandler.removeCallbacks(longPressRunnable)
        repeatStarted = false
        repeatHandler.removeCallbacks(repeatRunnable)
        if (swipeEnabled) {
            if (swipeRepeatEnabled) {
                swipeRepeatTriggered = false
            }
            swipeXUnconsumed = 0f
            swipeYUnconsumed = 0f
            swipeTotalX = 0
            swipeTotalY = 0
            gestureConsumed = false
        }
        // double tap state should be preserved on touch up
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handleDown(event.getPointerId(0), event.getX(0), event.getY(0), event.eventTime)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // 本键空闲时第二指落键照常起手势（快打重叠不丢键）；
                // 本键已有追踪手指时其他手指不接管。
                if (activePointerId == -1) {
                    val idx = event.actionIndex
                    handleDown(
                        event.getPointerId(idx), event.getX(idx), event.getY(idx),
                        event.eventTime,
                    )
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                // 双指同压时被追踪手指会先以 POINTER_UP 收尾（activePointerId
                // 已置 -1），剩余手指抬起产生的 ACTION_UP 不能再收尾一次，
                // 否则 handleRelease 以复位后的状态重算出 click，动作触发两次
                if (activePointerId == event.getPointerId(0)) {
                    activePointerId = -1
                    handleRelease(event.x, event.y, event.eventTime)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // 只有被追踪的那根手指抬起才算手势结束；其他手指抬起忽略
                if (event.getPointerId(event.actionIndex) == activePointerId) {
                    val idx = event.actionIndex
                    activePointerId = -1
                    handleRelease(event.getX(idx), event.getY(idx), event.eventTime)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isEnabled) return false
                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val x = event.getX(idx)
                val y = event.getY(idx)
                drawableHotspotChanged(x, y)
                if (longPressTriggered) {
                    // raw 坐标按追踪指针换算（event.rawX 永远是 0 号指针的）
                    val loc = moveLocation
                    getLocationOnScreen(loc)
                    onTouchMoveListener?.invoke(activePointerId, loc[0] + x, loc[1] + y)
                }
                val cancelSlop = longPressCancelSlopPx
                if (cancelSlop != null && longPressEnabled && !longPressTriggered) {
                    // 位移判据模式：待发长按只由相对 DOWN 点的直线位移
                    // 摘除；下面的出界/步进/消费摘除在本模式下全部跳过
                    //（那三处都以 longPressCancelSlopPx == null 为条件）
                    val dx = x - downX
                    val dy = y - downY
                    if (dx * dx + dy * dy > cancelSlop * cancelSlop) {
                        repeatHandler.removeCallbacks(longPressRunnable)
                    }
                }
                if (!touchMovedOutside && !pointInView(x, y)) {
                    touchMovedOutside = true
                    if (longPressEnabled && longPressCancelSlopPx == null) {
                        repeatHandler.removeCallbacks(longPressRunnable)
                    }
                    if (repeatEnabled) {
                        repeatHandler.removeCallbacks(repeatRunnable)
                    }
                    if (repeatStarted || (!swipeEnabled && !keyboardGestureEnabled)) {
                        isPressed = false
                    }
                }
                if (spaceCursorEnabled) {
                    val effect = spaceMachine?.onMove(x, y, event.eventTime, longPressTriggered)
                    if (effect != null) {
                        if (effect.cancelHoldTimer) {
                            repeatHandler.removeCallbacks(longPressRunnable)
                        }
                        if (effect.cursorSteps != 0 || effect.cancelVoice || spaceMachine?.isCursorActive == true) {
                            dispatchGestureEvent(GestureType.Move, x, y, effect.cursorSteps, 0, effect.cancelVoice)
                        }
                        if (effect.cursorSteps != 0) {
                            com.jobeen.ime.skin.diag.DiagLog.w(
                                "space", "cursor_steps",
                                mapOf("steps" to effect.cursorSteps),
                            )
                        }
                    }
                    return true
                }
                if ((!swipeEnabled && !keyboardGestureEnabled) || (longPressTriggered && !keyboardGestureEnabled && !swipeEnabled) || (repeatStarted && !swipeEnabled && !keyboardGestureEnabled)) return true
                val countX = consumeSwipe(x, SwipeAxis.X, x, y, event.eventTime, event.downTime)
                val countY = consumeSwipe(y, SwipeAxis.Y, x, y, event.eventTime, event.downTime)
                dispatchGestureEvent(GestureType.Move, x, y, countX, countY)
                swipeLastX = x
                swipeLastY = y
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                // CANCEL 是手势被系统/父容器打断，不是用户主动抬起：
                // 不能当作 UP——不触发 onTouchUpListener（语音会误上屏、
                // 弹窗会误选词），只做状态回收，并以 Cancel 类型通知手势监听方。
                val idx = event.findPointerIndex(activePointerId)
                val x = if (idx >= 0) event.getX(idx) else 0f
                val y = if (idx >= 0) event.getY(idx) else 0f
                activePointerId = -1
                isPressed = false
                if (spaceCursorEnabled) {
                    spaceMachine?.onCancel(android.os.SystemClock.uptimeMillis())
                }
                dispatchGestureEvent(GestureType.Cancel, x, y)
                resetState()
                // reset double tap state on cancel
                if (doubleTapEnabled) {
                    maybeDoubleTap = false
                    lastClickTime = 0
                }
                return true
            }
        }
        return true
    }

    /** 按下起手势：ACTION_DOWN 与空闲键的第二指 POINTER_DOWN 共用。 */
    private fun handleDown(pointerId: Int, x: Float, y: Float, eventTimeMs: Long) {
            if (!isEnabled) return
            // ACTION_DOWN 只在无手指按下时到达：activePointerId 残留说明
            // 上一手势的 UP/CANCEL 没送到本键（语音拖拽实测），先复位
            // 再按新手势处理，否则 longPressTriggered 残留毒化这一次。
            if (activePointerId != -1) {
                // 先通知手势监听方取消旧手势（左拖会话全恢复），
                // 再复位；只复位会让旧会话残留毒化后续动作。
                if (spaceCursorEnabled) {
                    spaceMachine?.onCancel(android.os.SystemClock.uptimeMillis())
                }
                dispatchGestureEvent(GestureType.Cancel, downX, downY)
                activePointerId = -1
                resetState()
                isPressed = false
            }
            activePointerId = pointerId
            downX = x
            downY = y
            if (spaceCursorEnabled) {
                // 刚移完光标的这一下不输入空格（按住照常进入移动光标/语音计时）。
                // 取消计时位移取系统 touchSlop（约 8dp）：慢拖先摘语音计时，
                // 再到 16dp 容差进光标，不与长按竞速。
                spaceMachine = SpaceGestureMachine(
                    spaceCursorTolerancePx, spaceCursorStepPx, touchSlop,
                ).also { it.onDown(x, y, eventTimeMs) }
                com.jobeen.ime.skin.diag.DiagLog.w(
                    "space", "down",
                    mapOf("tol" to spaceCursorTolerancePx.toInt(), "step" to spaceCursorStepPx.toInt()),
                )
            }
            drawableHotspotChanged(x, y)
            isPressed = true
            InputFeedbacks.hapticFeedback(this)
            InputFeedbacks.soundEffect(context, soundEffect)
            onTouchDownListener?.invoke(this)
            dispatchGestureEvent(GestureType.Down, x, y)
            if (longPressEnabled) {
                repeatHandler.removeCallbacks(longPressRunnable)
                repeatHandler.postDelayed(longPressRunnable, longPressDelayMs)
            }
            if (repeatEnabled) {
                repeatHandler.removeCallbacks(repeatRunnable)
                repeatHandler.postDelayed(repeatRunnable, longPressDelayMs)
            }
            if (swipeEnabled) {
                swipeLastX = x
                swipeLastY = y
            }
            }

    /** 主动抬起（UP / 追踪指针的 POINTER_UP）的统一收尾：触发抬起回调与点击判定 */
    private fun handleRelease(x: Float, y: Float, eventTimeMs: Long) {
        isPressed = false
        // 松开振动：仅按键面参与；CANCEL 不走此处（系统打断不算抬起）
        if (releaseFeedbackEnabled) InputFeedbacks.hapticFeedbackRelease(this)
        // 空格抬手最终位置先判定：快速一拖位移只在抬手坐标时，
        // cancelVoice 必须先于 onTouchUp 的语音正常松手结算，
        // 否则语音先上屏、discard 迟到无效。
        val spaceUp = if (spaceCursorEnabled) {
            spaceMachine?.onUp(
                x, y, eventTimeMs, longPressTriggered,
                externalBlockers = touchMovedOutside || repeatStarted ||
                    swipeRepeatTriggered || gestureConsumed,
            )
        } else null
        if (spaceUp?.cancelVoice != true) {
            onTouchUpListener?.invoke(this)
        }
        onReleasePointListener?.invoke(this, x, y)
        if (spaceUp != null && (spaceUp.cursorSteps != 0 || spaceUp.cancelVoice)) {
            dispatchGestureEvent(GestureType.Move, x, y, spaceUp.cursorSteps, 0, spaceUp.cancelVoice)
            com.jobeen.ime.skin.diag.DiagLog.w(
                "space", "cursor_steps_up",
                mapOf("steps" to spaceUp.cursorSteps),
            )
        }
        dispatchGestureEvent(GestureType.Up, x, y)
        val shouldPerformClick = spaceUp?.click
            ?: !(touchMovedOutside || longPressTriggered || repeatStarted || swipeRepeatTriggered || gestureConsumed)
        resetState()
        if (shouldPerformClick) {
            if (doubleTapEnabled) {
                val now = System.currentTimeMillis()
                if (maybeDoubleTap && now - lastClickTime <= doubleTapTimeoutMs) {
                    maybeDoubleTap = false
                    onDoubleTapListener?.invoke(this)
                } else {
                    maybeDoubleTap = true
                    performClick()
                }
                lastClickTime = now
            } else {
                performClick()
            }
        }
    }

    private fun dispatchGestureEvent(
        type: GestureType, x: Float, y: Float, countX: Int = 0, countY: Int = 0,
        cancelVoice: Boolean = false
    ) {
        val event = gestureEvent
        event.type = type
        event.consumed = gestureConsumed
        event.x = x
        event.y = y
        event.countX = countX
        event.countY = countY
        event.totalX = swipeTotalX
        event.totalY = swipeTotalY
        event.cancelVoice = cancelVoice
        val consumed = onGestureListener?.onGesture(this, event) ?: return
        if (consumed && !gestureConsumed) {
            gestureConsumed = true
            // 手势已被消费（如空格慢滑移光标）：取消长按与连按，
            // 否则慢滑超过长按时间会误触语音输入。位移判据模式下不走
            // 这里：慢滑靠大位移自然摘除（见 longPressCancelSlopPx）
            if (longPressEnabled && !longPressTriggered && longPressCancelSlopPx == null) {
                repeatHandler.removeCallbacks(longPressRunnable)
            }
            if (repeatEnabled && !repeatStarted) {
                repeatHandler.removeCallbacks(repeatRunnable)
            }
        }
    }

    private fun consumeSwipe(
        current: Float,
        axis: SwipeAxis,
        x: Float,
        y: Float,
        eventTimeMs: Long,
        downTimeMs: Long,
    ): Int {
        // 速度门：整段手势平均速度未达门限时本段不计步（门限 0 = 不限制）
        val minVelocity = minSwipeVelocityPxPerSec
        if (minVelocity > 0f) {
            val elapsedSec = (eventTimeMs - downTimeMs) / 1000f
            if (elapsedSec > 0f) {
                val dx = x - downX
                val dy = y - downY
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                if (dist / elapsedSec < minVelocity) return 0
            }
        }
        val unconsumed: Float
        val threshold: Float
        when (axis) {
            SwipeAxis.X -> {
                unconsumed = current - swipeLastX + swipeXUnconsumed
                threshold = swipeThresholdX
            }

            SwipeAxis.Y -> {
                unconsumed = current - swipeLastY + swipeYUnconsumed
                threshold = swipeThresholdY
            }
        }
        val remains: Float = unconsumed % threshold
        val count: Int = (unconsumed / threshold).toInt()
        if (count != 0) {
            if (swipeRepeatEnabled && !swipeRepeatTriggered) {
                swipeRepeatTriggered = true
            }
            // 步进消费本身照常（计数/事件分发不变），只是位移判据模式
            // 下不再由步进摘长按——判据只看总位移（见 longPressCancelSlopPx）
            if (longPressEnabled && !longPressTriggered && longPressCancelSlopPx == null) {
                repeatHandler.removeCallbacks(longPressRunnable)
            }
            if (repeatEnabled && !repeatStarted) {
                repeatHandler.removeCallbacks(repeatRunnable)
            }
        }
        when (axis) {
            SwipeAxis.X -> {
                swipeXUnconsumed = remains
                swipeTotalX += count
            }

            SwipeAxis.Y -> {
                swipeYUnconsumed = remains
                swipeTotalY += count
            }
        }
        return count
    }

    override fun setOnLongClickListener(l: OnLongClickListener?) {
        longPressEnabled = l != null
        super.setOnLongClickListener(l)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
    }

    override fun onDetachedFromWindow() {
        repeatHandler.removeCallbacks(repeatRunnable)
        repeatHandler.removeCallbacks(longPressRunnable)
        // 手势进行中被摘除（长按切键盘、窗口拆建）时，抬起与 CANCEL
        // 都送达不到本 View：activePointerId 与长按标志残留会让重挂后
        // 第一次点按被当成「已有手指」吞掉。这里按 ACTION_CANCEL
        // 同款收尾：只回收状态、不触发抬起回调（避免误上屏/误选词）
        if (activePointerId != -1) {
            activePointerId = -1
            isPressed = false
            dispatchGestureEvent(GestureType.Cancel, downX, downY)
            resetState()
        }
        super.onDetachedFromWindow()
    }

    companion object {
        const val longPressDelay = 250L
        const val RepeatInterval = 100L
    }
}

/**
 * 长按触发后是否摘除待发连发（纯函数，可单测；I-L6）：长按动作
 * 已触发即摘除，否则（监听返回 false、长按未生效）保留连发。
 */
internal fun shouldCancelRepeatOnLongPress(longPressTriggered: Boolean): Boolean =
    longPressTriggered

/**
 * 连发是否可起跑（纯函数，可单测；I-L6）：未声明连发、或长按已
 * 触发时都不起跑——同键双声明时一次长按只发长按动作，不连发。
 * 手势已收尾（activePointerId=-1）时不起跑、不续排，残留回调
 * 不得在松手后继续连发。
 */
internal fun shouldStartRepeat(
    longPressTriggered: Boolean,
    repeatEnabled: Boolean,
    activePointerId: Int = 0,
): Boolean = repeatEnabled && !longPressTriggered && activePointerId != -1
