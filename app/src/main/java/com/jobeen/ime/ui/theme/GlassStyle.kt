// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color

/** 液态玻璃面：卡片（含圆钮）、底栏、对话框、sheet。 */
enum class GlassSurface { CARD, TAB_BAR, DIALOG, SHEET }

/**
 * 一面玻璃的链参数（纯数据，可 JVM 单测）：
 * blur／brightness／contrast／saturation（colorControls 三值，
 * useVibrancy 为真时改调 vibrancy()，即 saturation 1.5 的固定式）、
 * lens（height／amount，depthEffect 只对话框／sheet 开）。
 * standard＝现有效果（vibrancy→blur→lens，见 ScreenComponent.kt 注释）；
 * ultra＝对端 regular／pill／menu／alert／banner 工厂映射
 * （prism_ui/lib/liquid_glass.dart:109-300）：
 * - 卡片（regular）：blur 2.5、saturation 深 2.84／浅 2.08、
 *   contrast 深／浅均为 1.0——对端 -0.4／+0.4 不映射（见下）；
 *   refraction 60／bevel 20
 *   是着色器内值，Backdrop lens 无对应参数，lens 维持 12/24；
 *   rim 0.28 无对应参数（Highlight 宽／alpha 无已验证的 rim 换算，
 *   不自创，维持 Default）。
 * - 底栏（pill）：blur 0＋haze 0.72——Backdrop 无 haze，按 _standard
 *   折叠（liquid_glass.dart:479-498：haze>0 时 blur 取 hazeBlur）
 *   取 blur 15.6；saturation 深 1.925／浅 2.1、contrast 深 0.6／浅 1.0——
 *   深色 0.6 保留：底栏采的是滚动列表内容（有内容背着），-0.4 提升
 *   柔化的是暗部内容、不是底色，栏面是 pill tint 盖在内容上，
 *   不是平底卡，故不适用卡片的洗浅机制。
 * - 对话框（alert＝menu＋blur 16）：blur 16、saturation 深 1.75／浅 2.0、
 *   contrast 深／浅均为 1.0（同卡片原因；对端 -0.53 不映射）、
 *   brightness 维持现值（深 0／浅 0.2，
 *   对端 brightness 1.8／1.1 是乘法，Backdrop colorControls 的
 *   brightness 是加法偏移，照搬会把黑底洗成灰，故不映射）。
 * - sheet（banner）：blur 0＋haze 0.72 同 pill 折叠取 blur 15.6；
 *   saturation 深 1.925／浅 2.1。
 * - haze 本体（第二层雾化模糊）Backdrop 没有，近似即上述 blur 折叠，
 *   差在少一层独立雾化：ultra 底栏／sheet 只有一层模糊而非
 *   锐层＋雾层两层；dispersion 各面均为 0（只 lens 式有 6.5，
 *   本批面不用），Backdrop lens 的 chromaticAberration 能力在，
 *   但无面需要，故全关；refraction／rim／bevel 见上，无对应参数。
 * - 扁平底上 blur 不改变纯色；saturation 不改变纯黑（全通道为 0），
 *   但会微移近白（standard 浅色卡面实测 #F1EDEE 而非 #F0EDEE，R 差 1）；
 *   contrast 不是不可见——ColorFilter.kt:57-62 的矩阵给每通道加常数
 *   t=(0.5−c×0.5+brightness)×255：c<1 时 t>0 提亮黑底（ultra 卡深色
 *   c=0.6 → t=51，黑底先变 #333333 再盖面纱 ≈#464649，2026-12-05
 *   视频实证），c>1 时 t<0、近白被钳制到白（ultra 卡浅色 c=1.4 →
 *   面纱后 #F3F4F4）。故 ultra 卡／对话框 contrast 深浅都取 1.0；
 *   contrast=1 时 ultra 与 standard 的卡面在扁平底上才看起来一样，
 *   ultra 的差别只在有内容可采的面（底栏／sheet／对话框）上见得到。
 */
data class GlassChain(
    val blurDp: Float,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1.5f,
    val useVibrancy: Boolean = false,
    val lensHeightDp: Float,
    val lensAmountDp: Float,
    val depthEffect: Boolean = false,
    val chromaticAberration: Boolean = false,
)

/** none 返回 null（调用方走实色面，不画玻璃）。 */
fun glassChainFor(mode: LiquidGlassMode, surface: GlassSurface, dark: Boolean): GlassChain? {
    if (mode == LiquidGlassMode.NONE) return null
    if (mode == LiquidGlassMode.STANDARD) {
        return when (surface) {
            GlassSurface.CARD -> GlassChain(
                blurDp = 2f, useVibrancy = true,
                lensHeightDp = 12f, lensAmountDp = 24f,
            )
            GlassSurface.TAB_BAR -> GlassChain(
                blurDp = 8f, useVibrancy = true,
                lensHeightDp = 24f, lensAmountDp = 24f,
            )
            GlassSurface.DIALOG -> GlassChain(
                blurDp = if (dark) 8f else 16f,
                brightness = if (dark) 0f else 0.2f,
                lensHeightDp = 24f, lensAmountDp = 48f, depthEffect = true,
            )
            GlassSurface.SHEET -> GlassChain(
                blurDp = 4f, useVibrancy = true,
                lensHeightDp = 24f, lensAmountDp = 48f, depthEffect = true,
            )
        }
    }
    return when (surface) {
        GlassSurface.CARD -> GlassChain(
            blurDp = 2.5f,
            // contrast 恒 1.0：对端 -0.4/+0.4 照搬会洗卡面（深色 t=51 →
            // #464649，浅色 t=-51 → #F3F4F4），见文件头注释。
            contrast = 1f,
            saturation = if (dark) 2.84f else 2.08f,
            lensHeightDp = 12f, lensAmountDp = 24f,
        )
        GlassSurface.TAB_BAR -> GlassChain(
            blurDp = 15.6f,
            // 深色 0.6 保留：采滚动列表内容，洗的是内容不是底色，见文件头注释。
            contrast = if (dark) 0.6f else 1f,
            saturation = if (dark) 1.925f else 2.1f,
            lensHeightDp = 24f, lensAmountDp = 24f,
        )
        GlassSurface.DIALOG -> GlassChain(
            blurDp = 16f,
            brightness = if (dark) 0f else 0.2f,
            // contrast 恒 1.0：同卡片（深色 0.47 时 t=67.58 → #323233）。
            contrast = 1f,
            saturation = if (dark) 1.75f else 2f,
            lensHeightDp = 24f, lensAmountDp = 48f, depthEffect = true,
        )
        GlassSurface.SHEET -> GlassChain(
            blurDp = 15.6f,
            saturation = if (dark) 1.925f else 2.1f,
            lensHeightDp = 24f, lensAmountDp = 48f, depthEffect = true,
        )
    }
}

/**
 * 面纱选择（纯函数，可 JVM 单测）：standard 各面共用 [cardVeil]
 * （同一公式算出的卡面色）；ultra 卡面仍用 [cardVeil]（精确值、
 * 三档同一张脸；regular tint 合成 #19191B、与定稿仅 B 差 1，
 * 已很近，但仍取精确值不依赖舍入巧合）；ultra 对话框／sheet／
 * 底栏用对端 tint（menu／banner／pill），见 [ultraVeil]；none
 * 不调用（实色面）。
 */
fun glassVeilFor(
    mode: LiquidGlassMode,
    surface: GlassSurface,
    background: Color,
    card: Color,
    dark: Boolean,
): Color = when {
    mode == LiquidGlassMode.ULTRA && surface == GlassSurface.DIALOG ->
        ultraVeil(UltraVeilKind.MENU, card, background, dark)
    mode == LiquidGlassMode.ULTRA && surface == GlassSurface.SHEET ->
        ultraVeil(UltraVeilKind.BANNER, card, background, dark)
    mode == LiquidGlassMode.ULTRA && surface == GlassSurface.TAB_BAR ->
        ultraVeil(UltraVeilKind.PILL, card, background, dark)
    else -> cardVeil(background, card, dark)
}
