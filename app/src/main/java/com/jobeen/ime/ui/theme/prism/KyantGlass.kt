// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow

/**
 * 页面级背板：由 ImeActivity 提供，录的是「整页极光背景」。
 *
 * 录制子树里 **不能** 包含任何玻璃面板（面板是它的兄弟节点），
 * 否则 RenderNode 自引用，libhwui 会直接 SIGSEGV（status=139）。
 */
val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * P2-6b: backdrop 图层只在 Activity 可见时存在。
 *
 * 每个 rememberLayerBackdrop 背后都是一块 GraphicsLayer（GPU 显存）。
 * 库本身没有释放接口（javap 核实：LayerBackdrop／DrawBackdropNode
 * 均无 release／dispose／close，只有 Compose 驱动的 onAttach／onDetach），
 * 但 rememberGraphicsLayer 是靠 GraphicsContextObserver（RememberObserver）
 * 持有图层，onForgotten／onAbandoned 时调 releaseGraphicsLayer——
 * 所以只要让 rememberLayerBackdrop 离开组合，图层就会被释放。
 *
 * 门控规则（[backdropActiveFor]）：生命周期 ≥ STARTED 时建背板；
 * onStop 落到 CREATED 时背板离组、图层释放；onStart 回到 STARTED
 * 时重建——窗口可见之前已重建好。
 * 用 STARTED 不用 RESUMED：多窗口下暂停但可见的 Activity（STARTED）
 * 仍要玻璃；只有真正不可见（onStop → CREATED）才释放。
 */
fun backdropActiveFor(state: Lifecycle.State): Boolean =
    state.isAtLeast(Lifecycle.State.STARTED)

/**
 * 背板是否该存在（纯函数，可单测）：可见且玻璃档位开启。
 * 档位＝无时 GlassSurface／底栏全走实色、无人采样背板，
 * 背板却仍全屏录制——白占一块全屏 GraphicsLayer＋每帧录制。
 */
fun backdropActiveFor(state: Lifecycle.State, glassEnabled: Boolean): Boolean =
    glassEnabled && backdropActiveFor(state)

/**
 * 生命周期门控的 LayerBackdrop：可见时返回背板，不可见时返回 null。
 * 下游（GlassSurface、LiquidPrismDock）本来就处理 null 背板
 * （退回实色面／不画底栏），所以停住时界面只是不渲染玻璃，
 * 恢复时背板重建、玻璃回来——可见期间外观一字不动。
 */
@Composable
fun rememberLifecycleGatedLayerBackdrop(glassEnabled: Boolean = true): LayerBackdrop? {
    val lifecycleOwner = LocalLifecycleOwner.current
    var lifecycleActive by remember(lifecycleOwner) {
        mutableStateOf(backdropActiveFor(lifecycleOwner.lifecycle.currentState))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            lifecycleActive = backdropActiveFor(lifecycleOwner.lifecycle.currentState)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return if (glassEnabled && lifecycleActive) rememberLayerBackdrop() else null
}

/**
 * 上游 prism_ui 的玻璃链，全项目唯一实现（2026-12-10 施工单 17：
 * 白圈全 app 去除，两道白描边 rim／hairline 已删，只留底色／模糊／
 * 折射／饱和）：
 *
 *   saturation(2.08 / 2.84) → blur → lens（边缘折射） → tint
 *
 * 对应 `prism_ui@cae9a435 lib/liquid_glass.dart` 的
 * `LiquidGlassStyle.regular / pill`，以及 `shaders/liquid_glass.frag` 里
 * `uOptics.y`（饱和）、`uOptics.x`（折射深度）、`uTint`（着色）。
 *
 * 采样的是 `drawBackdrop` 从 [backdrop] 里读到的**真实绘制结果**——
 * 滚动时行文字、图标会从玻璃内部穿过并随滚动位移，不是重画一层渐变。
 */
fun Modifier.flGlassChain(
    backdrop: Backdrop,
    shape: Shape,
    tint: Color,
    blurDp: Float,
    lensDp: Float,
    saturation: Float,
): Modifier = this
    .drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            // 饱和度：上游 uOptics.y（regular 深 2.2／浅 2.08 等双值，
            // 见 LiquidGlass GlassStyle）。Backdrop 的 colorControls
            // saturation 即同一灰度混回矩阵；vibrancy() 是固定 1.5 式、
            // 表达不了双值，故按值接 colorControls。
            if (saturation != 1f) colorControls(saturation = saturation)

            if (blurDp > 0f) blur(blurDp.dp.toPx())
            // 边缘折射（frag 里的 refraction 60 / bevel 20）：玻璃最像玻璃的那一层。
            if (lensDp > 0f) lens(lensDp.dp.toPx(), lensDp.dp.toPx())
        },
        highlight = { Highlight(alpha = 0f) },
        shadow = { Shadow.Default },
        onDrawSurface = { drawRect(tint) },
    )
