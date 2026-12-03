package com.jobeen.ime.ui.screen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jobeen.ime.R
import com.jobeen.ime.base.speech.ModelDownloader
import com.jobeen.ime.base.speech.SherpaSpeechClient
import com.jobeen.ime.base.speech.VoiceInputSwitchStore
import com.jobeen.ime.base.speech.cloud.BuiltinPlugins
import com.jobeen.ime.base.speech.cloud.KeystoreSecretStore
import com.jobeen.ime.base.speech.cloud.PluginStore
import com.jobeen.ime.base.speech.cloud.SharedPrefsStore
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import java.io.File
import com.jobeen.ime.ui.screen.ScreenComponent.rowSubFontSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

sealed interface DownloadUiState {
    data object Idle : DownloadUiState
    data class Downloading(
        val fileIndex: Int = 0,
        val fileCount: Int = 1,
        val progress: Float = 0f,
    ) : DownloadUiState

    data object Failed : DownloadUiState
}

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object HasUpdate : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object CheckFailed : UpdateCheckState
    data object Unverified : UpdateCheckState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSettingsScreen(
    onBack: () -> Unit,
    autoDownload: Boolean = false,
    /** 点在线服务商进插件页时带插件 id；普通打开插件页时传 null。 */
    onOpenCloudVoicePlugins: (String?) -> Unit = {},
) {
    val context = LocalContext.current
    var modelReady by remember { mutableStateOf(SherpaSpeechClient.isModelReady(context)) }
    var downloadState by remember { mutableStateOf<DownloadUiState>(DownloadUiState.Idle) }
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var progressFraction by remember { mutableStateOf(0f) }
    var isExtracting by remember { mutableStateOf(false) }

    // 语音输入总开关：默认开；关闭后两个语音启动入口均不启动
    // （空格长按、工具栏语音键、自定义语音按钮同经该口）。
    val voiceSwitchStore = remember {
        VoiceInputSwitchStore.shared(File(context.filesDir, VoiceInputSwitchStore.FILE_NAME))
    }
    var voiceEnabled by remember { mutableStateOf(voiceSwitchStore.enabled) }

    // 识别服务商：与云端插件管理页同一份偏好（cloud_voice）＋同一插件库；
    // 本页只做选择＋状态，不重复造管理页（导入／密钥／设置仍进管理页）。
    val pluginPrefs = remember { SharedPrefsStore(context, PluginStore.PREFS_NAME) }
    val pluginStore = remember { PluginStore(context.filesDir, pluginPrefs) }
    val secretStore = remember { KeystoreSecretStore(pluginPrefs) }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var plugins by remember { mutableStateOf(pluginStore.list()) }
    var preferred by remember { mutableStateOf(pluginStore.getPreferred()) }
    var optIn by remember { mutableStateOf(pluginStore.isOptIn()) }
    var secretsMissingIds by remember {
        mutableStateOf(pluginSecretsMissingIds(plugins) { id, field -> secretStore.has(id, field) })
    }
    var providerDialog by remember { mutableStateOf(false) }
    var optInConfirmTarget by remember { mutableStateOf<String?>(null) }

    fun refreshProviderState() {
        // V-低1：总开关也重读 store 真值——写盘失败回滚／外部改动后
        // ON_RESUME 自愈，不只刷新插件／首选／麦克风权限。
        voiceEnabled = voiceSwitchStore.enabled
        plugins = pluginStore.list()
        preferred = pluginStore.getPreferred()
        optIn = pluginStore.isOptIn()
        secretsMissingIds = pluginSecretsMissingIds(plugins) { id, field -> secretStore.has(id, field) }
        micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    val scope = rememberCoroutineScope()

    val checkUpdate: () -> Unit = check@{
        if (updateCheckState is UpdateCheckState.Checking) return@check
        updateCheckState = UpdateCheckState.Checking
        scope.launch {
            updateCheckState = when (SherpaSpeechClient.checkModelUpdate(context)) {
                ModelDownloader.UpdateCheckResult.HasUpdate -> UpdateCheckState.HasUpdate
                ModelDownloader.UpdateCheckResult.UpToDate -> UpdateCheckState.UpToDate
                ModelDownloader.UpdateCheckResult.Failed -> UpdateCheckState.CheckFailed
                ModelDownloader.UpdateCheckResult.Unverified -> UpdateCheckState.Unverified
            }
        }
    }

    val startDownload: () -> Unit = download@{
        // 下载中禁止重复触发；失败后允许重试、已就绪时允许重新下载
        if (downloadState is DownloadUiState.Downloading) return@download
        downloadState = DownloadUiState.Downloading()
        progressFraction = 0f
        isExtracting = false
        scope.launch {
            val ok = runCatching {
                SherpaSpeechClient.downloadModel(
                    context = context,
                    onProgress = { p ->
                        scope.launch(Dispatchers.Main.immediate) {
                            val fileFraction = if (p.total > 0) {
                                p.downloaded.toFloat() / p.total.toFloat()
                            } else {
                                0f
                            }
                            progressFraction =
                                ((p.fileIndex - 1) + fileFraction) / p.fileCount.coerceAtLeast(1)
                        }
                    },
                    onExtract = { current, total ->
                        scope.launch(Dispatchers.Main.immediate) {
                            isExtracting = true
                            progressFraction =
                                if (total > 0) current.toFloat() / total.toFloat() else 0f
                        }
                    },
                )
            }.getOrElse { e ->
                Timber.e(e, "Speech model download failed")
                false
            }
            progressFraction = 0f
            isExtracting = false
            if (ok) {
                modelReady = SherpaSpeechClient.isModelReady(context)
                // 刚从服务端下载的一定是最新版
                updateCheckState = UpdateCheckState.UpToDate
                SherpaSpeechClient.initialize(context)
                downloadState = DownloadUiState.Idle
            } else {
                downloadState = DownloadUiState.Failed
            }
        }
    }

    LaunchedEffect(Unit) {
        if (autoDownload && !modelReady) startDownload()
    }

    // 内置插件首次打开即种子安装（与管理页同口径），装完刷新列表。
    LaunchedEffect(Unit) {
        val changed = withContext(Dispatchers.IO) {
            runCatching {
                BuiltinPlugins.ensure(pluginStore, { name ->
                    runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()
                }, secretStore)
            }.getOrDefault(emptyList())
        }
        if (changed.isNotEmpty()) refreshProviderState()
    }

    // 从权限页／插件管理页返回时刷新：权限状态与服务商选择都可能已变。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshProviderState()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.voice_settings),
        onBack = onBack,
    ) {
        // Hub（2026-10-29 22:04 Lee 口述）：识别服务与模型卡＋
        // “语音输入”小标题＋首选语音输入法卡；点识别服务与模型
        // 卡进细则页（不再直接进对话框），点首选卡进对话框。
        // 顶部两张卡（参考结构）：识别服务与模型、首选语音输入法；
        // 均取现有首选服务商状态（两态共用，故定义在分支外）。
        val preferredId = preferred
        val preferredMeta = preferredId?.let { id -> plugins.singleOrNull { it.id == id } }
        // 首选副标题与对话框打勾同源：null＝本地离线模型，不再显示“未设置”
        // （显示名来源见 preferredProviderDisplay 纯函数）；
        // 首选指向已不在列表的插件时显示“未知插件”，不露原始插件 id。
        val providerDisplay = when (val display = preferredProviderDisplay(preferredId, preferredMeta)) {
            PreferredProviderDisplay.Local -> stringResource(R.string.voice_provider_local)
            is PreferredProviderDisplay.BuiltinName -> stringResource(display.resId)
            is PreferredProviderDisplay.RawId -> stringResource(R.string.ui_voice_unknown_plugin)
        }
        // 语音页（2026-10-29 23:52 视频行结构，hub／细则替掉后）：
        // 单页行结构，顺序＝启用开关（卡内开关行）→麦克风权限行→
        // 首选语音输入行→本地语音模型行→JS语音插件行。
        // 行在同一张 GroupCard 内（标题＋副标题行式，分隔线按
        // Jime 统一装饰系统不画）；提示小字与用法说明保留在行间／页底。

        // 语音总开关：卡内开关行＋一行说明（2026-12-03 改：2026-10-29
        // 裁图的裸行例外取消，与其他开关行一致收进 GroupCard）。
        GroupCard {
            SwitchRow(
                title = stringResource(R.string.voice_input_enable),
                subtitle = stringResource(R.string.ui_voice_input_enable_desc),
                checked = voiceEnabled,
                onCheckedChange = {
                    // V-低1（WO36）：落盘失败时给 toast 明示，不再静默回弹；
                    // toast 做法与相邻设置页同款（ToastUtil.showToast）。
                    // 回弹逻辑本身不动：UI 永远显示 store 真值。
                    if (voiceSwitchSaveFailed(voiceSwitchStore.setEnabled(it))) {
                        ToastUtil.showToast(
                            context,
                            context.getString(R.string.voice_input_switch_save_failed),
                        )
                    }
                    // V-低1：UI 永远显示 store 真值——写盘失败时 setEnabled
                    // 不翻内存，重读回滚本地态，不无条件跟随拨动值。
                    voiceEnabled = voiceSwitchStore.enabled
                },
            )
        }
        Spacer(Modifier.height(12.dp))
        GroupCard {
            // 麦克风行始终是 NavRow：已授权时副标题写“已授权”，
            // 未授权点行进权限页；已授权点行同样进权限页查看。
            // 回来刷新不变（ON_RESUME 的 refreshProviderState 已覆盖）。
            NavRow(
                title = stringResource(
                    if (micGranted) R.string.voice_mic_on else R.string.voice_mic_grant,
                ),
                subtitle = if (micGranted) {
                    stringResource(R.string.ui_voice_mic_granted)
                } else {
                    null
                },
                onClick = {
                    val intent = Intent(
                        context,
                        com.jobeen.ime.base.speech.SpeechPermissionActivity::class.java,
                    )
                    runCatching { context.startActivity(intent) }
                },
            )
            NavRow(
                title = stringResource(R.string.voice_preferred_input),
                subtitle = providerDisplay,
                onClick = { providerDialog = true },
            )
        // 本地语音模型行：点按即原模型卡动作（未下载／有新版→下载，
        // 未设值／检查失败／未验证→检查更新，下载中／检查中／已是最新
        // →无动作）；状态放副标题。
        val modelDownloading = downloadState is DownloadUiState.Downloading
        val modelSubtitle = when {
            modelDownloading -> stringResource(R.string.downloading) +
                " ${(progressFraction * 100).toInt()}%"
            updateCheckState is UpdateCheckState.HasUpdate ->
                stringResource(R.string.update_available)
            updateCheckState is UpdateCheckState.UpToDate ->
                stringResource(R.string.update_latest)
            modelReady -> stringResource(R.string.voice_model_ready)
            else -> stringResource(R.string.voice_model_not_ready)
        }
        // when 分支体的大括号是语句块而非 lambda，故直接取函数值；
        // startDownload／checkUpdate 本身就是 () -> Unit 的 val。
        val onModelCardClick: (() -> Unit)? = when {
            modelDownloading -> null
            !modelReady -> startDownload
            updateCheckState is UpdateCheckState.HasUpdate -> startDownload
            updateCheckState is UpdateCheckState.Idle ||
                updateCheckState is UpdateCheckState.CheckFailed ||
                updateCheckState is UpdateCheckState.Unverified -> checkUpdate
            else -> null
        }
        val modelClick = onModelCardClick
        if (modelClick == null) {
            VoiceStaticRow(
                title = stringResource(R.string.voice_local_model),
                subtitle = modelSubtitle,
            )
        } else {
            NavRow(
                title = stringResource(R.string.voice_local_model),
                subtitle = modelSubtitle,
                onClick = { modelClick() },
            )
        }
        NavRow(
            title = stringResource(R.string.voice_js_plugins),
            subtitle = stringResource(R.string.cloud_voice_plugins_desc),
            onClick = { onOpenCloudVoicePlugins(null) },
        )
        }
        // 条件提示／错误文本移出卡外、放卡下方：卡内只剩 4 行，行数不再随状态跳动。
        // 卡外文本左右各缩进 16dp，与卡内文字左缘对齐。
        val providerHint = voiceProviderHint(
            preferredId = preferredId,
            modelReady = modelReady,
            optIn = optIn,
            secretsMissingIds = secretsMissingIds,
            preferredInstalled = preferredId == null || preferredMeta != null,
        )
        if (providerHint != VoiceProviderHint.NONE) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    when (providerHint) {
                        VoiceProviderHint.NO_USABLE_ENGINE -> R.string.voice_provider_hint_no_engine
                        VoiceProviderHint.PLUGIN_UNAVAILABLE -> R.string.voice_provider_hint_unavailable
                        VoiceProviderHint.CLOUD_NOT_ENABLED -> R.string.voice_provider_hint_not_enabled
                        VoiceProviderHint.PLUGIN_SECRETS_MISSING -> R.string.voice_provider_hint_keys
                        VoiceProviderHint.NONE -> R.string.voice_provider_hint_no_engine
                    },
                ),
                fontSize = rowSubFontSize,
                color = if (providerHint == VoiceProviderHint.CLOUD_NOT_ENABLED) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (downloadState is DownloadUiState.Failed) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.voice_model_download_failed),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (updateCheckState is UpdateCheckState.CheckFailed) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.update_check_failed),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (updateCheckState is UpdateCheckState.Unverified) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.voice_model_update_unverified),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
            if (providerDialog) {
                // 服务商选择对话框：Jime 通用对话框样式（深色跟随 Jime 深色主题），
                // 在线／本地离线两组（本地只放自带模型＋远程三家）；行副标题＝状态＋真实能力标签（不搬对方标签集）。
                SettingsDialog(
                    onDismissRequest = { providerDialog = false },
                    title = stringResource(R.string.voice_provider),
                    body = {
                        // 标签文案先在组合作用域解析成表（变换 lambda 内
                        // 不可调组合函数），行内只做纯查表拼接。
                        val tagStrings = mapOf(
                            VoiceProviderTag.LOCAL to
                                stringResource(R.string.voice_tag_local),
                            VoiceProviderTag.ONLINE to
                                stringResource(R.string.voice_tag_online),
                            VoiceProviderTag.STREAMING to
                                stringResource(R.string.voice_tag_streaming),
                            VoiceProviderTag.BUILTIN to
                                stringResource(R.string.cloud_voice_builtin),
                            VoiceProviderTag.CUSTOM to
                                stringResource(R.string.voice_tag_custom),
                        )
                        val allProviderRows = voiceProviderRows(
                            modelReady = modelReady,
                            plugins = plugins,
                            preferredId = preferred,
                            secretsMissingIds = secretsMissingIds,
                        )
                        // 展示名先在组合作用域解析成表（变换 lambda 内
                        // 不可调组合函数），排序只做纯查表。
                        val providerDisplayNames = allProviderRows
                            .mapNotNull { row ->
                                builtinDisplayName(row.key)?.let { row.key to stringResource(it) }
                            }
                            .toMap()
                        val (onlineProviderRows, localProviderRows) =
                            partitionProviderDialogRows(allProviderRows) { key ->
                                providerDisplayNames[key] ?: key
                            }
                        @Composable
                        fun ProviderRow(row: VoiceProviderRow) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (row.isLocal) {
                                                pluginStore.setPreferred(null)
                                                refreshProviderState()
                                                providerDialog = false
                                            } else if (row.selected) {
                                                // 已选在线行：点按即进该插件页（输 key／改设置）。
                                                providerDialog = false
                                                onOpenCloudVoicePlugins(row.pluginId)
                                            } else if (!optIn) {
                                                // 选云端插件且开启开关关着：先经隐私确认再同时开开关＋设首选，
                                                // 不静默改动用户未确认过的云端 consent；确认后进插件页。
                                                optInConfirmTarget = row.pluginId
                                                providerDialog = false
                                            } else {
                                                pluginStore.setPreferred(row.pluginId)
                                                refreshProviderState()
                                                providerDialog = false
                                                onOpenCloudVoicePlugins(row.pluginId)
                                            }
                                        }
                                        .semantics {
                                            selected = row.selected
                                            role = Role.Button
                                        }
                                        .padding(vertical = 12.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = if (row.isLocal) {
                                                stringResource(R.string.voice_provider_local)
                                            } else {
                                                builtinDisplayName(row.key)?.let {
                                                    stringResource(it)
                                                } ?: row.key
                                            },
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        val tagText = voiceProviderTags(
                                            isLocal = row.isLocal,
                                            isBuiltin = !row.isLocal &&
                                                BuiltinPlugins.isBuiltin(row.key),
                                        ).joinToString(" · ") { tag -> tagStrings.getValue(tag) }
                                        Text(
                                            text = stringResource(
                                                when (row.status) {
                                                    VoiceProviderStatus.LOCAL_READY ->
                                                        R.string.voice_model_ready
                                                    VoiceProviderStatus.LOCAL_NOT_DOWNLOADED ->
                                                        R.string.voice_model_not_ready
                                                    VoiceProviderStatus.PLUGIN_READY ->
                                                        R.string.voice_provider_plugin_ready
                                                    VoiceProviderStatus.PLUGIN_SECRETS_MISSING ->
                                                        R.string.cloud_voice_secret_missing
                                                },
                                            ) + " · " + tagText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (row.selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = stringResource(R.string.cloud_voice_preferred),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                        }
                        Column {
                            if (onlineProviderRows.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.voice_tag_online),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                )
                                onlineProviderRows.forEach { ProviderRow(it) }
                            }
                            if (localProviderRows.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.voice_dialog_group_local),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                                )
                                localProviderRows.forEach { ProviderRow(it) }
                            }
                        }
                    },
                    actions = listOf(
                        SettingsDialogAction(
                            text = stringResource(R.string.cancel),
                            onClick = { providerDialog = false },
                        ),
                    ),
                )
            }
            val confirmTarget = optInConfirmTarget
            if (confirmTarget != null) {
                SettingsConfirmDialog(
                    onDismissRequest = { optInConfirmTarget = null },
                    title = stringResource(R.string.voice_provider_cloud_confirm_title),
                    text = stringResource(R.string.voice_provider_cloud_confirm_text),
                    confirmText = stringResource(R.string.voice_provider_cloud_confirm_ok),
                    onConfirm = {
                        optInConfirmTarget = null
                        pluginStore.setOptIn(true)
                        pluginStore.setPreferred(confirmTarget)
                        refreshProviderState()
                        onOpenCloudVoicePlugins(confirmTarget)
                    },
                    dismissText = stringResource(R.string.cancel),
                    onDismiss = { optInConfirmTarget = null },
                )
            }
    }
}

/**
 * 不可点按的行（与 NavRow 同一套字号／纵向留白，仅无点按）：
 * 用于无动作的本地模型行，避免出现点按无反应的死涟漪。
 */
@Composable
private fun VoiceStaticRow(
    title: String,
    subtitle: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // U-M3：静态行同样登记定位锚点——模型未就绪时模型行是静态行，
            // 不登记则搜索“本地语音模型”在该状态下定位失败。
            .rowAnchor(title)
            .padding(vertical = 12.dp),
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                // 14sp/20sp/常规字重，与 bodyMedium 全等（与 NavRow 副标题同为 14sp）。
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
