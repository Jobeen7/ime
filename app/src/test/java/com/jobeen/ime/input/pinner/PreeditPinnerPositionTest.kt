package com.jobeen.ime.input.pinner

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 组字药丸定位（2026-12-16 第三方核查窗口节）：药丸不得出屏；
 * 不可横滚时窗口不吃触摸（穿透回宿主），可横滚时保留触摸滚动。
 */
class PreeditPinnerPositionTest {

    @Test
    fun clamp_insideScreen_unchanged() {
        assertEquals(
            24 to 1500,
            clampPillPosition(x = 24, y = 1500, pillW = 300, pillH = 90, screenW = 1080, screenH = 2400),
        )
    }

    @Test
    fun clamp_aboveScreenTop_pinnedToTop() {
        // 面板被拉高贴近屏顶时药丸在锚点上方，y 可为负：钳到 0 不出屏。
        assertEquals(
            24 to 0,
            clampPillPosition(x = 24, y = -40, pillW = 300, pillH = 90, screenW = 1080, screenH = 2400),
        )
    }

    @Test
    fun clamp_beyondRightAndBottom_pulledInside() {
        assertEquals(
            780 to 2310,
            clampPillPosition(x = 1000, y = 2380, pillW = 300, pillH = 90, screenW = 1080, screenH = 2400),
        )
    }

    @Test
    fun clamp_negativeX_pinnedToLeft() {
        assertEquals(
            0 to 1500,
            clampPillPosition(x = -10, y = 1500, pillW = 300, pillH = 90, screenW = 1080, screenH = 2400),
        )
    }

    @Test
    fun flags_notScrollable_notTouchable() {
        val flags = pillWindowFlags(scrollable = false)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    @Test
    fun flags_scrollable_keepsTouchForScrolling() {
        val flags = pillWindowFlags(scrollable = true)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0)
    }
}
