// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.ui.graphics.asComposeRenderEffect


import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot

/**
 * 真实内容折射（液体玻璃的 backdrop 采样）。
 *
 * 上游/prism_ui 用 Flutter 的 `BackdropFilter` 直接采样「面板背后已绘制的像素」。
 * Compose 没有等价的「读回下方像素」原语，可行做法是：
 * 把**背景子树**录进一张 [GraphicsLayer]（`GraphicsLayer.record`），玻璃面板再把这张
 * 图层按自己的位置裁剪、平移后画出来——面板读到的是背景真实的绘制结果，
 * 不再是「按预设参数重画一遍渐变」。
 *
 * 关键约束：被录制的子树 **不能包含玻璃面板自身**，否则录 → 画 → 录递归。
 * 所以 [PrismRefractionHost] 把页面拆成 `background`（被录制的底层，如壁纸/极光场/
 * 滚动内容）与 `content`（绘制在其上、包含玻璃面板的前景）两部分。
 */
class PrismRefractionState internal constructor() {
    internal var layer: GraphicsLayer? = null

    /** 背景图层左上角在 root 坐标系的偏移，用于把面板坐标换算到图层坐标。 */
    internal var hostOrigin: Offset = Offset.Zero

    /** 背景是否已录到内容；未录制时玻璃退回自绘极光场。 */
    val isReady: Boolean get() = layer != null
}

val LocalPrismRefraction = staticCompositionLocalOf<PrismRefractionState?> { null }

/**
 * 内容背板：整页内容（行、文字、底栏之下的东西）每帧被录进图层，
 * 玻璃面板采样这份**真实内容**而不是那块极光假背景
 * （2026-12-06：上游 的 liquid_glass.frag 采样的就是真实绘制结果，
 * 之前只采极光，模糊/折射作用在平滑渐变上等于没效果）。
 */
class PrismBackdropState internal constructor() {
    internal var layer: GraphicsLayer? = null
    internal var origin: Offset = Offset.Zero
}

val LocalPrismBackdrop = staticCompositionLocalOf<PrismBackdropState?> { null }

/**
 * 折射宿主：`background` 被录进图层并正常绘制，`content` 里的玻璃面板采样该图层。
 */
@Composable
fun PrismRefractionHost(
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = remember { PrismRefractionState() }
    val layer = rememberGraphicsLayer()
    state.layer = layer
    Box(
        modifier = modifier.onGloballyPositioned { state.hostOrigin = it.positionInRoot() },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithContent {
                    val target = layer
                    if (target != null) {
                        // 先录制背景，再照常绘制自己：玻璃面板拿到的就是这份像素。
                        target.record { this@drawWithContent.drawContent() }
                    }
                    drawContent()
                },
            content = background,
        )
        CompositionLocalProvider(LocalPrismRefraction provides state) {
            Box(Modifier.matchParentSize(), content = content)
        }
    }
}

/**
 * 把已录制的背景图层按「面板在 root 的位置」裁剪后画到当前绘制范围内。
 *
 * @param layer 背景图层
 * @param paneOrigin 玻璃面板左上角在 root 坐标系的偏移（`positionInRoot`）
 * @param cornerRadiusPx 面板圆角，用于裁剪成同样的圆角形状
 */
internal fun DrawScope.drawRefractedLayer(
    layer: GraphicsLayer,
    paneOrigin: Offset,
    cornerRadiusPx: Float,
    // 采样层直接画会是清晰的字形，压在面板上会和面板文字打架；
    // 先给图层挂一个真模糊再画（API 31+），弱设备退化为不模糊。
    blurRadiusPx: Float = 0f,
    saturation: Float = 1f,
) {
    val clip = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(cornerRadiusPx),
            ),
        )
    }
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.clipPath(clip)
        canvas.translate(-paneOrigin.x, -paneOrigin.y)
        val previous = layer.renderEffect
        if (blurRadiusPx > 0f && android.os.Build.VERSION.SDK_INT >= 31) {
            // 与 上游 的 ImageFilter 链同序：先提饱和（saturation 2.08/2.84），
            // 再 blur；只有模糊会变成灰糊，色带就丢了。
            runCatching {
                val saturate = android.graphics.RenderEffect.createColorFilterEffect(
                    android.graphics.ColorMatrixColorFilter(
                        android.graphics.ColorMatrix().apply { setSaturation(saturation) },
                    ),
                )
                val blurred = android.graphics.RenderEffect.createBlurEffect(
                    blurRadiusPx,
                    blurRadiusPx,
                    android.graphics.Shader.TileMode.CLAMP,
                )
                layer.renderEffect = android.graphics.RenderEffect
                    .createChainEffect(saturate, blurred)
                    .asComposeRenderEffect()
            }
        }
        drawLayer(layer)
        if (blurRadiusPx > 0f && android.os.Build.VERSION.SDK_INT >= 31) {
            runCatching { layer.renderEffect = previous }
        }
        canvas.restore()
    }
}

/**
 * 叠加在内容之上的面板（底栏）用它采样「内容图层」：
 * 图层由页面内容子树每帧录制，面板按下自己的位置裁剪采样，
 * 于是滚动时卡片与文字会真的从玻璃边缘流过（上游 的 backdrop 效果）。
 */
fun contentRefractionState(layer: GraphicsLayer?, origin: Offset): PrismRefractionState? {
    if (layer == null) return null
    return PrismRefractionState().also {
        it.layer = layer
        it.hostOrigin = origin
    }
}
