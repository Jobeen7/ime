package com.jobeen.ime.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.base.feedback.InputFeedbacks
import com.jobeen.ime.data.manager.KeyboardManager
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import com.jobeen.ime.ui.theme.prism.prismColors
import android.content.Intent
import com.jobeen.ime.ui.SymbolBarSettingsActivity
import com.jobeen.ime.ui.theme.prism.prismType

/** 键盘设置内部分类：长页按类分卡（不再先列分类、点进分类页）；
 * 直达某类时只渲染该类卡，输入行为直达单行卡阵列页。
 * 偏好键与回调一律不动。 */
internal enum class KeyboardCategory {
    SOUND, HAPTICS, GESTURE, DISPLAY, LAYOUT, BEHAVIOR,
}

/**
 * 键盘设置列表呈现的分类：输入行为已是设置二级页的一级行，
 * 不再在本页重复出现（2026-12-16 真机核查）；BEHAVIOR 分类
 * 本身保留，仍由「输入行为」入口直达。
 */
internal fun keyboardSettingsListCategories(): List<KeyboardCategory> =
    KeyboardCategory.entries.filter { it != KeyboardCategory.BEHAVIOR }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSettingsScreen(onBack: () -> Unit, initialCategory: String? = null) {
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

    // 直达分类（initialCategory 非空）：输入行为落单行卡阵列页，
    // 其余类只渲染该类卡；无直达时五类卡长页一次铺开，无分类列表层。
    val directCategory = initialCategory?.let { name ->
        KeyboardCategory.entries.firstOrNull { it.name == name }
    }
    BackHandler(enabled = directCategory != null) { onBack() }

    @Composable
    fun SoundCard() {
        HcCard {
            HcHeaderRow(
                title = categoryTitle(KeyboardCategory.SOUND),
                icon = categoryIcon(KeyboardCategory.SOUND),
            )
            HcSwitchRow(
                title = stringResource(R.string.key_sound),
                checked = keySoundEnabled,
                onCheckedChange = {
                    keySoundEnabled = it
                    KeyboardManager.Keyboard.Feedback.setSoundEnabled(context, it)
                },
            )
            HcValueSlider(
                title = stringResource(R.string.key_sound_volume),
                valueLabel = "${soundVolume.toInt()}%",
                value = soundVolume,
                range = 0f..100f,
                enabled = keySoundEnabled,
                onValueChange = {
                    soundVolume = it
                    KeyboardManager.Keyboard.Feedback.setSoundVolume(context, it.toInt())
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.key_custom_sound),
                checked = customSoundEnabled,
                enabled = keySoundEnabled,
                onCheckedChange = {
                    customSoundEnabled = it
                    KeyboardManager.Keyboard.Feedback.setCustomSoundEnabled(context, it)
                },
            )
            HcActionRow(
                title = stringResource(R.string.key_custom_sound_pick),
                subtitle = if (customSoundPath.isNotEmpty()) {
                    java.io.File(customSoundPath).name
                } else {
                    stringResource(R.string.key_custom_sound_none)
                },
                actionText = stringResource(R.string.key_custom_sound_pick),
                enabled = keySoundEnabled && customSoundEnabled,
                onAction = { soundPicker.launch(arrayOf("audio/*")) },
            )
            if (customSoundPath.isNotEmpty()) {
                HcActionRow(
                    title = stringResource(R.string.key_custom_sound_clear),
                    subtitle = null,
                    actionText = stringResource(R.string.key_custom_sound_clear),
                    enabled = true,
                    onAction = {
                        runCatching { java.io.File(customSoundPath).delete() }
                        customSoundPath = ""
                        KeyboardManager.Keyboard.Feedback.setCustomSoundPath(context, "")
                    },
                )
            }
            HcActionRow(
                title = stringResource(R.string.key_sound_preview),
                subtitle = null,
                actionText = stringResource(R.string.key_sound_preview),
                enabled = keySoundEnabled,
                onAction = { InputFeedbacks.previewSoundEffect(context) },
            )
            if (customSoundError) {
                Text(
                    text = stringResource(R.string.key_custom_sound_error),
                    style = prismType.footnote,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    @Composable
    fun HapticsCard() {
        HcCard {
            HcHeaderRow(
                title = categoryTitle(KeyboardCategory.HAPTICS),
                icon = categoryIcon(KeyboardCategory.HAPTICS),
            )
            HcSwitchRow(
                title = stringResource(R.string.key_vibration),
                checked = keyVibrationEnabled,
                onCheckedChange = {
                    keyVibrationEnabled = it
                    KeyboardManager.Keyboard.Feedback.setVibrationEnabled(context, it)
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.key_vibration_follow_system),
                checked = vibrationFollowSystem,
                enabled = keyVibrationEnabled,
                onCheckedChange = {
                    vibrationFollowSystem = it
                    KeyboardManager.Keyboard.Feedback.setVibrationFollowSystem(context, it)
                },
            )
            HcValueSlider(
                title = stringResource(R.string.key_vibration_amplitude),
                valueLabel = "${vibrationAmplitude.toInt()}%",
                value = vibrationAmplitude,
                range = 1f..100f,
                enabled = keyVibrationEnabled && !vibrationFollowSystem,
                onValueChange = {
                    vibrationAmplitude = it
                    KeyboardManager.Keyboard.Feedback.setVibrationAmplitude(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.key_vibration_duration),
                valueLabel = "${vibrationDurationMs.toInt()} ms",
                value = vibrationDurationMs,
                range = 5f..100f,
                enabled = keyVibrationEnabled,
                onValueChange = {
                    vibrationDurationMs = it
                    KeyboardManager.Keyboard.Feedback.setVibrationDurationMs(context, it.toInt())
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.key_release_vibration),
                checked = releaseVibrationEnabled,
                enabled = keyVibrationEnabled,
                onCheckedChange = {
                    releaseVibrationEnabled = it
                    KeyboardManager.Keyboard.Feedback.setReleaseVibrationEnabled(context, it)
                },
            )
        }
    }

    @Composable
    fun GestureCard() {
        HcCard {
            HcHeaderRow(
                title = categoryTitle(KeyboardCategory.GESTURE),
                icon = categoryIcon(KeyboardCategory.GESTURE),
            )
            HcValueSlider(
                title = stringResource(R.string.swipe_trigger_distance),
                valueLabel = "${swipeThreshold.toInt()}dp",
                value = swipeThreshold,
                range = 16f..80f,
                onValueChange = {
                    swipeThreshold = it
                    KeyboardManager.Keyboard.SwipeThreshold.setDp(context, it)
                },
            )
            HcValueSlider(
                title = stringResource(R.string.gesture_swipe_velocity),
                valueLabel = if (swipeVelocity.toInt() == 0) {
                    stringResource(R.string.gesture_swipe_velocity_unlimited)
                } else {
                    "${swipeVelocity.toInt()} px/s"
                },
                value = swipeVelocity,
                range = 0f..5000f,
                onValueChange = {
                    swipeVelocity = it
                    KeyboardManager.Keyboard.Gesture.setMinSwipeVelocityPxPerSec(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.gesture_long_press_timeout),
                valueLabel = "${longPressTimeoutMs.toInt()} ms",
                value = longPressTimeoutMs,
                range = 100f..1000f,
                onValueChange = {
                    longPressTimeoutMs = it
                    KeyboardManager.Keyboard.Gesture.setLongPressTimeoutMs(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.gesture_repeat_interval),
                valueLabel = "${repeatIntervalMs.toInt()} ms",
                value = repeatIntervalMs,
                range = 50f..500f,
                onValueChange = {
                    repeatIntervalMs = it
                    KeyboardManager.Keyboard.Gesture.setRepeatIntervalMs(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.gesture_double_tap_timeout),
                valueLabel = "${doubleTapTimeoutMs.toInt()} ms",
                value = doubleTapTimeoutMs,
                range = 100f..1000f,
                onValueChange = {
                    doubleTapTimeoutMs = it
                    KeyboardManager.Keyboard.Gesture.setDoubleTapTimeoutMs(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.gesture_slide_step),
                valueLabel = "${slideStepChars.toInt()} 字/步",
                value = slideStepChars,
                range = 1f..5f,
                onValueChange = {
                    slideStepChars = it
                    KeyboardManager.Keyboard.Gesture.setSlideStepChars(context, it.toInt())
                },
            )
        }
    }

    @Composable
    fun DisplayCard() {
        HcCard {
            HcHeaderRow(
                title = categoryTitle(KeyboardCategory.DISPLAY),
                icon = categoryIcon(KeyboardCategory.DISPLAY),
            )
            Spacer(Modifier.height(8.dp))
            // 预览框：键帽圆角/横间距/符号与提示显隐都取当前值现画，
            // 拖滑块或拨开关即时反映。
            HcPreviewBox {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyXGap.dp),
                ) {
                    listOf("q" to "1", "w" to "2", "e" to "3").forEach { (label, hint) ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(keyRadius.dp))
                                .background(prismColors.block),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = prismType.callout,
                                color = prismColors.label,
                            )
                            if (!hideSymbol && !hideHint) {
                                Text(
                                    text = hint,
                                    style = prismType.caption2,
                                    color = prismColors.secondaryLabel,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(end = 6.dp, top = 3.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                HcCandidateChip(text = stringResource(R.string.keyboard_settings))
            }
            HcSwitchRow(
                title = stringResource(R.string.mnemonic_hints),
                checked = mnemonicEnabled,
                onCheckedChange = {
                    mnemonicEnabled = it
                    KeyboardManager.Keyboard.Mnemonic.setEnabled(context, it)
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.decoration_effects),
                checked = decorationEnabled,
                onCheckedChange = {
                    decorationEnabled = it
                    KeyboardManager.Keyboard.Decoration.setEnabled(context, it)
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.key_border_show),
                checked = keyBorderEnabled,
                onCheckedChange = {
                    keyBorderEnabled = it
                    KeyboardManager.Keyboard.KeyBorderStroke.setEnabled(context, it)
                },
            )
            HcSwitchRow(
                title = stringResource(R.string.display_hide_symbol),
                checked = hideSymbol,
                onCheckedChange = {
                    hideSymbol = it
                    KeyboardManager.Keyboard.Display.setHideSymbol(context, it)
                },
                subtitle = stringResource(R.string.display_hide_symbol_note),
            )
            HcSwitchRow(
                title = stringResource(R.string.display_hide_hint),
                checked = hideHint,
                onCheckedChange = {
                    hideHint = it
                    KeyboardManager.Keyboard.Display.setHideHint(context, it)
                },
                subtitle = stringResource(R.string.display_hide_hint_note),
            )
            HcValueSlider(
                title = stringResource(R.string.key_corner_radius),
                valueLabel = "${keyRadius.toInt()} dp",
                value = keyRadius,
                range = 0f..32f,
                onValueChange = {
                    keyRadius = it
                    KeyboardManager.Keyboard.KeyRadius.setDp(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.key_x_gap),
                valueLabel = "${keyXGap.toInt()} dp",
                value = keyXGap,
                range = 0f..16f,
                onValueChange = {
                    keyXGap = it
                    KeyboardManager.Keyboard.Gap.setHorizontalDp(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.key_y_gap),
                valueLabel = "${keyYGap.toInt()} dp",
                value = keyYGap,
                range = 0f..16f,
                onValueChange = {
                    keyYGap = it
                    KeyboardManager.Keyboard.Gap.setVerticalDp(context, it.toInt())
                },
            )
        }
    }

    @Composable
    fun LayoutCard() {
        HcCard {
            HcHeaderRow(
                title = categoryTitle(KeyboardCategory.LAYOUT),
                icon = categoryIcon(KeyboardCategory.LAYOUT),
            )
            HcValueSlider(
                title = stringResource(R.string.keyboard_height),
                valueLabel = "${keyboardHeight.toInt()}%",
                value = keyboardHeight,
                range = 20f..50f,
                onValueChange = {
                    keyboardHeight = it
                    KeyboardManager.Keyboard.setHeightPercent(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.keyboard_height_landscape),
                valueLabel = "${keyboardHeightLandscape.toInt()}%",
                value = keyboardHeightLandscape,
                range = 30f..70f,
                onValueChange = {
                    keyboardHeightLandscape = it
                    KeyboardManager.Keyboard.setHeightPercentLandscape(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.horizontal_padding),
                valueLabel = "${horizontalPadding.toInt()} dp",
                value = horizontalPadding,
                range = 0f..20f,
                onValueChange = {
                    horizontalPadding = it
                    KeyboardManager.Keyboard.Padding.setHorizontalDp(context, it.toInt())
                },
            )
            HcValueSlider(
                title = stringResource(R.string.bottom_padding),
                valueLabel = "${bottomPadding.toInt()} dp",
                value = bottomPadding,
                range = 0f..40f,
                onValueChange = {
                    bottomPadding = it
                    KeyboardManager.Keyboard.Padding.setBottomDp(context, it.toInt())
                },
            )
        }
    }

    // 独立单行卡阵列：无滑块的开关项各占一张单行卡（卡间 10dp）。
    @Composable
    fun SingleRowArray(showDisplay: Boolean = true, showLayout: Boolean = true) {
        if (showDisplay) {
        HcSingleRowCard(
            title = stringResource(R.string.key_ripple_effect),
            icon = Icons.Outlined.Palette,
            checked = rippleEnabled,
            onCheckedChange = {
                rippleEnabled = it
                KeyboardManager.Keyboard.RippleEffect.setEnabled(context, it)
            },
        )
        Spacer(Modifier.height(10.dp))
        HcSingleRowCard(
            title = stringResource(R.string.expand_border),
            icon = Icons.Outlined.AspectRatio,
            checked = expandBorder,
            onCheckedChange = {
                expandBorder = it
                KeyboardManager.Keyboard.ExpandBorder.setEnabled(context, it)
            },
        )
        Spacer(Modifier.height(10.dp))
        }
        if (showLayout) {
        HcSingleRowCard(
            title = stringResource(R.string.ignore_system_insets),
            icon = Icons.Outlined.Keyboard,
            checked = ignoreInsets,
            onCheckedChange = {
                ignoreInsets = it
                KeyboardManager.Keyboard.setIgnoreInsets(context, it)
            },
        )
        }
    }

    SettingsPageScaffold(
        // 标题跟随直达分类：直达「输入行为」落页标题即输入行为；
        // 长页态仍键盘设置。
        title = directCategory?.let { categoryTitle(it) }
            ?: stringResource(R.string.keyboard_settings),
        onBack = onBack,
    ) {
        when (directCategory) {
            KeyboardCategory.BEHAVIOR -> {
                // 输入行为：独立单行卡阵列（卡间 10dp、20dp 主题色图标、
                // 无副标题、尾开关/设置药丸）；符号入口保留双行形态入卡。
                HcSingleRowCard(
                    title = stringResource(R.string.symbol_pairing),
                    icon = Icons.Outlined.FormatQuote,
                    checked = symbolPairingEnabled,
                    onCheckedChange = {
                        symbolPairingEnabled = it
                        KeyboardManager.Keyboard.SymbolPairing.setEnabled(context, it)
                    },
                )
                Spacer(Modifier.height(10.dp))
                HcTwoLineRowCard(
                    title = stringResource(R.string.symbol_bar_number_title),
                    subtitle = stringResource(R.string.symbol_bar_number_subtitle),
                    icon = Icons.Outlined.Dialpad,
                    onClick = {
                        context.startActivity(
                            Intent(context, SymbolBarSettingsActivity::class.java)
                                .putExtra(
                                    SymbolBarSettingsActivity.EXTRA_KIND,
                                    SymbolBarKind.NUMBER.name,
                                )
                                .addFlags(
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                                ),
                        )
                    },
                    trailing = {
                        HcPillAction(
                            text = "设置",
                            onClick = {
                                context.startActivity(
                                    Intent(context, SymbolBarSettingsActivity::class.java)
                                        .putExtra(
                                            SymbolBarSettingsActivity.EXTRA_KIND,
                                            SymbolBarKind.NUMBER.name,
                                        )
                                        .addFlags(
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                                        ),
                                )
                            },
                        )
                    },
                )
                Spacer(Modifier.height(10.dp))
                HcTwoLineRowCard(
                    title = stringResource(R.string.symbol_bar_t9_title),
                    subtitle = stringResource(R.string.symbol_bar_t9_subtitle),
                    icon = Icons.Outlined.GridView,
                    onClick = {
                        context.startActivity(
                            Intent(context, SymbolBarSettingsActivity::class.java)
                                .putExtra(
                                    SymbolBarSettingsActivity.EXTRA_KIND,
                                    SymbolBarKind.T9.name,
                                )
                                .addFlags(
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                                ),
                        )
                    },
                    trailing = {
                        HcPillAction(
                            text = "设置",
                            onClick = {
                                context.startActivity(
                                    Intent(context, SymbolBarSettingsActivity::class.java)
                                        .putExtra(
                                            SymbolBarSettingsActivity.EXTRA_KIND,
                                            SymbolBarKind.T9.name,
                                        )
                                        .addFlags(
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                                        ),
                                )
                            },
                        )
                    },
                )
                Spacer(Modifier.height(20.dp))
            }
            KeyboardCategory.SOUND -> {
                SoundCard()
                Spacer(Modifier.height(20.dp))
                HapticsCard()
                Spacer(Modifier.height(20.dp))
            }
            KeyboardCategory.HAPTICS -> {
                HapticsCard()
                Spacer(Modifier.height(20.dp))
            }
            KeyboardCategory.GESTURE -> {
                GestureCard()
                Spacer(Modifier.height(20.dp))
            }
            KeyboardCategory.DISPLAY -> {
                DisplayCard()
                Spacer(Modifier.height(14.dp))
                SingleRowArray(showLayout = false)
                Spacer(Modifier.height(20.dp))
            }
            KeyboardCategory.LAYOUT -> {
                LayoutCard()
                Spacer(Modifier.height(14.dp))
                SingleRowArray(showDisplay = false)
                Spacer(Modifier.height(20.dp))
            }
            null -> {
                SoundCard()
                Spacer(Modifier.height(14.dp))
                HapticsCard()
                Spacer(Modifier.height(14.dp))
                GestureCard()
                Spacer(Modifier.height(14.dp))
                DisplayCard()
                Spacer(Modifier.height(14.dp))
                LayoutCard()
                Spacer(Modifier.height(14.dp))
                SingleRowArray()
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** 行内滑块：标题＋右侧当前值＋[HcSliderBlock] 常驻滑块（不弹窗）。 */
@Composable
private fun HcValueSlider(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .rowAnchor(title),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = prismType.callout,
                color = if (enabled) prismColors.label else prismColors.tertiaryLabel,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueLabel,
                style = prismType.subheadline,
                color = prismColors.secondaryLabel,
            )
        }
        HcSliderBlock(
            title = null,
            value = value,
            range = range,
            enabled = enabled,
            startLabel = "",
            endLabel = "",
            onValueChange = onValueChange,
        )
    }
}

/** 卡内动作行：标题（＋副标题）＋右侧设置药丸。 */
@Composable
private fun HcActionRow(
    title: String,
    subtitle: String?,
    actionText: String,
    enabled: Boolean,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .rowAnchor(title),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = prismType.callout,
                color = prismColors.label,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        HcPillAction(text = actionText, onClick = onAction, enabled = enabled)
    }
}

/** 键盘分类的标题／副标题／图标：一次分发，加一类只改此处。 */
private data class CategoryMeta(
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector,
)

private fun categoryMeta(category: KeyboardCategory): CategoryMeta = when (category) {
    KeyboardCategory.SOUND -> CategoryMeta(
        R.string.kb_cat_sound, R.string.kb_cat_sound_desc, Icons.Outlined.VolumeUp,
    )
    KeyboardCategory.HAPTICS -> CategoryMeta(
        R.string.kb_cat_haptics, R.string.kb_cat_haptics_desc, Icons.Outlined.Vibration,
    )
    KeyboardCategory.GESTURE -> CategoryMeta(
        R.string.kb_cat_gesture, R.string.kb_cat_gesture_desc, Icons.Outlined.Gesture,
    )
    KeyboardCategory.DISPLAY -> CategoryMeta(
        R.string.kb_cat_display, R.string.kb_cat_display_desc, Icons.Outlined.Palette,
    )
    KeyboardCategory.LAYOUT -> CategoryMeta(
        R.string.keyboard_layout, R.string.kb_cat_layout_desc, Icons.Outlined.AspectRatio,
    )
    KeyboardCategory.BEHAVIOR -> CategoryMeta(
        R.string.kb_cat_behavior, R.string.kb_cat_behavior_desc, Icons.Outlined.Tune,
    )
}

@Composable
private fun categoryTitle(category: KeyboardCategory): String =
    stringResource(categoryMeta(category).titleRes)

private fun categoryIcon(category: KeyboardCategory): ImageVector =
    categoryMeta(category).icon
