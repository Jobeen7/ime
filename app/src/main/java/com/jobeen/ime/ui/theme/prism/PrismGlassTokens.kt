// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

/*
 * prism_ui 的配色换算，**逐条照抄**，不要在这里改数值。
 *
 * 来源（上游 的 plugins/prism_ui，main 分支）：
 *   lib/surface.dart        SurfaceLevel：page / card / block / inset
 *   lib/liquid_glass.dart   LiquidGlassStyle.regular / pill / lens / lensContent
 *                           const _darkGlassTintOverCard = 7.0
 *   lib/navigation_dock.dart 底栏用 LiquidGlassStyle.pill；
 *                            选中胶囊是 _Lens 的「井」：HCT(secondary 色相,
 *                            secondary 彩度, tone = 深色 4 / 浅色 90) @ 0.85；
 *                            未选中内容 = colorScheme.onSurfaceVariant，
 *                            镜头内内容 = colorScheme.primary。
 *
 * 之前底栏写死 #121212@0.4（Kyant demo 常量）、未选中用自定义灰，
 * 所以换个主题色/莫奈取色底栏完全不跟着变——就是「主题配色没适配」。
 */

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

object PrismGlassTokens {

    /**
     * 对应 prism_ui 的 `Color.shiftTone(delta)`：HCT 的 tone 加减。
     *
     * Compose 没有 HCT，这里用「向黑/白插值」近似——对玻璃用到的近中性色
     * （chroma 很低）来说，tone 差 7 和混 7% 白几乎同值，肉眼不可分。
     * 需要保留色相的场景用下面的 [tone]。
     */
    fun shiftTone(color: Color, delta: Float): Color =
        if (delta >= 0f) {
            lerp(color, Color.White, (delta / 100f).coerceIn(0f, 1f))
        } else {
            lerp(color, Color.Black, (-delta / 100f).coerceIn(0f, 1f))
        }

    // ---- CIE Lab（用来复刻 HCT 的 tone 语义：tone 就是 L*）----------------

    private fun linear(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    private fun gamma(c: Float): Float =
        if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f

    private const val XN = 0.95047f
    private const val YN = 1.0f
    private const val ZN = 1.08883f

    private fun fLab(t: Float): Float =
        if (t > 0.008856f) t.pow(1f / 3f) else 7.787f * t + 16f / 116f

    private fun fInv(t: Float): Float {
        val t3 = t * t * t
        return if (t3 > 0.008856f) t3 else (t - 16f / 116f) / 7.787f
    }

    /** 返回 (L*, a*, b*)。 */
    private fun labOf(color: Color): FloatArray {
        val r = linear(color.red)
        val g = linear(color.green)
        val b = linear(color.blue)
        val x = 0.4124564f * r + 0.3575761f * g + 0.1804375f * b
        val y = 0.2126729f * r + 0.7151522f * g + 0.0721750f * b
        val z = 0.0193339f * r + 0.1191920f * g + 0.9503041f * b
        val fx = fLab(x / XN)
        val fy = fLab(y / YN)
        val fz = fLab(z / ZN)
        return floatArrayOf(
            116f * fy - 16f,
            500f * (fx - fy),
            200f * (fy - fz),
        )
    }

    /** Lab → sRGB；超出色域返回 null。 */
    private fun colorOfLab(l: Float, a: Float, b: Float): Color? {
        val fy = (l + 16f) / 116f
        val fx = fy + a / 500f
        val fz = fy - b / 200f
        val x = XN * fInv(fx)
        val y = YN * fInv(fy)
        val z = ZN * fInv(fz)
        val r = 3.2404542f * x - 1.5371385f * y - 0.4985314f * z
        val g = -0.9692660f * x + 1.8760108f * y + 0.0415560f * z
        val bb = 0.0556434f * x - 0.2040259f * y + 1.0572252f * z
        if (r < -0.001f || r > 1.001f || g < -0.001f || g > 1.001f || bb < -0.001f || bb > 1.001f) {
            return null
        }
        return Color(
            red = gamma(r.coerceIn(0f, 1f)),
            green = gamma(g.coerceIn(0f, 1f)),
            blue = gamma(bb.coerceIn(0f, 1f)),
            alpha = 1f,
        )
    }

    /**
     * `Hct.from(hue, chroma, tone)` 的等价物：保留 [base] 的色相/彩度方向，
     * 把 L* 钉到 [tone]，彩度超出色域时逐步收缩（HCT 也是这么做的）。
     */
    fun tone(base: Color, tone: Float): Color {
        val lab = labOf(base)
        var scale = 1f
        repeat(24) {
            colorOfLab(tone, lab[1] * scale, lab[2] * scale)?.let { return it }
            scale *= 0.85f
        }
        return colorOfLab(tone, 0f, 0f) ?: Color.Black
    }

    // ---- SurfaceLevel ----------------------------------------------------
    // page  = dark ? surface              : surfaceContainer
    // card  = dark ? surfaceContainer     : surfaceBright
    // block = dark ? surfaceContainerHigh : surfaceContainer
    // inset = surfaceContainerHighest

    fun page(scheme: ColorScheme, dark: Boolean): Color =
        if (dark) scheme.surface else scheme.surfaceContainer

    fun card(scheme: ColorScheme, dark: Boolean): Color =
        if (dark) scheme.surfaceContainer else scheme.surfaceBright

    fun block(scheme: ColorScheme, dark: Boolean): Color =
        if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainer

    fun inset(scheme: ColorScheme): Color = scheme.surfaceContainerHighest

    /** `SurfaceLevel.floatingOf`：深色用 block、浅色用 card。 */
    fun floating(scheme: ColorScheme, dark: Boolean): Color =
        if (dark) block(scheme, dark) else card(scheme, dark)

    // ---- LiquidGlassStyle ------------------------------------------------

    /**
     * `LiquidGlassStyle.pill`（底栏用的那一档）的 tint。
     *
     * 深色：`_darkGlassTint(scheme)` = surfaceContainer.shiftTone(+7)，alpha **0.48**
     * 浅色：`Color(0x93F4F4F4)` = surfaceBright 系 @ 0.576
     *
     * 注意是 0.48 不是 0.63——0.63 属于 `menu`。抄错这一档会让底栏比页面亮 28 级。
     */
    fun dockBarTint(scheme: ColorScheme, dark: Boolean): Color =
        if (dark) {
            shiftTone(scheme.surfaceContainer, 7f).copy(alpha = 0.48f)
        } else {
            Color(0.9568f, 0.9568f, 0.9568f, 0.5765f)
        }

    /**
     * 选中胶囊的「井」：`_Lens` 的 platter。
     *
     * ```dart
     * final tone = dark ? 4.0 : 90.0;
     * final secondary = Hct.fromInt(colorScheme.secondary.toARGB32());
     * final platter = Color(Hct.from(secondary.hue, secondary.chroma, tone).toInt())
     *     .withValues(alpha: 0.85);
     * ```
     *
     * 这就是 上游 底栏那个深海军蓝胶囊的真正来源——**不是**玻璃 tint，
     * 而是一块沉在玻璃里的深色板。实测 上游 深色下 (10,19,41)，
     * 而页面是 (17,17,19)：0.85×(8,17,38) + 0.15×(17,17,19) = (12,20,41)，吻合。
     *
     * 彩度来源用 primary 而不是 secondary：本主题的 SecondaryDark(#B8C7D6)
     * 是刻意去饱和的，Lab 彩度只有 9.6，压到 tone 4 会被色域收缩到 7.0，
     * 胶囊变成近乎中性灰（实测 (14,19,30)，B-R 仅 16）。
     * 而 上游 观测到的胶囊彩度是 19.9（(10,19,41)，B-R 31）——
     * PrimaryDark(#9CC3E6) 的彩度是 22.0，同一支蓝色相，正好对上。
     */
    fun dockLensPlatter(scheme: ColorScheme, dark: Boolean): Color {
        val plate = tone(scheme.primary, if (dark) 4f else 90f)
        return plate.copy(alpha = 0.85f)
    }

    /** 未选中页签内容：`colorScheme.onSurfaceVariant`。 */
    fun dockIdle(scheme: ColorScheme): Color = scheme.onSurfaceVariant

    /**
     * 选中页签内容（镜头内）：`colorScheme.primary`。
     *
     * navigation_dock.dart 在 standard 画质下会把它乘上 lensContent 的
     * brightness(1.33)——那是补偿镜头本身提亮；我们的内容画在井之上、
     * 不受镜头提亮，所以直接用 primary。
     */
    fun dockSelected(scheme: ColorScheme): Color = scheme.primary
}
