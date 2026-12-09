// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.component

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 性能面板标题栏三钮（圆钮版）：颜色与尺寸钉死设计图，不实例化 View，
 * 只读伴生对象常量。
 */
class PerformancePanelViewTest {

    @Test
    fun roundButtonColors_matchCounterpartSampledValues() {
        // 对端面板帧实测采样（设计图表一三钮行）。
        assertEquals(0xFF8C8D94.toInt(), PerformancePanelView.COPY_GRAY)
        assertEquals(0xFF007DFF.toInt(), PerformancePanelView.SEND_BLUE)
        assertEquals(0xFFFF2F36.toInt(), PerformancePanelView.CLOSE_RED)
    }

    @Test
    fun roundButtonSizes_matchMockup() {
        // 圆钮直径 32dp、图标本体 24dp、命中区 48dp；三钮相邻时中心距
        // 48dp、图标间净距 16dp 由 48dp 命中区＋居中 32dp 圆钮自然得出。
        assertEquals(32, PerformancePanelView.DOT_DP)
        assertEquals(24, PerformancePanelView.ICON_DP)
        assertEquals(48, PerformancePanelView.HIT_DP)
        assertEquals(24, PerformancePanelView.PANEL_CORNER_DP)
    }

    @Test
    fun rowLabelSizes_matchMockup() {
        // 主行标签 15sp、子行标签 13sp（设计图 .sub2）。
        assertEquals(15f, PerformancePanelView.MAIN_LABEL_SP, 0f)
        assertEquals(13f, PerformancePanelView.SUBROW_LABEL_SP, 0f)
    }
}
