// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 真机数复现点按换算：1080 宽屏，spanPx 约 964（16dp 外边距＋6dp 内距，density 2.625），
 * 标签 10sp 实测宽约 52px（两汉字）。点按各 tab 视觉中心必须算出对应下标。
 * 复现视频 eba9279f…：点 文件/关于/工具，透镜一次没动、页面一次没切。
 * 本测试若绿，说明换算无辜，失效点在手势接线；若红，根因就在换算。
 */
class DockLensDeviceTapTest {

    private val spanPx = 964f
    private val labelWidths = listOf(52f, 52f, 52f, 52f)
    private val layout get() = DockLens.dockLayout(spanPx, labelWidths)

    /** 视觉中心（Row weight 1f 等分）：120.5 / 361.5 / 602.5 / 843.5。 */
    @Test
    fun tapAtVisualCenters_mapsToEachTab() {
        val centers = listOf(120.5f, 361.5f, 602.5f, 843.5f)
        centers.forEachIndexed { expected, x ->
            assertEquals(
                "x=$x 应为 tab $expected",
                expected,
                DockLens.indexAt(DockLens.positionAt(x, layout), layout),
            )
        }
    }

    @Test
    fun tapAtToolsCenter_isIndex2() {
        assertEquals(2, DockLens.indexAt(DockLens.positionAt(602.5f, layout), layout))
    }

    @Test
    fun tapAtFilesCenter_isIndex1() {
        assertEquals(1, DockLens.indexAt(DockLens.positionAt(361.5f, layout), layout))
    }

    @Test
    fun tapAtAboutCenter_isIndex3() {
        assertEquals(3, DockLens.indexAt(DockLens.positionAt(843.5f, layout), layout))
    }

    @Test
    fun indexAt_fullTable_boundaries() {
        // 布局 cell 边界：inset 4.67，cell 238.67 → 分界约 243.33 / 482 / 720.67。
        val cases = mapOf(
            0f to 0,
            120.5f to 0,
            242f to 0,
            244f to 1,
            361.5f to 1,
            481f to 1,
            483f to 2,
            602.5f to 2,
            719f to 2,
            722f to 3,
            843.5f to 3,
            963f to 3,
        )
        for ((x, expected) in cases) {
            assertEquals(
                "x=$x",
                expected,
                DockLens.indexAt(DockLens.positionAt(x, layout), layout),
            )
        }
    }

    @Test
    fun layoutCenters_nearVisualCenters() {
        // 布局中心与视觉中心偏差 ≤ 5px（dp/px 混用只带来小偏差，不致换 tab）。
        val visual = listOf(120.5f, 361.5f, 602.5f, 843.5f)
        layout.centersPx.forEachIndexed { i, c ->
            assertEquals(visual[i], c, 5f)
        }
    }

    @Test
    fun robustAcrossLabelWidths() {
        // 标签宽 40~64px（字体/字重差异），点 工具 中心仍为 2。
        for (w in listOf(40f, 46f, 52f, 58f, 64f)) {
            val l = DockLens.dockLayout(spanPx, List(4) { w })
            assertEquals(
                "labelW=$w",
                2,
                DockLens.indexAt(DockLens.positionAt(602.5f, l), l),
            )
        }
    }
}
