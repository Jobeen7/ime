package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.R
import com.jobeen.ime.base.log.AppLogBuffer
import com.jobeen.ime.base.net.UpdateCheckResult
import com.jobeen.ime.base.net.VersionChecker
import com.jobeen.ime.base.update.AppUpdateManager
import com.jobeen.ime.data.manager.AppReset
import com.jobeen.ime.ui.MainActivity
import com.jobeen.ime.ui.theme.LocalImeDarkTheme
import com.jobeen.ime.base.log.DiagExport
import timber.log.Timber
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.ResetConfirmDialogs
import com.jobeen.ime.ui.screen.ScreenComponent.rowSubFontSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 关于 tab 内容（v3，A）：关于 tab 就是关于内容本身，不跳子页，
 * 由 MainScreen 的关于 tab 直接组合（SettingsPageScaffold 外壳、
 * logo 大卡与简介文字、顶栏已删；AboutActivity 已删）。
 * 内容：主题行（值＝当前生效主题深色／浅色，点行进外观页）
 * ＋应用信息玻璃卡一卡 5 行：应用信息（值 v1.1.21.1，点行＝检查更新，
 * 行为与改前版本号行完全一致，含 debug 下不可点）、诊断导出、
 * 重置（红字＋二次确认 ResetConfirmDialogs 不动）、开源库列表。
 * RIME 版本行不画（他定不要；现状也没有）。
 * 查到新版后的行内更新卡＋下载／安装逻辑与改前一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutContent(onOpenAppearance: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }
    var checkingUpdate by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 自更新内联状态（查到新版后在「版本更新」组内展开，不弹对话框）
    var updateInfo by remember { mutableStateOf<UpdateCheckResult.Available?>(null) }
    var downloadJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableStateOf(0) }
    var downloadedFile by remember { mutableStateOf<java.io.File?>(null) }
    // 协程内不可用 stringResource，提前在组合阶段解析
    val msgCheckFailed = stringResource(R.string.update_check_failed)
    val msgAvailable = stringResource(R.string.update_available)
    val msgLatest = stringResource(R.string.update_latest)
    val msgDownloadFailed = stringResource(R.string.update_download_failed)
    val msgNeedPermission = stringResource(R.string.update_need_permission)
    val msgDebugUnsupported = stringResource(R.string.debug_update_unsupported)
    val msgDiagFailed = stringResource(R.string.about_diag_failed)
    val msgDiagEmpty = stringResource(R.string.about_diag_empty)
    val diagShareTitle = stringResource(R.string.about_diag_share)
    val msgResetFailed = stringResource(R.string.about_reset_failed)
    var resetStep by remember { mutableStateOf(0) }
    var resetting by remember { mutableStateOf(false) }

    if (showLicenses) {
        LicenseScreen(onBack = { showLicenses = false })
        return
    }

    fun toast(msg: String) {
        android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    /** 重置执行：成功后以新任务重进设置 home（旧栈清掉，偏好重读默认值）。 */
    fun doReset() {
        if (resetting) return
        resetting = true
        scope.launch {
            val result = AppReset.resetToInitialState(context)
            resetting = false
            result.onSuccess {
                val intent = android.content.Intent(context, MainActivity::class.java).apply {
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

    /** 诊断导出：本进程 Timber 日志 + 应用/设备头，打包成 zip 分享。
     * 失败时把断点（步骤 + 异常类）写进日志缓冲（元数据级，无用户内容），
     * 下次导出成功时可直接从日志里看到上次断在哪一步；用户侧仍只出 Toast。
     * 日志与崩溃记录都为空时不分享空包，只出 Toast（正式版曾因缓冲
     * 未装而恒为空包）。崩溃记录（CrashTrap）附在正文末尾，不经日志缓冲。
     * 调用方在页面协程里调（scope 为主线程）：写 zip 在 IO 上下文跑，
     * 完成后回主线程起分享 / 弹提示（沿用本页 doReset 的协程体例）。 */
    suspend fun exportDiag() {
        val entries = AppLogBuffer.entries.value
        val pendingCrash = com.jobeen.ime.base.CrashTrap.readPendingCrashInfo(context)
        if (entries.isEmpty() && pendingCrash == null) {
            toast(msgDiagEmpty)
            return
        }
        var step = "build-txt"
        runCatching {
            val now = java.text.SimpleDateFormat(
                "yyyyMMdd-HHmmss",
                java.util.Locale.getDefault(),
            ).format(java.util.Date())
            var txt = DiagExport.buildDiagnosticText(
                versionName = versionName,
                packageName = context.packageName,
                androidRelease = android.os.Build.VERSION.RELEASE,
                sdkInt = android.os.Build.VERSION.SDK_INT,
                manufacturer = android.os.Build.MANUFACTURER,
                model = android.os.Build.MODEL,
                now = now,
                entries = entries,
            )
            if (pendingCrash != null) {
                // 导出侧同样截断：新记录写侧已 cap，但旧版落盘的超长记录仍可能被导出。
                txt += "\n\n=== 最近崩溃 ===\n" +
                    com.jobeen.ime.base.truncateCrashText(pendingCrash.text)
            }
            step = "write-zip"
            // 落盘必须进 cacheDir/shared/（file_paths.xml 唯一覆盖诊断 zip 的根）；
            // 旧实现写 cacheDir 根目录，getUriForFile 恒抛 IllegalArgumentException。
            val zipFile = withContext(Dispatchers.IO) {
                DiagExport.writeDiagZip(
                    DiagExport.diagZipFile(context.cacheDir, now),
                    txt,
                )
            }
            step = "get-uri"
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile,
            )
            step = "start-share"
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                android.content.Intent.createChooser(
                    intent,
                    diagShareTitle,
                ),
            )
        }.onFailure { e ->
            Timber.tag("DiagExport").e(e, "DiagExport failed at $step: ${e::class.java.simpleName}")
            toast(msgDiagFailed)
        }
    }

    // 尝试安装：缺「安装未知应用」授权时先去设置，文件留着，用户回来再点即可
    // （不再本地验签：下载时已校验大小与登记摘要，签名不一致由系统
    // 安装器拒绝，见 Q12）
    fun tryInstall() {
        val file = downloadedFile ?: return
        if (AppUpdateManager.needsInstallPermission(context)) {
            toast(msgNeedPermission)
            runCatching { AppUpdateManager.openInstallPermissionSettings(context) }
            return
        }
        runCatching { AppUpdateManager.installApk(context, file) }
            .onSuccess { updateInfo = null }
            .onFailure { toast(msgDownloadFailed) }
    }

    fun startDownload() {
        val info = updateInfo ?: return
        if (downloading) return
        downloading = true
        downloadPercent = 0
        downloadJob = scope.launch {
            val file = AppUpdateManager.downloadApk(
                context, info.apkUrl, info.apkName, info.apkSize, info.apkSha256,
            ) { downloaded, total ->
                downloadPercent = if (total > 0) {
                    (downloaded * 100 / total).toInt().coerceIn(0, 100)
                } else {
                    0
                }
            }
            downloading = false
            downloadJob = null
            if (file == null) {
                toast(msgDownloadFailed)
            } else {
                downloadedFile = file
                tryInstall()
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        AppUpdateManager.cancelDownload()
        downloadJob = null
        downloading = false
    }

    /** 检查更新（应用信息行点按触发；行内逻辑与旧版一致）。 */
    fun checkUpdate() {
        if (BuildConfig.DEBUG) {
            toast(msgDebugUnsupported)
            return
        }
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            val result = VersionChecker.check(versionName)
            checkingUpdate = false
            when (result) {
                is UpdateCheckResult.Available -> {
                    if (result.apkUrl.isEmpty()) {
                        // 发行版没有 APK 资产时退回旧流程：打开 Release 页
                        toast(msgAvailable)
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.content.Intent.ACTION_VIEW,
                                    android.net.Uri.parse(result.pageUrl),
                                ),
                            )
                        }.onFailure { toast(msgCheckFailed) }
                    } else {
                        updateInfo = result
                    }
                }
                UpdateCheckResult.Latest -> {
                    // 下载进行中不清除：卡片内含下载进度行与安装按钮，
                    // 清掉会藏起进行中的下载（检查按钮在下载时仍可用）。
                    if (!downloading) updateInfo = null
                    toast(msgLatest)
                }
                UpdateCheckResult.Failed -> {
                    if (!downloading) updateInfo = null
                    toast(msgCheckFailed)
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 主题行＋应用信息卡（mockup 屏 7–8）：一卡 5 行。
        // 主题值＝当前生效主题的深浅档，取应用模式 LocalImeDarkTheme
        // （旧注释“应用恒跟随系统”是错的：外观模式可显式选亮／暗／莫奈色）。
        GroupCard {
            ValueRow(
                title = stringResource(R.string.ui_about_theme),
                value = stringResource(
                    if (LocalImeDarkTheme.current) R.string.color_mode_dark
                    else R.string.color_mode_light,
                ),
                onClick = onOpenAppearance,
            )
            ValueRow(
                title = stringResource(R.string.ui_about_app_info),
                value = "v$versionName",
                // debug 下不可点（与改前版本号行一致）；点按即检查更新
                //（2026-11-16 定，检查更新按钮已删，入口即此行）。
                enabled = !checkingUpdate && !BuildConfig.DEBUG,
                onClick = { checkUpdate() },
            )
            NavRow(
                title = stringResource(R.string.about_diag_export),
                onClick = { scope.launch { exportDiag() } },
            )
            // 重置行（设计图屏 15）：红标题、无箭头——是动作行不是导航行，
            // 故不用 NavRow（NavRow 恒带 ›）；点按行为与改前一致。
            // 行底分隔线同 NavRow（不是末行，本行按压时不画）。
            val resetInteractionSource = remember { MutableInteractionSource() }
            val resetPressed by resetInteractionSource.collectIsPressedAsState()
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = resetInteractionSource,
                            indication = LocalIndication.current,
                        ) { if (!resetting) resetStep = 1 }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.about_reset),
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!resetPressed) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                        thickness = 0.75.dp,
                    )
                }
            }
            NavRow(
                title = stringResource(R.string.licenses_index),
                onClick = { showLicenses = true },
                showDivider = false,
            )
        }

        // 查到新版后在行内内联展开（随应用信息行点按触发，逻辑不变）：
        // 一行版本信息 + 操作按钮，下载中时下方再出一行进度条。
        // 只有点「检查更新」才会走到这里。
        updateInfo?.let { info ->
            GroupCard {
                ActionRow(
                    title = stringResource(R.string.update_found_version, info.version),
                    subtitle = stringResource(
                        R.string.update_package_size,
                        android.text.format.Formatter.formatFileSize(context, info.apkSize),
                    ),
                    trailing = {
                        when {
                            downloading -> Text(
                                stringResource(R.string.update_downloading, downloadPercent),
                                fontSize = rowSubFontSize,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            downloadedFile != null -> Button(
                                onClick = { tryInstall() },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 10.dp,
                                    vertical = 8.dp,
                                ),
                            ) {
                                Text(
                                    stringResource(R.string.update_install_now),
                                    fontSize = rowSubFontSize,
                                )
                            }
                            else -> Button(
                                onClick = { startDownload() },
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.heightIn(min = 48.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    horizontal = 10.dp,
                                    vertical = 8.dp,
                                ),
                            ) {
                                Text(
                                    stringResource(R.string.update_download_install),
                                    fontSize = rowSubFontSize,
                                )
                            }
                        }
                    },
                    showDivider = false,
                )
                if (downloading) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { downloadPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            androidx.compose.material3.TextButton(
                                onClick = { cancelDownload() },
                            ) {
                                Text(
                                    stringResource(R.string.update_cancel_download),
                                    fontSize = rowSubFontSize,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Text(
                text = msgDebugUnsupported,
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (resetting) {
            Text(
                text = stringResource(R.string.about_reset_busy),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }

    // 重置二次确认：两次都只有取消 / 继续，绝不加“不再询问”。
    ResetConfirmDialogs(
        step = resetStep,
        onStepChange = { resetStep = it },
        onConfirmed = { doReset() },
    )
}

/**
 * 值行（A）：标题在左、值在右＋›，点行进子页。
 * NavRow 无值槽，故单立一行；› 与 NavRow 的 chevron（G7，玻璃组加）
 * 同形，此处先用 Material 箭头顶上，FeatherIcons.chevronRight
 * 落地后可换。
 */
@Composable
private fun ValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    showDivider: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                )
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
                text = value,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (showDivider && !pressed) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                thickness = 0.75.dp,
            )
        }
    }
}
