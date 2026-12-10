// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 顶栏按钮重做（2026-12-10 施工单 13）的纯逻辑单测：
 *
 * - 返回箭头自绘几何：包围盒中心恒为圆心（箭头居中，口径第 2 条）。
 * - 菜单形变数学：progress 0＝38dp 玻璃圆（位于按钮中心），1＝整板；
 *   菜单项在板长到 55% 后逐项淡入，最后一项在 progress＝1 时正好到 1。
 *
 * 覆盖缺口（需 Compose UI 测试，主机测不了）：
 * - 38dp 视觉圆实际渲染成圆（PrismCircleButton 的布局）；
 * - 形变动画在真机上的观感与上游录屏的逐帧对照。
 */
class TopBarButtonsTest {

    // ---- 返回箭头自绘几何 ----

    @Test
    fun chevronBounds_isCenteredOnOrigin() {
        val bounds = chevronBounds(TopBarChevronGeometry)
        // 点(-4.5, 0)，端(4.5, ±6.5)，线宽 2dp：含圆头帽的包围盒
        // x ±5.5、y ±7.5，中心 (0, 0)——箭头恒居中。
        assertEquals(Offset.Zero, bounds.center)
        assertEquals(11f, bounds.width, 0.001f)
        assertEquals(15f, bounds.height, 0.001f)
    }

    @Test
    fun chevronBounds_customGeometry_isCentered() {
        val bounds = chevronBounds(ChevronGeometry(dx = 3f, dy = 5f, stroke = 1.5f))
        assertEquals(Offset.Zero, bounds.center)
        assertEquals(7.5f, bounds.width, 0.001f)
        assertEquals(11.5f, bounds.height, 0.001f)
    }

    @Test
    fun topBarButtonSizes_visualIsTrueCircleInsideHitArea() {
        // 视觉 38dp、圆角 19dp＝半边（真圆）；可点区 48dp 大于视觉。
        assertEquals(38.dp, TopBarButtonVisualSize)
        assertEquals(48.dp, TopBarButtonHitSize)
        assertEquals(TopBarButtonVisualSize / 2, 19.dp)
        assertTrue(TopBarButtonHitSize > TopBarButtonVisualSize)
    }

    // ---- 菜单形变数学 ----

    @Test
    fun morphPanelSize_endpointsAndMidpoint() {
        assertEquals(38.dp, morphPanelSize(0f, 38.dp, 200.dp))
        assertEquals(200.dp, morphPanelSize(1f, 38.dp, 200.dp))
        assertEquals(119.dp, morphPanelSize(0.5f, 38.dp, 200.dp))
    }

    @Test
    fun morphPanelOffset_endpointsAndMidpoint() {
        val start = DpOffset((-5).dp, (-59).dp)
        assertEquals(start, morphPanelOffset(0f, start))
        assertEquals(DpOffset(0.dp, 0.dp), morphPanelOffset(1f, start))
        assertEquals(
            DpOffset((-2.5).dp, (-29.5).dp),
            morphPanelOffset(0.5f, start),
        )
    }

    @Test
    fun morphItemAlpha_fadesInAfterPanelForms() {
        // 7 项：板长到 55% 前全是 0；第 1 项在 70% 时淡满；
        // 最后 1 项在 progress＝1 时正好到 1（不是 0.3 之类的小数）。
        assertEquals(0f, morphItemAlpha(0.5f, 0, 7), 0.001f)
        assertEquals(0f, morphItemAlpha(0.55f, 0, 7), 0.001f)
        assertEquals(1f, morphItemAlpha(0.7f, 0, 7), 0.001f)
        assertEquals(1f, morphItemAlpha(1f, 6, 7), 0.001f)
        assertEquals(0.333f, morphItemAlpha(0.9f, 6, 7), 0.001f)
    }

    @Test
    fun morphItemAlpha_singleItem() {
        assertEquals(0f, morphItemAlpha(0.5f, 0, 1), 0.001f)
        assertEquals(1f, morphItemAlpha(0.7f, 0, 1), 0.001f)
    }

    @Test
    fun morphScrimAlpha_followsProgress() {
        assertEquals(0f, morphScrimAlpha(0f), 0.001f)
        assertEquals(0.14f, morphScrimAlpha(0.5f), 0.001f)
        assertEquals(0.28f, morphScrimAlpha(1f), 0.001f)
    }

    @Test
    fun menuMorphDurations_enterSlowerThanExit() {
        assertEquals(400, MenuMorphEnterMs)
        assertEquals(200, MenuMorphExitMs)
        assertTrue(MenuMorphExitMs < MenuMorphEnterMs)
    }
}
