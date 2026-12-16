package com.jobeen.ime.input.keyboard.window

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 全屏透明窗下面板顶边（纯函数）：窗口铺满、键盘内容贴底，
 * 面板顶边 = 窗口高 - 内容高；内容不矮于窗口时顶边为 0。
 * onComputeInsets 以此报告 contentTopInsets/visibleTopInsets 与触摸区，
 * 宿主据此贴合输入框，不再猜键盘顶边（白缝根源）。
 */
class WindowPanelTopTest {

    @Test
    fun panelTop_fullScreenWindow_contentAnchoredBottom() {
        assertEquals(1600, panelTopOffset(windowHeight = 2400, contentHeight = 800))
    }

    @Test
    fun panelTop_contentFillsWindow_zero() {
        assertEquals(0, panelTopOffset(windowHeight = 800, contentHeight = 800))
    }

    @Test
    fun panelTop_contentTallerThanWindow_clampedZero() {
        assertEquals(0, panelTopOffset(windowHeight = 700, contentHeight = 800))
    }

    @Test
    fun panelTop_unmeasuredWindow_zero() {
        assertEquals(0, panelTopOffset(windowHeight = 0, contentHeight = 800))
    }
}
