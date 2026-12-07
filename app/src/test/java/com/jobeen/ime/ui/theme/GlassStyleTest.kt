// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import com.jobeen.ime.ui.theme.prism.LiquidGlassMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 液态玻璃三档链参数单测：none 关、standard 现值、ultra 对端工厂映射。 */
class GlassStyleTest {

    @Test
    fun none_returnsNullForAllSurfaces() {
        for (surface in GlassSurface.entries) {
            assertNull(glassChainFor(LiquidGlassMode.NONE, surface, true))
            assertNull(glassChainFor(LiquidGlassMode.NONE, surface, false))
        }
    }

    @Test
    fun standard_buttonAndTab_keepCurrentChain() {
        val button = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.BUTTON, true)!!
        assertEquals(2f, button.blurDp, 0.001f)
        assertTrue(button.useVibrancy)
        assertEquals(12f, button.lensHeightDp, 0.001f)
        assertEquals(24f, button.lensAmountDp, 0.001f)
        val tab = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.TAB_BAR, true)!!
        assertEquals(8f, tab.blurDp, 0.001f)
        assertTrue(tab.useVibrancy)
        assertEquals(24f, tab.lensHeightDp, 0.001f)
        assertEquals(24f, tab.lensAmountDp, 0.001f)
    }

    @Test
    fun standard_dialogAndSheet_keepCurrentChain() {
        val dialogDark = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.DIALOG, true)!!
        assertEquals(8f, dialogDark.blurDp, 0.001f)
        assertEquals(0f, dialogDark.brightness, 0.001f)
        assertEquals(1.5f, dialogDark.saturation, 0.001f)
        assertTrue(dialogDark.depthEffect)
        val dialogLight = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.DIALOG, false)!!
        assertEquals(16f, dialogLight.blurDp, 0.001f)
        assertEquals(0.2f, dialogLight.brightness, 0.001f)
        val sheet = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.SHEET, false)!!
        assertEquals(4f, sheet.blurDp, 0.001f)
        assertTrue(sheet.useVibrancy)
        assertTrue(sheet.depthEffect)
    }

    @Test
    fun ultra_button_usesRegularFactory() {
        // contrast 恒 1.0：对端 -0.4/+0.4 照搬会洗卡面（深色 t=51 →
        // #464649，浅色 t=-51 → #F3F4F4），见 GlassStyle.kt 文件头注释。
        val dark = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.BUTTON, true)!!
        assertEquals(2.5f, dark.blurDp, 0.001f)
        assertFalse(dark.useVibrancy)
        assertEquals(2.84f, dark.saturation, 0.001f)
        assertEquals(1f, dark.contrast, 0.001f)
        val light = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.BUTTON, false)!!
        assertEquals(2.08f, light.saturation, 0.001f)
        assertEquals(1f, light.contrast, 0.001f)
    }

    @Test
    fun ultra_tabBar_usesPillHazeCollapse() {
        // pill：blur 0＋haze 0.72 → _standard 折叠取 hazeBlur 15.6。
        // 深色 contrast 0.6 有意保留：底栏采滚动列表内容，洗的是内容不是底色。
        val dark = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.TAB_BAR, true)!!
        assertEquals(15.6f, dark.blurDp, 0.001f)
        assertEquals(1.925f, dark.saturation, 0.001f)
        assertEquals(0.6f, dark.contrast, 0.001f)
        val light = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.TAB_BAR, false)!!
        assertEquals(2.1f, light.saturation, 0.001f)
        assertEquals(1f, light.contrast, 0.001f)
    }

    @Test
    fun ultra_dialog_usesAlertFactory() {
        // alert＝menu＋blur 16；contrast 恒 1.0：深色取对端 -0.53→0.47 时
        // t=67.58 → 对话框面 #323233，见 GlassStyle.kt 文件头注释。
        val dark = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.DIALOG, true)!!
        assertEquals(16f, dark.blurDp, 0.001f)
        assertEquals(1.75f, dark.saturation, 0.001f)
        assertEquals(1f, dark.contrast, 0.001f)
        assertEquals(0f, dark.brightness, 0.001f)
        val light = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.DIALOG, false)!!
        assertEquals(16f, light.blurDp, 0.001f)
        assertEquals(2f, light.saturation, 0.001f)
        assertEquals(1f, light.contrast, 0.001f)
        assertEquals(0.2f, light.brightness, 0.001f)
    }

    @Test
    fun ultra_buttonAndDialog_contrastIsOneOnFlatBackground() {
        // 回归：2026-12-05 视频实证，ultra 卡深色 contrast 0.6 把 #000000
        // 底洗成 #464649、对话框深色 0.47 洗成 #323233；平底卡／对话框
        // 的 contrast 必须为 1.0，底栏深色 0.6 例外（采列表内容）。
        // 卡面已改实色（不用链），此处 BUTTON 沿用同一回归口径。
        for (surface in listOf(GlassSurface.BUTTON, GlassSurface.DIALOG)) {
            assertEquals(
                1f,
                glassChainFor(LiquidGlassMode.ULTRA, surface, true)!!.contrast,
                0.001f,
            )
            assertEquals(
                1f,
                glassChainFor(LiquidGlassMode.ULTRA, surface, false)!!.contrast,
                0.001f,
            )
        }
        assertEquals(
            0.6f,
            glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.TAB_BAR, true)!!.contrast,
            0.001f,
        )
    }

    @Test
    fun ultra_sheet_usesBannerFactory() {
        val dark = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.SHEET, true)!!
        assertEquals(15.6f, dark.blurDp, 0.001f)
        assertEquals(1.925f, dark.saturation, 0.001f)
        assertTrue(dark.depthEffect)
    }

    @Test
    fun glassTint_mapsSurfaceToFactoryKind() {
        // tint 与档位无关（_standard 原样保留 tint，liquid_glass.dart:478-502）；
        // 卡面不用 tint（实色），故无 CARD 映射。
        val card = androidx.compose.ui.graphics.Color(0xFF19191C)
        val expected = mapOf(
            GlassSurface.BUTTON to GlassTintKind.REGULAR,
            GlassSurface.DIALOG to GlassTintKind.MENU,
            GlassSurface.SHEET to GlassTintKind.BANNER,
            GlassSurface.TAB_BAR to GlassTintKind.PILL,
        )
        for ((surface, kind) in expected) {
            assertEquals(glassTint(kind, card, true), glassTintFor(surface, card, true))
            assertEquals(glassTint(kind, card, false), glassTintFor(surface, card, false))
        }
    }
}
