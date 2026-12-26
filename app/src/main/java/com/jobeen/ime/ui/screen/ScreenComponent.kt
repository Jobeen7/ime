// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.ui.theme.prism.PrismType

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.prism.GlassStyle
import com.jobeen.ime.ui.theme.prism.GlassSurface
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.PrismMetrics
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.PrismRadio
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.PrismRowDivider
import com.jobeen.ime.ui.theme.prism.PrismSlider
import com.jobeen.ime.ui.theme.prism.PrismSwitch
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 设置页统一组件层（表现层）。
 *
 * 形态对齐 Hime v0.0.1.34 共享组件：组标题卡内 headline 17/22 半粗；
 * 分组＝液态玻璃卡（卡内纵 6／横 24）；行标题 17sp＋
 * 副标题 15sp；开关＝iOS 51×31；尾随箭头 16dp。
 *
 * 对外 API（SettingsGroup / GroupCard / NavRow / SwitchRow / ActionRow /
 * SliderRow / ProgressButton / 两个对话框）签名单一不变，
 * 因此 20 多个设置页无需改调用点即可整体换风格；行标题仍逐行登记
 * rowAnchor，搜索定位与折叠分组行为不变。
 */
/**
 * 行按压反馈：缩放 0.96 / 150ms / EaseOutCubic，无 Material 水波。
 * 与 PrismRow 同一手感，供页面自绘行（非 PrismRow 形态）复用。
 */
@Composable
internal fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = tween(durationMillis = 150, easing = EaseOutCubic),
        label = "row-press-scale",
    )
    return this
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

object ScreenComponent {
    /** 顶栏页标题：居中小标题 17sp 半粗（页签页与子页脚手架同值）。 */
    val barFontSize = 17.sp

    /** 行标题：prism body 17sp。 */
    val rowFontSize = 17.sp

    /** 行副标题：prism subheadline 15sp。 */
    val rowSubFontSize = 15.sp

    const val SWITCH_SCALE = 1f

    /**
     * 行间发丝线：0.5dp、separator 色，委托 PrismRowDivider（唯一实现）。
     * [startInset] 相对卡内内容列左缘：GroupCard 已提供 24dp 横向留白、
     * 行文字从列左缘起，故默认 0 与行文字对齐；带图标槽的行传 40dp
     * （24 图标槽 + 16 间距），线从文字列起、与文字齐。
     */
    @Composable
    fun GroupDivider(startInset: Dp = 0.dp) {
        PrismRowDivider(startInset = startInset)
    }

    @Composable
    fun ProgressButton(progress: Float, extracting: Boolean = false, width: Dp = 72.dp) {
        val fraction = progress.coerceIn(0f, 1f)
        val buttonWidth = if (width > 0.dp) width else 72.dp
        val colors = prismColors
        val accent = MaterialTheme.colorScheme.primary
        GlassSurface(
            modifier = Modifier
                .width(buttonWidth)
                .defaultMinSize(minHeight = 34.dp),
            cornerRadius = 17.dp,
            style = GlassStyle.tinted(accent, colors.isDark),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 34.dp)
                    .drawBehind {
                        val w = size.width * fraction
                        if (w > 0f) {
                            drawRect(
                                color = accent.copy(alpha = 0.55f),
                                topLeft = Offset.Zero,
                                size = Size(w, size.height),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // 文字走 label：底是 accent 玻璃，硬白字浅色未填充段对比度不足。
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    style = prismType.footnote,
                    color = colors.label,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    /**
     * 分组：组标题＋玻璃卡一体。
     * defaultExpanded＝false 的组默认收起，标题行可点（整行 clickable＋箭头旋转），
     * 展开态用 rememberSaveable 存；focusTitles 命中的组先自展开再定位。
     */
    @Composable
    fun SettingsGroup(
        title: String,
        icon: ImageVector? = null,
        titleColor: Color = prismColors.label,
        defaultExpanded: Boolean = true,
        focusTitles: Set<String> = emptySet(),
        /**
         * 组标题右侧的动作（如「＋ 新建」）。
         * 有了它，新建入口就不必再单独占一行卡片行 —— 工具栏主页原来
         * 「新建自定义工具栏」「新建命名功能」各占一行，页面被撑得很长。
         */
        headerAction: (@Composable () -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        val focusTitle = LocalFocusTitle.current
        var expanded by rememberSaveable(key = title) {
            mutableStateOf(
                defaultExpanded || focusTitle == title || (focusTitle != null && focusTitle in focusTitles),
            )
        }
        LaunchedEffect(focusTitle) {
            if (focusTitle != null && (focusTitle == title || focusTitle in focusTitles)) {
                expanded = true
            }
        }
        val arrow by animateFloatAsState(
            targetValue = if (expanded) 90f else 0f,
            // G-RM：减弱动效时箭头不转，直接到位（旋转是位移，只在无偏好时出现）。
            animationSpec = if (PrismMotion.isReducedMotion()) {
                snap()
            } else {
                spring(stiffness = Spring.StiffnessMediumLow)
            },
            label = "prism-group-arrow",
        )
        // 组外距 16dp 由组头上间距承担，卡后不再留尾距。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = PrismMetrics.listSectionGap),
        ) {
          GroupCard {
            // 卡内组头内联 headline 17 形态（上 12／下 16、图标 22＋
            // 间距 10、标题色 titleColor），不经 PrismSectionHeader
            // （那是卡外 footnote 13 次级色形态）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .rowAnchor(title)
                    .then(
                        if (!defaultExpanded) {
                            Modifier.clickable(role = Role.Button) { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    )
                    .padding(top = 12.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = titleColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    text = title,
                    style = prismType.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    modifier = Modifier.weight(1f),
                )
                if (headerAction != null) {
                    headerAction()
                } else if (!defaultExpanded) {
                    PrismChevron(
                        modifier = Modifier.rotate(arrow),
                        size = 16.dp,
                    )
                }
            }
            // P7：进出显式分开——进场 300ms 淡入＋展开，退出 150ms 淡出＋收缩，
            // 比进场短小（原来未指定 enter／exit，默认进出同规格）。
            // G-RM：减弱动效时只淡入淡出，不展开／收缩（位移只在无偏好时出现）。
            val reducedMotion = PrismMotion.isReducedMotion()
            AnimatedVisibility(
                visible = expanded,
                enter = if (reducedMotion) {
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = 300,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    )
                } else {
                    fadeIn(
                        animationSpec = tween(
                            durationMillis = 300,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    ) + expandVertically(
                        animationSpec = tween(
                            durationMillis = 300,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    )
                },
                exit = if (reducedMotion) {
                    fadeOut(
                        animationSpec = tween(
                            durationMillis = 150,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    )
                } else {
                    fadeOut(
                        animationSpec = tween(
                            durationMillis = 150,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    ) + shrinkVertically(
                        animationSpec = tween(
                            durationMillis = 150,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                    )
                },
            ) {
                Column {
                    content()
                    // 内容后 8dp（组头下 16 已给，卡内纵 6 之外再补尾距）。
                    Spacer(Modifier.height(8.dp))
                }
            }
          }
        }
    }

    /**
     * 分组卡片：一张 22dp 圆角液态玻璃卡装多行（PrismCard，regular 档），
     * 卡内纵向 6dp 由 PrismCard 提供，横向 24dp 由本卡提供——行自身传
     * horizontalPadding = 0，内缩只算一次；卡内非行内容（文本、输入框、
     * 按钮）也靠这 24dp 不贴边。行之间由调用方插 [GroupDivider]。
     * 裸卡跟在另一张卡后时调用方须先留组间间距 16dp
     * （PrismMetrics.listSectionGap）：组间距由组头承担，裸卡不补。
     */
    @Composable
    fun GroupCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        PrismCard(modifier = modifier) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PrismMetrics.listRowHorizontalPadding),
                content = content,
            )
        }
    }

    /** 警告卡（内容流中的 Inline Alert）：tertiaryContainer 色相 tinted 玻璃。 */
    @Composable
    fun WarningCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val dark = prismColors.isDark
        GlassSurface(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = PrismCorner.listGroup,
            style = GlassStyle.tinted(MaterialTheme.colorScheme.tertiaryContainer, dark).copy(
                tint = MaterialTheme.colorScheme.tertiaryContainer
                    .copy(alpha = if (dark) 0.55f else 0.72f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PrismMetrics.listRowHorizontalPadding, vertical = 12.dp),
            ) {
                content()
            }
        }
    }

    /** 错误／失败卡：errorContainer 色相 tinted 玻璃（与 [WarningCard] 同构）。 */
    @Composable
    fun ErrorCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val dark = prismColors.isDark
        GlassSurface(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = PrismCorner.listGroup,
            style = GlassStyle.tinted(MaterialTheme.colorScheme.errorContainer, dark).copy(
                tint = MaterialTheme.colorScheme.errorContainer
                    .copy(alpha = if (dark) 0.55f else 0.72f),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PrismMetrics.listRowHorizontalPadding, vertical = 12.dp),
            ) {
                content()
            }
        }
    }

    /**
     * 导航行：图标（可选，默认 22dp）＋标题＋副标题＋尾随 ›（PrismRow：
     * 图标槽 24＋间距 16、单行纵向 15.5／双行 8、最小高 50、按压 0.96/150ms）。
     * 须放在卡片内：横向留白由卡片提供（行传 horizontalPadding = 0）。
     * [value]＝当前值 15sp 次级色灰字（› 前 8dp）；[trailing] 非空时替代
     * value 与 ›。图标 tint 由调用方传（子页 primary、一级 secondary）。
     * [subtitleFontFamily] 非空时（等宽副标题）走同尺寸自绘行。
     */
    @Composable
    fun NavRow(
        title: String,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        titleColor: Color = prismColors.label,
        subtitle: String? = null,
        /** 当前值灰字（标题行右侧、› 之前）；不用芯片。 */
        value: String? = null,
        enabled: Boolean = true,
        subtitleFontFamily: FontFamily? = null,
        trailing: (@Composable () -> Unit)? = null,
        iconTint: Color = MaterialTheme.colorScheme.primary,
        iconSize: Dp = 22.dp,
    ) {
        val trailingContent: (@Composable () -> Unit)? = trailing ?: value?.let { current ->
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = current,
                        fontSize = PrismType.Default.subheadline.fontSize,
                        color = prismColors.secondaryLabel,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    PrismChevron()
                }
            }
        }
        if (subtitleFontFamily == null) {
            PrismRow(
                title = title,
                subtitle = subtitle,
                titleColor = titleColor,
                onClick = onClick,
                enabled = enabled,
                trailing = trailingContent,
                horizontalPadding = 0.dp,
                modifier = Modifier.rowAnchor(title),
                leading = icon?.let { vector ->
                    {
                        Icon(
                            imageVector = vector,
                            contentDescription = null,
                            tint = if (enabled) iconTint else prismColors.tertiaryLabel,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                },
            )
        } else {
            // 与 PrismRow 同尺寸的自绘行，只差副标题字体。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .rowAnchor(title)
                    .heightIn(min = PrismMetrics.listRowMinHeight)
                    .then(
                        if (enabled) Modifier.pressScaleClickable(onClick = onClick)
                        else Modifier,
                    )
                    .padding(
                        vertical = if (subtitle == null) {
                            PrismMetrics.listRowVerticalPadding
                        } else {
                            PrismMetrics.listTwoLineRowVerticalPadding
                        },
                    )
                    .alpha(if (enabled) 1f else 0.4f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier.width(PrismMetrics.listLeadingSlotWidth),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (enabled) iconTint else prismColors.tertiaryLabel,
                            modifier = Modifier.size(iconSize),
                        )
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
                            fontFamily = subtitleFontFamily,
                            color = prismColors.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (trailingContent != null) {
                    Spacer(Modifier.width(12.dp))
                    trailingContent()
                } else {
                    Spacer(Modifier.width(8.dp))
                    PrismChevron()
                }
            }
        }
    }

    /** 开关行：标题＋一行说明＋右侧 iOS 开关；须在卡内，整行可点即切换。 */
    @Composable
    fun SwitchRow(
        title: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        enabled: Boolean = true,
        subtitle: String? = null,
        subtitleMaxLines: Int = Int.MAX_VALUE,
        icon: ImageVector? = null,
    ) {
        PrismRow(
            title = title,
            leading = icon?.let {
                {
                    androidx.compose.material3.Icon(
                        imageVector = it,
                        contentDescription = null,
                        tint = prismColors.secondaryLabel,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
            subtitle = subtitle,
            subtitleMaxLines = subtitleMaxLines,
            onClick = { onCheckedChange(!checked) },
            showChevron = false,
            enabled = enabled,
            horizontalPadding = 0.dp,
            modifier = Modifier.rowAnchor(title),
            trailing = {
                PrismSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                )
            },
        )
    }

    /**
     * 操作行：标题／副标题＋尾随控件，行本身不可点、无箭头；须在卡内。
     * [trailing] 可为 null：纯只读信息行不传尾随，免白留 12dp 槽位。
     */
    @Composable
    fun ActionRow(
        title: String,
        subtitle: String? = null,
        icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
        trailing: (@Composable () -> Unit)? = null,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            leading = icon?.let {
                {
                    androidx.compose.material3.Icon(
                        imageVector = it,
                        contentDescription = null,
                        tint = prismColors.secondaryLabel,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
            onClick = null,
            showChevron = false,
            horizontalPadding = 0.dp,
            modifier = Modifier.rowAnchor(title),
            trailing = trailing,
        )
    }

    /**
     * 滑块行（点行开对话框调值）：行内只显示标题＋当前值＋›，
     * 对话框里大字当前值＋滑块＋三钮；拖动即写回，确定才落盘。
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun SliderRow(
        title: String,
        value: Float,
        valueLabel: String,
        range: ClosedFloatingPointRange<Float>,
        onValueChange: (Float) -> Unit,
        enabled: Boolean = true,
        onValueChangeFinished: (() -> Unit)? = null,
        steps: Int = 0,
        defaultValue: Float? = null,
    ) {
        var showDialog by remember { mutableStateOf(false) }
        var dialogDraft by remember { mutableStateOf(value) }
        var dialogOriginal by remember { mutableStateOf(value) }
        PrismRow(
            title = title,
            enabled = enabled,
            onClick = {
                dialogDraft = value
                dialogOriginal = value
                showDialog = true
            },
            showChevron = false,
            horizontalPadding = 0.dp,
            modifier = Modifier.rowAnchor(title),
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = valueLabel,
                        style = prismType.subheadline,
                        color = prismColors.secondaryLabel,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    PrismChevron()
                }
            },
        )
        if (showDialog) {
            SettingsDialog(
                onDismissRequest = {
                    showDialog = false
                    onValueChange(dialogOriginal)
                },
                title = title,
                body = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = valueLabel,
                            style = prismType.title1,
                            color = prismColors.label,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        PrismSlider(
                            value = dialogDraft,
                            onValueChange = {
                                dialogDraft = it
                                onValueChange(it)
                            },
                            valueRange = range,
                            steps = steps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        )
                    }
                },
                actions = buildList {
                    if (defaultValue != null) {
                        add(
                            SettingsDialogAction(
                                text = stringResource(R.string.settings_slider_default),
                                onClick = {
                                    dialogDraft = defaultValue
                                    onValueChange(defaultValue)
                                },
                                // 只改草稿值、不关闭对话框，不播退出。
                                dismisses = false,
                            ),
                        )
                    }
                    add(
                        SettingsDialogAction(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                showDialog = false
                                onValueChange(dialogOriginal)
                            },
                        ),
                    )
                    add(
                        SettingsDialogAction(
                            text = stringResource(R.string.settings_slider_confirm),
                            onClick = {
                                showDialog = false
                                onValueChange(dialogDraft)
                                onValueChangeFinished?.invoke()
                            },
                        ),
                    )
                },
            )
        }
    }

    /** 重置应用设置二次确认（关于页与 RIME 页共用，同一动作、同一文案）。 */
    @Composable
    fun ResetConfirmDialogs(
        step: Int,
        onStepChange: (Int) -> Unit,
        onConfirmed: () -> Unit,
    ) {
        if (step == 1) {
            SettingsConfirmDialog(
                onDismissRequest = { onStepChange(0) },
                title = stringResource(R.string.about_reset),
                text = stringResource(R.string.about_reset_footnote) +
                    stringResource(R.string.about_reset_confirm1_msg),
                confirmText = stringResource(R.string.about_reset_continue),
                onConfirm = { onStepChange(2) },
                dismissText = stringResource(R.string.cancel),
                // 第一步确认只推进到第二步、不关闭对话框，不播退出。
                confirmDismisses = false,
            )
        }
        if (step == 2) {
            SettingsConfirmDialog(
                onDismissRequest = { onStepChange(0) },
                title = stringResource(R.string.about_reset_confirm2_title),
                text = stringResource(R.string.about_reset_confirm2_msg),
                confirmText = stringResource(R.string.about_reset_confirm),
                onConfirm = {
                    onStepChange(0)
                    onConfirmed()
                },
                dismissText = stringResource(R.string.cancel),
                confirmColor = MaterialTheme.colorScheme.error,
            )
        }
    }

    /** 选中标记：20dp 圆底对勾（皮肤卡／图标行／下拉菜单共用）。 */
    @Composable
    fun SelectedCheckBadge(modifier: Modifier = Modifier) {
        Box(
            modifier = modifier
                .size(20.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }

    @Composable
    fun SingleChoiceDialog(
        title: String,
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
        onDismiss: () -> Unit,
    ) {
        SettingsDialog(
            onDismissRequest = onDismiss,
            title = title,
            scrollable = false,
            body = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    options.forEachIndexed { index, option ->
                        val isSelected = index == selectedIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(PrismCorner.sm))
                                .clickable { onSelect(index) }
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else Color.Transparent,
                                )
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                        ) {
                            PrismRadio(
                                selected = isSelected,
                                onClick = { onSelect(index) },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else prismColors.label,
                            )
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                ),
            ),
        )
    }
}
