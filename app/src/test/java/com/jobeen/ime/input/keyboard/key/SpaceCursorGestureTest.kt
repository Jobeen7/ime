// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.input.keyboard.key

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 空格手势共存口径：容差 16dp、步进 18dp/格、方向占优、
 * 移光标后 200ms 抬手保护。语音时长沿用现行 250ms（长按计时不在本类）。
 */
class SpaceCursorGestureTest {

    @Test
    fun toleranceAndStepAreFixed() {
        assertEquals(16f, SPACE_CURSOR_TOLERANCE_DP)
        assertEquals(18f, SPACE_CURSOR_STEP_DP)
    }

    @Test
    fun startsOnlyBeyondToleranceAndHorizontal() {
        // 16dp 内不进光标（慢拖先取消语音计时由视图层 movedBeforeHold 处理）
        assertFalse(spaceSwipeCursorStarts(16f, 0f, 16f))
        assertTrue(spaceSwipeCursorStarts(17f, 0f, 16f))
        assertTrue(spaceSwipeCursorStarts(-17f, 0f, 16f))
        // 方向占优：拇指弧线横移（横 40 纵 12）进光标，纵占优不进
        assertTrue(spaceSwipeCursorStarts(40f, 12f, 16f))
        assertFalse(spaceSwipeCursorStarts(40f, 41f, 16f))
        assertFalse(spaceSwipeCursorStarts(0f, 40f, 16f))
    }

    @Test
    fun firstFrameBeyondToleranceStepsOnce() {
        val acc = CursorStepAccumulator(18f)
        // 越界首帧走第一格，超出容差的余量接着累积
        assertEquals(1, acc.startDrag(17f, 16f))
        assertEquals(-1, CursorStepAccumulator(18f).startDrag(-17f, 16f))
        // 一帧拖很远：第一格 + 余量按 18dp 计步
        assertEquals(3, CursorStepAccumulator(18f).startDrag(16f + 36f, 16f))
    }

    @Test
    fun stepsAccumulateRemainderWithoutAcceleration() {
        val acc = CursorStepAccumulator(18f)
        assertEquals(0, acc.move(10f))
        assertEquals(1, acc.move(10f)) // 累计 20，余 2
        assertEquals(0, acc.move(10f))
        assertEquals(1, acc.move(10f)) // 2+10+10=22，余 4
        // 转向清余量，不抵消
        assertEquals(0, acc.move(-10f))
        assertEquals(-1, acc.move(-10f))
    }

    @Test
    fun afterCursorGuardBlocksSpaceFor200ms() {
        SpaceAfterCursorGuard.resetForTest()
        assertFalse(SpaceAfterCursorGuard.blocksSpace(1000L))
        SpaceAfterCursorGuard.mark(1000L)
        assertTrue(SpaceAfterCursorGuard.blocksSpace(1000L))
        assertTrue(SpaceAfterCursorGuard.blocksSpace(1199L))
        assertFalse(SpaceAfterCursorGuard.blocksSpace(1200L))
        SpaceAfterCursorGuard.resetForTest()
    }
}
