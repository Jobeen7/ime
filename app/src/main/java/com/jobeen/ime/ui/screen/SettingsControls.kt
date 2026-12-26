// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.ui.theme.prism.PrismFixedColors

import com.jobeen.ime.ui.theme.prism.PrismCorner

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismSwitch
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 外部皮肤设置页通用控件（按外部皮肤「键盘设置」长页截图 1:1 重画）：
 * - [HcCard] 一张玻璃卡（圆角 24dp，内边距 20/14dp）
 * - [HcHeaderRow] 卡头行：标题＋右侧控件（开关／药丸按钮／下拉文字）
 * - [HcPillAction] 强调色药丸按钮（重置／设置）
 * - [HcSwitchRow] 行内开关行（标题＋开关）
 * - [HcSliderBlock] 行内滑块块：标题＋「字——字」滑块（强调色轨道＋刻度点）
 * - [HcStepper] 步进器药丸（−｜+）
 * - [HcPreviewBox] 深色内嵌预览框
 * - [HcCandidateChip] 预览里的候选词块
 * - [HcTwoPanels] 两栏预览选择（开启／关闭、水平／纵向），选中栏强调色描边
 * - [HcSingleRowCard] 独立单行卡（图标＋标题＋开关／药丸按钮）
 */
@Composable
fun HcCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PrismCard(modifier = modifier, cornerRadius = 24.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            content = content,
        )
    }
}

/** 卡头行：标题（17sp 半粗白）＋右侧控件。 */
@Composable
fun HcHeaderRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .rowAnchor(title),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = title,
            style = prismType.body,
            fontWeight = FontWeight.Medium,
            color = prismColors.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

/** 强调色药丸按钮（外部皮肤「重置」「设置」）：高 30dp，文字 13sp 半粗。 */
@Composable
fun HcPillAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    // 单选组选中态（null=普通动作钮，旧外观不变）：true 强调
    // 填充、false 中性底+正文色，一眼分清当前选哪个
    // （v0.0.1.32 高度弹窗竖/横两钮同色被 Lee 点名）。
    selected: Boolean? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    val bg = when (selected) {
        false -> prismColors.block
        else -> accent.copy(alpha = if (enabled) 0.92f else 0.4f)
    }
    val fg = if (selected == false) {
        prismColors.label
    } else {
        MaterialTheme.colorScheme.onPrimary
    }
    Row(
        modifier = modifier
            .height(30.dp)
            .background(bg, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = prismType.footnote,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 卡内开关行：标题＋开关（整行可点）。 */
@Composable
fun HcSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .rowAnchor(title)
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = prismType.callout,
                color = if (enabled) prismColors.label else prismColors.tertiaryLabel,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.footnote,
                    color = if (enabled) prismColors.secondaryLabel else prismColors.tertiaryLabel,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        PrismSwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

/** 滑块块：可选标题＋「字」——强调色轨道滑块——「字」。 */
@Composable
fun HcSliderBlock(
    title: String?,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    startLabel: String = "字",
    endLabel: String = "字",
    enabled: Boolean = true,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = if (title != null) 10.dp else 2.dp, bottom = 4.dp)
            .then(if (title != null) Modifier.rowAnchor(title) else Modifier),
    ) {
        if (title != null) {
            Text(
                text = title,
                style = prismType.callout,
                color = prismColors.label,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (startLabel.isNotEmpty()) {
                // 两端「字」小→大，示意字号比例方向。
                Text(
                    text = startLabel,
                    style = prismType.caption2,
                    color = accent,
                    modifier = Modifier.width(20.dp),
                )
            }
            HcSlider(
                value = value,
                range = range,
                steps = steps,
                enabled = enabled,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
            )
            if (endLabel.isNotEmpty()) {
                Text(
                    text = endLabel,
                    style = prismType.title3,
                    color = accent,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(20.dp),
                )
            }
        }
    }
}

/** 外部皮肤式滑块：5dp 轨道＋刻度点＋白色圆拇指，强调色填充。 */
@Composable
fun HcSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    steps: Int = 0,
    enabled: Boolean = true,
) {
    val accent = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.38f)
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    BoxWithConstraints(modifier.height(36.dp)) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val thumbR = with(density) { 9.dp.toPx() }
        fun commit(x: Float) {
            val usable = (widthPx - 2 * thumbR).coerceAtLeast(1f)
            val f = ((x - thumbR) / usable).coerceIn(0f, 1f)
            var v = range.start + f * span
            if (steps > 0) {
                val stepValue = span / (steps + 1)
                v = range.start + Math.round((v - range.start) / stepValue) * stepValue
            }
            onValueChange(v.coerceIn(range.start, range.endInclusive))
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!enabled) Modifier
                    else Modifier.pointerInput(range, steps) {
                        // 单循环处理按下/移动/抬起：此前同协程顺序
                        // detectTapGestures 后 detectHorizontalDragGestures，
                        // tap 不返回则 drag 永不启动，拖动无效只能点按。
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitPointerEvent().changes
                                    .firstOrNull { it.pressed } ?: continue
                                down.consume()
                                commit(down.position.x)
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    change.consume()
                                    if (!change.pressed) break
                                    commit(change.position.x)
                                }
                            }
                        }
                    },
                ),
        ) {
            val cy = size.height / 2f
            val left = thumbR
            val right = size.width - thumbR
            val trackH = 5.dp.toPx()
            val radius = CornerRadius(trackH / 2f, trackH / 2f)
            // 未填充轨道
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(left, cy - trackH / 2f),
                size = Size((right - left).coerceAtLeast(1f), trackH),
                cornerRadius = radius,
            )
            val thumbX = left + (right - left) * frac
            // 已填充轨道
            drawRoundRect(
                color = accent,
                topLeft = Offset(left, cy - trackH / 2f),
                size = Size((thumbX - left).coerceAtLeast(trackH / 2f), trackH),
                cornerRadius = radius,
            )
            // 刻度点
            if (steps > 0) {
                val dotR = 2.2.dp.toPx()
                for (i in 1..steps) {
                    val tx = left + (right - left) * (i.toFloat() / (steps + 1))
                    drawCircle(
                        color = if (tx <= thumbX) Color.Black.copy(alpha = 0.20f)
                        else Color.White.copy(alpha = 0.38f),
                        radius = dotR,
                        center = Offset(tx, cy),
                    )
                }
            }
            // 拇指
            drawCircle(color = Color.White, radius = thumbR, center = Offset(thumbX, cy))
            drawCircle(
                color = Color.Black.copy(alpha = 0.10f),
                radius = thumbR,
                center = Offset(thumbX, cy),
                style = Stroke(width = 1f),
            )
        }
    }
}

/** 步进器药丸：−｜+（外部皮肤「候选文字间距」右侧）。 */
@Composable
fun HcStepper(
    value: Float,
    onChange: (Float) -> Unit,
    min: Float,
    max: Float,
    step: Float = 1f,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = modifier
            .height(34.dp)
            .background(Color.White.copy(alpha = 0.10f), shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(34.dp)
                .clickable(enabled = value > min) {
                    onChange((value - step).coerceAtLeast(min))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "−",
                style = prismType.body,
                color = if (value > min) prismColors.label else prismColors.tertiaryLabel,
            )
        }
        Box(
            modifier = Modifier
                .width(0.5.dp)
                .height(16.dp)
                .background(prismColors.separator),
        )
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(34.dp)
                .clickable(enabled = value < max) {
                    onChange((value + step).coerceAtMost(max))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "+",
                style = prismType.body,
                color = if (value < max) prismColors.label else prismColors.tertiaryLabel,
            )
        }
    }
}

/** 深色内嵌预览框（外部皮肤候选文字/内嵌/脱字符预览里的深色圆角块）。 */
@Composable
fun HcPreviewBox(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.34f), RoundedCornerShape(PrismCorner.corner12))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        content = content,
    )
}

/** 预览里的候选词块：浅色圆角底＋白字。 */
@Composable
fun HcCandidateChip(text: String, modifier: Modifier = Modifier, fontScale: Float = 1f) {
    Box(
        modifier = modifier
            .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(PrismCorner.sm))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = prismType.callout.copy(
                fontSize = prismType.callout.fontSize * fontScale,
            ),
            color = prismColors.label,
            maxLines = 1,
        )
    }
}

/** 两栏预览选择：两栏等高、标签独立行居中对齐；选中强调色描边，未选主题分隔色描边。 */
@Composable
fun HcTwoPanels(
    leftLabel: String,
    rightLabel: String,
    selectedLeft: Boolean,
    modifier: Modifier = Modifier,
    onSelectLeft: (() -> Unit)? = null,
    onSelectRight: (() -> Unit)? = null,
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier = modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HcPreviewPanel(
                selected = selectedLeft,
                accent = accent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onSelectLeft,
                content = left,
            )
            HcPreviewPanel(
                selected = !selectedLeft,
                accent = accent,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                onClick = onSelectRight,
                content = right,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = leftLabel,
                style = prismType.footnote,
                color = if (selectedLeft) accent else prismColors.secondaryLabel,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
                    .then(if (onSelectLeft != null) Modifier.clickable(onClick = onSelectLeft) else Modifier),
            )
            Text(
                text = rightLabel,
                style = prismType.footnote,
                color = if (!selectedLeft) accent else prismColors.secondaryLabel,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
                    .then(if (onSelectRight != null) Modifier.clickable(onClick = onSelectRight) else Modifier),
            )
        }
    }
}

@Composable
private fun HcPreviewPanel(
    selected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .background(
                color = Color.White.copy(alpha = if (selected) 0.04f else 0.02f),
                shape = RoundedCornerShape(PrismCorner.corner12),
            )
            .border(
                width = if (selected) 1.2.dp else 0.6.dp,
                color = if (selected) accent else prismColors.separator,
                shape = RoundedCornerShape(PrismCorner.corner12),
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            // B2：预览强调按当前选中状态，未选栏整体压暗。
            .alpha(if (selected) 1f else 0.55f)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** 独立单行卡（按键气泡／Shift 状态锁定／键盘高度设置／滑动参数设置／键盘日志）。 */
@Composable
fun HcSingleRowCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    PrismCard(modifier = modifier, cornerRadius = 22.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .then(
                    when {
                        checked != null && onCheckedChange != null -> Modifier
                            .rowAnchor(title)
                            .clickable { onCheckedChange(!checked) }
                        onClick != null -> Modifier
                            .rowAnchor(title)
                            .clickable(onClick = onClick)
                        else -> Modifier.rowAnchor(title)
                    },
                )
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = title,
                style = prismType.callout,
                color = prismColors.label,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                checked != null && onCheckedChange != null -> {
                    Spacer(Modifier.width(10.dp))
                    PrismSwitch(checked = checked, onCheckedChange = onCheckedChange)
                }
                trailing != null -> {
                    Spacer(Modifier.width(10.dp))
                    trailing()
                }
            }
        }
    }
}

/** 下拉文字（外部皮肤「水平显示 ⇅」「划动分页 ⇅」）。 */
@Composable
fun HcDropdownText(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = prismType.subheadline,
            color = prismColors.label,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "⇅",
            style = prismType.footnote,
            color = prismColors.secondaryLabel,
        )
    }
}

/** 外部皮肤式筛选药丸 chip（⭐收藏／分类标签）：选中强调色淡底＋强调色字，未选浅底。 */
@Composable
fun HcFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    star: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent.copy(alpha = 0.18f) else prismColors.fill)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (star) {
            Icon(
                imageVector = Icons.Outlined.StarBorder,
                contentDescription = null,
                tint = if (selected) accent else prismColors.secondaryLabel,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = prismType.footnote,
            color = if (selected) accent else prismColors.label,
            maxLines = 1,
        )
    }
}

/** 候选栏预览（分页模式 / 划动光标）：顶栏＋候选条。
 * 深浅按当前主题 prismColors.isDark 取色（C-7：此前恒深色，
 * 浅色皮肤下预览与实际候选栏不符）。 */
@Composable
fun HcCandidateBarPreview(
    preedit: String,
    showCursor: Boolean,
    candidates: String,
    modifier: Modifier = Modifier,
    showAdd: Boolean = true,
) {
    val dark = prismColors.isDark
    val bg = if (dark) PrismFixedColors.previewDarkBg else PrismFixedColors.previewLightBg
    val fg = if (dark) Color.White else prismColors.label
    val overlay = if (dark) Color.White else Color.Black
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(PrismCorner.corner12))
            .padding(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showAdd) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(overlay.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+", style = prismType.body, color = fg.copy(alpha = 0.8f))
                }
                Spacer(Modifier.width(8.dp))
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .background(overlay.copy(alpha = 0.10f), RoundedCornerShape(PrismCorner.md))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = preedit,
                    style = prismType.callout,
                    color = fg,
                    modifier = Modifier.weight(1f),
                )
                if (showCursor) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .background(PrismFixedColors.accentBlue, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("↑", style = prismType.footnote, color = Color.White)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(overlay.copy(alpha = 0.06f), RoundedCornerShape(PrismCorner.sm))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = candidates,
                style = prismType.footnote,
                color = fg.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("⌄", style = prismType.footnote, color = fg.copy(alpha = 0.7f))
        }
    }
}

/** 拖动手柄 ⋮⋮（两列三点），仅作拖动示意；拖动由整行接（长按拖动）。 */
@Composable
internal fun DragHandle() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.padding(start = 4.dp),
    ) {
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) {
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(prismColors.secondaryLabel),
                    )
                }
            }
        }
    }
}

/**
 * 三段页签轨道：轨道圆角 14dp＋内边距 3dp、段间 3dp，选中段
 * 圆角 11dp＋主题色 18% 底＋主题色半粗字，未选次级色字，
 * 段高 ≥44dp（键盘字体／工具栏两页同一套）。
 */
@Composable
internal fun HcTabRow(
    titles: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PrismCorner.corner14))
            .background(prismColors.fill)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        titles.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            val accent = MaterialTheme.colorScheme.primary
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(PrismCorner.corner11))
                    .background(
                        if (selected) accent.copy(alpha = 0.18f) else Color.Transparent,
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 2.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = title,
                    style = prismType.subheadline,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) accent else prismColors.secondaryLabel,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 独立双行卡：[HcSingleRowCard] 同几何（圆角 22dp、横 20dp、
 * 行高 ≥54dp、20dp 主题色图标），标题下带一行副标题，
 * 尾随控件由调用方给（›／设置药丸）。
 */
@Composable
internal fun HcTwoLineRowCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    PrismCard(modifier = modifier, cornerRadius = 22.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .rowAnchor(title)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = prismType.callout,
                    color = prismColors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
    }
}
