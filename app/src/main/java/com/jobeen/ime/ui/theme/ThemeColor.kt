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
    SOFT("soft"),
    MONOCHROME("monochrome");

    companion object {
        fun parse(raw: String?): ThemeColorStyle = when (raw) {
            "tinted" -> TINTED
            "soft" -> SOFT
            "monochrome" -> MONOCHROME
            else -> VIVID
        }
    }
}

/**
 * surface 系风格变换（纯函数，可 JVM 单测）：只改彩度，不动明度
 * （tone 取原色），hue：tinted 取强调色 hue，monochrome 不动
 * （彩度 0 时 hue 无意义）；soft 因缺种子方案架构，返回原色。
 * Hct 调用同 ThemeAccent 的 RestrictedApi 压制理由（material 1.14.0 已钉死）。
 */
@SuppressLint("RestrictedApi")
fun styledSurface(base: Color, style: ThemeColorStyle, seedArgb: Int): Color {
    if (style == ThemeColorStyle.VIVID || style == ThemeColorStyle.SOFT) return base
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
 * 玻璃面纱求解（纯函数，可 JVM 单测）：result = veil*alpha + bg*(1-alpha)，
 * 给定页底 bg 与目标卡面 card，反解 veil（每通道独立）：
 * 深色 alpha 0.11、浅色 alpha 0.05——取这两个值是为让解出的 veil 落在
 * 色域内且接近无色（深色 veil 近白、浅色 veil 近黑），不是对端值。
 * 深色：底 #000000、卡 #19191C → veil #E3E3FF @ 0.11，
 *   (227×0.11, 227×0.11, 255×0.11) = (24.97, 24.97, 28.05) → (25, 25, 28)。
 * 浅色：底 #FCF8F9、卡 #F0EDEE → veil #0C1C1D @ 0.05，
 *   (12×0.05+252×0.95, 28×0.05+248×0.95, 29×0.05+249×0.95)
 *   = (240.0, 237.0, 238.0)。两档均为目标值本身，无舍入差。
 * 风格改卡色后同一公式重算（bg 与 card 取当前 scheme 值），不写死面纱。
 * 对话框／sheet／底栏标准档共用此面纱（同一公式，见交回报告实际值）；
 * 极致档对话框／sheet／底栏改用对端 menu／banner／pill 的 tint
 * （见 [ultraVeil]），卡面仍用此面纱（配色定稿卡面值优先）。
 */
fun cardVeil(background: Color, card: Color, dark: Boolean): Color {
    val alpha = if (dark) 0.11f else 0.05f
    fun channel(target: Float, bg: Float): Int {
        val v = (target - bg * (1f - alpha)) / alpha
        return (v * 255f + 0.5f).toInt().coerceIn(0, 255)
    }
    val r = channel(card.red, background.red)
    val g = channel(card.green, background.green)
    val b = channel(card.blue, background.blue)
    return Color(r / 255f, g / 255f, b / 255f, alpha)
}

/** 极致档 tint 面（对端 liquid_glass.dart 的 menu／banner／pill 工厂）。 */
enum class UltraVeilKind { MENU, BANNER, PILL }

/**
 * 极致档面纱（纯函数，可 JVM 单测）：深色 tint 取卡色同 hue／chroma、
 * tone +7（menu／pill）或 +18（banner），即 _darkGlassTint／
 * _darkBannerTintOverCard；浅色为固定值（menu 取纸面色、
 * banner #F9F9F9、pill #F4F4F4），alpha 照工厂原值。
 * 卡面不用此函数（见 [cardVeil]）。
 * Hct 调用同 ThemeAccent 的 RestrictedApi 压制理由（material 1.14.0 已钉死）。
 */
@SuppressLint("RestrictedApi")
fun ultraVeil(kind: UltraVeilKind, card: Color, background: Color, dark: Boolean): Color {
    if (!dark) {
        return when (kind) {
            UltraVeilKind.MENU -> background.copy(alpha = 0.55f)
            UltraVeilKind.BANNER -> Color(0x86F9F9F9)
            UltraVeilKind.PILL -> Color(0x93F4F4F4)
        }
    }
    val cardHct = Hct.fromInt(card.toArgb())
    val delta = when (kind) {
        UltraVeilKind.MENU, UltraVeilKind.PILL -> 7.0
        UltraVeilKind.BANNER -> 18.0
    }
    val alpha = when (kind) {
        UltraVeilKind.MENU -> 0.63f
        UltraVeilKind.BANNER -> 0.42f
        UltraVeilKind.PILL -> 0.48f
    }
    val tint = Color(Hct.from(cardHct.hue, cardHct.chroma, cardHct.tone + delta).toInt())
    return tint.copy(alpha = alpha)
}
