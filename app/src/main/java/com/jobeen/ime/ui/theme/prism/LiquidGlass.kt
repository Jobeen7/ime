// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃（liquid glass）样式表。
 *
 * 数值直接取自 上游 `prism_ui@cae9a435` 的 `lib/liquid_glass.dart`：
 * - `LiquidGlassStyle.regular`：浅色 tint 0x8AFDFDFD / 饱和 2.08 / rim 0.28 /
 *   rimWidth 1.2 / hairline 0.25；深色 tint＝surfaceContainer 提亮 7 阶 @0.62 /
 *   饱和 2.84 / rim 0.28。
 * - `LiquidGlassStyle.pill`（底栏）：浅色 tint 0x93F4F4F4 / 饱和 2.1 /
 *   hairline 0.35 / 无 blur 走 haze；深色 tint @0.48 / 饱和 1.925 / rim 0.35。
 * - `LiquidGlassStyle.menu`（弹窗）：blur 12，浅色 surfaceBright@0.55 / 深色 @0.63。
 *
 * 这里只保留 Compose 侧能等价表达的量：tint / blur / lens（frag 的
 * refraction 60 + bevel 20）/ saturation / rim / hairline。
 * 上游 的 `haze`（72% 份额走 15.6 的二次模糊）用单档 blur 近似，
 * 差异在代码里注明。
 */
@Immutable
data class GlassStyle(
    /** 玻璃底色（含 alpha）。上游 的 uTint。 */
    val tint: Color,
    /** 背景模糊半径（dp）。上游 的 blur / hazeBlur。 */
    val blur: Float = 2.5f,
    /** 边缘折射深度（dp）。上游 frag 的 refraction 60 / bevel 20。 */
    val lens: Float = 24f,
    /** 背景饱和度倍数。上游 frag 的 uOptics.y。 */
    val saturation: Float = 1f,
    /** 边缘亮线强度 0..1。上游 frag 的 uRim。 */
    val rim: Float = 0f,
    /** 发丝线强度 0..1。上游 frag 的 uHairline。 */
    val hairline: Float = 0f,
) {
    companion object {
        /** 分组卡／列表卡：上游 regular 档。 */
        fun regular(dark: Boolean) = if (dark) {
            GlassStyle(
                // _darkGlassTint = surfaceContainer.shiftTone(7)，再压 0.62。
                tint = Color(0xA02E3841),
                blur = 2.5f,
                lens = 26f,
                saturation = 2.84f,
                rim = 0.28f,
                hairline = 0.28f,
            )
        } else {
            GlassStyle(
                tint = Color(0x8AFDFDFD),
                blur = 2.5f,
                lens = 26f,
                saturation = 2.08f,
                rim = 0.28f,
                hairline = 0.25f,
            )
        }

        /** 胶囊／小按钮：上游 pill 档（更透、几乎不模糊，靠边光立起来）。 */
        fun pill(dark: Boolean) = if (dark) {
            GlassStyle(
                tint = Color(0x7A2E3841),
                blur = 14f,
                lens = 0f,
                saturation = 1.925f,
                rim = 0.35f,
                hairline = 0.35f,
            )
        } else {
            GlassStyle(
                tint = Color(0x93F4F4F4),
                blur = 14f,
                lens = 0f,
                saturation = 2.1f,
                rim = 0.28f,
                hairline = 0.35f,
            )
        }

        /** 底栏／顶栏：上游 的 chrome（pill 的边光 + 更厚的背景）。 */
        fun chrome(dark: Boolean) = pill(dark).copy(
            // 底栏要压住从下面滚过去的行文字，模糊比按钮厚一档。
            blur = 18f,
            lens = 18f,
            rim = if (dark) 0.35f else 0.30f,
        )

        /** 对话框／菜单：上游 menu / alert 档。 */
        fun menu(dark: Boolean) = if (dark) {
            GlassStyle(
                tint = Color(0xA32E3841),
                blur = 16f,
                lens = 20f,
                saturation = 1.75f,
                rim = 0.22f,
                hairline = 0.22f,
            )
        } else {
            GlassStyle(
                tint = Color(0x8CFFFFFF),
                blur = 16f,
                lens = 20f,
                saturation = 2.0f,
                rim = 0.24f,
                hairline = 0.22f,
            )
        }

        /** 强调色玻璃（提示卡、主按钮、选中态）。 */
        fun tinted(color: Color, dark: Boolean) = GlassStyle(
            tint = color.copy(alpha = if (dark) 0.42f else 0.34f),
            blur = 8f,
            lens = 14f,
            saturation = 1.2f,
            rim = if (dark) 0.14f else 0.20f,
            hairline = if (dark) 0.12f else 0.18f,
        )
    }
}

/** 页面背景极光场；由 ImeTheme 提供，玻璃面板据此折射。 */
val LocalPrismAmbient = staticCompositionLocalOf<PrismAmbient?> { null }

/** 是否允许装饰性动效；关掉后玻璃仍成立，只是不动。 */
val LocalPrismMotion = staticCompositionLocalOf { true }

/**
 * 由配色推导默认极光场：底色 + 三团高彩度光斑。
 *
 * 玻璃能不能看出「液态」，取决于背后有没有结构可折射：
 * 纯灰底上无论参数多准，模糊与折射都作用在一条平滑渐变上，等于没有。
 * 所以这里刻意把光斑的彩度拉高、边缘收紧，让 26dp 的折射带真的能弯出色带。
 * 浅色底的明度仍压在 0.7 以上，深色文字压在 54% 白玻璃上依旧 ≥ 7:1。
 */
fun defaultAmbient(colors: PrismColors, accent: Color): PrismAmbient = if (colors.isDark) {
    PrismAmbient(
        base = Color(0xFF0B1016),
        topWash = Color(0xFF14212E),
        blobs = listOf(
            AmbientBlob(0.10f, 0.02f, 1.10f, accent.copy(alpha = 0.38f)),
            AmbientBlob(0.98f, 0.16f, 1.00f, Color(0xFF2E7BB8).copy(alpha = 0.34f)),
            AmbientBlob(0.45f, 0.62f, 1.05f, Color(0xFF2A6E63).copy(alpha = 0.26f)),
            AmbientBlob(0.72f, 1.06f, 1.15f, Color(0xFF5A3E8C).copy(alpha = 0.30f)),
        ),
    )
} else {
    PrismAmbient(
        base = Color(0xFFE8F0FA),
        topWash = Color(0xFFF6FBFF),
        blobs = listOf(
            AmbientBlob(0.06f, 0.00f, 1.12f, accent.copy(alpha = 0.40f)),
            AmbientBlob(1.00f, 0.14f, 1.02f, Color(0xFF6FA8F0).copy(alpha = 0.40f)),
            AmbientBlob(0.34f, 0.48f, 0.92f, Color(0xFF6FDCC8).copy(alpha = 0.32f)),
            AmbientBlob(0.86f, 0.98f, 1.08f, Color(0xFFFFB894).copy(alpha = 0.30f)),
        ),
    )
}

/** 画极光场。[parallax] 为相对面板位置的错位量（px），模拟玻璃折射。 */
fun DrawScope.drawAurora(
    ambient: PrismAmbient,
    parallax: Offset = Offset.Zero,
    scale: Float = 1.06f,
) {
    drawRect(ambient.base)
    drawRect(
        Brush.verticalGradient(
            listOf(ambient.topWash, Color.Transparent),
            endY = size.height * 0.55f,
        ),
    )
    val shortSide = minOf(size.width, size.height)
    ambient.blobs.forEach { blob ->
        val c = Offset(
            size.width * blob.cx + parallax.x,
            size.height * blob.cy + parallax.y,
        )
        val r = shortSide * blob.radius * scale
        drawCircle(
            brush = Brush.radialGradient(
                // 中段加一个停靠点，边缘收紧：模糊后才有色带层次，不是一片糊。
                colorStops = arrayOf(
                    0.00f to blob.color,
                    0.55f to blob.color.copy(alpha = blob.color.alpha * 0.72f),
                    1.00f to Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }
}

/**
 * 整页背景：极光场。放在页面根，玻璃面板覆盖其上。
 *
 * 可读性遮罩只留薄薄一层：上游 的壁纸是全彩的，靠的是玻璃自己的
 * 自适应 tint（frag 的 contrast 项）而不是把背景压灰。jime 这边没有
 * 那层 shader，用 0.12/0.22 的极薄面纱保住彩度，文字交给玻璃卡承担。
 */
@Composable
fun PrismBackdrop(
    modifier: Modifier = Modifier,
    ambient: PrismAmbient? = null,
) {
    val colors = prismColors
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val field = ambient ?: LocalPrismAmbient.current ?: defaultAmbient(colors, accent)
    // 实验开关：true = 用 SurfaceLevel.page 纯色页（上游 的模型），
    // false = 壁纸页（Kyant demo 的模型）。玻璃是亮是暗完全由它决定。
    val flatPage = false
    val pageColor = PrismGlassTokens.page(
        androidx.compose.material3.MaterialTheme.colorScheme,
        colors.isDark,
    )
    Box(
        modifier
            .fillMaxSize()
            .background(if (flatPage) pageColor else colors.page)
            .drawBehind {
                if (!flatPage) drawAurora(field)
                val dark = colors.isDark
                val c = colors.page
                drawRect(
                    Brush.verticalGradient(
                        0.00f to c.copy(alpha = if (dark) 0.06f else 0.08f),
                        0.30f to c.copy(alpha = if (dark) 0.12f else 0.16f),
                        0.75f to c.copy(alpha = if (dark) 0.12f else 0.16f),
                        1.00f to c.copy(alpha = if (dark) 0.06f else 0.08f),
                    ),
                )
            },
    )
}

/**
 * 玻璃面板：**只走 Kyant0 Backdrop 的 drawBackdrop**（见 [flGlassChain]），
 * 采样 [LocalGlassBackdrop] 录下来的真实绘制结果。
 *
 * 没有背板时（预览、单测、独立窗口）退化成半透明着色面，
 * 不再自绘渐变冒充玻璃——宁可朴素，也不给一个假的「液态」。
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = PrismCorner.listGroup,
    style: GlassStyle = GlassStyle.regular(prismColors.isDark),
    ambient: PrismAmbient? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape: Shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val backdrop = LocalGlassBackdrop.current
    // 液态玻璃档位（上游 _LiquidGlassItem 的 无/标准/极致）：
    // 无   → 不采样背景，退回一层等效的实色面板（省电、低端机）；
    // 标准 → regular 档参数；
    // 极致 → 折射更深、饱和更高、边光更亮。
    val mode = PrismThemeSettings.liquidGlass
    if (backdrop == null || mode == LiquidGlassMode.NONE) {
        val solid = androidx.compose.ui.graphics.lerp(prismColors.page, style.tint, style.tint.alpha)
        Box(modifier.clip(shape).background(solid)) {
            content()
        }
    } else {
        val effective = if (mode == LiquidGlassMode.ULTRA) {
            style.copy(
                lens = style.lens * 1.6f,
                saturation = style.saturation * 1.12f,
                blur = style.blur * 1.5f,
                rim = (style.rim * 1.35f).coerceAtMost(0.65f),
                hairline = (style.hairline * 1.2f).coerceAtMost(0.6f),
            )
        } else {
            style
        }
        Box(
            modifier = modifier.flGlassChain(
                backdrop = backdrop,
                shape = shape,
                tint = effective.tint,
                blurDp = effective.blur,
                lensDp = effective.lens,
                saturation = effective.saturation,
                rimAlpha = effective.rim,
                hairlineAlpha = effective.hairline,
            ),
        ) {
            content()
        }
    }
}
