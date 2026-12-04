// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.annotation.SuppressLint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.TonalPalette
import kotlin.math.max
import kotlin.math.min

/**
 * 设置页主题色算法（纯函数，可 JVM 单测；Hct 来自已依赖的
 * com.google.android.material:material，不新增依赖）。
 *
 * 强调色（seed）规则照对端 seededColorScheme 的 _accent
 * （prism_ui/lib/color.dart:172-190）：
 * 浅色 tone 夹在 [35, 60]，深色取 seed tone + 3 再夹在 [50, 75]；
 * tone 不动时 primary 即 seed 本身；tone ≤ 60 时 onPrimary 为白，
 * 否则取同 hue／chroma 的 tone 10（极深）。
 * primaryContainer／onPrimaryContainer 同文件 seededColorScheme：
 * 同 hue、chroma 封顶 48，tone 浅 90／深 30（容器）与浅 30／深 90（字）。
 * 色点只改强调色一系（primary／onPrimary／primaryContainer／
 * onPrimaryContainer），底卡色不动；莫奈色动态取色时整套动态方案
 * 优先，seed 不生效（见 Theme.kt）。
 *
 * Hct／TonalPalette 在 material 库内标了 @RestrictTo(LIBRARY_GROUP)，
 * 故本对象整体压制 RestrictedApi：依赖版本已钉死在版本目录
 * （material 1.14.0），此处是有意使用其公开的种子取色 API，
 * 不是绕过内部实现；升 material 大版本时须复核这组调用。
 */
@SuppressLint("RestrictedApi")
object ThemeAccent {
    /** 默认强调色（跟随系统）：浅色原值，见 constant.dart:183。 */
    val DEFAULT_SEED_ARGB: Int = 0xFF007AFF.toInt()

    /** 8 个主题色点（constant.dart:195-204 的 defaultPrimaryColors 原序）。 */
    val DEFAULT_COLORS: List<Int> = listOf(
        0xFF007AFF.toInt(),
        0xFFCB30E0.toInt(),
        0xFFFF2D55.toInt(),
        0xFFFF383C.toInt(),
        0xFFFF8D28.toInt(),
        0xFFFFCC00.toInt(),
        0xFF34C759.toInt(),
        0xFF8E8E93.toInt(),
    )

    data class AccentColors(val primary: Color, val onPrimary: Color)

    fun accent(seedArgb: Int, dark: Boolean): AccentColors {
        val seed = Hct.fromInt(seedArgb)
        val tone = if (dark) {
            min(max(seed.tone + 3.0, 50.0), 75.0)
        } else {
            min(max(seed.tone, 35.0), 60.0)
        }
        val primary = if (tone == seed.tone) {
            Color(seedArgb)
        } else {
            Color(Hct.from(seed.hue, seed.chroma, tone).toInt())
        }
        val onPrimary = if (tone <= 60.0) {
            Color.White
        } else {
            Color(TonalPalette.fromHueAndChroma(seed.hue, seed.chroma).tone(10))
        }
        return AccentColors(primary, onPrimary)
    }

    /** 强调色容器：同 hue、chroma 封顶 48，tone 浅 90／深 30；字取反向 tone。 */
    fun container(seedArgb: Int, dark: Boolean): Pair<Color, Color> {
        val seed = Hct.fromInt(seedArgb)
        val palette = TonalPalette.fromHueAndChroma(
            seed.hue,
            min(seed.chroma, 48.0),
        )
        return if (dark) {
            Color(palette.tone(30)) to Color(palette.tone(90))
        } else {
            Color(palette.tone(90)) to Color(palette.tone(30))
        }
    }
}

/**
 * 配色风格（对端 ColorStyle，prism_ui/lib/color.dart:13-23）：
 * vivid／tinted → Variant.content，soft → Variant.tonalSpot，
 * monochrome → Variant.monochrome。Jime 没有种子重算整套配色的架构，
 * 风格只动 surface 系彩度（见 [styledSurface]），底色／文字／描边不动：
 * - vivid：原样（新配色本身已在封顶内：深色 surface 彩度 ≤ 3.0、
 *   浅色纸面 ≤ 1.5，即 color.dart 的 _surfaceChroma／_paperChroma）。
 * - tinted（氛围）：surface 取强调色 hue、彩度取 min(seed 彩度／6, 10)
 *   （color.dart 的 tint 规则），明度取原 surface 的 tone。
 * - monochrome（单色）：surface 彩度归零（同 tone 的纯灰）。
 * - soft（柔和）：tonalSpot 要整套 DynamicScheme（各角色 tone／彩度
 *   曲线都换），固定配色架构下做不出来——存档但渲染同 vivid，
 *   见 [styledSurface] 注释与交回报告的已知差距。
 */
enum class ThemeColorStyle(val stored: String) {
    VIVID("vivid"),
    TINTED("tinted"),
    MONOCHROME("monochrome");

    companion object {
        // 旧存 "soft" 迁 vivid：对端 soft＝Variant.tonalSpot
        // （prism_ui/lib/color.dart:20、219），须整套种子方案架构才
        // 能渲染，Jime 现架构做不了，故选项下架、不再存 soft。
        fun parse(raw: String?): ThemeColorStyle = when (raw) {
            "tinted" -> TINTED
            "monochrome" -> MONOCHROME
            else -> VIVID
        }
    }
}

/**
 * surface 系风格变换（纯函数，可 JVM 单测）：只改彩度，不动明度
 * （tone 取原色），hue：tinted 取强调色 hue，monochrome 不动
 * （彩度 0 时 hue 无意义）。
 * Hct 调用同 ThemeAccent 的 RestrictedApi 压制理由（material 1.14.0 已钉死）。
 */
@SuppressLint("RestrictedApi")
fun styledSurface(base: Color, style: ThemeColorStyle, seedArgb: Int): Color {
    if (style == ThemeColorStyle.VIVID) return base
    val baseHct = Hct.fromInt(base.toArgb())
    return when (style) {
        ThemeColorStyle.TINTED -> {
            val seed = Hct.fromInt(seedArgb)
            val chroma = min(seed.chroma / 6.0, 10.0)
            Color(Hct.from(seed.hue, chroma, baseHct.tone).toInt())
        }
        ThemeColorStyle.MONOCHROME -> {
            Color(Hct.from(baseHct.hue, 0.0, baseHct.tone).toInt())
        }
        else -> base
    }
}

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
 * Hct 调用同 ThemeAccent 的 RestrictedApi 压制理由（material 1.14.0 已钉死）。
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
