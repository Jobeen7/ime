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
 * 玻璃 tint 单测：HCT 数值以 Hct 本身往返核对（tone 落在算法定的
 * 区间内），不以实现输出反钉实现；tint 用合成公式逐项核对。
 */
class ThemeColorTest {

    private fun tone(argb: Int): Double = Hct.fromInt(argb).tone

    private fun argb(color: Color): Int = color.toArgb()
    private fun channel(argb: Int, shift: Int): Int = (argb shr shift) and 0xFF

    /** tint over bg 的合成：result = tint*alpha + bg*(1-alpha)，逐通道四舍五入。 */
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

    // ---- glassTint（对端 liquid_glass.dart:131-228,504-520） ----
    // 卡面已改实色，不再经过 tint 求解；tint 只用于浮动元素链参数，
    // 与档位无关（_standard 原样保留 tint）。

    @Test
    fun glassTint_darkShiftsCardTone() {
        val card = Color(0xFF19191C.toInt())
        val cardTone = tone(card.toArgb())
        // regular @0.62 → alpha 158/255；menu @0.63 → 161/255；RGB 同为 tone+7 的 #27272A。
        val regular = glassTint(GlassTintKind.REGULAR, card, true)
        assertEquals(Color(0x9E27272A.toInt()), regular)
        assertEquals(cardTone + 7.0, tone(argb(regular)), 0.6)
        val menu = glassTint(GlassTintKind.MENU, card, true)
        assertEquals(Color(0xA127272A.toInt()), menu)
        assertEquals(cardTone + 7.0, tone(argb(menu)), 0.6)
        val banner = glassTint(GlassTintKind.BANNER, card, true)
        assertEquals(Color(0x6B403F43.toInt()), banner)
        assertEquals(cardTone + 18.0, tone(argb(banner)), 0.6)
        val pill = glassTint(GlassTintKind.PILL, card, true)
        assertEquals(Color(0x7A27272A.toInt()), pill)
        assertEquals(cardTone + 7.0, tone(argb(pill)), 0.6)
    }

    @Test
    fun glassTint_lightUsesFixedTints() {
        val card = Color(0xFFF0EDEE.toInt())
        assertEquals(Color(0x8AFDFDFD), glassTint(GlassTintKind.REGULAR, card, false))
        // menu＝卡色 @0.55：对端 surfaceBright，liquid_glass.dart:222。
        assertEquals(card.copy(alpha = 0.55f), glassTint(GlassTintKind.MENU, card, false))
        assertEquals(Color(0x86F9F9F9), glassTint(GlassTintKind.BANNER, card, false))
        assertEquals(Color(0x93F4F4F4), glassTint(GlassTintKind.PILL, card, false))
    }

    @Test
    fun glassTint_regularTintCompositeIsWithinTwoOfCard() {
        // regular tint（#27272A @158/255）在黑底上合成，各通道与卡色 #19191C
        // 偏差 ≤2——舍入巧合，不作卡面依据（卡面已改实色）。
        val card = Color(0xFF19191C.toInt())
        val tint = glassTint(GlassTintKind.REGULAR, card, true)
        assertEquals(Color(0x9E27272A.toInt()), tint)
        val got = composite(tint, Color(0xFF000000.toInt()))
        assertTrue(abs(channel(got, 16) - channel(card.toArgb(), 16)) <= 2)
        assertTrue(abs(channel(got, 8) - channel(card.toArgb(), 8)) <= 2)
        assertTrue(abs(channel(got, 0) - channel(card.toArgb(), 0)) <= 2)
    }
}
