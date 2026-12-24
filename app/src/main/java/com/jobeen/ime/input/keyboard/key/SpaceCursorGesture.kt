// SPDX-License-Identifier: GPL-3.0-only
// 空格手势判据整段移植自上游同许可（GPL-3.0）实现，保留原逻辑与注释；
// 仅按定案改三个参数：容差 16dp、步进 18dp/格、语音时长沿用现行 250ms。

package com.jobeen.ime.input.keyboard.key

import kotlin.math.abs

/** 空格点按容差（dp）：位移超出即取消长按计时，横向超出且方向占优即进移光标。 */
internal const val SPACE_CURSOR_TOLERANCE_DP = 16f

/** 移光标步进（dp/格）：线性累积、余数保留、无加速。 */
internal const val SPACE_CURSOR_STEP_DP = 18f

/** 累积细微位移；改变方向后从转向点重新计算，避免抵消上一方向的余量。 */
internal class CursorStepAccumulator(stepPx: Float) {
    /** 输入框排版在拖动开始后才到，步长可在拖动中更新。 */
    var stepPx: Float = stepPx
        set(value) {
            require(value.isFinite() && value > 0f)
            field = value
        }

    init {
        require(stepPx.isFinite() && stepPx > 0f)
    }

    private var remainder = 0f

    /** 已确认横拖：越过触发距离时走第一格，同一帧多走的距离接着按格累积。 */
    fun startDrag(deltaPx: Float, slopPx: Float): Int {
        val direction = if (deltaPx < 0f) -1 else 1
        return direction + move(deltaPx - direction * slopPx)
    }

    fun move(deltaPx: Float): Int {
        if (!deltaPx.isFinite()) return 0
        if (remainder * deltaPx < 0f) remainder = 0f
        remainder += deltaPx
        val steps = (remainder / stepPx).toInt()
        remainder -= steps * stepPx
        return steps
    }
}

/**
 * 这一下算横着滑：横向位移占优即可（与 16dp 容差同源的方向判据）。
 * 原 4:1 方向比配 24dp 容差时成立，容差降到 16dp 后拇指弧线横移
 * 的纵向漂移必然超横向的四分之一，真机横移进不了光标（.33 实测）。
 */
internal fun spaceSwipeHorizontal(dx: Float, dy: Float): Boolean = abs(dx) > abs(dy)

/** 空格从按下处横着滑过 [startPx] 就开始移光标。 */
internal fun spaceSwipeCursorStarts(dx: Float, dy: Float, startPx: Float): Boolean =
    spaceSwipeHorizontal(dx, dy) && abs(dx) > startPx

/**
 * 移动光标结束后的保护间隔：这段时间内按下的空格不输入空格，免得断触或抬手再点把空格插在刚调好的位置。
 * 从最后一次光标移动或抬手算起；按住不放仍照常进入移动光标。时长由用户定为 0.2 秒（2026-10-22）。
 */
internal object SpaceAfterCursorGuard {
    const val GUARD_MS = 200L

    @Volatile private var lastCursorAt = Long.MIN_VALUE

    /** [uptimeMs] 用 SystemClock.uptimeMillis 时基，与触摸事件时间一致。 */
    fun mark(uptimeMs: Long) { lastCursorAt = uptimeMs }

    fun blocksSpace(downUptimeMs: Long): Boolean {
        val last = lastCursorAt
        return last != Long.MIN_VALUE && downUptimeMs >= last && downUptimeMs - last < GUARD_MS
    }

    internal fun resetForTest() { lastCursorAt = Long.MIN_VALUE }
}

/**
 * 空格手势纯状态机（触摸序列→效果，主机单测可构造序列断言）：
 * 位移超 [cancelSlopPx]（系统 touchSlop，约 8dp）立即取消长按计时——
 * 慢拖在到达 16dp 容差前就摘掉语音计时，不与 250ms 长按竞速；
 * 横向超容差且方向占优进移光标，步进 [stepPx]/格；长按已到点
 * （语音已开）后横移取消语音并进光标（按住再横滑的自然手势）；
 * 抬手最终位置参与判定，快速一拖
 * 位移只体现在抬手坐标时照样进光标。
 */
internal class SpaceGestureMachine(
    private val tolerancePx: Float,
    private val stepPx: Float,
    private val cancelSlopPx: Float,
) {
    class MoveEffect(val cancelHoldTimer: Boolean, val cursorSteps: Int, val cancelVoice: Boolean = false)
    class UpEffect(val cursorSteps: Int, val click: Boolean, val cancelVoice: Boolean = false)

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var guarded = false
    private var movedBeyondTolerance = false
    private var swipeCursor = false
    private var cursorActive = false
    private var steps: CursorStepAccumulator? = null

    val isCursorActive: Boolean get() = cursorActive

    fun onDown(x: Float, y: Float, eventTimeMs: Long) {
        downX = x
        downY = y
        lastX = x
        guarded = SpaceAfterCursorGuard.blocksSpace(eventTimeMs)
        movedBeyondTolerance = false
        swipeCursor = false
        cursorActive = false
        steps = CursorStepAccumulator(stepPx)
    }

    fun onMove(x: Float, y: Float, eventTimeMs: Long, holdTriggered: Boolean): MoveEffect {
        val dx = x - lastX
        lastX = x
        val totalX = x - downX
        val totalY = y - downY
        var cancelHold = false
        if (!holdTriggered && (abs(totalX) > cancelSlopPx || abs(totalY) > cancelSlopPx)) {
            cancelHold = true
        }
        if (abs(totalX) > tolerancePx || abs(totalY) > tolerancePx) {
            movedBeyondTolerance = true
        }
        val startSwipe = !swipeCursor &&
            spaceSwipeCursorStarts(totalX, totalY, tolerancePx)
        if (startSwipe) {
            swipeCursor = true
            cursorActive = true
        }
        var cursorSteps = 0
        if (cursorActive) {
            cursorSteps = if (startSwipe) {
                steps!!.startDrag(totalX, tolerancePx)
            } else {
                steps!!.move(dx)
            }
            if (cursorSteps != 0) SpaceAfterCursorGuard.mark(eventTimeMs)
        }
        return MoveEffect(cancelHold, cursorSteps, cancelVoice = startSwipe && holdTriggered)
    }

    fun onUp(
        x: Float,
        y: Float,
        eventTimeMs: Long,
        holdTriggered: Boolean,
        externalBlockers: Boolean,
    ): UpEffect {
        // 抬手最终位置照常走一遍判定：MOVE 被合并时位移只在这里。
        val move = onMove(x, y, eventTimeMs, holdTriggered)
        if (cursorActive) {
            SpaceAfterCursorGuard.mark(eventTimeMs)
            cursorActive = false
        }
        val click = !holdTriggered && !movedBeyondTolerance && !guarded && !externalBlockers
        return UpEffect(move.cursorSteps, click, move.cancelVoice)
    }

    fun onCancel(eventTimeMs: Long) {
        if (cursorActive) {
            SpaceAfterCursorGuard.mark(eventTimeMs)
            cursorActive = false
        }
    }
}
