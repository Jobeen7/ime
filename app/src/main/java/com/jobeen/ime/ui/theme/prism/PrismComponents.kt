// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.ui.theme.prism

import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip

/**
 * prism_ui 组件在 Compose 里的对应物：分组头、玻璃分组卡、列表行、
 * iOS 风格开关、玻璃按钮与标题区。
 *
 * 交互约定沿用 上游：整行可点（行内不留独立点击热区）、按下时整行轻微
 * 下沉（prism 的 ElasticPress）、导航行尾随 16dp ›、开关行尾随 iOS 开关。
 */

/**
 * 分组头：组名＋可选字形，footnote 13/18 半粗、次级文字色，
 * 不做全大写。卡内组头（SettingsGroup）不走本组件，内联 headline
 * 17 形态，见 ScreenComponent.SettingsGroup。
 */
@Composable
fun PrismSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = prismColors
    Row(
        modifier = modifier
            .fillMaxWidth()
            // 左侧多缩 8dp：与卡片内文字（24dp）对齐，组标题不贴卡片外沿。
            .padding(
                start = PrismMetrics.sectionHeaderStartInset,
                top = PrismMetrics.listSectionGap,
                bottom = PrismMetrics.listHeaderGap,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.secondaryLabel,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = prismType.footnote,
            fontWeight = FontWeight.SemiBold,
            color = colors.secondaryLabel,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

/** 玻璃分组卡：一组行装一张 22dp 圆角的液态玻璃面板。 */
@Composable
fun PrismCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = PrismCorner.listGroup,
    style: GlassStyle? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = prismColors.isDark
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = cornerRadius,
        style = style ?: GlassStyle.regular(dark),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            content = content,
        )
    }
}

/**
 * 行间发丝分隔线（唯一实现，GroupDivider／PrismHairline 都委托到此）：
 * 0.5dp、separator 色。[startInset] 相对所在内容列左缘：默认 24dp
 * （裸行自带横向 24dp 时与行文字齐）；卡内内容列已含卡的 24dp 时
 * 传 0（无图标行）／40dp（图标行：24 图标槽＋16 间距，与文字齐）。
 */
@Composable
fun PrismRowDivider(
    startInset: Dp = PrismMetrics.listRowHorizontalPadding,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(0.5.dp)
            .background(prismColors.separator),
    )
}

/**
 * 列表行：字形＋标题＋可选副标题＋尾随内容（默认 ›）。
 * 单行纵向 15.5dp、双行 8dp，最小高 50dp；整行可点。
 */
@Composable
fun PrismRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = onClick != null,
    titleColor: Color = prismColors.label,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    // 行内左右留白：默认 24dp；放在 GroupCard 内时传 0（卡已提供 24dp）。
    horizontalPadding: Dp = PrismMetrics.listRowHorizontalPadding,
    // 副标题行数上限：默认不限行，长说明不被省略号截成半句话；
    // 要截断的调用方显式传行数。
    subtitleMaxLines: Int = Int.MAX_VALUE,
) {
    val colors = prismColors
    // 不可点/禁用行不建交互源与动画状态：长列表里每行一份的开销
    // 只该由真能按的行承担。
    val clickable = onClick != null && enabled
    val interaction = if (clickable) remember { MutableInteractionSource() } else null
    val pressed = interaction?.collectIsPressedAsState()?.value ?: false
    // 按压缩放全家统一 0.96／150ms／EaseOutCubic。
    val pressScale = if (clickable) {
        animateFloatAsState(
            targetValue = if (pressed) 0.96f else 1f,
            animationSpec = tween(
                durationMillis = 150,
                easing = PrismMotion.EaseOutCubic,
            ),
            label = "prism-row-press",
        ).value
    } else {
        1f
    }
    val vertical = if (subtitle == null) {
        PrismMetrics.listRowVerticalPadding
    } else {
        PrismMetrics.listTwoLineRowVerticalPadding
    }
    Row(
        modifier = modifier
            .heightIn(min = PrismMetrics.listRowMinHeight)
            .scale(pressScale)
            .then(
                if (onClick != null && enabled && interaction != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = horizontalPadding, vertical = vertical)
            .alpha(if (enabled) 1f else 0.4f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier.width(PrismMetrics.listLeadingSlotWidth),
                contentAlignment = Alignment.CenterStart,
            ) {
                leading()
            }
            Spacer(Modifier.width(PrismMetrics.listLeadingTitleGap))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = prismType.callout,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.footnote,
                    color = colors.secondaryLabel,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        } else if (showChevron) {
            Spacer(Modifier.width(8.dp))
            PrismChevron()
        }
    }
}

/** 行尾折线几何：16dp 画布，dx 4、dy 6、线宽 1.8（顶栏 20dp 几何等比缩）。 */
internal val RowChevronGeometry = ChevronGeometry(dx = 4f, dy = 6f, stroke = 1.8f)

/** 尾随箭头：16dp 自绘 ›（单条圆角折线），三级文字色，不抢标题。 */
@Composable
fun PrismChevron(
    modifier: Modifier = Modifier,
    tint: Color = prismColors.tertiaryLabel,
    size: Dp = 16.dp,
) {
    Canvas(modifier.size(size)) {
        drawSegments(
            segments = listOf(
                chevronPoints(
                    ChevronDirection.Right,
                    RowChevronGeometry.dx,
                    RowChevronGeometry.dy,
                ),
            ),
            strokeDp = RowChevronGeometry.stroke,
            color = tint,
        )
    }
}

/**
 * 上下移动箭头：自绘带杆箭头（杆＋左右头，圆端＋圆角），不用 Material
 * 的 ArrowUpward／ArrowDownward（尖角字形）。20dp 几何，按 size 等比缩放。
 */
@Composable
fun PrismStrokeArrow(
    direction: ArrowDirection,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        modifier.semantics { this.contentDescription = contentDescription }
    } else {
        modifier
    }
    Canvas(semanticsModifier.size(size)) {
        val scale = size.value / 20f
        drawSegments(
            segments = strokeArrowSegments(direction),
            strokeDp = 2f * scale,
            color = tint,
            scale = scale,
        )
    }
}

/** iOS 风格开关：51×31 轨道、27 圆角按钮，开＝强调色。 */
@Composable
fun PrismSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary
    val trackWidth = 51.dp
    val trackHeight = 31.dp
    val knob = 27.dp
    // 旋钮位移用无回弹弹簧：阻尼比 1.0（原 0.78 欠阻尼，旋钮会冲过终点再回摆）。
    // 刚度保持 StiffnessMedium。
    // G-RM：减弱动效时旋钮直接到位，不滑（位移只在无偏好时出现）；轨道变色
    // 是颜色过渡，本就保留。
    val offset by animateDpAsState(
        targetValue = if (checked) trackWidth - knob - 2.dp else 2.dp,
        animationSpec = if (PrismMotion.isReducedMotion()) {
            snap()
        } else {
            spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
        },
        label = "prism-switch-offset",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            accent
        } else if (colors.isDark) {
            Color(0xFF3A4442)
        } else {
            Color(0xFFD3DBD9)
        },
        // 颜色变化不用默认缓动：显式 EaseOutCubic，与行按压同一条曲线。
        animationSpec = tween(durationMillis = 180, easing = PrismMotion.EaseOutCubic),
        label = "prism-switch-track",
    )
    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .background(trackColor, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(start = offset)
                .size(knob),
        ) {
            Canvas(Modifier.size(knob)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, Color(0xFFF2F5F4)),
                        center = Offset(size.width * 0.35f, size.height * 0.3f),
                        radius = size.width * 0.8f,
                    ),
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.10f),
                    radius = size.width / 2f - 0.5f,
                    style = Stroke(width = 1f),
                )
            }
        }
    }
}

/** 玻璃胶囊按钮：次要动作用，按下轻微内缩。 */
@Composable
fun PrismPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(durationMillis = 150, easing = PrismMotion.EaseOutCubic),
        label = "prism-pill-press",
    )
    GlassSurface(
        modifier = modifier
            .widthIn(min = 64.dp)
            .height(34.dp)
            .scale(scale)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        cornerRadius = 17.dp,
        style = GlassStyle.pill(colors.isDark),
    ) {
        Box(
            Modifier.fillMaxWidth().height(34.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = prismType.subheadline,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.primary else colors.tertiaryLabel,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/** 顶栏圆形钮的视觉直径（真圆）与最小可点区（Material 48dp 下限）。 */
internal val TopBarButtonVisualSize = 38.dp
internal val TopBarButtonHitSize = 48.dp

/**
 * 返回箭头自绘几何（dp，相对圆心）：点(-dx, 0)，两端(+dx, ±dy)，线宽 stroke。
 *
 * 不用 Material 现成图标的原因（路径实测，2026-12-10）：
 * - KeyboardArrowLeft 是带杆箭头「←」，不是基准图的「‹」折线；且字形视觉
 *   重心偏左（箭头在左、细杆在右），放正中看还是偏左——正是他截图里
 *   “箭头位置不对，不是居中”的样子。
 * - ArrowBackIos 是 iOS 式折线，但 classic 路径包围盒 x 0..11.67（中心 5.84，
 *   相对 24 视口偏左 6.16），天生左偏，比 KeyboardArrowLeft 更歪。
 * 自绘单条折线（Path＋StrokeJoin.Round，顶点圆润）：包围盒（含圆头帽）
 * x ±(dx+stroke/2)、y ±(dy+stroke/2)，中心恒为圆心（见 [chevronBounds]
 * 单测），不依赖任何字形。
 */
internal data class ChevronGeometry(val dx: Float, val dy: Float, val stroke: Float)

/** 返回箭头自绘值：点(-4.5, 0)，端(4.5, ±6.5)，线宽 2dp。 */
internal val TopBarChevronGeometry = ChevronGeometry(dx = 4.5f, dy = 6.5f, stroke = 2f)

/** 自绘箭头的包围盒（相对圆心，dp）：中心恒为 (0, 0)，即箭头恒居中。 */
internal fun chevronBounds(g: ChevronGeometry): Rect {
    val hx = g.dx + g.stroke / 2f
    val hy = g.dy + g.stroke / 2f
    return Rect(-hx, -hy, hx, hy)
}

/** 折线箭头方向：返回“<”向左，设置行“>”向右。 */
enum class ChevronDirection { Left, Right }

/**
 * 折线箭头三点（相对圆心，dp）：一条折线，圆端＋圆角一次画完——
 * 两笔直线只在顶点相接，顶点是尖的；单条 Path 配 StrokeJoin.Round，
 * 顶点才是圆的。Right：(-dx,-dy)→(dx,0)→(-dx,dy)；
 * Left：(dx,-dy)→(-dx,0)→(dx,dy)。
 */
internal fun chevronPoints(direction: ChevronDirection, dx: Float, dy: Float): List<Offset> =
    when (direction) {
        ChevronDirection.Right -> listOf(Offset(-dx, -dy), Offset(dx, 0f), Offset(-dx, dy))
        ChevronDirection.Left -> listOf(Offset(dx, -dy), Offset(-dx, 0f), Offset(dx, dy))
    }

/** 上下移动箭头方向。 */
enum class ArrowDirection { Up, Down }

/**
 * 带杆箭头两段（相对圆心，dp，20dp 画布）：杆＋左右头共用顶点；
 * 画成一条 Path 里的两段，StrokeJoin.Round 让杆与头的夹角圆润。
 * Up：杆 (0,7)→(0,-7)，头 (0,-7)→(±5,-2)；Down 为上下镜像。
 */
internal fun strokeArrowSegments(direction: ArrowDirection): List<List<Offset>> {
    val s = if (direction == ArrowDirection.Up) 1f else -1f
    return listOf(
        listOf(Offset(0f, 7f * s), Offset(0f, -7f * s), Offset(-5f, -2f * s)),
        listOf(Offset(0f, -7f * s), Offset(5f, -2f * s)),
    )
}

/** 带杆箭头包围盒（相对圆心，dp，含圆头帽）：中心恒为 (0, 0)。 */
internal fun strokeArrowBounds(direction: ArrowDirection): Rect {
    val pts = strokeArrowSegments(direction).flatten()
    val half = 1f // 线宽 2dp 的一半（圆头帽）
    return Rect(
        pts.minOf { it.x } - half,
        pts.minOf { it.y } - half,
        pts.maxOf { it.x } + half,
        pts.maxOf { it.y } + half,
    )
}

/**
 * 在画布中心画折线段（dp 坐标 → px，圆端＋圆角；scale 按画布相对
 * 20dp 等比缩放点位，线宽由调用方先行缩放）。
 */
private fun DrawScope.drawSegments(
    segments: List<List<Offset>>,
    strokeDp: Float,
    color: Color,
    scale: Float = 1f,
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val unit = scale.dp.toPx()
    val path = Path()
    for (segment in segments) {
        for ((i, p) in segment.withIndex()) {
            val px = Offset(cx + p.x * unit, cy + p.y * unit)
            if (i == 0) path.moveTo(px.x, px.y) else path.lineTo(px.x, px.y)
        }
    }
    drawPath(
        path,
        color,
        style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/**
 * 顶栏圆形钮共用芯：外层 48dp 可点区（居中）＋内层 38dp 玻璃真圆。
 *
 * 旧实现是 GlassSurface 上 `.sizeIn(min 48).size(38)`：Compose 约束取交集后
 * 实际量出 48×48，圆角 19dp 落在方块上成圆角方块——注释写的“视觉圆仍 38dp”
 * 是错的，他 2026-12-10 真机截图为证（子页两钮皆为圆角方块，主页因 34dp
 * 圆环把 max 压到 34 才量出 38dp 真圆，两页大小不一正是“没有统一”的根子）。
 * 另：旧内层图标盒是 48×38 且贴顶放，图标中心比钮中心高 5dp。
 * 这里视觉与可点彻底分开：外 Box 定死 48dp 管点击＋按压缩放，内
 * GlassSurface 定死 38dp（圆角 19dp＝半边，即真圆），图标盒 38×38 正中。
 */
@Composable
private fun PrismCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 按压缩放与行/按钮统一：0.96／150ms／EaseOutCubic。
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 150, easing = PrismMotion.EaseOutCubic),
        label = "prism-icon-press",
    )
    Box(
        modifier = modifier
            .size(TopBarButtonHitSize)
            .scale(scale)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier.size(TopBarButtonVisualSize),
            cornerRadius = TopBarButtonVisualSize / 2,
            style = GlassStyle.pill(colors.isDark),
        ) {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}

/** 圆形玻璃图标按钮（顶栏页面动作）。enabled = false 时淡化且不响应点击。 */
@Composable
fun PrismIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = prismColors.label,
) {
    PrismCircleButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 顶栏返回钮：与 [PrismIconButton] 同一 38dp 玻璃真圆，图标是自绘居中 “<”。
 * 不用 KeyboardArrowLeft／ArrowBackIos（见 [TopBarChevronGeometry] 的
 * 路径实测，两者都偏）。读屏标签由外层 semantics 给（Canvas 自身无标签）。
 */
@Composable
fun PrismBackButton(
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val label = prismColors.label
    PrismCircleButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentDescription = contentDescription,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val g = TopBarChevronGeometry
            drawSegments(
                segments = listOf(
                    chevronPoints(ChevronDirection.Left, g.dx, g.dy),
                ),
                strokeDp = g.stroke,
                color = label,
            )
        }
    }
}

/**
 * 横三点自绘几何（dp，相对圆心）：三圆心等距排布、半径一致，
 * 包围盒中心恒为圆心（见 [moreDotsBounds] 单测）。
 * 不用 Material MoreHoriz：filled／outlined 两版在各页混用（主页 outlined、
 * 子页 filled），粗细不一；自绘与返回箭头同一口径，全 app 一套。
 */
internal val MoreDotCentersX = listOf(-7f, 0f, 7f)
internal const val MoreDotDiameter = 4.5f

internal fun moreDotsCenters(): List<Offset> =
    MoreDotCentersX.map { Offset(it, 0f) }

/** 横三点包围盒（相对圆心，dp）：x ±9.25、y ±2.25，中心恒为圆心。 */
internal fun moreDotsBounds(): Rect {
    val r = MoreDotDiameter / 2f
    return Rect(MoreDotCentersX.first() - r, -r, MoreDotCentersX.last() + r, r)
}

/** 自绘横三点（20dp 画布）：顶栏菜单钮与卡片右上菜单徽共用同一几何。 */
@Composable
fun PrismMoreDots(
    modifier: Modifier = Modifier,
    tint: Color = prismColors.label,
    size: Dp = 20.dp,
) {
    Canvas(modifier.size(size)) {
        val unit = (size.value / 20f).dp.toPx()
        for (x in MoreDotCentersX) {
            drawCircle(
                color = tint,
                radius = MoreDotDiameter / 2f * unit,
                center = Offset(this.size.width / 2f + x * unit, this.size.height / 2f),
            )
        }
    }
}

/**
 * 顶栏右上「…」钮：与 [PrismBackButton] 同一 38dp 玻璃真圆，
 * 图标是自绘居中横三点，色取 prismColors.label（Jime 自有配色）。
 * 点按后菜单从此圆位置形变长出（见 PrismGlassMenu 的形变偏移）。
 */
@Composable
fun PrismMoreButton(
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PrismCircleButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentDescription = contentDescription,
    ) {
        PrismMoreDots()
    }
}

/**
 * 圆形玻璃上下移钮：同芯 38dp 玻璃圆＋自绘圆润带杆箭头
 * （[PrismStrokeArrow]），替代尖角的 ArrowUpward／ArrowDownward。
 */
@Composable
fun PrismArrowButton(
    direction: ArrowDirection,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PrismCircleButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentDescription = contentDescription,
    ) {
        PrismStrokeArrow(direction = direction, tint = prismColors.label)
    }
}

/** 底部坞的一项：图标 + 标签。 */
data class PrismDockItem(
    val icon: ImageVector,
    val label: String,
)


/**
 * 列表型玻璃卡：替代设置子页里内层的 Material3 [androidx.compose.material3.Card]。
 * 原来 Card 用的是 `LocalMonetCardColor` 这种实色，压在极光底上是一块不透明的板；
 * 换成 GlassSurface 的 regular 档后，与底栏、主页卡片同一套 tint／rim／发丝线。
 */
@Composable
fun GlassListCard(
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = PrismCorner.listGroup,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    GlassSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        style = GlassStyle.regular(prismColors.isDark),
    ) {
        // 与 PrismCard 一致的卡内纵向 6dp：调用方内层自带 12dp 时合计 18dp，
        // 仅对话框分组卡上下各多 6dp，无重叠风险。
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            content = content,
        )
    }
}

/**
 * 统一文本输入框（2026-12-06）：替换全应用 30 处 Material `OutlinedTextField`。
 *
 * 为什么要包一层而不是继续用默认样式：Material3 的 OutlinedTextField 默认
 * 用 `surfaceContainerHighest` 填充 + `outline` 描边，在这套玻璃/极光主题里
 * 是唯一一块「实心灰底 + 硬描边」的控件，一眼就能看出是没改造过的旧控件。
 * 这里把填充改成正文色的 4%–6% 覆盖（透出背后的极光与玻璃），描边换成
 * `prismColors.separator` 发丝线，聚焦/错误态才用强调色与错误色。
 *
 * 参数面与 `OutlinedTextField` 的常用子集一致，调用点可以原样传参。
 */
@Composable
fun PrismTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions =
        androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions =
        androidx.compose.foundation.text.KeyboardActions.Default,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    shape: androidx.compose.ui.graphics.Shape =
        androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    trailingIcon: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
) {
    val colors = prismColors
    // 标签置于框上方，不用 Material 浮动标签：浮动标签压在边框上，
    // 玻璃透明填充没有实底遮住边框线，真机上标签错位压线。
    Column(modifier = modifier) {
        if (label != null) {
            ProvideTextStyle(prismType.footnote) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalContentColor provides colors.secondaryLabel,
                ) { label() }
            }
            Spacer(Modifier.height(6.dp))
        }
        androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        readOnly = readOnly,
        label = null,
        placeholder = placeholder,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = if (singleLine) 1 else maxLines,
        shape = shape,
        trailingIcon = trailingIcon,
        leadingIcon = leadingIcon,
        textStyle = prismType.body,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.label.copy(alpha = 0.06f),
            unfocusedContainerColor = colors.label.copy(alpha = 0.04f),
            disabledContainerColor = colors.label.copy(alpha = 0.02f),
            errorContainerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.06f),
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = colors.separator,
            disabledBorderColor = colors.separator,
            errorBorderColor = MaterialTheme.colorScheme.error,
            cursorColor = MaterialTheme.colorScheme.primary,
            focusedTextColor = colors.label,
            unfocusedTextColor = colors.label,
            disabledTextColor = colors.tertiaryLabel,
            focusedLabelColor = MaterialTheme.colorScheme.primary,
            unfocusedLabelColor = colors.secondaryLabel,
            errorLabelColor = MaterialTheme.colorScheme.error,
            focusedPlaceholderColor = colors.tertiaryLabel,
            unfocusedPlaceholderColor = colors.tertiaryLabel,
            focusedSupportingTextColor = colors.secondaryLabel,
            unfocusedSupportingTextColor = colors.secondaryLabel,
            errorSupportingTextColor = MaterialTheme.colorScheme.error,
        ),
        )
    }
}

/**
 * 统一单选圆点：替换 Material `RadioButton`（选中用强调色实心 + onPrimary 心）。
 * 触区 48dp（minimumInteractiveComponentSize），视觉 20dp、心 8dp、未选边 1.5dp。
 */
@Composable
fun PrismRadio(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(24.dp)
            .clip(CircleShape)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    if (selected) accent else androidx.compose.ui.graphics.Color.Transparent,
                )
                .then(
                    if (selected) Modifier else Modifier.border(
                        1.5.dp,
                        prismColors.tertiaryLabel,
                        CircleShape,
                    ),
                ),
        )
        if (selected) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onPrimary),
            )
        }
    }
}

/** 发丝分割线：委托 [PrismRowDivider]（唯一实现），默认 inset 0。 */
@Composable
fun PrismHairline(modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    PrismRowDivider(startInset = startInset, modifier = modifier)
}

/**
 * 统一滑块（2026-12-06）：替换 Material `Slider`。
 * Material 的拇指带 20dp 光晕，压在这套玻璃卡上像贴了个圆点贴纸；
 * 这里用 iOS 的「4dp 轨道 + 22dp 白色拇指」。
 */
@Composable
fun PrismSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0,
) {
    val accent = MaterialTheme.colorScheme.primary
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val frac = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    // P11：拇指落点用无回弹弹簧过渡，但只对非拖动的值变化（点按轨道跳值）
    // 生效；拖动中直接跟手（shownFrac 取 frac），拖动结束时拇指已由 commit
    // 里的 snapTo 同步到手指位置，不会跳回。thumbAnim 只在非拖动时追值。
    val thumbAnim = remember { Animatable(frac) }
    var dragging by remember { mutableStateOf(false) }
    val thumbScope = rememberCoroutineScope()
    val latestFrac = rememberUpdatedState(frac)
    LaunchedEffect(frac, dragging) {
        if (!dragging && thumbAnim.value != frac) {
            thumbAnim.animateTo(
                frac,
                spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium),
            )
        }
    }
    val shownFrac = if (dragging) frac else thumbAnim.value
    BoxWithConstraints(
        modifier = modifier.height(28.dp),
    ) {
        val trackWidth = maxWidth
        val trackPx = with(androidx.compose.ui.platform.LocalDensity.current) {
            trackWidth.toPx()
        }.coerceAtLeast(1f)
        val thumb = 22.dp
        fun commit(x: Float) {
            val f = (x / trackPx).coerceIn(0f, 1f)
            var v = valueRange.start + f * span
            if (steps > 0) {
                val stepValue = span / (steps + 1)
                v = valueRange.start + (Math.round((v - valueRange.start) / stepValue)) * stepValue
            }
            onValueChange(v.coerceIn(valueRange.start, valueRange.endInclusive))
            // 拖动中把拇指动画值同步到手指位置，松手时不跳回旧值。
            if (dragging) {
                thumbScope.launch { thumbAnim.snapTo(f) }
            }
        }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(prismColors.label.copy(alpha = 0.16f)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth(shownFrac)
                .height(4.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (trackWidth - thumb) * shownFrac)
                .size(thumb)
                .clip(CircleShape)
                .background(androidx.compose.ui.graphics.Color.White),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(valueRange, steps) {
                    detectTapGestures { commit(it.x) }
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            thumbScope.launch { thumbAnim.snapTo(latestFrac.value) }
                        },
                        onDragCancel = {
                            dragging = false
                            thumbScope.launch { thumbAnim.snapTo(latestFrac.value) }
                        },
                        onHorizontalDrag = { change, _ -> commit(change.position.x) },
                    )
                },
        )
    }
}

/**
 * 通栏按钮（2026-12-06）：替换启动向导里剩下的 Material `Button`。
 *
 * primary = true  → 强调色实心（主行动，如「进入设置」）；
 * primary = false → 玻璃面 + 描边（次行动，如「前往设置」「选择输入法」）。
 * 高度、圆角、按压缩放与 PrismPillButton 同一套手感，只是横向铺满。
 */
@Composable
fun PrismWideButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    contentColor: androidx.compose.ui.graphics.Color? = null,
    height: Dp = 48.dp,
    /** 前置图标（「+ 新增」这类动作）：与文字同一颜色。 */
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 150, easing = PrismMotion.EaseOutCubic),
        label = "prism-wide-press",
    )
    val shape = RoundedCornerShape(14.dp)
    val fg = contentColor ?: if (primary) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.primary
    }
    if (primary) {
        Box(
            modifier = modifier
                .height(height)
                .scale(scale)
                .alpha(if (enabled) 1f else 0.45f)
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = prismType.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                )
            }
        }
    } else {
        GlassSurface(
            modifier = modifier
                .height(height)
                .scale(scale)
                .alpha(if (enabled) 1f else 0.45f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                ),
            cornerRadius = 14.dp,
            style = GlassStyle.regular(colors.isDark),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = text,
                        style = prismType.headline,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                    )
                }
            }
        }
    }
}

/** 纯文字按钮（如启动向导的「跳过」）：无底、次级文字色、44dp 热区。 */
@Composable
fun PrismTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** 对话框里的「取消／删除」等：不传则用次级文字色。 */
    contentColor: androidx.compose.ui.graphics.Color? = null,
    /** 前置图标（「＋ 新增服务商」这类）。 */
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    /** 下划线：表示「这里可以点」（AI 页的服务商名按钮）。 */
    underline: Boolean = false,
) {
    val fg = contentColor ?: prismColors.secondaryLabel
    Box(
        modifier = modifier
            .height(44.dp)
            // 不给横向内边距：卡内「新增服务商」「重置指令模板」这类动作要跟
            // 上面那些 24dp 缩进的行文字**左边缘对齐**，多 8dp 就会明显往外顶
            // （用户截图圈出「文字位置错位」）。相邻两个文字按钮之间的间距
            // 由调用方用 Spacer 自己给（AI 页「服务商名 + 运行」）。
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = prismType.subheadline,
                color = fg,
                maxLines = 1,
                textDecoration = if (underline) {
                    androidx.compose.ui.text.style.TextDecoration.Underline
                } else {
                    null
                },
            )
        }
    }
}

/**
 * 小号胶囊按钮（2026-12-06）：替换行内 trailing 位上的 Material `Button`／
 * `OutlinedButton`（「选择音频」「清除」「检查更新」这类）。
 *
 * [selected] = true 时用强调色实心（分段选择的当前项），否则玻璃面 + 描边。
 * 高度 32dp、字号 13sp，与 Material 的 contentPadding(12,4) 视觉体量对齐，
 * 换进原来那行不会把行高撑开。
 */
@Composable
fun PrismSmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    contentColor: androidx.compose.ui.graphics.Color? = null,
    /** 前置图标（「＋ 新增」这类）。 */
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val colors = prismColors
    val shape = RoundedCornerShape(10.dp)
    val fg = contentColor ?: if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.primary
    }
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .height(32.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = text,
                style = prismType.footnote,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1,
            )
        }
    }
    // m9：命中区 48dp 下限——外层 48dp 可点盒、内层 32dp 视觉胶囊
    // （视觉胶囊仍 32dp 高、居中；行高 50dp 起，48dp 命中盒不撑行）。
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.primary),
            ) { body() }
        } else {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(colors.label.copy(alpha = 0.08f))
                    .border(0.5.dp, colors.separator, shape),
            ) { body() }
        }
    }
}

/** 背景深浅单一判定：亮度阈值 0.35。 */
fun Color.isDarkBackground(): Boolean =
    0.2126f * red + 0.7152f * green + 0.0722f * blue < 0.35f

/** 三级标签色。 */
internal val tertiaryLabelColor: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)

/** 发丝线色：正文色 12%。 */
internal val separatorColor: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)

/**
 * 统一筛选胶囊（32dp 高）：选中＝强调色 16% 底 + 强调色字 + 强调色边，
 * 未选＝透明 + 发丝边。
 */
@Composable
fun PrismChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
            .border(if (selected) 1.dp else 0.5.dp, if (selected) accent else separatorColor, CircleShape)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalContentColor provides if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge) { label() }
        }
    }
}

/**
 * 统一复选框：替换 Material `Checkbox`（选中＝强调色圆角实心 + onPrimary 勾）。
 * 方块 20dp、圆角 6dp、未选边 1.5dp、禁用 alpha 0.38。
 * `onCheckedChange = null` 与 Material 同义：整行处理点按，方块自身不响应。
 */
@Composable
fun PrismCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = MaterialTheme.colorScheme.primary
    val box = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.38f)
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.toggleable(
                        value = checked,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(20.dp)
                .clip(box)
                .background(if (checked) accent else Color.Transparent)
                .then(
                    if (checked) Modifier
                    else Modifier.border(1.5.dp, tertiaryLabelColor, box),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                val checkColor = MaterialTheme.colorScheme.onPrimary
                Canvas(Modifier.size(12.dp)) {
                    val w = size.width
                    val h = size.height
                    drawLine(
                        color = checkColor,
                        start = Offset(w * 0.12f, h * 0.55f),
                        end = Offset(w * 0.42f, h * 0.84f),
                        strokeWidth = w * 0.16f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = checkColor,
                        start = Offset(w * 0.42f, h * 0.84f),
                        end = Offset(w * 0.90f, h * 0.18f),
                        strokeWidth = w * 0.16f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
