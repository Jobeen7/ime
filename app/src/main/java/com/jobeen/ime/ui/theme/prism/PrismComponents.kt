// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.compositeOver
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp

/**
 * prism_ui 组件在 Compose 里的对应物：分组头、玻璃分组卡、列表行、
 * iOS 风格开关、玻璃按钮与标题区。
 *
 * 交互约定沿用 上游：整行可点（行内不留独立点击热区）、按下时整行轻微
 * 下沉（prism 的 ElasticPress）、导航行尾随 18dp ›、开关行尾随 iOS 开关。
 */

/** 分组头：组名＋可选字形，13/18 半粗、次要文字色，不做全大写。 */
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
                start = 8.dp,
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
        // 组标题：截图（文件页「文件与传输 / 数据管理」）里字号略小于行标题、
        // 半粗、次级色；prism 的 headline 17 会与行标题同大，这里取 15 保持层级。
        Text(
            text = title,
            style = prismType.subheadline.copy(fontSize = 13.sp),
            fontWeight = FontWeight.SemiBold,
            color = colors.secondaryLabel,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

/** 玻璃分组卡：一组行装一张 26dp 圆角的液态玻璃面板。 */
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

/** 行间发丝分隔线：自 16dp 起向右延伸，与 iOS inset grouped 一致。 */
@Composable
fun PrismRowDivider(startInset: Dp = PrismMetrics.listRowHorizontalPadding) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(0.5.dp)
            .background(prismColors.separator),
    )
}

/**
 * 列表行：字形＋标题＋可选副标题＋尾随内容（默认 ›）。
 * 单行纵向 15.5dp、双行 10dp，最小高 44dp；整行可点。
 */
/** GroupCard 内部为 true 时，行自己画一张 26dp 玻璃卡（对齐参考图的逐行卡片）。 */
val LocalPrismRowCard = androidx.compose.runtime.compositionLocalOf { false }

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
    // 行内左右留白：默认取 16dp（与卡片内边距一致），修正图标/文字贴边。
    horizontalPadding: Dp = PrismMetrics.listRowHorizontalPadding,
    // 副标题行数上限：默认 1（iOS 列表常态），长说明（如符号栏的两个开关）
    // 传 2–3 行，避免被省略号截断成半句话。
    subtitleMaxLines: Int = 1,
    // 行间分隔线：默认不画（玻璃设计行间无分隔线）；调用方显式传 true 才画，
    // 用玻璃的 PrismRowDivider（0.5dp 分隔色、自 16dp 起），按压时隐藏。
    showDivider: Boolean = false,
    // 纵向留白覆盖：默认 null＝按单／双行取玻璃标准值；调用方传值时以此为准。
    verticalPadding: Dp? = null,
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 上游 popup.dart:75 / 138-141：按压回缩 200ms 走 easeOut，不是弹簧。
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = tween(
            durationMillis = PrismMotion.PopupShrinkMs,
            easing = PrismMotion.EaseOutCubic,
        ),
        label = "prism-row-press",
    )
    val vertical = verticalPadding ?: if (subtitle == null) {
        PrismMetrics.listRowVerticalPadding
    } else {
        PrismMetrics.listTwoLineRowVerticalPadding
    }
    val asCard = LocalPrismRowCard.current
    val rowModifier = if (asCard) {
        Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(26.dp))
    } else {
        Modifier
    }
    val row: @Composable () -> Unit = {
    Row(
        modifier = modifier
            .then(rowModifier)
            .heightIn(min = PrismMetrics.listRowMinHeight)
            .scale(pressScale)
            .then(
                if (onClick != null && enabled) {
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
                style = prismType.body,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.subheadline,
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
    Column(modifier = Modifier.fillMaxWidth()) {
        if (asCard) {
            GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 26.dp) { androidx.compose.foundation.layout.Column { row() } }
        } else {
            row()
        }
        if (showDivider && !pressed) {
            PrismRowDivider()
        }
    }

}

/** 尾随箭头：18dp ›，次级文字色，不抢标题。 */
@Composable
fun PrismChevron(modifier: Modifier = Modifier, tint: Color = prismColors.tertiaryLabel) {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(18.dp),
    )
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
    val offset by animateDpAsState(
        targetValue = if (checked) trackWidth - knob - 2.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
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
        animationSpec = tween(180),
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
        Canvas(Modifier.size(trackWidth, trackHeight)) {
            drawRoundRect(
                color = Color.White.copy(alpha = if (colors.isDark) 0.10f else 0.55f),
                topLeft = Offset(0.5f, 0.5f),
                size = Size(size.width - 1f, size.height - 1f),
                cornerRadius = CornerRadius(size.height / 2f),
                style = Stroke(width = 1f),
            )
        }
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

/** 圆形玻璃图标按钮（顶栏返回、页面动作）。enabled = false 时淡化且不响应点击。 */
@Composable
fun PrismIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        label = "prism-icon-press",
    )
    GlassSurface(
        modifier = modifier
            .size(38.dp)
            .scale(scale)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        cornerRadius = 19.dp,
        style = GlassStyle.pill(colors.isDark),
    ) {
        Box(
            Modifier.fillMaxWidth().height(38.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = colors.label,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 页标题区：prism pageTitle（24/30 半粗）＋可选副标题。 */
@Composable
fun PrismPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val colors = prismColors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = PrismMetrics.appBarContentGap),
    ) {
        Text(
            text = title,
            style = prismType.pageTitle,
            color = colors.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = prismType.subheadline,
                color = colors.secondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 组尾脚注：13/18 三级文字色，与 prism 的 ListFooter 同构。 */
@Composable
fun PrismFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = prismType.footnote,
        color = prismColors.tertiaryLabel,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = PrismMetrics.listRowHorizontalPadding,
                end = PrismMetrics.listRowHorizontalPadding,
                top = 8.dp,
            ),
    )
}

/** 底部坞的一项：图标 + 标签。 */
data class PrismDockItem(
    val icon: ImageVector,
    val label: String,
)

/**
 * 底部悬浮玻璃坞（截图里的五标签栏）。
 *
 * 容器＝整条 30dp 圆角液态玻璃胶囊；选中项＝主题色 16% 胶囊高亮 + 图标与
 * 标签转主题色，未选中＝次级色。**纯表现组件**：只负责画与回调，
 * 不决定路由，接入导航时由调用方传入 selectedIndex 与 onSelect。
 */
@Composable
fun PrismDock(
    items: List<PrismDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    style: GlassStyle = GlassStyle.chrome(prismColors.isDark),
    contentLayer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    contentOrigin: androidx.compose.ui.geometry.Offset = androidx.compose.ui.geometry.Offset.Zero,
    // Kyant0 Backdrop 库的背板：底栏用它 drawBackdrop 采样页面内容。
    glassBackdrop: com.kyant.backdrop.Backdrop? = null,
) {
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary
    // 底栏永远画在页面内容之上，所以可以安全地采样「内容图层」：
    // 列表滚动时，行会从底栏边缘的折射里真实经过。
    val contentState = androidx.compose.runtime.remember(contentLayer, contentOrigin) {
        contentRefractionState(contentLayer, contentOrigin)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalPrismRefraction provides (contentState ?: LocalPrismRefraction.current),
        LocalGlassBackdrop provides glassBackdrop,
    ) {
    GlassSurface(
        modifier = modifier,
        cornerRadius = 30.dp,
        // 采样真实内容时把底色压薄，让折射与边缘高光不被 tint 盖住。
        style = if (contentState != null) {
            // 采样真实内容：加强模糊压掉字形细节，只留色带与边缘高光，
            // 底栏文字才不会和折射进来的行标题糊在一起。
            style.copy(
                tint = style.tint.copy(alpha = minOf(style.tint.alpha, 0.62f)),
                blur = 32f,
            )
        } else {
            style
        },
    ) {
        // 选中胶囊改成一个「会滑动的独立图层」（2026-12-06）。
        // 原来是把背景色画在每个页签自己的 Column 上，点一下＝瞬间跳色，
        // 动图对比 上游：它的胶囊是整体平移过去的，且平移过程中玻璃
        // 采样内容在变，所以看得出玻璃在动。这里补上平移与按压缩放。
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        var localIndex by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(selectedIndex)
        }
        val pill = androidx.compose.runtime.remember {
            androidx.compose.animation.core.Animatable(selectedIndex.toFloat())
        }
        androidx.compose.runtime.LaunchedEffect(selectedIndex) {
            localIndex = selectedIndex
            pill.animateTo(
                selectedIndex.toFloat(),
                androidx.compose.animation.core.tween(
                    durationMillis = PrismMotion.DockMs,
                    easing = PrismMotion.EaseOutCubic,
                ),
            )
        }
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
        val pillColor = if (prismColors.isDark) accent.copy(alpha = 0.22f).compositeOver(androidx.compose.ui.graphics.Color(0xFF101216)) else accent.copy(alpha = 0.18f)
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .matchParentSize()
                .drawBehind {
                    val cell = size.width / items.size
                    val cw = cell - 16.dp.toPx()
                    val cx = (pill.value + 0.5f) * cell
                    val ch = size.height - 12.dp.toPx()
                    drawRoundRect(
                        color = pillColor,
                        topLeft = androidx.compose.ui.geometry.Offset(cx - cw / 2f, 6.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(cw, ch),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(ch / 2f),
                    )
                },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == localIndex
                // 上游 popup.dart:1681-1687 一律 easeOutCubic；胶囊切换
                // 用 tween 才能和参考里「一档一档滑过去」的观感一致。
                // 2026-12-05 实测：浅色下选中页签直接用 accent 只有 3.10:1，
                // 达不到正文 4.5:1；把 accent 向黑色压 32% 作选中文字色。
                val selectedTint = if (colors.isDark) accent else
                    androidx.compose.ui.graphics.lerp(accent, androidx.compose.ui.graphics.Color.Black, 0.32f)
                // 未选中文字原用 secondaryLabel，浅色精测 4.40:1（差 0.10）；
                // 浅色再向黑压 22%，深色不动，把最弱项推过 4.5:1。
                val unselectedTint = if (colors.isDark) colors.secondaryLabel else
                    androidx.compose.ui.graphics.lerp(colors.secondaryLabel, androidx.compose.ui.graphics.Color.Black, 0.22f)
                val tint by animateColorAsState(
                    targetValue = if (selected) selectedTint else unselectedTint,
                    animationSpec = tween(
                        durationMillis = PrismMotion.EntryMs,
                        easing = PrismMotion.EaseOutCubic,
                    ),
                    label = "prism-dock-tint",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        // 选中胶囊与单个页签等宽、内缩在坞的内边距内，图标与标签垂直居中。
                        .padding(horizontal = 4.dp)
                        .clickable(
                            interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            role = androidx.compose.ui.semantics.Role.Tab,
                            // 先让胶囊滑到位（DockMs），再切页：切换瞬间胶囊已经在新位置，
                            // 观感与 上游「胶囊先走、内容随到」一致。
                            onClick = {
                                if (index == localIndex) return@clickable
                                localIndex = index
                                scope.launch {
                                    pill.animateTo(
                                        index.toFloat(),
                                        androidx.compose.animation.core.tween(
                                            durationMillis = PrismMotion.DockMs,
                                            easing = PrismMotion.EaseOutCubic,
                                        ),
                                    )
                                    onSelect(index)
                                }
                            },
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                    // 图标与文字的垂直间距按真机实测收紧（2026-12-06）：
                    // 上游 iOS 录屏指针帧 gap/图标高 = 7/32 = 0.22，
                    // 上游 真机 16/66 = 0.24；jime 原来 27/56 = 0.48，明显偏大。
                    // 去掉 3dp Spacer、再把文字上提 2dp，把可见间距压到约 13px(4.6dp)。
                    Text(
                        text = item.label,
                        style = prismType.caption2,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.offset(y = (-2).dp),
                    )
                }
            }
        }
        }
    }
    }
}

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
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.fillMaxWidth(),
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
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    shape: androidx.compose.ui.graphics.Shape =
        androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    trailingIcon: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
) {
    val colors = prismColors
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        label = label,
        placeholder = placeholder,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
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

/** 统一单选圆点：替换 Material `RadioButton`（选中用强调色实心 + 白心）。 */
@Composable
fun PrismRadio(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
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
                    .background(androidx.compose.ui.graphics.Color.White),
            )
        }
    }
}

/** 发丝分割线：替换 Material `HorizontalDivider`（后者 1dp 太重）。 */
@Composable
fun PrismHairline(modifier: Modifier = Modifier, startInset: androidx.compose.ui.unit.Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(0.5.dp)
            .background(prismColors.separator),
    )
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
                .fillMaxWidth(frac)
                .height(4.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset(x = (trackWidth - thumb) * frac)
                .size(thumb)
                .clip(CircleShape)
                .background(androidx.compose.ui.graphics.Color.White),
        )
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(valueRange, steps) {
                    detectTapGestures { commit(it.x) }
                    detectHorizontalDragGestures { change, _ -> commit(change.position.x) }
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
        targetValue = if (pressed && enabled) 0.97f else 1f,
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
    if (selected) {
        Box(
            modifier = modifier
                .clip(shape)
                .alpha(if (enabled) 1f else 0.45f)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(enabled = enabled, onClick = onClick),
        ) { body() }
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .alpha(if (enabled) 1f else 0.45f)
                .background(colors.label.copy(alpha = 0.08f))
                .border(0.5.dp, colors.separator, shape)
                .clickable(enabled = enabled, onClick = onClick),
        ) { body() }
    }
}
