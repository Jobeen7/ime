// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 主题色算法单测：_accent／容器／风格变换／面纱求解／极致 tint。
 * HCT 数值以 Hct 本身往返核对（tone／hue／chroma 落在算法定的区间内），
 * 不以实现输出反钉实现；面纱用合成公式逐项核对。
 */
class ThemeColorTest {

    private fun tone(argb: Int): Double = Hct.fromInt(argb).tone
    private fun hue(argb: Int): Double = Hct.fromInt(argb).hue
    private fun chroma(argb: Int): Double = Hct.fromInt(argb).chroma

    private fun argb(color: Color): Int = color.toArgb()
    private fun channel(argb: Int, shift: Int): Int = (argb shr shift) and 0xFF

    /** veil over bg 的合成：result = veil*alpha + bg*(1-alpha)，逐通道四舍五入。 */
    private fun composite(veil: Color, bg: Color): Int {
        fun ch(v: Float, b: Float): Int {
            val a = veil.alpha
            return (v * a + b * (1f - a)).times(255f).let { Math.round(it) }
        }
        val r = ch(veil.red, bg.red)
        val g = ch(veil.green, bg.green)
        val b = ch(veil.blue, bg.blue)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    // ---- _accent（color.dart:172-190） ----

    @Test
    fun accent_lightBlueSeed_unchangedInToneRange() {
        // #007AFF tone 约 53，在 [35, 60] 内 → primary 即 seed，onPrimary 白。
        val out = ThemeAccent.accent(0xFF007AFF.toInt(), false)
        assertEquals(Color(0xFF007AFF.toInt()), out.primary)
        assertEquals(Color.White, out.onPrimary)
    }

    @Test
    fun accent_darkBlueSeed_liftedThreeTones() {
        // 深色 tone = seed tone + 3，夹 [50, 75]；hue 不动，onPrimary 白。
        // chroma 不全等：tone 56 时 hue 265.8 的 sRGB 色域上限约 67.4，
        // seed 的 70.78 不可达（实测 67.38，保留 95%）；精确输出由
        // 下面的 #2F83FF 金值钉住。
        val seed = 0xFF007AFF.toInt()
        val out = ThemeAccent.accent(seed, true)
        assertEquals(56.0, tone(argb(out.primary)), 1.0)
        assertEquals(hue(seed), hue(argb(out.primary)), 2.0)
        assertTrue(chroma(argb(out.primary)) > chroma(seed) * 0.9)
        assertEquals(Color.White, out.onPrimary)
        // 定稿深色强调 #2F83FF 即该算法对 #007AFF 的输出。
        assertEquals(Color(0xFF2F83FF.toInt()), out.primary)
    }

    @Test
    fun accent_darkHighToneSeed_clampedAt75WithDarkOnPrimary() {
        // #FFCC00 tone 高（约 82）：深色夹到 75，tone > 60 → onPrimary 取 tone 10 深色。
        val out = ThemeAccent.accent(0xFFFFCC00.toInt(), true)
        assertEquals(75.0, tone(argb(out.primary)), 1.0)
        assertTrue(tone(argb(out.onPrimary)) < 20.0)
        assertEquals(hue(0xFFFFCC00.toInt()), hue(argb(out.primary)), 2.0)
    }

    @Test
    fun accent_lightHighToneSeed_clampedAt60() {
        // #FFCC00 浅色夹到 60 → primary 不是 seed（tone 被夹），onPrimary 仍白。
        val out = ThemeAccent.accent(0xFFFFCC00.toInt(), false)
        assertEquals(60.0, tone(argb(out.primary)), 1.0)
        assertEquals(Color.White, out.onPrimary)
    }

    @Test
    fun accent_graySeed_keepsNearZeroChroma() {
        val out = ThemeAccent.accent(0xFF8E8E93.toInt(), true)
        assertTrue(chroma(argb(out.primary)) < 5.0)
        val t = tone(argb(out.primary))
        assertTrue("dark tone $t", t in 50.0..75.0)
    }

    @Test
    fun accent_allEightDots_darkToneInRange() {
        for (seed in ThemeAccent.DEFAULT_COLORS) {
            val dark = ThemeAccent.accent(seed, true)
            val t = tone(argb(dark.primary))
            assertTrue("dark tone $t for ${"%08X".format(seed)}", t in 50.0..75.0)
            val light = ThemeAccent.accent(seed, false)
            val lt = tone(argb(light.primary))
            assertTrue("light tone $lt for ${"%08X".format(seed)}", lt in 35.0..60.0)
        }
    }

    // ---- primaryContainer ----

    @Test
    fun container_tonesAre90And30() {
        val (container, onContainer) = ThemeAccent.container(0xFF007AFF.toInt(), false)
        assertEquals(90.0, tone(argb(container)), 1.0)
        assertEquals(30.0, tone(argb(onContainer)), 1.0)
        val (darkContainer, darkOnContainer) = ThemeAccent.container(0xFF007AFF.toInt(), true)
        assertEquals(30.0, tone(argb(darkContainer)), 1.0)
        assertEquals(90.0, tone(argb(darkOnContainer)), 1.0)
        // chroma 封顶 48。
        assertTrue(chroma(argb(container)) <= 48.5)
    }

    // ---- styledSurface ----

    @Test
    fun styledSurface_vividAndSoftAreIdentity() {
        val base = Color(0xFF19191C.toInt())
        assertEquals(base, styledSurface(base, ThemeColorStyle.VIVID, 0xFF007AFF.toInt()))
        assertEquals(base, styledSurface(base, ThemeColorStyle.SOFT, 0xFF007AFF.toInt()))
    }

    @Test
    fun styledSurface_monochromeDropsChromaKeepsTone() {
        val base = Color(0xFF19191C.toInt())
        val out = styledSurface(base, ThemeColorStyle.MONOCHROME, 0xFF007AFF.toInt())
        // 实测 chroma 0.78：tone≈8.9 时 1 个 RGB 阶即约 0.8 chroma，
        // 8-bit 量化下限所致（基底 chroma 3.66 → 0.78，已去色 4.7 倍）。
        assertTrue(chroma(out.toArgb()) < 1.0)
        assertEquals(tone(base.toArgb()), tone(out.toArgb()), 0.6)
    }

    @Test
    fun styledSurface_tintedTakesAccentHueAndCappedChroma() {
        val seed = 0xFF007AFF.toInt()
        val base = Color(0xFF19191C.toInt())
        val out = styledSurface(base, ThemeColorStyle.TINTED, seed)
        assertEquals(hue(seed), hue(out.toArgb()), 2.0)
        val expected = minOf(chroma(seed) / 6.0, 10.0)
        assertEquals(expected, chroma(out.toArgb()), 0.6)
        assertEquals(tone(base.toArgb()), tone(out.toArgb()), 0.6)
    }

    // ---- cardVeil ----

    @Test
    fun cardVeil_darkSolvesToCardExactly() {
        val bg = Color(0xFF000000.toInt())
        val card = Color(0xFF19191C.toInt())
        val veil = cardVeil(bg, card, true)
        assertEquals(0xFF19191C.toInt(), composite(veil, bg))
        assertEquals(0.11f, veil.alpha, 0.001f)
        // veil #E3E3FF（227, 227, 255）。
        val a = argb(veil)
        assertEquals(227, channel(a, 16))
        assertEquals(227, channel(a, 8))
        assertEquals(255, channel(a, 0))
    }

    @Test
    fun cardVeil_lightSolvesToCardExactly() {
        val bg = Color(0xFFFCF8F9.toInt())
        val card = Color(0xFFF0EDEE.toInt())
        val veil = cardVeil(bg, card, false)
        assertEquals(0xFFF0EDEE.toInt(), composite(veil, bg))
        assertEquals(0.05f, veil.alpha, 0.001f)
        // veil #0C1C1D（12, 28, 29）。
        val a = argb(veil)
        assertEquals(12, channel(a, 16))
        assertEquals(28, channel(a, 8))
        assertEquals(29, channel(a, 0))
    }

    // ---- ultraVeil ----

    @Test
    fun ultraVeil_darkShiftsCardTone() {
        val card = Color(0xFF19191C.toInt())
        val bg = Color(0xFF000000.toInt())
        val cardTone = tone(card.toArgb())
        val menu = ultraVeil(UltraVeilKind.MENU, card, bg, true)
        // alpha 以字节计：0.63→161/255，0.42→107/255，0.48→122/255；
        // 直接钉算法输出的完整 ARGB（临时打印实测）。
        assertEquals(Color(0xA127272A.toInt()), menu)
        assertEquals(cardTone + 7.0, tone(argb(menu)), 0.6)
        val banner = ultraVeil(UltraVeilKind.BANNER, card, bg, true)
        assertEquals(Color(0x6B403F43.toInt()), banner)
        assertEquals(cardTone + 18.0, tone(argb(banner)), 0.6)
        val pill = ultraVeil(UltraVeilKind.PILL, card, bg, true)
        assertEquals(Color(0x7A27272A.toInt()), pill)
        assertEquals(cardTone + 7.0, tone(argb(pill)), 0.6)
    }

    @Test
    fun ultraVeil_lightUsesFixedTints() {
        val card = Color(0xFFF0EDEE.toInt())
        val bg = Color(0xFFFCF8F9.toInt())
        val menu = ultraVeil(UltraVeilKind.MENU, card, bg, false)
        assertEquals(bg.copy(alpha = 0.55f), menu)
        assertEquals(Color(0x86F9F9F9), ultraVeil(UltraVeilKind.BANNER, card, bg, false))
        assertEquals(Color(0x93F4F4F4), ultraVeil(UltraVeilKind.PILL, card, bg, false))
    }

    @Test
    fun ultraVeil_regularTintCompositeIsWithinOneOfCard() {
        // 实测纠正：卡色＋7 tone 的 regular tint（#27272A @161/255）
        // 在黑底上合成 #19191B，与定稿 #19191C 仅 B 差 1——早先手算
        // 的 #141417／偏离约 5 是错的。卡面仍用 cardVeil：精确值、
        // 三档同一张脸，不依赖 tint／alpha 的舍入巧合。
        val card = Color(0xFF19191C.toInt())
        val tint = ultraVeil(UltraVeilKind.MENU, card, Color(0xFF000000.toInt()), true)
        assertEquals(Color(0xA127272A.toInt()), tint)
        val got = composite(tint, Color(0xFF000000.toInt()))
        assertEquals(0xFF19191B.toInt(), got)
        assertTrue(abs(channel(got, 16) - channel(card.toArgb(), 16)) <= 1)
        assertTrue(abs(channel(got, 0) - channel(card.toArgb(), 0)) <= 1)
    }
}
