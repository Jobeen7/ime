package com.jobeen.ime.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.base.feedback.InputFeedbacks
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow

/** 键盘设置内部分类（2026-10-29 批量第 3 项）：原“按键设置”大组按
 * 参考分类拆为 6 类，先列分类、点进分类页；偏好键与回调一律不动。 */
private enum class KeyboardCategory {
    SOUND, HAPTICS, GESTURE, DISPLAY, LAYOUT, BEHAVIOR,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var keySoundEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.getSoundEnabled(context))
    }
    var keyVibrationEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.getVibrationEnabled(context))
    }
    var vibrationFollowSystem by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.getVibrationFollowSystem(context))
    }
    var vibrationAmplitude by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Feedback.getVibrationAmplitude(context).toFloat())
    }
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
    var soundVolume by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Feedback.getSoundVolume(context).toFloat())
    }
    var customSoundEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.isCustomSoundEnabled(context))
    }
    var customSoundPath by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.getCustomSoundPath(context))
    }
    var customSoundError by remember { mutableStateOf(false) }
    var vibrationDurationMs by remember {
        mutableFloatStateOf(KeyboardManager.Keyboard.Feedback.getVibrationDurationMs(context).toFloat())
    }
    var releaseVibrationEnabled by remember {
        mutableStateOf(KeyboardManager.Keyboard.Feedback.isReleaseVibrationEnabled(context))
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

    // 自定义音效文件选择：复制进应用私有目录（不持有外部 uri 权限），≤5MB
    val soundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        customSoundError = false
        val imported = runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return@runCatching null
            input.use { stream ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                var overflow = false
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > 5L * 1024 * 1024) {
                        overflow = true
                        break
                    }
                    out.write(buf, 0, n)
                }
                if (overflow) return@runCatching null
                val mime = context.contentResolver.getType(uri)
                val ext = when (mime) {
                    "audio/mpeg" -> "mp3"
                    "audio/wav", "audio/x-wav" -> "wav"
                    "audio/ogg" -> "ogg"
                    else -> uri.lastPathSegment
                        ?.substringAfterLast('.', "")
                        ?.lowercase()
                        .orEmpty()
                        .ifEmpty { "bin" }
                }
                val file = java.io.File(context.filesDir, "custom_key_sound.$ext")
                file.writeBytes(out.toByteArray())
                file.absolutePath
            }
        }.getOrNull()
        if (imported != null) {
            val old = customSoundPath
            if (old.isNotEmpty() && old != imported) runCatching { java.io.File(old).delete() }
            customSoundPath = imported
            KeyboardManager.Keyboard.Feedback.setCustomSoundPath(context, imported)
        } else {
            customSoundError = true
        }
    }

    var category by remember { mutableStateOf<KeyboardCategory?>(null) }
    BackHandler(enabled = category != null) { category = null }

    SettingsPageScaffold(
        title = category?.let { categoryTitle(it) }
            ?: stringResource(R.string.keyboard_settings),
        onBack = { if (category != null) category = null else onBack() },
    ) {
        val open = category
        if (open == null) {
            KeyboardPreviewCard()
            GroupCard {
                KeyboardCategory.entries.forEach { cat ->
                    NavRow(
                        title = categoryTitle(cat),
                        subtitle = categorySubtitle(cat),
                        onClick = { category = cat },
                        icon = categoryIcon(cat),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            // K3：符号栏收进本页末尾，不占导航入口。
            GroupHead(
                icon = FeatherIcons.list,
                title = stringResource(R.string.ui_kbd_section_symbol_bar_title),
                subtitle = stringResource(R.string.ui_kbd_section_symbol_bar_sub),
            )
            GroupCard {
                SymbolBarSection()
            }
            Spacer(Modifier.height(20.dp))
        } else {
            GroupHead(
                icon = categoryIcon(open),
                title = categoryTitle(open),
                subtitle = categoryGroupSubtitle(open),
            )
            GroupCard {
                when (open) {
                        KeyboardCategory.SOUND -> {
                            SwitchRow(
                                title = stringResource(R.string.key_sound),
                                subtitle = stringResource(R.string.ui_keyboard_key_sound_desc),
                                checked = keySoundEnabled,
                                onCheckedChange = {
                                    keySoundEnabled = it
                                    KeyboardManager.Keyboard.Feedback.setSoundEnabled(context, it)
                                },
                            )
                            SliderRow(
                                title = stringResource(R.string.key_sound_volume),
                                value = soundVolume,
                                defaultValue = 100f,
                                valueLabel = "${soundVolume.toInt()}%",
                                range = 0f..100f,
                                enabled = keySoundEnabled,
                                onValueChange = {
                                    soundVolume = it
                                    KeyboardManager.Keyboard.Feedback.setSoundVolume(context, it.toInt())
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.key_custom_sound),
                                subtitle = stringResource(R.string.ui_keyboard_custom_sound_desc),
                                checked = customSoundEnabled,
                                enabled = keySoundEnabled,
                                onCheckedChange = {
                                    customSoundEnabled = it
                                    KeyboardManager.Keyboard.Feedback.setCustomSoundEnabled(context, it)
                                },
                            )
                            ActionRow(
                                title = stringResource(R.string.key_custom_sound_pick),
                                subtitle = if (customSoundPath.isNotEmpty()) {
                                    java.io.File(customSoundPath).name
                                } else {
                                    stringResource(R.string.key_custom_sound_none)
                                },
                                trailing = {
                                    CustomSoundButton(
                                        text = stringResource(R.string.ui_keyboard_choose),
                                        onClick = { soundPicker.launch(arrayOf("audio/*")) },
                                        enabled = keySoundEnabled && customSoundEnabled,
                                    )
                                },
                            )
                            if (customSoundPath.isNotEmpty()) {
                                ActionRow(
                                    title = stringResource(R.string.key_custom_sound_clear),
                                    trailing = {
                                        CustomSoundButton(
                                            text = stringResource(R.string.key_custom_sound_clear),
                                            onClick = {
                                                runCatching { java.io.File(customSoundPath).delete() }
                                                customSoundPath = ""
                                                KeyboardManager.Keyboard.Feedback.setCustomSoundPath(context, "")
                                            },
                                        )
                                    },
                                )
                            }
                            ActionRow(
                                title = stringResource(R.string.key_sound_preview),
                                trailing = {
                                    CustomSoundButton(
                                        text = stringResource(R.string.key_sound_preview),
                                        onClick = { InputFeedbacks.previewSoundEffect(context) },
                                        enabled = keySoundEnabled,
                                    )
                                },
                            )
                            if (customSoundError) {
                                Text(
                                    text = stringResource(R.string.key_custom_sound_error),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        KeyboardCategory.HAPTICS -> {
                            SwitchRow(
                                title = stringResource(R.string.key_vibration),
                                subtitle = stringResource(R.string.ui_keyboard_key_vibration_desc),
                                checked = keyVibrationEnabled,
                                onCheckedChange = {
                                    keyVibrationEnabled = it
                                    KeyboardManager.Keyboard.Feedback.setVibrationEnabled(context, it)
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.key_vibration_follow_system),
                                subtitle = stringResource(R.string.ui_keyboard_vibration_follow_system_desc),
                                checked = vibrationFollowSystem,
                                enabled = keyVibrationEnabled,
                                onCheckedChange = {
                                    vibrationFollowSystem = it
                                    KeyboardManager.Keyboard.Feedback.setVibrationFollowSystem(context, it)
                                },
                            )
                            SliderRow(
                                title = stringResource(R.string.key_vibration_amplitude),
                                value = vibrationAmplitude,
                                defaultValue = 100f,
                                valueLabel = "${vibrationAmplitude.toInt()}%",
                                range = 1f..100f,
                                enabled = keyVibrationEnabled && !vibrationFollowSystem,
                                onValueChange = {
                                    vibrationAmplitude = it
                                    KeyboardManager.Keyboard.Feedback.setVibrationAmplitude(context, it.toInt())
                                },
                            )
                            SliderRow(
                                title = stringResource(R.string.key_vibration_duration),
                                value = vibrationDurationMs,
                                defaultValue = 15f,
                                valueLabel = "${vibrationDurationMs.toInt()} ms",
                                range = 5f..100f,
                                enabled = keyVibrationEnabled,
                                onValueChange = {
                                    vibrationDurationMs = it
                                    KeyboardManager.Keyboard.Feedback.setVibrationDurationMs(context, it.toInt())
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.key_release_vibration),
                                subtitle = stringResource(R.string.ui_keyboard_release_vibration_desc),
                                checked = releaseVibrationEnabled,
                                enabled = keyVibrationEnabled,
                                onCheckedChange = {
                                    releaseVibrationEnabled = it
                                    KeyboardManager.Keyboard.Feedback.setReleaseVibrationEnabled(context, it)
                                },
                            )
                        }
                        KeyboardCategory.GESTURE -> {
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
                            )
                        }
                        KeyboardCategory.DISPLAY -> {
                            SwitchRow(
                                title = stringResource(R.string.mnemonic_hints),
                                subtitle = stringResource(R.string.ui_keyboard_mnemonic_desc),
                                checked = mnemonicEnabled,
                                onCheckedChange = {
                                    mnemonicEnabled = it
                                    KeyboardManager.Keyboard.Mnemonic.setEnabled(context, it)
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.decoration_effects),
                                subtitle = stringResource(R.string.ui_keyboard_decoration_desc),
                                checked = decorationEnabled,
                                onCheckedChange = {
                                    decorationEnabled = it
                                    KeyboardManager.Keyboard.Decoration.setEnabled(context, it)
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.key_ripple_effect),
                                subtitle = stringResource(R.string.ui_keyboard_ripple_desc),
                                checked = rippleEnabled,
                                onCheckedChange = {
                                    rippleEnabled = it
                                    KeyboardManager.Keyboard.RippleEffect.setEnabled(context, it)
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.key_border_show),
                                subtitle = stringResource(R.string.ui_keyboard_key_border_desc),
                                checked = keyBorderEnabled,
                                onCheckedChange = {
                                    keyBorderEnabled = it
                                    KeyboardManager.Keyboard.KeyBorderStroke.setEnabled(context, it)
                                },
                            )
                            SwitchRow(
                                title = stringResource(R.string.expand_border),
                                subtitle = stringResource(R.string.ui_keyboard_expand_border_desc),
                                checked = expandBorder,
                                onCheckedChange = {
                                    expandBorder = it
                                    KeyboardManager.Keyboard.ExpandBorder.setEnabled(context, it)
                                },
                            )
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
                                subtitle = stringResource(R.string.display_hide_hint_note),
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
                            )
                        }
                        KeyboardCategory.LAYOUT -> {
                            SliderRow(
                                title = stringResource(R.string.keyboard_height),
                                value = keyboardHeight,
                                defaultValue = 24f,
                                valueLabel = "${keyboardHeight.toInt()}%",
                                range = 20f..50f,
                                onValueChange = {
                                    keyboardHeight = it
                                    KeyboardManager.Keyboard.setHeightPercent(context, it.toInt())
                                },
                            )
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
                            )
                            SwitchRow(
                                title = stringResource(R.string.ignore_system_insets),
                                subtitle = stringResource(R.string.ui_keyboard_ignore_insets_desc),
                                checked = ignoreInsets,
                                onCheckedChange = {
                                    ignoreInsets = it
                                    KeyboardManager.Keyboard.setIgnoreInsets(context, it)
                                },
                            )
                        }
                        KeyboardCategory.BEHAVIOR -> {
                            SwitchRow(
                                title = stringResource(R.string.symbol_pairing),
                                subtitle = stringResource(R.string.ui_keyboard_symbol_pairing_desc),
                                checked = symbolPairingEnabled,
                                onCheckedChange = {
                                    symbolPairingEnabled = it
                                    KeyboardManager.Keyboard.SymbolPairing.setEnabled(context, it)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
    }
}

/** v3 组头（ghead，施工单 11 G9；mockup build-v3.py 的 .ghead/.gicon 为准）：
 * 34dp 图标框（10dp 圆角、1dp 中性描边、透明底）＋17sp 加粗标题＋13sp 副标题。
 * 与候选页、符号栏区共用（同包内直接调用）。
 * 注意：这里不用 SettingsGroup——它的标题行没有副标题插槽，且本页的组
 * 恒展开（defaultExpanded 恒 true），ghead＋GroupCard 与原来行为一致。 */
@Composable
fun GroupHead(
    icon: ImageVector,
    title: String,
    subtitle: String,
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
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 按键样式实时预览卡（施工单 11 K1；mockup 屏 11–12 的迷你九宫格）。
 * 静态展示、不可交互：代码里没有现成的预览组件可复用（SettingsLegend
 * 不在本仓库检出内），按 mockup 的 kbd_preview() 画静态格。
 * mockup 的 CSS grid 会把“中/En”挤到第 5 行（发送键纵跨两行占了
 * 第 4 行第 5 列），这里保持 4 行：空格键在左区按 2 份宽画，
 * “中/En”留在第 4 行末尾——键一个不少，只是排布不断行。
 */
@Composable
private fun KeyboardPreviewCard() {
    GroupCard {
        Text(
            text = stringResource(R.string.ui_kbd_preview_title),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            PreviewKeyRow(
                listOf(
                    PreviewKey("，", null),
                    PreviewKey("@/.", "1"),
                    PreviewKey("ABC", "2"),
                    PreviewKey("DEF", "3"),
                    PreviewKey("⌫", null),
                ),
            )
            PreviewKeyRow(
                listOf(
                    PreviewKey("。", null),
                    PreviewKey("GHI", "4"),
                    PreviewKey("JKL", "5"),
                    PreviewKey("MNO", "6"),
                    PreviewKey("换行", null),
                ),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(98.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
            ) {
                Column(
                    modifier = Modifier.weight(4f),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                ) {
                    PreviewKeyRow(
                        listOf(
                            PreviewKey("？", null),
                            PreviewKey("PQRS", "7"),
                            PreviewKey("TUV", "8"),
                            PreviewKey("WXYZ", "9"),
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    ) {
                        PreviewKeyCell(PreviewKey("123", null), Modifier.weight(1f))
                        PreviewKeyCell(PreviewKey("，", null), Modifier.weight(1f))
                        PreviewKeyCell(PreviewKey("jobeen", null, isSpace = true), Modifier.weight(2f))
                        PreviewKeyCell(PreviewKey("中/En", null), Modifier.weight(1f))
                    }
                }
                PreviewKeyCell(
                    PreviewKey("发送", null),
                    Modifier.weight(1f),
                    height = 98.dp,
                )
            }
        }
    }
}

private data class PreviewKey(
    val label: String,
    val small: String?,
    val isSpace: Boolean = false,
)

@Composable
private fun PreviewKeyRow(keys: List<PreviewKey>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { key ->
            PreviewKeyCell(key, Modifier.weight(1f))
        }
    }
}

@Composable
private fun PreviewKeyCell(
    key: PreviewKey,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 46.dp,
) {
    Box(
        modifier = modifier
            .height(height)
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                RoundedCornerShape(8.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (key.small != null) {
                Text(
                    text = key.small,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = key.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                // mockup .key.space 是绿色斜体签名（Bin 皮肤原样）。
                color = if (key.isSpace) androidx.compose.ui.graphics.Color(0xFF58B98A)
                else MaterialTheme.colorScheme.onSurface,
                fontStyle = if (key.isSpace) androidx.compose.ui.text.font.FontStyle.Italic
                else androidx.compose.ui.text.font.FontStyle.Normal,
            )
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

@Composable
private fun categoryTitle(category: KeyboardCategory): String = when (category) {
    KeyboardCategory.SOUND -> stringResource(R.string.kb_cat_sound)
    KeyboardCategory.HAPTICS -> stringResource(R.string.kb_cat_haptics)
    KeyboardCategory.GESTURE -> stringResource(R.string.kb_cat_gesture)
    KeyboardCategory.DISPLAY -> stringResource(R.string.kb_cat_display)
    KeyboardCategory.LAYOUT -> stringResource(R.string.keyboard_layout)
    KeyboardCategory.BEHAVIOR -> stringResource(R.string.kb_cat_behavior)
}

@Composable
private fun categorySubtitle(category: KeyboardCategory): String = when (category) {
    KeyboardCategory.SOUND -> stringResource(R.string.kb_cat_sound_desc)
    KeyboardCategory.HAPTICS -> stringResource(R.string.kb_cat_haptics_desc)
    KeyboardCategory.GESTURE -> stringResource(R.string.kb_cat_gesture_desc)
    KeyboardCategory.DISPLAY -> stringResource(R.string.kb_cat_display_desc)
    KeyboardCategory.LAYOUT -> stringResource(R.string.kb_cat_layout_desc)
    KeyboardCategory.BEHAVIOR -> stringResource(R.string.kb_cat_behavior_desc)
}

/** v3 组头副标题（施工单 11 G9）：5 组复用 strings.xml 已有的 kb_cat_*_desc，
// 只有布局尺寸与 mockup 不同（现有 kb_cat_layout_desc 是“高度、边距与系统边距”），
// 用 strings_v3_kbd.xml 新增的 ui_kbd_group_layout_sub（“间隔、高度与边距”）。 */
@Composable
private fun categoryGroupSubtitle(category: KeyboardCategory): String = when (category) {
    KeyboardCategory.SOUND -> stringResource(R.string.kb_cat_sound_desc)
    KeyboardCategory.HAPTICS -> stringResource(R.string.kb_cat_haptics_desc)
    KeyboardCategory.GESTURE -> stringResource(R.string.kb_cat_gesture_desc)
    KeyboardCategory.DISPLAY -> stringResource(R.string.kb_cat_display_desc)
    KeyboardCategory.LAYOUT -> stringResource(R.string.ui_kbd_group_layout_sub)
    KeyboardCategory.BEHAVIOR -> stringResource(R.string.kb_cat_behavior_desc)
}

/**
 * v3 组头图标（Feather，施工单 11 G9：与标题相关；mockup 的 ICONS 里
 * 没有音量图标，声音组用最接近的音频图标 mic——见报告）。
 * 声音 mic／触感 zap／手势 sliders／按键显示 type／布局尺寸 grid／输入行为 settings。
 * 导航行图标与组头图标共用同一映射（原 Material 图标随之撤掉）。
 */
private fun categoryIcon(category: KeyboardCategory): ImageVector = when (category) {
    KeyboardCategory.SOUND -> FeatherIcons.mic
    KeyboardCategory.HAPTICS -> FeatherIcons.zap
    KeyboardCategory.GESTURE -> FeatherIcons.sliders
    KeyboardCategory.DISPLAY -> FeatherIcons.type
    KeyboardCategory.LAYOUT -> FeatherIcons.grid
    KeyboardCategory.BEHAVIOR -> FeatherIcons.settings
}
