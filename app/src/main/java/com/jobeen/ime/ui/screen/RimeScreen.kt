// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.AppReset
import com.jobeen.ime.data.manager.RimeSyncPrefs
import com.jobeen.ime.data.manager.SchemeDirs
import java.net.URLEncoder
import com.jobeen.ime.engine.rime.data.userdict.UserDictPrefs
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync
import com.jobeen.ime.error.DeepErrorMapper
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.ResetConfirmDialogs
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * RIME 页：只含 Lee 定的 6 项，不加日志、不加简繁切换。
 * 部署 = 与 FAB 部署同一动作（Activity 传入）；同步 = 目录同步（同 FAB 同步）；
 * 方案重置 = 与关于页同一重置动作（AppReset.resetToInitialState）；
 * 方案列表管理 = 跳转现有管理页；通知开关 = 键盘 RIME 通知；
 * 同步文件夹与完整远程路径均可点按编辑：文件夹名是目录同步的远端
 * 文件夹标识（对齐 Rime 原生多设备同步的 installation_id 角色，改后
 * 下次同步即以新文件夹为词典合并对象）；完整路径 = 同步根／文件夹／
 * 当前目录，编辑时只允许改同步路径与文件夹，服务器地址仍归用户词典页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RimeScreen(
    onBack: () -> Unit,
    deployRunning: Boolean,
    onDeploy: () -> Unit,
    syncRunning: Boolean,
    onSync: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 回调内不可用 stringResource，提前在组合阶段解析
    val msgResetFailed = stringResource(R.string.about_reset_failed)
    var resetStep by remember { mutableStateOf(0) }
    var resetting by remember { mutableStateOf(false) }
    var noticeEnabled by remember { mutableStateOf(true) }
    var syncFolderUuid by remember { mutableStateOf("") }
    var syncRemotePath by remember { mutableStateOf("") }
    var webdavConfigured by remember { mutableStateOf(false) }
    // 编辑弹窗状态：非空 = 打开中，值为编辑框初始文本。
    var uuidEdit by remember { mutableStateOf<String?>(null) }
    var pathEdit by remember { mutableStateOf<String?>(null) }
    // 旧残留清理：非空 = 确认弹窗打开中，值为 UUID 根的直接子项。
    var cleanupEntries by remember { mutableStateOf<List<WebDavSync.UuidRootEntry>?>(null) }
    var cleanupBusy by remember { mutableStateOf(false) }

    /** 编辑后刷新两行显示（路径由偏好现算，与同步用同一构成）。 */
    fun refreshSyncDisplay() {
        syncFolderUuid = RimeSyncPrefs.syncFolderUuid(context)
        syncRemotePath = if (UserDictPrefs.isConfigured()) {
            WebDavSync.dirSyncRemoteUrl(context)
        } else {
            ""
        }
    }

    /** 全部显示态重读（通知开关／WebDAV 配置／同步文件夹／远程路径）。 */
    fun refreshAll() {
        noticeEnabled = RimeSyncPrefs.isNoticeEnabled(context)
        webdavConfigured = UserDictPrefs.isConfigured()
        refreshSyncDisplay()
    }

    LaunchedEffect(Unit) {
        refreshAll()
    }

    // U-M7：显示态只在首次组合读一次时，去用户词典页改完 WebDAV 配置、
    // 去皮肤库换完皮肤再返回，本页仍显示旧值；回页（ON_RESUME）即重读。
    // 首次打开即生成并持久化 UUID（之后重置会清掉它，见 RimeSyncPrefs）。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshAll()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun toast(msg: String) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    /** 重置执行：与关于页同一动作；成功后以新任务重进设置 home。 */
    fun doReset() {
        if (resetting) return
        resetting = true
        scope.launch {
            val result = AppReset.resetToInitialState(context)
            resetting = false
            result.onSuccess {
                val intent = android.content.Intent(
                    context,
                    com.jobeen.ime.ui.MainActivity::class.java,
                ).apply {
                    flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                context.startActivity(intent)
                (context as? android.app.Activity)?.finish()
            }.onFailure {
                toast(msgResetFailed)
            }
        }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.rime_title),
        onBack = onBack,
    ) {
        // v5 屏 19：3 组＋组头在卡外。组 1 部署与同步：两行各带运行药丸，
        // 点行本身不导航，只有药丸触发；方案重置红标题、无图标、无箭头。
        RimeGroupHeader(
            text = stringResource(R.string.ui_main_fab_desc),
            first = true,
        )
        GroupCard {
            RimeRunRow(
                title = stringResource(R.string.rime_deploy),
                subtitle = if (deployRunning) {
                    stringResource(R.string.rime_deploy_running)
                } else {
                    null
                },
                running = deployRunning,
                onRun = onDeploy,
            )
            RimeRunRow(
                title = stringResource(R.string.rime_sync),
                subtitle = if (syncRunning) {
                    stringResource(R.string.rime_sync_running)
                } else {
                    null
                },
                running = syncRunning,
                onRun = onSync,
            )
            RimePlainRow(
                title = stringResource(R.string.rime_reset),
                subtitle = if (resetting) {
                    stringResource(R.string.about_reset_busy)
                } else {
                    null
                },
                titleColor = MaterialTheme.colorScheme.error,
                showChevron = false,
                onClick = { if (!resetting) resetStep = 1 },
                showDivider = false,
            )
        }
        // 组 2 通知：开关状态即偏好现值（默认已改关）；副标题沿用原文。
        RimeGroupHeader(text = stringResource(R.string.rime_group_notification))
        GroupCard {
            SwitchRow(
                title = stringResource(R.string.rime_notice),
                subtitle = stringResource(R.string.rime_notice_desc),
                checked = noticeEnabled,
                onCheckedChange = {
                    noticeEnabled = it
                    RimeSyncPrefs.setNoticeEnabled(context, it)
                },
                showDivider = false,
            )
        }
        // 组 3 同步文件夹：UUID 与完整远程路径作副标题，全文本展示、
        // 不右对齐；清理旧同步残留无副标题。
        RimeGroupHeader(text = stringResource(R.string.rime_sync_folder))
        GroupCard {
            RimePlainRow(
                title = stringResource(R.string.rime_sync_folder),
                subtitle = syncFolderUuid.ifEmpty { null },
                onClick = { uuidEdit = syncFolderUuid },
            )
            RimePlainRow(
                title = stringResource(R.string.rime_sync_folder_path),
                subtitle = if (webdavConfigured) {
                    syncRemotePath
                } else {
                    stringResource(R.string.rime_sync_folder_unconfigured)
                },
                onClick = { if (webdavConfigured) pathEdit = syncRemotePath },
            )
            RimePlainRow(
                title = stringResource(R.string.rime_sync_cleanup_orphans),
                subtitle = if (cleanupBusy) {
                    stringResource(R.string.ui_rime_cleanup_listing)
                } else {
                    null
                },
                onClick = {
                    if (!webdavConfigured || cleanupBusy) return@RimePlainRow
                    scope.launch {
                        cleanupBusy = true
                        val result = WebDavSync.listUuidRootEntries(syncFolderUuid)
                        cleanupBusy = false
                        result.onSuccess { entries ->
                            if (entries.isEmpty()) {
                                toast(
                                    context.getString(R.string.rime_sync_cleanup_empty)
                                )
                            } else {
                                cleanupEntries = entries
                            }
                        }.onFailure {
                            // 取消不是失败（S-M1）：不报失败提示。
                            if (DeepErrorMapper.isCancellation(it)) return@onFailure
                            Timber.w(it, "Rime sync cleanup list failed")
                            toast(
                                DeepErrorMapper.userMessage(context, it),
                            )
                        }
                    }
                },
                showDivider = false,
            )
        }
        // 脚注：两句说明见 strings.xml（rime_sync_folder_footnote）。
        Text(
            text = stringResource(R.string.rime_sync_folder_footnote),
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 16.dp),
        )
    }

    // 重置二次确认：与关于页同一对话框、同一动作，绝不加“不再询问”。
    ResetConfirmDialogs(
        step = resetStep,
        onStepChange = { resetStep = it },
        onConfirmed = { doReset() },
    )

    // 同步文件夹编辑：单段名，非法不保存、弹窗不关闭。
    uuidEdit?.let { initial ->
        var text by remember { mutableStateOf(initial) }
        SettingsDialog(
            onDismissRequest = { uuidEdit = null },
            title = stringResource(R.string.rime_sync_folder_edit_title),
            body = {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.rime_sync_folder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { uuidEdit = null },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.schema_manage_save),
                    onClick = {
                        if (RimeSyncPrefs.setSyncFolderUuid(context, text)) {
                            refreshSyncDisplay()
                            uuidEdit = null
                        } else {
                            toast(context.getString(R.string.rime_sync_folder_invalid))
                        }
                    },
                ),
            ),
        )
    }

    // 完整远程路径编辑：拆回同步路径与文件夹名（服务器地址不动）。
    pathEdit?.let { initial ->
        var text by remember { mutableStateOf(initial) }
        SettingsDialog(
            onDismissRequest = { pathEdit = null },
            title = stringResource(R.string.rime_sync_folder_path_edit_title),
            body = {
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.rime_sync_folder_path)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { pathEdit = null },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.schema_manage_save),
                    onClick = {
                        when (applyEditedRemotePath(context, text)) {
                            PathEditOutcome.OK -> {
                                refreshSyncDisplay()
                                pathEdit = null
                            }
                            PathEditOutcome.INVALID -> {
                                toast(context.getString(R.string.rime_sync_path_invalid))
                            }
                            PathEditOutcome.SERVER_CHANGED -> {
                                toast(context.getString(R.string.rime_sync_path_server_changed))
                            }
                        }
                    },
                ),
            ),
        )
    }

    // 旧残留清理确认：只删文件，文件夹只计跳过、不自动删。
    cleanupEntries?.let { entries ->
        val fileCount = entries.count { !it.isDirectory }
        val dirCount = entries.count { it.isDirectory }
        SettingsConfirmDialog(
            onDismissRequest = { cleanupEntries = null },
            title = stringResource(R.string.rime_sync_cleanup_orphans),
            text = stringResource(
                R.string.rime_sync_cleanup_confirm,
                fileCount,
                dirCount,
            ),
            confirmText = stringResource(R.string.schema_manage_save),
            onConfirm = {
                    val doomed = entries.filter { !it.isDirectory }
                    cleanupEntries = null
                    scope.launch {
                        cleanupBusy = true
                        var deleted = 0
                        var failed = 0
                        for (entry in doomed) {
                            if (WebDavSync.deleteRemoteFile(
                                    WebDavSync.uuidFileUrl(syncFolderUuid, entry.name)
                                )
                            ) {
                                deleted++
                            } else {
                                failed++
                            }
                        }
                        cleanupBusy = false
                        var msg = context.getString(
                            R.string.rime_sync_cleanup_done,
                            deleted,
                            dirCount,
                        )
                        if (failed > 0) {
                            msg += context.getString(
                                R.string.rime_sync_cleanup_failed_count,
                                failed,
                            )
                        }
                        toast(msg)
                    }
            },
            dismissText = stringResource(R.string.cancel),
        )
    }
}

/**
 * v5 组头（build-v5.py glabel）：卡外纯文字，17sp/22sp SemiBold 次字色；首组头上 10dp、
 * 其余 24dp，下 10dp。无图标（v5r2：子页组头无图标）。
 */
@Composable
private fun RimeGroupHeader(text: String, first: Boolean = false) {
    Text(
        text = text,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = 4.dp,
            top = if (first) 10.dp else 24.dp,
            bottom = 10.dp,
        ),
    )
}

/**
 * v5 通用行：标题 16sp＋副标题全文本展示（不限行、不截断、不右对齐，
 * 长 UUID／URL 按 mockup 全路径展示）＋可选行尾 ›。点行即 onClick。
 * 不复用 ScreenComponent.NavRow：其副标题写死单行省略，装不下全文本。
 */
@Composable
private fun RimePlainRow(
    title: String,
    subtitle: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    showChevron: Boolean = true,
    onClick: () -> Unit,
    showDivider: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                )
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (showChevron) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (showDivider && !pressed) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                thickness = 0.75.dp,
            )
        }
    }
}

/**
 * 部署／同步行：标题＋运行药丸，点行本身不导航，只有药丸触发。
 * 药丸按 mockup .pillbtn（build-v5.py:113–114）：实心主色、999dp 圆角、
 * 白字 15sp/600，文案用现成串 ai_run（“运行”）。
 * 注意：BackupScreen.kt 里并没有运行药丸——该页用的是全宽
 * Button／OutlinedButton（创建／还原备份），无 pill 可复用；此处
 * 按 mockup 的 pillbtn 规格画，未另造新样式。运行中时药丸禁用，
 * 副标题沿用原“部署中…／同步中…”提示运行态。
 */
@Composable
private fun RimeRunRow(
    title: String,
    subtitle: String?,
    running: Boolean,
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = { if (!running) onRun() },
                enabled = !running,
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

/** 完整远程路径编辑的解析结果。 */
private enum class PathEditOutcome { OK, INVALID, SERVER_CHANGED }

/**
 * 把编辑后的完整远程路径拆回偏好：
 * - 末尾必须为当前目录名（URL 编码后），否则 INVALID；
 * - 倒数第二段为文件夹名，须单段合法，否则 INVALID；
 * - 剩余前缀必须为当前服务器（或其下路径），否则 SERVER_CHANGED
 *   （服务器地址改动请到用户词典页，那里连同账号密码一起改）。
 * 成功时写回 syncPath 与文件夹名。
 */
private fun applyEditedRemotePath(context: Context, input: String): PathEditOutcome {
    val text = input.trim().trimEnd('/')
    val dir = SchemeDirs.currentDirName(context)
    val encodedDir = URLEncoder.encode(dir, Charsets.UTF_8.name()).replace("+", "%20")
    if (!text.endsWith("/$encodedDir")) return PathEditOutcome.INVALID
    val head = text.removeSuffix("/$encodedDir")
    val slash = head.lastIndexOf('/')
    if (slash < 0) return PathEditOutcome.INVALID
    val root = head.substring(0, slash)
    val uuid = head.substring(slash + 1)
    if (!RimeSyncPrefs.isValidSyncFolderName(uuid)) return PathEditOutcome.INVALID
    val server = UserDictPrefs.normalizedServer()
    if (root != server && !root.startsWith("$server/")) {
        return PathEditOutcome.SERVER_CHANGED
    }
    val syncPath = if (root == server) "" else root.removePrefix("$server/")
    UserDictPrefs.syncPath = syncPath
    RimeSyncPrefs.setSyncFolderUuid(context, uuid)
    return PathEditOutcome.OK
}
