// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 顶栏按钮重做（2026-12-10 施工单 13）的纯逻辑单测：
 *
 * - 返回箭头自绘几何：包围盒中心恒为圆心（箭头居中，口径第 2 条）。
 * - 菜单形变数学：progress 0＝38dp 玻璃圆（位于按钮中心），1＝整板；
 *   菜单项不淡入（对端录屏逐帧：卡片长出时文字已在里面，见
 *   PrismGlassMenu 注释；逐项淡入是 .17 错加的，已删）。
 * - 圆角：blob 态是半宽圆角（穹顶），长满后收成 18dp 板圆角。
 * - 进场 250ms（对端录屏逐帧：f045 首变→f051 长满，6 帧≈200ms，
 *   取 250ms；400ms 是 .17 按错的值）。
 *
 * 覆盖缺口（需 Compose UI 测试，主机测不了）：
 * - 38dp 视觉圆实际渲染成圆（PrismCircleButton 的布局）；
 * - 形变动画在真机上的观感与对端录屏的逐帧对照。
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
    fun morphCornerRadius_blobIsHalfWidthSettlingToFinal() {
        // progress 0：38dp 圆，圆角 19dp＝半宽（真圆）。
        assertEquals(19.dp, morphCornerRadius(0f, 38.dp))
        // progress 1：长满，圆角收成 18dp 板圆角。
        assertEquals(18.dp, morphCornerRadius(1f, 200.dp))
        // progress 0.5：宽 119dp，半宽 59.5dp 与 18dp 的中点 38.75dp。
        assertEquals(38.75.dp, morphCornerRadius(0.5f, 119.dp))
    }

    @Test
    fun menuItems_doNotFadeIn_sourceGuard() {
        // 对端录屏逐帧：卡片长出时文字已在里面（f047 首项已见、模糊），
        // 文字不淡入；.17 的逐项淡入已删，源码里不许再出现。
        val text = sourceText("app/src/main/java/com/jobeen/ime/ui/theme/prism/PrismGlassMenu.kt")
        assertFalse(text.contains("morphItemAlpha"))
        assertFalse(text.contains("alphaFor"))
    }

    @Test
    fun moreDotsBounds_isCenteredOnOrigin() {
        // 三圆心 (-7,0)/(0,0)/(7,0)、点径 4.5dp：包围盒 x ±9.25、y ±2.25，
        // 中心 (0,0)——横三点恒居中，与返回箭头同一口径。
        val bounds = moreDotsBounds()
        assertEquals(Offset.Zero, bounds.center)
        assertEquals(18.5f, bounds.width, 0.001f)
        assertEquals(4.5f, bounds.height, 0.001f)
        assertEquals(
            listOf(Offset(-7f, 0f), Offset(0f, 0f), Offset(7f, 0f)),
            moreDotsCenters(),
        )
    }

    @Test
    fun morphContentOffset_pinsTextToFinalPosition() {
        // 顶栏菜单：终宽 200dp。progress 0 时板是 38dp 圆、偏移 (-5,-59)，
        // 内容补偿 = (38-200+5, 59) = (-157, 59)：文字钉在终位置，
        // 只被形变中的卡片裁剪露出，不随板宽重排。
        val start = DpOffset((-5).dp, (-59).dp)
        assertEquals(
            DpOffset((-157).dp, 59.dp),
            morphContentOffset(0f, start, morphPanelSize(0f, 38.dp, 200.dp), 200.dp),
        )
        assertEquals(
            DpOffset(0.dp, 0.dp),
            morphContentOffset(1f, start, morphPanelSize(1f, 38.dp, 200.dp), 200.dp),
        )
        // 锚点菜单（起点偏移为零）：内容右缘钉齐，补偿只剩宽差。
        assertEquals(
            DpOffset((-162).dp, 0.dp),
            morphContentOffset(0f, DpOffset(0.dp, 0.dp), 38.dp, 200.dp),
        )
    }

    @Test
    fun menuContent_fixedLayoutAndClip_sourceGuard() {
        // 固定排版＋裁剪：形变中内容必须 requiredSize 终尺寸并被卡片
        // clip 裁掉，退回「内容装进动画尺寸面板」即文字挤压重排复发。
        val text = sourceText("app/src/main/java/com/jobeen/ime/ui/theme/prism/PrismGlassMenu.kt")
        assertTrue(text.contains("requiredSize(targetW, targetH)"))
        assertTrue(text.contains(".clip(RoundedCornerShape(corner))"))
        assertTrue(text.contains("morphContentOffset(p, morphStart, currentW, targetW)"))
    }

    @Test
    fun menu_hasNoScrim_sourceGuard() {
        // 对端实测无遮罩：全屏层只接点按关闭，不许再压暗背景。
        val text = sourceText("app/src/main/java/com/jobeen/ime/ui/theme/prism/PrismGlassMenu.kt")
        assertFalse(text.contains("morphScrimAlpha"))
        assertFalse(text.contains("Color.Black.copy(alpha"))
    }

    @Test
    fun menuMorphDurations_enterSlowerThanExit() {
        assertEquals(250, MenuMorphEnterMs)
        assertEquals(200, MenuMorphExitMs)
        assertTrue(MenuMorphExitMs < MenuMorphEnterMs)
    }

    private fun sourceText(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        throw AssertionError("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
    }
}
