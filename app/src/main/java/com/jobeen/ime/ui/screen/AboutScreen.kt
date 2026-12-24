package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.R
import com.jobeen.ime.base.log.AppLogBuffer
import com.jobeen.ime.base.net.UpdateCheckResult
import com.jobeen.ime.base.net.VersionChecker
import com.jobeen.ime.base.update.AppUpdateManager
import com.jobeen.ime.data.manager.AppReset
import com.jobeen.ime.ui.MainActivity
import com.jobeen.ime.base.log.DiagExport
import timber.log.Timber
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.ResetConfirmDialogs
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import com.jobeen.ime.skin.diag.DiagPrefs
import com.jobeen.ime.ui.screen.ScreenComponent.rowSubFontSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.jobeen.ime.ui.SettingsRoutes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenLogs: () -> Unit = {}) {
    val context = LocalContext.current
    val versionName = remember {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }
    val versionCode = remember {
        try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        } catch (_: Exception) {
            0L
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
    // 诊断模式开关：读写 DiagPrefs（keyboard_settings 内 skin.diag 键）。
    // PerfMonitor 监听同一键，开关即时生效、无需重启；开启后按键到
    // 上屏的分段耗时才落盘（filesDir/Logs/performance/perf-<日期>.jsonl），
    // 导出诊断日志时会一并打进 zip 发回。
    var diagMode by remember { mutableStateOf(DiagPrefs.isDiagnosticMode(context)) }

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
     * 性能 JSONL（诊断模式开启后才落盘）一并打进 zip（performance/ 目录）；
     * 只有日志、崩溃、性能文件三者全空时才算空包。
     * 调用方在页面协程里调（scope 为主线程）：写 zip 在 IO 上下文跑，
     * 完成后回主线程起分享 / 弹提示（沿用本页 doReset 的协程体例）。 */
    suspend fun exportDiag() {
        val entries = AppLogBuffer.entries.value
        val pendingCrash = com.jobeen.ime.base.CrashTrap.readPendingCrashInfo(context)
        // 性能 JSONL：filesDir/Logs/performance/perf-<日期>.jsonl（诊断模式
        // 开启后 PerfMonitor 才写）。按名排序后全量带上（按日分文件、体量小）。
        val perfDir = java.io.File(context.filesDir, "Logs/performance")
        val perfFiles = perfDir.listFiles { f ->
            f.isFile && f.name.startsWith("perf-") && f.name.endsWith(".jsonl")
        }?.sortedBy { it.name } ?: emptyList()
        if (entries.isEmpty() && pendingCrash == null && perfFiles.isEmpty()) {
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
                    extraFiles = perfFiles.map { "performance/${it.name}" to it },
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
    // m18：安装失败与下载失败分开报——此前安装器拒绝也 toast“下载失败”。
    val msgInstallFailed = stringResource(R.string.schema_import_error_install)
    fun tryInstall() {
        val file = downloadedFile ?: return
        if (AppUpdateManager.needsInstallPermission(context)) {
            toast(msgNeedPermission)
            runCatching { AppUpdateManager.openInstallPermissionSettings(context) }
            return
        }
        runCatching { AppUpdateManager.installApk(context, file) }
            .onSuccess { updateInfo = null }
            .onFailure { toast(msgInstallFailed) }
    }

    fun startDownload() {
        val info = updateInfo ?: return
        if (downloading) return
        downloading = true
        // m19：新下载开始即清掉旧下载残留（旧 APK 文件＋旧进度），
        // 不等下载完成才覆盖。
        downloadedFile = null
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
        // m19：取消即把进度清零——否则下次下载开始前进度行仍显示旧值。
        downloadPercent = 0
    }

    /** 检查更新（版本号文字点按触发；行内逻辑与旧版一致）。 */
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
                    // m19：不在下载中时连同旧下载文件与旧进度一起清，
                    // 否则旧 APK 残留、旧进度残留。
                    if (!downloading) {
                        updateInfo = null
                        downloadedFile = null
                        downloadPercent = 0
                    }
                    toast(msgLatest)
                }
                UpdateCheckResult.Failed -> {
                    if (!downloading) {
                        updateInfo = null
                        downloadedFile = null
                        downloadPercent = 0
                    }
                    toast(msgCheckFailed)
                }
            }
        }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.about_us),
        onBack = onBack,
        // 关于页是底栏第四个页签，本身就是根页，返回无处可回；
        // 画箭头会让它和另外三个页签页的顶栏不一致，这里不画。
        showBack = false,
    ) {

            // 2026-12-06 统一风格：这里原来是一张 Material Card（半透明实色 +
            // 硬描边），压在极光上是一块不采样背景的板；改成 PrismCard 后
            // 与设置页所有卡同一套玻璃链（tint/rim/hairline 都一致）。
            com.jobeen.ime.ui.theme.prism.PrismCard(
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // m11：与标准 GroupCard 同一套卡内边距——卡片本身已是
                        // PrismCard（与各页同款），纵向 28dp 改为 18dp，对齐
                        // GroupCard 的有效行内边距（卡 6dp＋行 12dp）；横向
                        // 24dp 本就与行内边距一致，不动。logo／标题／版本／
                        // 简介一行未动，只收卡内留白。
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(100.dp)
                            .clip(RoundedCornerShape(PrismCorner.xs))
                            .clickable(onClick = onOpenLogs),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.Image(
                            painter = painterResource(R.drawable.ic_about_logo),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier.size(100.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.hero_app_name),
                        style = prismType.title2,
                        fontWeight = FontWeight.Bold,
                        color = prismColors.label,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clickable(
                                enabled = !checkingUpdate && !BuildConfig.DEBUG,
                            ) { checkUpdate() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.about_version_pill,
                                versionName,
                                versionCode,
                            ),
                            fontSize = prismType.footnote.fontSize,
                            color = prismColors.secondaryLabel,
                        )
                    }
                    // 顶部：简介行；版本号点按检查更新（2026-11-16 定，检查更新按钮已删）。
                    // logo 保持现有透明底（ic_about_logo 本身无底卡，不加实色底）。
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.about_description_text),
                        style = prismType.footnote,
                        color = prismColors.secondaryLabel,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    if (BuildConfig.DEBUG) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = msgDebugUnsupported,
                            fontSize = rowSubFontSize,
                            color = prismColors.secondaryLabel,
                        )
                    }
                }
            }

            // 查到新版后在行内内联展开（随版本号点按触发，逻辑不变）：
            // 一行版本信息 + 操作按钮，下载中时下方再出一行进度条。
            // 只有点「检查更新」才会走到这里。
            updateInfo?.let { info ->
                Spacer(Modifier.height(12.dp))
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
                                    color = prismColors.secondaryLabel,
                                )
                                downloadedFile != null -> com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                                    text = stringResource(R.string.update_install_now),
                                    onClick = { tryInstall() },
                                )
                                else -> com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                                    text = stringResource(R.string.update_download_install),
                                    onClick = { startDownload() },
                                )
                            }
                        },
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
                                com.jobeen.ime.ui.theme.prism.PrismTextButton(
                                    text = stringResource(R.string.update_cancel_download),
                                    onClick = { cancelDownload() },
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // 单卡无分隔线，行序：版本／RIME／外观／许可／日志／
            // 诊断开关／导出／重置。版本行点按检查更新、尾灰字 15sp；
            // 日志行与 hero logo 点按同入口，功能零增减。
            GroupCard {
                NavRow(
                    title = "应用信息",
                    value = "$versionName($versionCode)",
                    onClick = { checkUpdate() },
                )
                ActionRow(
                    title = "RIME 版本",
                    trailing = {
                        Text(
                            text = "随应用内置",
                            fontSize = 15.sp,
                            color = prismColors.secondaryLabel,
                        )
                    },
                )
                // 主题入口归关于页（与参照版一致：关于 → 主题 → 配色列表）。
                NavRow(
                    title = "外观与主题",
                    onClick = { SettingsRoutes.open(context, "app_appearance") },
                )
                NavRow(
                    title = stringResource(R.string.open_source_licenses),
                    onClick = { showLicenses = true },
                )
                NavRow(
                    title = stringResource(R.string.app_logs),
                    onClick = onOpenLogs,
                )
                // 诊断模式开关：标题＋一行说明＋右侧 Switch（标准开关行）。
                // PerfMonitor 监听同一偏好键，开关即时生效、无需重启。
                SwitchRow(
                    title = stringResource(R.string.about_diag_mode),
                    subtitle = stringResource(R.string.about_diag_mode_desc),
                    checked = diagMode,
                    onCheckedChange = { checked ->
                        diagMode = checked
                        DiagPrefs.setDiagnosticMode(context, checked)
                    },
                )
                NavRow(
                    title = stringResource(R.string.about_diag_export),
                    onClick = { scope.launch { exportDiag() } },
                )
                NavRow(
                    title = stringResource(R.string.about_reset),
                    onClick = { if (!resetting) resetStep = 1 },
                )
            }
            if (resetting) {
                Text(
                    text = stringResource(R.string.about_reset_busy),
                    fontSize = rowSubFontSize,
                    color = prismColors.secondaryLabel,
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
