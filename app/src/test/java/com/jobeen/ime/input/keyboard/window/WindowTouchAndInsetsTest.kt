package com.jobeen.ime.input.keyboard.window

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 窗口触摸门与底部 inset 决议（2026-12-16 第三方核查窗口节）：
 * 面板顶边以上只挡新落指的 DOWN；已在面板内开始的手势滑出顶边后
 * MOVE/UP/CANCEL 必须送达按键，否则长按连发摘除走不到、连发不停。
 * 多指时判定坐标取 actionIndex 指针，不取首指。
 */
class WindowTouchAndInsetsTest {

    @Test
    fun downAbovePanelTop_blocked() {
        assertTrue(shouldBlockWindowTouch(MotionEvent.ACTION_DOWN, 100f, 1600))
    }

    @Test
    fun downBelowPanelTop_allowed() {
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_DOWN, 1700f, 1600))
    }

    @Test
    fun moveUpCancelAbovePanelTop_allowedSoRepeatCanStop() {
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_MOVE, 100f, 1600))
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_UP, 100f, 1600))
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_CANCEL, 100f, 1600))
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_POINTER_UP, 100f, 1600))
    }

    @Test
    fun pointerDownAbovePanelTop_notBlockedByFirstFinger() {
        // 第二指落点在顶边以上：不整流拦截，子视图按坐标命中判定，
        // 首指手势的后续事件不受影响。
        assertFalse(shouldBlockWindowTouch(MotionEvent.ACTION_POINTER_DOWN, 100f, 1600))
    }

    @Test
    fun bottomInset_ignoreInsetsWins() {
        assertEquals(
            BottomInsetSource.ZERO,
            bottomInsetSource(ignoreInsets = true, listenerKnown = true),
        )
    }

    @Test
    fun bottomInset_listenerKnownZeroIsRealZero() {
        // insets 监听已分发（含 0）：窗口未压导航栏时 0 是真值，
        // 不得再用显示级回落值垫一层（双垫）。
        assertEquals(
            BottomInsetSource.CACHED,
            bottomInsetSource(ignoreInsets = false, listenerKnown = true),
        )
    }

    @Test
    fun bottomInset_flooredAtNavBarFrameHeight() {
        // 手势导航上报的 inset 小于系统底栏帧高时，条带太矮、
        // 系统两图标贴条带顶边偏上（2026-12-23 真机图）：
        // 垫到帧高，图标回到条带居中。
        assertEquals(126, bottomInsetPx(reportedPx = 89, navBarFrameHeightPx = 126))
        assertEquals(150, bottomInsetPx(reportedPx = 150, navBarFrameHeightPx = 126))
    }

    @Test
    fun bottomInset_zeroStaysZero() {
        // 上报 0＝窗口未压导航栏，不垫层（防双垫）。
        assertEquals(0, bottomInsetPx(reportedPx = 0, navBarFrameHeightPx = 126))
    }

    @Test
    fun bottomInset_listenerUnknownFallsBack() {
        assertEquals(
            BottomInsetSource.COMPUTED,
            bottomInsetSource(ignoreInsets = false, listenerKnown = false),
        )
    }
}
