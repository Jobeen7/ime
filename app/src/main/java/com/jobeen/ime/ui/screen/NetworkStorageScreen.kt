package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 网络存储页（v5 屏 9）的 UI 状态，由 NetworkStorageActivity 持有并更新。
 * 字段与行逻辑均从 UserDictScreen.kt 原文搬来（WebDAV 表单／上传／下载／
 * 定期同步），行为与偏好键不动；词典列表本身不在本页显示，只取首个词典
 * 作上传／下载目标（与 UserDictActivity 的 selectedDict 口径一致）。
 */
class NetworkStorageUiState {
    var busy by mutableStateOf(false)
    var busyMessage by mutableStateOf("")
    var webdavServer by mutableStateOf("")
    var webdavUsername by mutableStateOf("")
    var webdavPassword by mutableStateOf("")
    var webdavSyncPath by mutableStateOf("")
    var lastUpload by mutableStateOf(0L)
    var lastDownload by mutableStateOf(0L)
    /** 上传／下载目标词典已就绪（词典列表取回且非空） */
    var canTransfer by mutableStateOf(false)
    /** 后台定期同步（2026-10-29 批量第 5 项）：开关／间隔／上次结果 */
    var periodicSyncEnabled by mutableStateOf(false)
    var periodicIntervalHours by mutableStateOf(24)
    var lastPeriodicSync by mutableStateOf(0L)
    var lastPeriodicSyncOk by mutableStateOf(false)
    /** 服务器上的备份文件列表；非空时弹出选择对话框 */
    var remoteFiles by mutableStateOf<List<String>?>(null)
    var noticeTitle by mutableStateOf("")
    var noticeMessage by mutableStateOf<String?>(null)
}

private fun formatTime(time: Long, neverText: String): String {
    if (time <= 0L) return neverText
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(time))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkStorageScreen(
    state: NetworkStorageUiState,
    onBack: () -> Unit,
    onSaveWebDav: (server: String, username: String, password: String, syncPath: String) -> Unit,
    onUpload: () -> Unit,
    onDownload: () -> Unit,
    onTestConnection: () -> Unit,
    onPickRemoteFile: (String) -> Unit,
    onDismissRemoteFiles: () -> Unit,
    onDismissNotice: () -> Unit,
    onPeriodicSyncEnabledChange: (Boolean) -> Unit,
    onPeriodicIntervalChange: (Int) -> Unit,
) {
    var showIntervalDialog by remember { mutableStateOf(false) }
    var serverText by remember { mutableStateOf(state.webdavServer) }
    var usernameText by remember { mutableStateOf(state.webdavUsername) }
    var passwordText by remember { mutableStateOf(state.webdavPassword) }
    var syncPathText by remember { mutableStateOf(state.webdavSyncPath) }

    val enabled = !state.busy && state.canTransfer

    SettingsPageScaffold(
        title = stringResource(R.string.network_storage_title),
        onBack = onBack,
    ) {
        if (state.busy) {
            Text(
                text = state.busyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }

        // v5 屏 9：服务器设置一张卡（4 输入行＋上传／下载两行＋保存／测试连接）。
        SettingsGroup(title = stringResource(R.string.network_server_settings)) {
            // WebDAV 表单：字段与保存逻辑不动，只收进分组卡片（UserDictScreen.kt 原文）。
            Column(Modifier.padding(vertical = 12.dp)) {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = serverText,
                    onValueChange = { serverText = it },
                    label = { Text(stringResource(R.string.user_dict_server)) },
                    placeholder = { Text(stringResource(R.string.user_dict_server_hint)) },
                    singleLine = true,
                    enabled = !state.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = usernameText,
                    onValueChange = { usernameText = it },
                    label = { Text(stringResource(R.string.user_dict_username)) },
                    singleLine = true,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = passwordText,
                    onValueChange = { passwordText = it },
                    label = { Text(stringResource(R.string.user_dict_password)) },
                    singleLine = true,
                    enabled = !state.busy,
                    visualTransformation = if (passwordText.isEmpty()) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = syncPathText,
                    onValueChange = { syncPathText = it },
                    label = { Text(stringResource(R.string.user_dict_sync_path)) },
                    placeholder = { Text(stringResource(R.string.user_dict_sync_path_hint)) },
                    singleLine = true,
                    enabled = !state.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TransferRow(
                title = stringResource(R.string.user_dict_upload),
                lastTime = formatTime(state.lastUpload, stringResource(R.string.user_dict_never)),
                enabled = enabled,
                onRun = onUpload,
            )
            TransferRow(
                title = stringResource(R.string.user_dict_download),
                lastTime = formatTime(state.lastDownload, stringResource(R.string.user_dict_never)),
                enabled = enabled,
                onRun = onDownload,
                showDivider = false,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onSaveWebDav(serverText, usernameText, passwordText, syncPathText) },
                    enabled = !state.busy,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.user_dict_save))
                }
                OutlinedButton(
                    onClick = onTestConnection,
                    enabled = !state.busy,
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.user_dict_test_connection))
                }
            }
        }

        // v5 屏 9：后台同步组（定期同步开关＋同步间隔＋上次同步）。
        SettingsGroup(title = stringResource(R.string.network_background_sync)) {
            SwitchRow(
                title = stringResource(R.string.user_dict_periodic_sync),
                subtitle = stringResource(R.string.ui_userdict_periodic_desc),
                checked = state.periodicSyncEnabled,
                onCheckedChange = onPeriodicSyncEnabledChange,
                enabled = !state.busy,
            )
            NavRow(
                title = stringResource(R.string.user_dict_periodic_interval),
                subtitle = stringResource(
                    R.string.user_dict_periodic_every_hours,
                    state.periodicIntervalHours,
                ),
                onClick = { if (!state.busy) showIntervalDialog = true },
                showDivider = false,
            )
            val lastSyncText = if (state.lastPeriodicSync <= 0L) {
                formatTime(0L, stringResource(R.string.user_dict_never))
            } else {
                formatTime(state.lastPeriodicSync, stringResource(R.string.user_dict_never)) + "（" +
                    stringResource(
                        if (state.lastPeriodicSyncOk) {
                            R.string.user_dict_periodic_last_ok
                        } else {
                            R.string.user_dict_periodic_last_failed
                        }
                    ) + "）"
            }
            // 上次同步：mockup 单列一行，值放行右（与上传／下载行的右值同式）。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.network_last_sync),
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = lastSyncText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val remoteFiles = state.remoteFiles
    if (remoteFiles != null) {
        SingleChoiceDialog(
            title = stringResource(R.string.user_dict_pick_remote),
            options = remoteFiles,
            selectedIndex = 0,
            onSelect = { onPickRemoteFile(remoteFiles[it]) },
            onDismiss = onDismissRemoteFiles,
        )
    }

    val noticeMsg = state.noticeMessage
    if (noticeMsg != null) {
        SettingsConfirmDialog(
            onDismissRequest = onDismissNotice,
            title = state.noticeTitle,
            text = noticeMsg,
            confirmText = stringResource(R.string.user_dict_dialog_close),
            onConfirm = onDismissNotice,
        )
    }

    if (showIntervalDialog) {
        val options = com.jobeen.ime.engine.rime.data.userdict.PeriodicSyncPrefs.INTERVAL_OPTIONS
        SingleChoiceDialog(
            title = stringResource(R.string.user_dict_periodic_interval),
            options = options.map {
                stringResource(R.string.user_dict_periodic_every_hours, it)
            },
            selectedIndex = options.indexOf(state.periodicIntervalHours),
            onSelect = { index ->
                onPeriodicIntervalChange(options[index])
                showIntervalDialog = false
            },
            onDismiss = { showIntervalDialog = false },
        )
    }
}

/**
 * 上传／下载行：标题＋行右实时值（上次上传／上次下载）＋运行药丸。
 * 药丸按 mockup .pillbtn（build-v5.py:113–114）与 RimeScreen.RimeRunRow
 * 同款：实心主色、999dp 圆角、白字 15sp/600，文案用现成串 ai_run。
 * 行本身不导航、不写描述性副标题；只有药丸触发（与 RIME 页同式）。
 */
@Composable
private fun TransferRow(
    title: String,
    lastTime: String,
    enabled: Boolean,
    onRun: () -> Unit,
    showDivider: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = lastTime,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = { if (enabled) onRun() },
                enabled = enabled,
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.ai_run),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                thickness = 0.75.dp,
            )
        }
    }
}
