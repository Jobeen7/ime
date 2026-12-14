// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.annotation.SuppressLint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct

/**
 * 对端玻璃 tint（纯函数，可 JVM 单测）：prism_ui/lib/liquid_glass.dart
 * 的 regular／menu／banner／pill 工厂的 tint 字段本身，不是面纱——
 * 卡面没有 tint（SurfaceLevel.card 是实色，surface.dart:10-35、
 * card.dart:209-226），tint 只活在浮动元素（圆钮／对话框／sheet／
 * 底栏）上；_standard（liquid_glass.dart:478-502）原样保留 tint，
 * 故两档 tint 相同，与档位无关。
 * 深色 tint＝卡色同 hue／chroma、tone +7（regular／menu／pill）或
 * +18（banner），即 _darkGlassTint（:504、510-520）／
 * _darkBannerTintOverCard（:505）；浅色为固定值（regular
 * 0x8AFDFDFD、menu 取纸面色 surfaceBright @ 0.55、banner #F9F9F9、
 * pill #F4F4F4），alpha 照工厂原值。
 * 浅色 menu 取卡色（surfaceContainer＝#F0EDEE，即对端 surfaceBright），
 * 不是页底 #FCF8F9——对端 menu 工厂（:222）是
 * colorScheme.surfaceBright.withValues(alpha: 0.55)。
 * Hct 在 material 库内标了 @RestrictTo(LIBRARY_GROUP)，故压制
 * RestrictedApi：依赖版本已钉死在版本目录（material 1.14.0），
 * 此处是有意使用其公开的种子取色 API；升 material 大版本时须复核。
 */
enum class GlassTintKind { REGULAR, MENU, BANNER, PILL }

@SuppressLint("RestrictedApi")
fun glassTint(kind: GlassTintKind, card: Color, dark: Boolean): Color {
    if (!dark) {
        return when (kind) {
            GlassTintKind.REGULAR -> Color(0x8AFDFDFD)
            GlassTintKind.MENU -> card.copy(alpha = 0.55f)
            GlassTintKind.BANNER -> Color(0x86F9F9F9)
            GlassTintKind.PILL -> Color(0x93F4F4F4)
        }
    }
    val cardHct = Hct.fromInt(card.toArgb())
    val delta = when (kind) {
        GlassTintKind.REGULAR, GlassTintKind.MENU, GlassTintKind.PILL -> 7.0
        GlassTintKind.BANNER -> 18.0
    }
    val alpha = when (kind) {
        GlassTintKind.REGULAR -> 0.62f
        GlassTintKind.MENU -> 0.63f
        GlassTintKind.BANNER -> 0.42f
        GlassTintKind.PILL -> 0.48f
    }
    val tint = Color(Hct.from(cardHct.hue, cardHct.chroma, cardHct.tone + delta).toInt())
    return tint.copy(alpha = alpha)
}
