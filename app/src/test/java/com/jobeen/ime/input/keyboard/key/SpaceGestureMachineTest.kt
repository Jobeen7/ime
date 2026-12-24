// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.input.keyboard.key

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 空格手势端到端序列（触摸序列→效果）：慢拖不误触语音、横移进光标、
 * 长按到点后横移不进光标、快速拖抬手坐标独担位移、点按出空格。
 * 像素口径按密度 1 折算：容差 16、步进 18、取消计时位移 8。
 */
class SpaceGestureMachineTest {

    private fun machine() = SpaceGestureMachine(
        tolerancePx = 16f,
        stepPx = 18f,
        cancelSlopPx = 8f,
    )

    @Test
    fun slowDragCancelsHoldBeforeToleranceThenEntersCursor() {
        SpaceAfterCursorGuard.resetForTest()
        val m = machine()
        m.onDown(100f, 30f, 0L)
        // 100ms 时只挪了 9px：还没到 16 容差，但必须已取消语音计时，
        // 否则 250ms 到点语音先开、之后横移被挡（真机 .33/.34 失败序列）。
        val early = m.onMove(109f, 31f, 100L, holdTriggered = false)
        assertTrue(early.cancelHoldTimer)
        assertEquals(0, early.cursorSteps)
        // 400ms（计时本已到点）横移到 30px：进光标走第一格。
        val later = m.onMove(130f, 33f, 400L, holdTriggered = false)
        assertEquals(1, later.cursorSteps)
        // 继续横移按 18px/格累积（余量 14 + 25 = 39，走 2 格）。
        assertEquals(2, m.onMove(155f, 34f, 450L, holdTriggered = false).cursorSteps)
        val up = m.onUp(155f, 34f, 500L, holdTriggered = false, externalBlockers = false)
        assertFalse(up.click)
    }

    @Test
    fun holdFiredThenSlideEntersCursorAndCancelsVoice() {
        SpaceAfterCursorGuard.resetForTest()
        val m = machine()
        m.onDown(100f, 30f, 0L)
        // 按住到点开语音后横移（真机 .33-.36 失败序列：自然手势是
        // 按住空格再横滑）：横向超容差即取消语音、进光标。
        val move = m.onMove(160f, 32f, 400L, holdTriggered = true)
        assertTrue(move.cancelVoice)
        assertTrue(move.cursorSteps > 0)
        assertFalse(m.onUp(160f, 32f, 450L, holdTriggered = true, externalBlockers = false).click)
    }

    @Test
    fun fastDragFinalPositionOnUpEntersCursor() {
        SpaceAfterCursorGuard.resetForTest()
        val m = machine()
        m.onDown(100f, 30f, 0L)
        // MOVE 被合并、位移只体现在抬手坐标：照样进光标且不输入空格。
        val up = m.onUp(150f, 34f, 80L, holdTriggered = false, externalBlockers = false)
        assertTrue(up.cursorSteps > 0)
        assertFalse(up.click)
    }

    @Test
    fun tapWithinToleranceClicks() {
        SpaceAfterCursorGuard.resetForTest()
        val m = machine()
        m.onDown(100f, 30f, 0L)
        val move = m.onMove(110f, 33f, 60L, holdTriggered = false)
        assertEquals(0, move.cursorSteps)
        assertTrue(m.onUp(110f, 33f, 90L, holdTriggered = false, externalBlockers = false).click)
    }

    @Test
    fun verticalDragDoesNotEnterCursorOrClick() {
        SpaceAfterCursorGuard.resetForTest()
        val m = machine()
        m.onDown(100f, 30f, 0L)
        val move = m.onMove(104f, 70f, 120L, holdTriggered = false)
        assertTrue(move.cancelHoldTimer)
        assertEquals(0, move.cursorSteps)
        assertFalse(m.onUp(104f, 70f, 160L, holdTriggered = false, externalBlockers = false).click)
    }

    @Test
    fun guardedDownBlocksClickButAllowsCursor() {
        SpaceAfterCursorGuard.resetForTest()
        SpaceAfterCursorGuard.mark(1000L)
        val m = machine()
        m.onDown(100f, 30f, 1100L)
        assertFalse(m.onUp(101f, 30f, 1150L, holdTriggered = false, externalBlockers = false).click)
        val m2 = machine()
        m2.onDown(100f, 30f, 1100L)
        assertEquals(1, m2.onMove(130f, 32f, 1200L, holdTriggered = false).cursorSteps)
        SpaceAfterCursorGuard.resetForTest()
    }
}
