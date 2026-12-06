package com.jobeen.ime.ui.screen

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.ui.PredictionSettingsActivity
import com.jobeen.ime.ui.SymbolBarActivity
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Tune
import com.jobeen.ime.ui.SettingsRoutes
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Code

/** v5 长滚动单页：候选词入口＋按键显示＋布局＋手势＋输入行为全展开，
 * 符号栏设置只留一行导航行（点开独立页，不整页展开）；
 * 不再按 6 分类点进子页；声音／震动拆到 SoundHapticsScreen。 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSettingsScreen(onBack: () -> Unit, initialCategory: String? = null) {
    val context = LocalContext.current

    var swipeThreshold by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.SwipeThreshold.getDp(context))
    }
    var symbolPairingEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.SymbolPairing.isEnabled(context))
    }
    var mnemonicEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Mnemonic.isEnabled(context))
    }
    var decorationEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Decoration.isEnabled(context))
    }
    var keyBorderEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.KeyBorderStroke.isEnabled(context))
    }
    var keyXGap by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gap.getHorizontalDp(context).toFloat())
    }
    var keyYGap by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gap.getVerticalDp(context).toFloat())
    }
    var keyboardHeight by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.getHeightPercent(context).toFloat())
    }
    var keyboardHeightLandscape by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.getHeightPercentLandscape(context).toFloat())
    }
    var horizontalPadding by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Padding.getHorizontalDp(context).toFloat())
    }
    var bottomPadding by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Padding.getBottomDp(context).toFloat())
    }
    var ignoreInsets by remember {
        mutableStateOf(KeyboardManager.Keyboard.getIgnoreInsets(context))
    }
    var keyRadius by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.KeyRadius.getDp(context).toFloat())
    }
    var rippleEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.RippleEffect.isEnabled(context))
    }
    var expandBorder by remember {
        mutableStateOf(KeyboardManager.Keyboard.ExpandBorder.isEnabled(context))
    }
    var swipeVelocity by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gesture.getMinSwipeVelocityPxPerSec(context).toFloat())
    }
    var longPressTimeoutMs by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gesture.getLongPressTimeoutMs(context).toFloat())
    }
    var repeatIntervalMs by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gesture.getRepeatIntervalMs(context).toFloat())
    }
    var doubleTapTimeoutMs by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gesture.getDoubleTapTimeoutMs(context).toFloat())
    }
    var slideStepChars by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Gesture.getSlideStepChars(context).toFloat())
    }
    var hideSymbol by remember {
        mutableStateOf(KeyboardManager.Keyboard.Display.isHideSymbol(context))
    }
    var hideHint by remember {
        mutableStateOf(KeyboardManager.Keyboard.Display.isHideHint(context))
    }

    var showHeightSheet by remember { mutableStateOf(false) }

    SettingsPageScaffold(
        title = stringResource(R.string.keyboard_settings_title),
        onBack = onBack,
    ) {
        // 单行卡无组头——组头与行标题同词会连着出现两次。
        GroupCard {
            NavRow(
                title = stringResource(R.string.prediction_candidates),
                onClick = {
                    context.startActivity(
                        Intent(context, PredictionSettingsActivity::class.java),
                    )
                },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.kb_cat_display)) {
            SwitchRow(
                title = stringResource(R.string.mnemonic_hints),
                checked = mnemonicEnabled,
                onCheckedChange = {
                    mnemonicEnabled = it
                    KeyboardManager.Keyboard.Mnemonic.setEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.decoration_effects),
                checked = decorationEnabled,
                onCheckedChange = {
                    decorationEnabled = it
                    KeyboardManager.Keyboard.Decoration.setEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.key_ripple_effect),
                checked = rippleEnabled,
                onCheckedChange = {
                    rippleEnabled = it
                    KeyboardManager.Keyboard.RippleEffect.setEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.key_border_show),
                checked = keyBorderEnabled,
                onCheckedChange = {
                    keyBorderEnabled = it
                    KeyboardManager.Keyboard.KeyBorderStroke.setEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.expand_border),
                checked = expandBorder,
                onCheckedChange = {
                    expandBorder = it
                    KeyboardManager.Keyboard.ExpandBorder.setEnabled(context, it)
                },
            )
            // 隐藏符号副标题保留：它不是复述标题，是补充后果（图标键键面空白
            // 仍可点按、文字键恢复出厂文字），按 v5r2“副标题只留补充信息的”
            // 口径应留；其余 8 条复述性副标题已按设计图删。
            SwitchRow(
                title = stringResource(R.string.display_hide_symbol),
                subtitle = stringResource(R.string.display_hide_symbol_note),
                checked = hideSymbol,
                onCheckedChange = {
                    hideSymbol = it
                    KeyboardManager.Keyboard.Display.setHideSymbol(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.display_hide_hint),
                checked = hideHint,
                onCheckedChange = {
                    hideHint = it
                    KeyboardManager.Keyboard.Display.setHideHint(context, it)
                },
            )
            SliderRow(
                title = stringResource(R.string.key_corner_radius),
                value = keyRadius,
                defaultValue = 9f,
                valueLabel = "${keyRadius.toInt()} dp",
                range = 0f..32f,
                onValueChange = {
                    keyRadius = it
                    KeyboardManager.Keyboard.KeyRadius.setDp(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.key_x_gap),
                value = keyXGap,
                defaultValue = 4f,
                valueLabel = "${keyXGap.toInt()} dp",
                range = 0f..16f,
                onValueChange = {
                    keyXGap = it
                    KeyboardManager.Keyboard.Gap.setHorizontalDp(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.key_y_gap),
                value = keyYGap,
                defaultValue = 3f,
                valueLabel = "${keyYGap.toInt()} dp",
                range = 0f..16f,
                onValueChange = {
                    keyYGap = it
                    KeyboardManager.Keyboard.Gap.setVerticalDp(context, it.toInt())
                },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.keyboard_layout_group)) {
            // 键盘高度（竖屏）：值＋“设置”药丸，点药丸开底部 sheet 调整；
            // 横屏高度仍是 SliderRow 弹窗形态，不动。
            // 行底分隔线：本行不是末行（后跟横屏高度等 SliderRow），不按压。
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.keyboard_height),
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${keyboardHeight.toInt()}%",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    CustomSoundButton(
                        text = stringResource(R.string.menu_settings),
                        onClick = { showHeightSheet = true },
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    thickness = 0.75.dp,
                )
            }
            SliderRow(
                title = stringResource(R.string.keyboard_height_landscape),
                value = keyboardHeightLandscape,
                defaultValue = 44f,
                valueLabel = "${keyboardHeightLandscape.toInt()}%",
                range = 30f..70f,
                onValueChange = {
                    keyboardHeightLandscape = it
                    KeyboardManager.Keyboard.setHeightPercentLandscape(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.horizontal_padding),
                value = horizontalPadding,
                defaultValue = 4f,
                valueLabel = "${horizontalPadding.toInt()} dp",
                range = 0f..20f,
                onValueChange = {
                    horizontalPadding = it
                    KeyboardManager.Keyboard.Padding.setHorizontalDp(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.bottom_padding),
                value = bottomPadding,
                defaultValue = 4f,
                valueLabel = "${bottomPadding.toInt()} dp",
                range = 0f..40f,
                onValueChange = {
                    bottomPadding = it
                    KeyboardManager.Keyboard.Padding.setBottomDp(context, it.toInt())
                },
                showDivider = false,
            )
            SwitchRow(
                title = stringResource(R.string.ignore_system_insets),
                checked = ignoreInsets,
                onCheckedChange = {
                    ignoreInsets = it
                    KeyboardManager.Keyboard.setIgnoreInsets(context, it)
                },
                showDivider = false,
            )
        }
        SettingsGroup(title = stringResource(R.string.kb_cat_gesture)) {
            SliderRow(
                title = stringResource(R.string.swipe_trigger_distance),
                value = swipeThreshold,
                defaultValue = 36f,
                valueLabel = "${swipeThreshold.toInt()}dp",
                range = 16f..80f,
                onValueChange = {
                    swipeThreshold = it
                    KeyboardManager.Keyboard.SwipeThreshold.setDp(context, it)
                },
            )
            SliderRow(
                title = stringResource(R.string.gesture_swipe_velocity),
                value = swipeVelocity,
                defaultValue = 0f,
                valueLabel = if (swipeVelocity.toInt() == 0) {
                    stringResource(R.string.gesture_swipe_velocity_unlimited)
                } else {
                    "${swipeVelocity.toInt()} px/s"
                },
                range = 0f..5000f,
                onValueChange = {
                    swipeVelocity = it
                    KeyboardManager.Keyboard.Gesture.setMinSwipeVelocityPxPerSec(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.gesture_long_press_timeout),
                value = longPressTimeoutMs,
                defaultValue = 250f,
                valueLabel = "${longPressTimeoutMs.toInt()} ms",
                range = 100f..1000f,
                onValueChange = {
                    longPressTimeoutMs = it
                    KeyboardManager.Keyboard.Gesture.setLongPressTimeoutMs(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.gesture_repeat_interval),
                value = repeatIntervalMs,
                defaultValue = 100f,
                valueLabel = "${repeatIntervalMs.toInt()} ms",
                range = 50f..500f,
                onValueChange = {
                    repeatIntervalMs = it
                    KeyboardManager.Keyboard.Gesture.setRepeatIntervalMs(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.gesture_double_tap_timeout),
                value = doubleTapTimeoutMs,
                defaultValue = 250f,
                valueLabel = "${doubleTapTimeoutMs.toInt()} ms",
                range = 100f..1000f,
                onValueChange = {
                    doubleTapTimeoutMs = it
                    KeyboardManager.Keyboard.Gesture.setDoubleTapTimeoutMs(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.gesture_slide_step),
                value = slideStepChars,
                defaultValue = 1f,
                valueLabel = "${slideStepChars.toInt()} 字/步",
                range = 1f..5f,
                onValueChange = {
                    slideStepChars = it
                    KeyboardManager.Keyboard.Gesture.setSlideStepChars(context, it.toInt())
                },
                showDivider = false,
            )
        }
        // 输入行为：Jime 只有符号自动成对 1 行，不单独立页，直接收进本页一组。
        SettingsGroup(title = stringResource(R.string.kb_cat_behavior)) {
            SwitchRow(
                title = stringResource(R.string.symbol_pairing),
                checked = symbolPairingEnabled,
                onCheckedChange = {
                    symbolPairingEnabled = it
                    KeyboardManager.Keyboard.SymbolPairing.setEnabled(context, it)
                },
                showDivider = false,
            )
        }
        // 符号栏设置（2026-12-05 他令：只留一行导航行，不整页展开）：点开独立页。
        // 单行卡无组头——组头与行标题同词会连着出现两次。
        GroupCard {
            NavRow(
                title = stringResource(R.string.symbol_bar_settings_title),
                onClick = {
                    context.startActivity(
                        Intent(context, SymbolBarActivity::class.java),
                    )
                },
                showDivider = false,
            )
        }
        Spacer(Modifier.height(20.dp))
    }
    if (showHeightSheet) {
        KeyboardHeightSheet(
            initialPercent = keyboardHeight,
            onDismiss = { showHeightSheet = false },
            onConfirm = {
                keyboardHeight = it
                KeyboardManager.Keyboard.setHeightPercent(context, it.toInt())
                showHeightSheet = false
            },
        )
    }
}

/** v3 组头（ghead，施工单 11 G9；mockup build-v3.py 的 .ghead/.gicon 为准）：
 * 34dp 图标框（10dp 圆角、1dp 中性描边、透明底）＋17sp/22sp SemiBold 次字色标题＋13sp 副标题。
 * 与候选页、符号栏区共用（同包内直接调用）。
 * 注意：这里不用 SettingsGroup——它的标题行没有副标题插槽，且本页的组
 * 恒展开（defaultExpanded 恒 true），ghead＋GroupCard 与原来行为一致。 */
@Composable
fun GroupHead(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 24.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
        Column {
            Text(
                text = title,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 自定义音效行内小按钮：触摸目标不低于 48dp。 */
@Composable
private fun CustomSoundButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) {
        Text(text, fontSize = 13.sp, maxLines = 1)
    }
}

/** 键盘高度 sheet（v5 屏 3）：竖屏高度存的是百分比（KeyboardManager
 * keyboard.height，缺省 24，范围 20–50），不是绝对值——设计稿的 250
 * 是对端图的数，Jime 不采用。拖动只改草稿值（T9 预览实时跟随），确定才
 * 落盘；取消丢弃草稿；重置把草稿拨回缺省 24%，仍需点确定才生效。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KeyboardHeightSheet(
    initialPercent: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    var draft by remember { mutableFloatStateOf(initialPercent) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 玻璃：容器色透明，内容走 GlassSheetContent（教程 Glass Bottom
        // Sheet 原值，见 ScreenComponent.kt）；scrim 不动。
        containerColor = Color.Transparent,
    ) {
        GlassSheetContent {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.keyboard_height),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${draft.toInt()}%",
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Slider(
                value = draft,
                onValueChange = { draft = it },
                valueRange = 20f..50f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            )
            KeyboardHeightPreview(heightPercent = draft)
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { draft = 24f },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.skin_lib_reset_confirm), fontSize = 13.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.cancel), fontSize = 13.sp, maxLines = 1)
                }
                Button(
                    onClick = { onConfirm(draft) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.settings_slider_confirm), fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        }
    }
}

/** 实时 T9 预览（v5 屏 3 的 t9mini 同款结构）：左符号栏（， 。 ？ ！）＋
 * 3×4 九宫格；整体高度随草稿百分比线性缩放（24% → 120dp），只示意高度
 * 变化，不渲染真实键盘。 */
@Composable
private fun KeyboardHeightPreview(heightPercent: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height((heightPercent * 5f).dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Column(
            modifier = Modifier
                .width(34.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("，", "。", "？", "！").forEach { symbol ->
                PreviewKey(text = symbol, modifier = Modifier.weight(1f))
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                listOf("1" to null, "2" to "ABC", "3" to "DEF"),
                listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                listOf("#@¥" to null, "0" to null, "123" to null),
            ).forEach { row ->
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    row.forEach { (label, sub) ->
                        PreviewKey(text = label, sub = sub, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewKey(
    text: String,
    sub: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.background(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(5.dp),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (sub != null) {
                Text(
                    text = sub,
                    fontSize = 8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
