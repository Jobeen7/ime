package com.jobeen.ime.ui.screen

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.ClipboardEntryLocator
import com.jobeen.ime.data.manager.ClipboardManager
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClipboardScreen(onBack: () -> Unit, initialClipboardId: Long = -1L) {
    val context = LocalContext.current

    // clipboard?id= 落点（WO52 4.2 遗留项，镜像 phrase?id=）：
    // 只带 id 进页时才读历史并定位；不带 id 时本页与原来完全一致。
    var deepLinkEntries by remember { mutableStateOf<List<ClipboardManager.Entry>?>(null) }
    val targetIndex = deepLinkEntries
        ?.let { ClipboardEntryLocator.indexOf(it, initialClipboardId) } ?: -1
    LaunchedEffect(initialClipboardId) {
        if (initialClipboardId > 0) {
            deepLinkEntries = ClipboardManager.getEntriesOrNull(context)
        }
    }

    var maxEntries by remember { mutableFloatStateOf(ClipboardManager.getMaxEntries(context).toFloat()) }
    var retentionDays by remember { mutableFloatStateOf(ClipboardManager.getRetentionDays(context).toFloat()) }
    var listeningEnabled by remember {
        mutableStateOf(ClipboardManager.isListeningEnabled(context))
    }
    var promptEnabled by remember {
        mutableStateOf(ClipboardManager.isPromptEnabled(context))
    }
    var autoExtractCode by remember {
        mutableStateOf(ClipboardManager.isAutoExtractCodeEnabled(context))
    }
    var dedupEnabled by remember {
        mutableStateOf(ClipboardManager.isDedupEnabled(context))
    }
    var returnAfterPaste by remember {
        mutableStateOf(ClipboardManager.isReturnAfterPasteEnabled(context))
    }

    // 新短信验证码自动复制（上游 1.16.8 权限联动口径）：开关与
    // RECEIVE_SMS 授权状态双向同步；拒绝后给出去系统设置手动开的指引；
    // 从系统设置回来授权后自动打开（ON_RESUME 回补）。
    fun hasSmsPermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECEIVE_SMS,
    ) == PackageManager.PERMISSION_GRANTED
    var smsCodeEnabled by remember {
        mutableStateOf(ClipboardManager.isSmsCodeEnabled(context) && hasSmsPermission())
    }
    var smsDenied by rememberSaveable { mutableStateOf(false) }
    fun setSmsCodeEnabled(value: Boolean) {
        ClipboardManager.setSmsCodeEnabled(context, value)
        smsCodeEnabled = value
    }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        smsDenied = !granted
        setSmsCodeEnabled(granted)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasSmsPermission()
                if (smsDenied && granted) {
                    smsDenied = false
                    setSmsCodeEnabled(true)
                } else {
                    smsCodeEnabled = granted && ClipboardManager.isSmsCodeEnabled(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.clipboard_manager),
        onBack = onBack,
        // 目标行经 rowAnchor 注册同名锚点，脚手架等锚点出现后滚到该条。
        focusTitle = if (targetIndex >= 0) "clipboard_entry_$initialClipboardId" else null,
    ) {
        SettingsGroup(title = stringResource(R.string.clipboard_listening)) {
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = stringResource(R.string.clipboard_listening),
                    checked = listeningEnabled,
                    onCheckedChange = {
                        listeningEnabled = it
                        ClipboardManager.setListeningEnabled(context, it)
                    },
                )
                SwitchRow(
                    title = stringResource(R.string.clipboard_prompt_bar),
                    checked = promptEnabled,
                    onCheckedChange = {
                        promptEnabled = it
                        ClipboardManager.setPromptEnabled(context, it)
                    },
                    enabled = listeningEnabled,
                    showDivider = true,
                )
                if (!listeningEnabled) {
                    Text(
                        text = stringResource(R.string.clipboard_banner_requires_listener),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                }
            }


            SettingsGroup(title = stringResource(R.string.clipboard_history)) {
                Spacer(Modifier.height(4.dp))
                SliderRow(
                    title = stringResource(R.string.clipboard_max_entries),
                    value = maxEntries,
                    defaultValue = 100f,
                    valueLabel = stringResource(R.string.clipboard_max_entries_value, maxEntries.toInt()),
                    range = 20f..100f,
                    // 拖动只更新本地显示：setMaxEntries 会立即按新上限裁剪历史，
                    // 逐帧调用会把途经低点的裁剪全打出去（拖回高位也恢复不了）
                    onValueChange = { maxEntries = it },
                    onValueChangeFinished = {
                        ClipboardManager.setMaxEntries(context, maxEntries.toInt())
                    },
                    showDivider = true,
                )
                SliderRow(
                    title = stringResource(R.string.clipboard_retention_days),
                    value = retentionDays,
                    defaultValue = 30f,
                    valueLabel = stringResource(R.string.clipboard_retention_days_value, retentionDays.toInt()),
                    range = 1f..365f,
                    onValueChange = {
                        retentionDays = it
                        ClipboardManager.setRetentionDays(context, it.toInt())
                    },
                )
            }


            SettingsGroup(title = stringResource(R.string.clipboard_rules)) {
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = stringResource(R.string.clipboard_dedup),
                    checked = dedupEnabled,
                    onCheckedChange = {
                        dedupEnabled = it
                        ClipboardManager.setDedupEnabled(context, it)
                    },
                    showDivider = true,
                )
                SwitchRow(
                    title = stringResource(R.string.clipboard_return_after_paste),
                    checked = returnAfterPaste,
                    onCheckedChange = {
                        returnAfterPaste = it
                        ClipboardManager.setReturnAfterPasteEnabled(context, it)
                    },
                    showDivider = true,
                )
                SwitchRow(
                    title = stringResource(R.string.clipboard_auto_extract_code),
                    checked = autoExtractCode,
                    onCheckedChange = {
                        autoExtractCode = it
                        ClipboardManager.setAutoExtractCodeEnabled(context, it)
                    },
                    // 前置提示（WO52 5.2 依赖链：监听 → 提示条 → 自动提取）：
                    // 任一前置未开时开关不可用，并显示缺哪一项。
                    enabled = listeningEnabled && promptEnabled,
                )
                if (!listeningEnabled) {
                    Text(
                        text = stringResource(R.string.clipboard_banner_requires_listener),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                } else if (!promptEnabled) {
                    Text(
                        text = stringResource(R.string.clipboard_auto_extract_code_requires_banner),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                }
            }

            // 新短信验证码自动复制（上游 1.16.8 口径）：短信一到即提取，
            // 只把码写进剪贴板、提示条显示码，点一下填入。只处理新到短信，
            // 不读历史短信；短信正文不存、不记日志、不外发。
            SettingsGroup(title = stringResource(R.string.clipboard_sms_code_group)) {
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    title = stringResource(R.string.clipboard_sms_code),
                    subtitle = stringResource(R.string.clipboard_sms_code_desc),
                    subtitleMaxLines = 3,
                    checked = smsCodeEnabled,
                    onCheckedChange = { checked ->
                        smsDenied = false
                        if (checked && !hasSmsPermission()) {
                            smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                        } else {
                            setSmsCodeEnabled(checked)
                        }
                    },
                    // 与自动提取同一依赖链：监听 → 提示条 → 短信验证码。
                    enabled = listeningEnabled && promptEnabled,
                )
                if (smsDenied) {
                    Text(
                        text = stringResource(R.string.clipboard_sms_code_denied),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                } else if (!listeningEnabled) {
                    Text(
                        text = stringResource(R.string.clipboard_banner_requires_listener),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                } else if (!promptEnabled) {
                    Text(
                        text = stringResource(R.string.clipboard_auto_extract_code_requires_banner),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                    ),
                    )
                }
            }

            // clipboard?id= 落点：只带 id 进页时出现。列表顺序与键盘
            // 面板同一来源（getEntriesOrNull）；目标行高亮＋滚到该条；
            // 读完仍无该 id 时给明确提示、不崩溃；读库失败（null）
            // 与“真无此条”不区分——两者都不是可定位的条目。
            if (initialClipboardId > 0) {
                val entries = deepLinkEntries
                if (entries != null) {
                    SettingsGroup(title = stringResource(R.string.clipboard_history)) {
                        Spacer(Modifier.height(4.dp))
                        if (targetIndex < 0) {
                            Text(
                                text = stringResource(R.string.clipboard_entry_not_found),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                        .listRowHorizontalPadding,
                                ),
                            )
                        } else {
                            entries.forEachIndexed { index, entry ->
                                val isTarget = index == targetIndex
                                Text(
                                    text = entry.text,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = if (isTarget) {
                                        Modifier
                                            .fillMaxWidth()
                                            .rowAnchor("clipboard_entry_$initialClipboardId")
                                            .background(
                                                MaterialTheme.colorScheme.primaryContainer,
                                                MaterialTheme.shapes.medium,
                                            )
                                            .padding(12.dp)
                                    } else {
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    },
                                )
                            }
                        }
                    }
                }
            }
    }
}
