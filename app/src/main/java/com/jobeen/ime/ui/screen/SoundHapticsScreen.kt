package com.jobeen.ime.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.base.feedback.InputFeedbacks
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow

/** v5 按键音与震动页：从键盘设置页 SOUND／HAPTICS 两个分类拆出拼成一页；
 * 行、偏好键、取值范围、启用逻辑全部原文搬，只改排版（两组上下排布，
 * 值右对齐由 SliderRow／ActionRow 共享组件本身保证）。
 * 注意：“选择音效文件”行只在开启自定义音效后出现（设计图屏 6）；
 * 清除行同条件（且须已有自定义音效文件）。 */
@Composable
fun SoundHapticsScreen(onBack: () -> Unit) {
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

    SettingsPageScaffold(
        title = stringResource(R.string.sound_haptics_title),
        onBack = onBack,
    ) {
        SettingsGroup(title = stringResource(R.string.kb_cat_sound)) {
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
            if (customSoundEnabled) {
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
                showDivider = false,
            )
            if (customSoundError) {
                Text(
                    text = stringResource(R.string.key_custom_sound_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        SettingsGroup(title = stringResource(R.string.kb_cat_haptics)) {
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
                showDivider = false,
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
