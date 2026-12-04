// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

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
    fun standard_cardAndTab_keepCurrentChain() {
        val card = glassChainFor(LiquidGlassMode.STANDARD, GlassSurface.CARD, true)!!
        assertEquals(2f, card.blurDp, 0.001f)
        assertTrue(card.useVibrancy)
        assertEquals(12f, card.lensHeightDp, 0.001f)
        assertEquals(24f, card.lensAmountDp, 0.001f)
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
    fun ultra_card_usesRegularFactory() {
        // contrast 恒 1.0：对端 -0.4/+0.4 照搬会洗卡面（深色 t=51 →
        // #464649，浅色 t=-51 → #F3F4F4），见 GlassStyle.kt 文件头注释。
        val dark = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.CARD, true)!!
        assertEquals(2.5f, dark.blurDp, 0.001f)
        assertFalse(dark.useVibrancy)
        assertEquals(2.84f, dark.saturation, 0.001f)
        assertEquals(1f, dark.contrast, 0.001f)
        val light = glassChainFor(LiquidGlassMode.ULTRA, GlassSurface.CARD, false)!!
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
    fun ultra_cardAndDialog_contrastIsOneOnFlatBackground() {
        // 回归：2026-12-05 视频实证，ultra 卡深色 contrast 0.6 把 #000000
        // 底洗成 #464649、对话框深色 0.47 洗成 #323233；平底卡／对话框
        // 的 contrast 必须为 1.0，底栏深色 0.6 例外（采列表内容）。
        for (surface in listOf(GlassSurface.CARD, GlassSurface.DIALOG)) {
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
    fun glassVeil_standardUsesCardVeilForAllSurfaces() {
        val bg = androidx.compose.ui.graphics.Color(0xFF000000)
        val card = androidx.compose.ui.graphics.Color(0xFF19191C)
        for (surface in GlassSurface.entries) {
            val veil = glassVeilFor(LiquidGlassMode.STANDARD, surface, bg, card, true)
            assertEquals(cardVeil(bg, card, true), veil)
        }
    }

    @Test
    fun glassVeil_ultraCardStillUsesCardVeil() {
        // 配色定稿卡面值优先：ultra 卡面不用 regular tint。
        val bg = androidx.compose.ui.graphics.Color(0xFF000000)
        val card = androidx.compose.ui.graphics.Color(0xFF19191C)
        assertEquals(
            cardVeil(bg, card, true),
            glassVeilFor(LiquidGlassMode.ULTRA, GlassSurface.CARD, bg, card, true),
        )
    }
}
