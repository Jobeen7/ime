// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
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
 * 单行纵向 15.5dp、双行 10dp，最小高 54dp；整行可点。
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
) {
    val colors = prismColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // 按压缩放全家统一 0.96／150ms／EaseOutCubic（better-motion：按压精确值）。
    // 偏离上游：原 0.985＋200ms（PopupShrinkMs）取自上游 popup.dart:75 /
    // 138-141 的按压回缩；统一口径后行与按钮同一手感，200ms 档不再使用。
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = tween(
            durationMillis = 150,
            easing = PrismMotion.EaseOutCubic,
        ),
        label = "prism-row-press",
    )
    val vertical = if (subtitle == null) {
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
    if (asCard) {
        GlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 26.dp) { androidx.compose.foundation.layout.Column { row() } }
    } else {
        row()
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
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 150, easing = PrismMotion.EaseOutCubic),
        label = "prism-icon-press",
    )
    GlassSurface(
        modifier = modifier
            // m9：命中区 48dp 下限——sizeIn(48dp) 必须在
            // size(38.dp) 之外（先包后量），视觉圆仍 38dp、居中在 48dp 可点区内。
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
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
    // （视觉胶囊仍 32dp 高、居中；行高 54dp 起，48dp 命中盒不撑行）。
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
