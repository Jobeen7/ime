package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow

/** 用户词库设置界面的 UI 状态，由 UserDictActivity 持有并更新 */
class UserDictUiState {
    var dicts by mutableStateOf<List<String>?>(null)
    var selectedDict by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var busyMessage by mutableStateOf("")
    /**
     * 以下 WebDAV／定期同步字段已搬到网络存储页（NetworkStorageUiState，
     * v5 屏 9）；UserDictActivity 仍在写它们，本类保留字段只为源码兼容，
     * 待 UserDictActivity 清理后再删。
     */
    var webdavServer by mutableStateOf("")
    var webdavUsername by mutableStateOf("")
    var webdavPassword by mutableStateOf("")
    var webdavSyncPath by mutableStateOf("")
    var webdavAllowHttp by mutableStateOf(false)
    var lastUpload by mutableStateOf(0L)
    var lastDownload by mutableStateOf(0L)
    /** 后台定期同步（2026-10-29 批量第 5 项）：开关／间隔／上次结果 */
    var periodicSyncEnabled by mutableStateOf(false)
    var periodicIntervalHours by mutableStateOf(24)
    var lastPeriodicSync by mutableStateOf(0L)
    var lastPeriodicSyncOk by mutableStateOf(false)
    /** 服务器上的备份文件列表；非空时弹出选择对话框 */
    var remoteFiles by mutableStateOf<List<String>?>(null)
    /** 已删除词管理对话框：非空时打开，内容为当前已删词列表 */
    var deletedWords by mutableStateOf<List<String>?>(null)
    /** 合并前备份信息（恢复行副标题）：null 表示暂无备份，恢复行不可点 */
    var backupInfo by mutableStateOf<String?>(null)
    var noticeTitle by mutableStateOf("")
    var noticeMessage by mutableStateOf<String?>(null)
    /** 词库列表加载失败（超时/异常）时为真：区别于“加载中”（null）和“确实为空”（空表）。
     * 失败不锁死为空表，界面出重试入口；切后台再回来时 Activity 也会重载。 */
    var dictsLoadFailed by mutableStateOf(false)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserDictScreen(
    state: UserDictUiState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    // 以下 WebDAV／定期同步回调已搬到网络存储页，由 NetworkStorageActivity
    // 接线；参数保留只为 UserDictActivity 源码兼容，待其清理后再删。
    onSaveWebDav: (server: String, username: String, password: String, syncPath: String) -> Unit,
    onAllowHttpChange: (Boolean) -> Unit,
    onUpload: () -> Unit,
    onDownload: () -> Unit,
    onUploadSchemes: () -> Unit,
    onDownloadSchemes: () -> Unit,
    onTestConnection: () -> Unit,
    onPickRemoteFile: (String) -> Unit,
    onDismissRemoteFiles: () -> Unit,
    onDismissNotice: () -> Unit,
    onShowDeletedWords: () -> Unit,
    onRestoreDeletedWord: (String) -> Unit,
    onDismissDeletedWords: () -> Unit,
    onRestoreBeforeMerge: () -> Unit,
    onOpenWordCreation: () -> Unit,
    onPeriodicSyncEnabledChange: (Boolean) -> Unit,
    onPeriodicIntervalChange: (Int) -> Unit,
    onRetryDictList: () -> Unit = {},
) {
    var showDictDialog by remember { mutableStateOf(false) }
    var showHttpRiskConfirm by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }

    val dicts = state.dicts
    val enabled = !state.busy && state.selectedDict != null

    SettingsPageScaffold(
        title = stringResource(R.string.user_dict),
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

            when {
                dicts == null && state.dictsLoadFailed -> {
                    // 加载失败态：不冒充“暂无词库”，给重试入口。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.user_dict_load_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                            text = stringResource(R.string.user_dict_retry),
                            onClick = onRetryDictList,
                        )
                    }
                }
                dicts == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.ui_userdict_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    // 空词典不是死胡同：空态只多一行提示，下面的
                    // 导入 / 造词组照常渲染，可由此导入词典。
                    if (dicts.isEmpty()) {
                        Text(
                            text = stringResource(R.string.user_dict_no_dict),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    // v5 屏 20：一张卡，无组头。WebDAV 同步区（表单／定期同步／
                    // 上传／下载）已搬到网络存储页；高级组里的上传／下载随之搬走，
                    // 余下 5 项留本页卡内（高级子页 v5 未画、无处可去，见回报）。
                    GroupCard {
                        if (dicts.size > 1) {
                            NavRow(
                                title = state.selectedDict.orEmpty(),
                                subtitle = stringResource(R.string.user_dict_switch_dict),
                                icon = FeatherIcons.book,
                                onClick = { if (!state.busy) showDictDialog = true },
                            )
                        }
                    }

                    SettingsGroup(title = "造词") {
                        NavRow(
                            title = stringResource(R.string.word_creation_title),
                            subtitle = stringResource(R.string.word_creation_desc),
                            icon = FeatherIcons.edit,
                            onClick = { if (!state.busy) onOpenWordCreation() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_export),
                            subtitle = stringResource(R.string.user_dict_export_desc),
                            icon = FeatherIcons.upload,
                            onClick = { if (enabled) onExport() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_import),
                            subtitle = stringResource(R.string.user_dict_import_desc),
                            icon = FeatherIcons.download,
                            onClick = { if (enabled) onImport() },
                        )
                    }

                    SettingsGroup(title = stringResource(R.string.user_dict_advanced)) {
                        Column(Modifier.padding(vertical = 8.dp)) {
                            SwitchRow(
                                title = stringResource(R.string.user_dict_allow_http),
                                checked = state.webdavAllowHttp,
                                onCheckedChange = { wantOn ->
                                    // 开启必须先弹风险确认；关闭直接生效
                                    if (wantOn) showHttpRiskConfirm = true else onAllowHttpChange(false)
                                },
                                enabled = !state.busy,
                            )
                            Text(
                                text = stringResource(R.string.user_dict_allow_http_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                // 卡内 24dp 横向每行自带（PrismCard 只给纵向），
                                // 否则说明文字会贴到卡片左边框上。
                                modifier = Modifier.padding(
                                    start = 24.dp,
                                    end = 24.dp,
                                    bottom = 6.dp,
                                ),
                            )
                        }
                        NavRow(
                            title = stringResource(R.string.user_dict_upload),
                            subtitle = stringResource(R.string.user_dict_last_upload, formatTime(state.lastUpload, stringResource(R.string.user_dict_never))),
                            onClick = { if (enabled) onUpload() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_download),
                            subtitle = stringResource(
                                R.string.user_dict_download_hint,
                                formatTime(state.lastDownload, stringResource(R.string.user_dict_never)),
                            ),
                            onClick = { if (enabled) onDownload() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_upload_schemes),
                            subtitle = stringResource(R.string.user_dict_upload_schemes_hint),
                            onClick = { if (!state.busy) onUploadSchemes() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_download_schemes),
                            subtitle = stringResource(R.string.user_dict_download_schemes_hint),
                            onClick = { if (!state.busy) onDownloadSchemes() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_deleted_words),
                            subtitle = stringResource(R.string.user_dict_deleted_words_hint),
                            onClick = { if (!state.busy) onShowDeletedWords() },
                        )
                        NavRow(
                            title = stringResource(R.string.user_dict_backup_title),
                            subtitle = state.backupInfo
                                ?: stringResource(R.string.user_dict_backup_none),
                            onClick = {
                                if (!state.busy && state.backupInfo != null) {
                                    showRestoreConfirm = true
                                }
                            },
                            showDivider = false,
                        )
                    }
                }
            }
    }

    if (showDictDialog && dicts != null) {
        SingleChoiceDialog(
            title = stringResource(R.string.user_dict),
            options = dicts,
            selectedIndex = dicts.indexOf(state.selectedDict).coerceAtLeast(0),
            onSelect = {
                state.selectedDict = dicts[it]
                showDictDialog = false
            },
            onDismiss = { showDictDialog = false },
        )
    }

    val deletedWords = state.deletedWords
    if (deletedWords != null) {
        SettingsDialog(
            onDismissRequest = onDismissDeletedWords,
            title = stringResource(R.string.user_dict_deleted_words),
            scrollable = false,
            body = {
                if (deletedWords.isEmpty()) {
                    Text(stringResource(R.string.user_dict_deleted_words_empty))
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(deletedWords) { word ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(word, Modifier.weight(1f))
                                com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                                    text = stringResource(R.string.user_dict_restore),
                                    onClick = { onRestoreDeletedWord(word) },
                                )
                            }
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.user_dict_dialog_close),
                    onClick = onDismissDeletedWords,
                ),
            ),
        )
    }

    if (showHttpRiskConfirm) {
        SettingsConfirmDialog(
            onDismissRequest = { showHttpRiskConfirm = false },
            title = stringResource(R.string.user_dict_allow_http_confirm_title),
            text = stringResource(R.string.user_dict_allow_http_confirm_msg),
            confirmText = stringResource(R.string.user_dict_allow_http_confirm_ok),
            onConfirm = {
                showHttpRiskConfirm = false
                onAllowHttpChange(true)
            },
            dismissText = stringResource(R.string.user_dict_cancel),
        )
    }

    if (showRestoreConfirm) {
        SettingsConfirmDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = stringResource(R.string.user_dict_restore_confirm_title),
            text = stringResource(R.string.user_dict_restore_confirm_msg),
            confirmText = stringResource(R.string.user_dict_restore_confirm_ok),
            onConfirm = {
                showRestoreConfirm = false
                onRestoreBeforeMerge()
            },
            dismissText = stringResource(R.string.user_dict_cancel),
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

}
