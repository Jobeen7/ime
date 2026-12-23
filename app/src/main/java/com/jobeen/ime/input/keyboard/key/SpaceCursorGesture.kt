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
