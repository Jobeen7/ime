// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.keyboard.key

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import java.text.BreakIterator
import kotlin.math.abs

/**
 * 退格左拖按字删除：容差与步进沿用空格移光标口径（容差 16dp、
 * 步进 18dp/档，见 SpaceCursorGesture.kt）；粒度按用户定口径
 * 一档一字（字素簇），英文同样按字，不按词、不按标点。
 */
internal const val SWIPE_DELETE_TOLERANCE_DP = 16f
internal const val SWIPE_DELETE_STEP_DP = 18f

/**
 * 左拖位移 → 待删字数（纯函数）：未过容差为 0；过容差即第一档
 * 一字，其后每多拖一步进多一字。拖回容差内回到 0（全恢复）。
 * [dxPx] 为相对按下点的横向位移，左为负。
 */
internal fun swipeDeleteCount(dxPx: Float, tolerancePx: Float, stepPx: Float): Int {
    val left = -dxPx
    if (left <= tolerancePx) return 0
    return 1 + ((left - tolerancePx) / stepPx).toInt()
}

/** 文本按字素簇切分（emoji／组合字不拆，与退格删字同口径）。 */
internal fun graphemeClusters(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val clusters = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        clusters += text.substring(start, end)
        start = end
        end = iterator.next()
    }
    return clusters
}

/**
 * 光标前字素簇按待删字数拆成（剩余， 待删）：待删是紧邻光标的
 * 后缀，字数钳制在 [0, 总字数]。
 */
internal fun splitPendingDelete(
    clusters: List<String>,
    count: Int,
): Pair<String, String> {
    val n = count.coerceIn(0, clusters.size)
    val split = clusters.size - n
    return clusters.subList(0, split).joinToString("") to
        clusters.subList(split, clusters.size).joinToString("")
}

/** 待删字数变化时宿主要执行的差量操作（纯规划，执行在窗口层）。 */
internal sealed class SwipeDeleteDelta {
    /** 向前删 [charLength] 个 UTF-16 码元（deleteSurroundingText）。 */
    data class Delete(val charLength: Int) : SwipeDeleteDelta()

    /** 把 [text] 原样写回光标处（commitText）。 */
    data class Restore(val text: String) : SwipeDeleteDelta()

    data object None : SwipeDeleteDelta()
}

/**
 * 已删 [applied] 字 → 目标 [target] 字的差量（纯函数）：加深删除
 * 只删新进待删段的那截，拖回只写回退出的那截，不整段重删重写。
 */
internal fun swipeDeleteDelta(
    clusters: List<String>,
    applied: Int,
    target: Int,
): SwipeDeleteDelta {
    val from = applied.coerceIn(0, clusters.size)
    val to = target.coerceIn(0, clusters.size)
    return when {
        to > from -> SwipeDeleteDelta.Delete(
            clusters.subList(clusters.size - to, clusters.size - from)
                .sumOf { it.length }
        )
        to < from -> SwipeDeleteDelta.Restore(
            clusters.subList(clusters.size - from, clusters.size - to)
                .joinToString("")
        )
        else -> SwipeDeleteDelta.None
    }
}

/**
 * 退格左拖纯状态机（触摸序列 → 效果，主机单测可构造序列断言）：
 * 横向占优且左拖过容差才进拖删；纵向占优过容差即锁死本手势
 * （让上滑清空／下滑撤销）；右拖过容差同样锁死。横向小移过
 * 系统 touchSlop 先摘连发计时，慢拖不与长按连删竞速；进入后
 * 拖回逐档缩回、回容差内为 0；松手确认当前待删段，取消全恢复。
 * 进入须经窗口层门控（组字／密码框／选区／无字时回拒，见
 * [onBeginRejected]），回拒后本手势不再进拖删、其余行为照旧。
 */
internal class SwipeDeleteMachine(
    private val tolerancePx: Float,
    private val stepPx: Float,
    private val cancelSlopPx: Float,
) {
    class Effect(
        /** 本次事件是否消费手势（消费后抬手不 click、上／下滑不触发）。 */
        val consumed: Boolean = false,
        /** 摘除连发计时（横向小移时发一次）。 */
        val cancelRepeat: Boolean = false,
        /** 请求进入拖删，值为进入时待删字数；窗口层可同步回拒。 */
        val begin: Int? = null,
        /** 待删字数变化的新值。 */
        val update: Int? = null,
        /** 松手确认，值为确认时待删字数。 */
        val commit: Int? = null,
        /** 手势取消：全恢复不删。 */
        val cancelled: Boolean = false,
    )

    private enum class State { IDLE, TRACKING, ACTIVE, REJECTED, LOCKED }

    private var state = State.IDLE
    private var downX = 0f
    private var downY = 0f
    private var repeatCancelSent = false

    /** 当前待删字数（未进入时为 0）。 */
    var count: Int = 0
        private set

    val isActive: Boolean get() = state == State.ACTIVE

    fun onDown(x: Float, y: Float) {
        state = State.TRACKING
        downX = x
        downY = y
        count = 0
        repeatCancelSent = false
    }

    fun onMove(x: Float, y: Float): Effect {
        val dx = x - downX
        val dy = y - downY
        return when (state) {
            State.TRACKING -> {
                if (abs(dy) > abs(dx) && abs(dy) > tolerancePx) {
                    // 纵向占优：本手势归上／下滑，不再进左拖。
                    state = State.LOCKED
                    return Effect()
                }
                if (dx > tolerancePx && dx > abs(dy)) {
                    state = State.LOCKED
                    return Effect()
                }
                val cancelRepeat = !repeatCancelSent &&
                    dx < -cancelSlopPx && abs(dx) > abs(dy)
                if (cancelRepeat) repeatCancelSent = true
                if (dx < -tolerancePx && abs(dx) > abs(dy)) {
                    state = State.ACTIVE
                    count = swipeDeleteCount(dx, tolerancePx, stepPx)
                    Effect(consumed = true, cancelRepeat = cancelRepeat, begin = count)
                } else {
                    Effect(cancelRepeat = cancelRepeat)
                }
            }
            State.ACTIVE -> {
                val newCount = swipeDeleteCount(dx, tolerancePx, stepPx)
                val update = if (newCount != count) newCount else null
                count = newCount
                Effect(consumed = true, update = update)
            }
            else -> Effect()
        }
    }

    fun onUp(x: Float, y: Float): Effect {
        val dx = x - downX
        val dy = y - downY
        return when (state) {
            State.ACTIVE -> {
                // 抬手最终位置参与判定：MOVE 被合并时位移只在这里。
                count = swipeDeleteCount(dx, tolerancePx, stepPx)
                Effect(consumed = true, commit = count)
            }
            State.TRACKING -> {
                // 快速一拖：位移只体现在抬手坐标时照常进入并确认。
                if (dx < -tolerancePx && abs(dx) > abs(dy)) {
                    state = State.ACTIVE
                    count = swipeDeleteCount(dx, tolerancePx, stepPx)
                    Effect(consumed = true, begin = count, commit = count)
                } else {
                    state = State.IDLE
                    Effect()
                }
            }
            else -> {
                state = State.IDLE
                Effect()
            }
        }
    }

    fun onCancel(): Effect {
        val wasActive = state == State.ACTIVE
        state = State.IDLE
        count = 0
        return if (wasActive) Effect(consumed = true, cancelled = true) else Effect()
    }

    /** 窗口层门控回拒进入：本手势不再进拖删，其余行为照旧。 */
    fun onBeginRejected() {
        if (state == State.ACTIVE) {
            state = State.REJECTED
            count = 0
        }
    }

    /** 已有另一退格在拖删时锁死本手势（多指不并发两段拖删）。 */
    fun lockOut() {
        if (state == State.TRACKING) state = State.LOCKED
    }

    /** 松手确认／取消收尾后复位（下一次按下也会复位）。 */
    fun finish() {
        state = State.IDLE
        count = 0
    }
}

/**
 * 退格所在整行滑杆覆盖层：视图铺满键盘（约束布局下手动矩形
 * 会被布局遍重置），只画退格行带——整行底色盖住行内键，细滑杆
 * 左蓝右红，白色胶囊滑块随手指。拖删进入后显示，松手／取消隐藏。
 */
internal class SwipeDeleteSliderView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
    }
    private val thumbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val trackRect = RectF()
    private val thumbRect = RectF()
    private val bgPaint = Paint()
    private var rowTop: Float = 0f
    private var rowBottom: Float = 0f
    private var thumbCenterX: Float = 0f

    init {
        visibility = GONE
        isClickable = false
        isFocusable = false
    }

    /**
     * 显示滑杆：[bgColor] 为键盘底色，[top]/[bottom] 为退格行带
     * （本视图坐标），[thumbX] 为滑块中心横坐标。
     */
    fun show(bgColor: Int, top: Int, bottom: Int, thumbX: Float) {
        bgPaint.color = bgColor
        rowTop = top.toFloat()
        rowBottom = bottom.toFloat()
        thumbCenterX = thumbX
        visibility = VISIBLE
        invalidate()
    }

    fun moveThumb(thumbX: Float) {
        thumbCenterX = thumbX
        invalidate()
    }

    fun hide() {
        visibility = GONE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, rowTop, width.toFloat(), rowBottom, bgPaint)
        val cy = (rowTop + rowBottom) / 2f
        val trackH = 4f * density
        val margin = 16f * density
        val left = margin
        val right = width - margin
        if (right <= left) return
        val thumbX = thumbCenterX.coerceIn(left, right)
        // 细滑杆：滑块左侧蓝、右侧红。
        trackPaint.color = TRACK_BLUE
        trackRect.set(left, cy - trackH / 2f, thumbX, cy + trackH / 2f)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint)
        trackPaint.color = TRACK_RED
        trackRect.set(thumbX, cy - trackH / 2f, right, cy + trackH / 2f)
        canvas.drawRoundRect(trackRect, trackH / 2f, trackH / 2f, trackPaint)
        // 白色胶囊滑块。
        val thumbW = 36f * density
        val thumbH = 24f * density
        thumbRect.set(
            thumbX - thumbW / 2f, cy - thumbH / 2f,
            thumbX + thumbW / 2f, cy + thumbH / 2f,
        )
        canvas.drawRoundRect(thumbRect, thumbH / 2f, thumbH / 2f, thumbPaint)
        canvas.drawRoundRect(thumbRect, thumbH / 2f, thumbH / 2f, thumbStrokePaint)
    }

    private companion object {
        /** 滑杆左段蓝（与全 app 强调蓝同值）。 */
        const val TRACK_BLUE: Int = 0xFF0A84FF.toInt()

        /** 滑杆右段红。 */
        const val TRACK_RED: Int = 0xFFFF453A.toInt()
    }
}
