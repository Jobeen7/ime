// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.jobeen.ime.ui.theme.prism.PrismMetrics
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.PrismSectionHeader
import com.jobeen.ime.ui.theme.prism.PrismSwitch
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 设置页统一组件层（表现层）。
 *
 * 2026-12 起整层改用 上游 / prism_ui 的视觉规格重写：
 * 组标题＝13/18 半粗次级色；分组＝26dp 圆角液态玻璃卡；行＝17pt 标题＋
 * 15pt 副标题、最小高 44dp；开关＝iOS 51×31 圆角开关；尾随箭头 18dp。
 *
 * 对外 API（SettingsGroup / GroupCard / NavRow / SwitchRow / ActionRow /
 * SliderRow / ProgressButton / 两个对话框）签名单一不变，
 * 因此 20 多个设置页无需改调用点即可整体换风格；行标题仍逐行登记
 * rowAnchor，搜索定位与折叠分组行为不变。
 */
object ScreenComponent {
    /** 行标题字号（prism callout 16/21）。 */
    val rowFontSize = 16.sp

    /** 行副标题字号（prism footnote 13/18）。 */
    val rowSubFontSize = 13.sp

    const val SWITCH_SCALE = 1f

    /**
     * 行间分隔线（prism 的 list_row_separator）：0.5dp 发丝线。
     * 起点默认 24dp（行左侧无图标时，对齐文字边）；组内行带行首图标时传 64dp，
     * 分隔线从文字列起（24 行边距 + 24 图标槽 + 16 间距，相对卡）。
     */
    @Composable
    fun GroupDivider(startInset: Dp = PrismMetrics.listRowHorizontalPadding) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = startInset)
                .height(0.5.dp)
                .background(prismColors.separator),
        )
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
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    color = Color.White,
                    fontSize = prismType.footnote.fontSize,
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
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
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
        Column(modifier = Modifier.fillMaxWidth()) {
          GroupCard {
            PrismSectionHeader(
                title = title,
                icon = icon,
                modifier = Modifier
                    .rowAnchor(title)
                    .then(
                        if (!defaultExpanded) {
                            Modifier.clickable(role = Role.Button) { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    ),
                trailing = if (headerAction != null) {
                    headerAction
                } else if (!defaultExpanded) {
                    {
                        PrismChevron(
                            modifier = Modifier.rotate(arrow),
                            size = 16.dp,
                        )
                    }
                } else {
                    null
                },
            )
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
                }
            }
          }
            Spacer(Modifier.height(16.dp))
        }
    }

    /**
     * 分组卡片：一张 22dp 圆角的液态玻璃面板装多行；行之间由调用方插
     * [GroupDivider] 发丝线；卡内横向 16dp 由卡片提供。
     */
    @Composable
    fun GroupCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        // 2026-12-06 统一风格：原来这里是「每行一张 22dp 卡 + 16dp 间隔」，
        // 而主页/文件/工具/关于四个页签页用的是「一组一张卡 + 行间发丝线」，
        // 同一个应用出现两种列表形态，看起来就乱。现在统一成一组一张卡，
        // 行内横向 24dp 由 PrismRow 的默认内边距提供。
        com.jobeen.ime.ui.theme.prism.PrismCard(modifier = modifier.fillMaxWidth()) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.jobeen.ime.ui.theme.prism.LocalPrismRowCard provides false,
            ) {
                content()
            }
        }
    }

    /** 导航行：字形＋标题＋副标题＋›，整行可点。 */
    @Composable
    fun NavRow(
        title: String,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
        subtitle: String? = null,
        /** 当前值灰字（标题行右侧、› 之前）；不用芯片。 */
        value: String? = null,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            titleColor = titleColor,
            onClick = onClick,
            trailing = if (value == null) {
                null
            } else {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = value,
                            fontSize = 15.sp,
                            color = prismColors.secondaryLabel,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(6.dp))
                        com.jobeen.ime.ui.theme.prism.PrismChevron()
                    }
                }
            },
            modifier = Modifier.rowAnchor(title),
            leading = if (icon == null) {
                null
            } else {
                {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            },
        )
    }

    /** 开关行：标题＋副标题＋iOS 开关；整行可点即切换。 */
    @Composable
    fun SwitchRow(
        title: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        enabled: Boolean = true,
        subtitle: String? = null,
        subtitleMaxLines: Int = 1,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            subtitleMaxLines = subtitleMaxLines,
            onClick = { onCheckedChange(!checked) },
            showChevron = false,
            enabled = enabled,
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

    /** 操作行：标题／副标题＋尾随控件（按钮、状态字等），行本身不可点。 */
    @Composable
    fun ActionRow(
        title: String,
        subtitle: String? = null,
        trailing: @Composable () -> Unit,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            showChevron = false,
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
            modifier = Modifier.rowAnchor(title),
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = valueLabel,
                        style = prismType.subheadline,
                        color = prismColors.secondaryLabel,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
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
                        com.jobeen.ime.ui.theme.prism.PrismSlider(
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
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onSelect(index) }
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent,
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                        ) {
                            com.jobeen.ime.ui.theme.prism.PrismRadio(
                                selected = isSelected,
                                onClick = { onSelect(index) },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option,
                                style = prismType.callout,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else prismColors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
