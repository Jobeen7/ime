// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.SettingsPageScaffold
import com.jobeen.ime.ui.theme.AppAppearance
import com.jobeen.ime.ui.theme.AppAppearanceMode
import com.jobeen.ime.ui.theme.BottomBarMode
import com.jobeen.ime.ui.theme.LiquidGlassMode
import com.jobeen.ime.ui.theme.TabAnimationMode
import com.jobeen.ime.ui.theme.ThemeAccent
import com.jobeen.ime.ui.theme.ThemeColorStyle

/**
 * 外观页（v5 屏 24）：应用外观——4 个模式行内单选，选完立即生效；
 * 字体分类已搬到键盘字体页（FontSettingsScreen）。
 * 主题设置（主题色彩／配色风格／底栏／选项卡动画／液态玻璃）各为一组，
 * 行形态复用 NavRow（标题＋当前值副标题＋›），点行弹 SettingsDialog
 * 单选（色点选择器见 [ThemeColorDialog]），与其它设置页同款。
 * 模式改完由 AppearanceActivity 重建 Activity 落地（旧机制照搬）；
 * 主题设置改完只更新 state 即时生效（值在组合里读），不重建。
 */
@Composable
fun AppearanceScreen(
    mode: AppAppearanceMode,
    onModeChange: (AppAppearanceMode) -> Unit,
    themeSettings: AppAppearance.ThemeSettings,
    onThemeSettingsChange: (AppAppearance.ThemeSettings) -> Unit,
    onBack: () -> Unit,
) {
    // 2026-11-01 默认跟随系统：选项为跟随系统／莫奈色／亮色／暗色
    // （与枚举顺序一致；标签与 modeValues 按下标配对，增项须同序增标签）。
    val modeLabels = listOf(
        stringResource(R.string.app_appearance_follow_system),
        stringResource(R.string.app_appearance_monet),
        stringResource(R.string.app_appearance_light),
        stringResource(R.string.app_appearance_dark),
    )
    val modeValues = AppAppearanceMode.entries

    var colorDialog by remember { mutableStateOf(false) }
    var hexDialog by remember { mutableStateOf(false) }
    var styleDialog by remember { mutableStateOf(false) }
    var bottomBarDialog by remember { mutableStateOf(false) }
    var tabAnimDialog by remember { mutableStateOf(false) }
    var glassDialog by remember { mutableStateOf(false) }

    val styleLabels = listOf(
        stringResource(R.string.color_style_vivid),
        stringResource(R.string.color_style_tinted),
        stringResource(R.string.color_style_monochrome),
    )
    val styleValues = ThemeColorStyle.entries
    val bottomBarLabels = listOf(
        stringResource(R.string.bottom_bar_floating),
        stringResource(R.string.bottom_bar_fixed),
    )
    val bottomBarValues = BottomBarMode.entries
    val tabAnimLabels = listOf(
        stringResource(R.string.tab_animation_slide),
        stringResource(R.string.tab_animation_fade),
    )
    val tabAnimValues = TabAnimationMode.entries
    val glassLabels = listOf(
        stringResource(R.string.liquid_glass_none),
        stringResource(R.string.liquid_glass_standard),
        stringResource(R.string.liquid_glass_ultra),
    )
    val glassValues = LiquidGlassMode.entries

    SettingsPageScaffold(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
    ) {
        SettingsGroup(title = stringResource(R.string.app_appearance)) {
            for ((index, value) in modeValues.withIndex()) {
                // 行底分隔线：末行不画；本行按压时不画（同 NavRow 口径）。
                val modeInteractionSource = remember { MutableInteractionSource() }
                val modePressed by modeInteractionSource.collectIsPressedAsState()
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = modeInteractionSource,
                                indication = LocalIndication.current,
                                role = Role.Button,
                            ) { onModeChange(value) }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = modeLabels[index],
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        RadioButton(
                            selected = value == mode,
                            onClick = { onModeChange(value) },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = MaterialTheme.colorScheme.primary,
                                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                    if (index < modeValues.lastIndex && !modePressed) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                            thickness = 0.75.dp,
                        )
                    }
                }
            }
        }
        SettingsGroup(title = stringResource(R.string.theme_color_title)) {
            NavRow(
                title = stringResource(R.string.theme_color_title),
                subtitle = themeColorLabel(themeSettings.themeColor),
                onClick = { colorDialog = true },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.color_style_title)) {
            NavRow(
                title = stringResource(R.string.color_style_title),
                subtitle = styleLabels[styleValues.indexOf(themeSettings.colorStyle)],
                onClick = { styleDialog = true },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.bottom_bar_title)) {
            NavRow(
                title = stringResource(R.string.bottom_bar_title),
                subtitle = bottomBarLabels[bottomBarValues.indexOf(themeSettings.bottomBar)],
                onClick = { bottomBarDialog = true },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.tab_animation_title)) {
            NavRow(
                title = stringResource(R.string.tab_animation_title),
                subtitle = tabAnimLabels[tabAnimValues.indexOf(themeSettings.tabAnimation)],
                onClick = { tabAnimDialog = true },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.liquid_glass_title)) {
            NavRow(
                title = stringResource(R.string.liquid_glass_title),
                subtitle = glassLabels[glassValues.indexOf(themeSettings.liquidGlass)],
                onClick = { glassDialog = true },
                showDivider = false,
            )
        }
    }

    if (colorDialog) {
        ThemeColorDialog(
            current = themeSettings.themeColor,
            onSelect = {
                onThemeSettingsChange(themeSettings.copy(themeColor = it))
                colorDialog = false
            },
            onCustom = { hexDialog = true },
            onDismiss = { colorDialog = false },
        )
    }
    if (hexDialog) {
        CustomColorDialog(
            initialHex = themeSettings.themeColor?.let { "%06X".format(it and 0xFFFFFF) } ?: "",
            onConfirm = {
                onThemeSettingsChange(themeSettings.copy(themeColor = it))
                hexDialog = false
                colorDialog = false
            },
            onDismiss = { hexDialog = false },
        )
    }
    if (styleDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.color_style_title),
            options = styleLabels,
            selectedIndex = styleValues.indexOf(themeSettings.colorStyle),
            onSelect = {
                onThemeSettingsChange(themeSettings.copy(colorStyle = styleValues[it]))
                styleDialog = false
            },
            onDismiss = { styleDialog = false },
        )
    }
    if (bottomBarDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.bottom_bar_title),
            options = bottomBarLabels,
            selectedIndex = bottomBarValues.indexOf(themeSettings.bottomBar),
            onSelect = {
                onThemeSettingsChange(themeSettings.copy(bottomBar = bottomBarValues[it]))
                bottomBarDialog = false
            },
            onDismiss = { bottomBarDialog = false },
        )
    }
    if (tabAnimDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.tab_animation_title),
            options = tabAnimLabels,
            selectedIndex = tabAnimValues.indexOf(themeSettings.tabAnimation),
            onSelect = {
                onThemeSettingsChange(themeSettings.copy(tabAnimation = tabAnimValues[it]))
                tabAnimDialog = false
            },
            onDismiss = { tabAnimDialog = false },
        )
    }
    if (glassDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.liquid_glass_title),
            options = glassLabels,
            selectedIndex = glassValues.indexOf(themeSettings.liquidGlass),
            onSelect = {
                onThemeSettingsChange(themeSettings.copy(liquidGlass = glassValues[it]))
                glassDialog = false
            },
            onDismiss = { glassDialog = false },
        )
    }
}

/** 主题色行副标题：跟随系统／#RRGGBB（色点无名，以 hex 为名）。 */
@Composable
private fun themeColorLabel(argb: Int?): String {
    if (argb == null) return stringResource(R.string.app_appearance_follow_system)
    return "#%06X".format(argb and 0xFFFFFF)
}

/**
 * 主题色彩点选择器（对端主题页同款布局：首点跟随系统、8 色点、末点＋自定义）：
 * 每行 5 点（对话框 24dp 内边距下 6 点放不下，见交回报告），点 40dp、
 * 间距 10dp；选中点描 primary 2dp 环＋白勾；跟随系统点取 surfaceVariant
 * 底＋右下角链形角标；自定义格底色为已存自定义色（未存时 surfaceVariant）。
 * Android 没有系统取色器可接（无取色 Intent），自定义＝hex 输入框
 * （见 [CustomColorDialog]），写清于交回报告。
 */
@Composable
private fun ThemeColorDialog(
    current: Int?,
    onSelect: (Int?) -> Unit,
    onCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isCustom = current != null && current !in ThemeAccent.DEFAULT_COLORS
    val cells: List<Int?> = listOf(null) + ThemeAccent.DEFAULT_COLORS
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.theme_color_title),
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in cells.chunked(5)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (cell in row) {
                            ThemeColorDot(
                                color = cell?.let { Color(it) },
                                selected = current == cell ||
                                    (cell == null && current == null),
                                onClick = { onSelect(cell) },
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // 自定义格：单独一行末尾（与 8 色点同行会超宽，见上）。
                    CustomColorDot(
                        color = if (isCustom) Color(current!!) else null,
                        selected = isCustom,
                        onClick = onCustom,
                    )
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

/** 色点：40dp 圆，选中描环＋白勾；null＝跟随系统（灰底＋链形角标）。 */
@Composable
private fun ThemeColorDot(
    color: Color?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color ?: MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (color == null) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = FeatherIcons.check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 自定义格：＋号；已存自定义色时底色即该色、选中描环。 */
@Composable
private fun CustomColorDot(
    color: Color?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(color ?: MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = FeatherIcons.plus,
            contentDescription = null,
            tint = if (color != null && color.luminance() < 0.5f) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * 自定义颜色（hex 输入）：Android 无系统取色器可接，取最简单形态——
 * 6 位 hex 输入框＋实时预览点，合法才可确认。确认即存为主题色。
 */
@Composable
private fun CustomColorDialog(
    initialHex: String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var hex by remember { mutableStateOf(initialHex) }
    val valid = hex.matches(Regex("^[0-9a-fA-F]{6}$"))
    val preview = if (valid) {
        Color(0xFF000000.toInt() or hex.toInt(16))
    } else {
        null
    }
    SettingsDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.theme_color_custom),
        body = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                preview ?: MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    )
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { hex = it.take(6) },
                        label = { Text(stringResource(R.string.theme_color_hex_hint)) },
                        isError = hex.isNotEmpty() && !valid,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (hex.isNotEmpty() && !valid) {
                    Text(
                        text = stringResource(R.string.theme_color_hex_invalid),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 14.sp,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        },
        actions = listOf(
            SettingsDialogAction(
                text = stringResource(R.string.cancel),
                onClick = onDismiss,
            ),
            SettingsDialogAction(
                text = stringResource(R.string.settings_slider_confirm),
                enabled = valid,
                onClick = { preview?.let { onConfirm(it.toArgb()) } },
            ),
        ),
    )
}
