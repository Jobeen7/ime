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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jobeen.ime.R
import com.jobeen.ime.base.speech.LocalEngine
import com.jobeen.ime.base.speech.LocalEngineStore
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
import com.jobeen.ime.ui.theme.prism.prismType
import com.jobeen.ime.ui.theme.prism.prismColors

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
    var localEngine by remember { mutableStateOf(LocalEngineStore.selected(context)) }
    var engineDialog by remember { mutableStateOf(false) }
    // 模型行状态按所选引擎判（选 tinyasr 未下载时行上就是未下载，
    // 可点按下载；回落 X-ASR 只影响实际识别，不掩盖所选引擎状态）
    var modelReady by remember {
        mutableStateOf(SherpaSpeechClient.isModelReadyFor(localEngine))
    }
    var modelVersionLabel by remember {
        mutableStateOf(SherpaSpeechClient.currentModelVersionLabel(context, localEngine))
    }
    // 任一本地引擎可用（回落口径）：服务商提示与对话框状态按此判
    var anyModelReady by remember { mutableStateOf(SherpaSpeechClient.isModelReady(context)) }
    var downloadState by remember { mutableStateOf<DownloadUiState>(DownloadUiState.Idle) }
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var progressFraction by remember { mutableStateOf(0f) }
    var isExtracting by remember { mutableStateOf(false) }
    // 检查更新/下载的代次：切引擎时递增，在飞的旧引擎结果回来
    // 后按代次丢弃，不把旧引擎的「有更新/已最新/下载完成」状态
    // 套到新引擎头上（竞态：检查中切引擎、旧结果后到覆盖）
    var modelOpGen by remember { mutableStateOf(0) }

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
        localEngine = LocalEngineStore.selected(context)
        modelReady = SherpaSpeechClient.isModelReadyFor(localEngine)
        modelVersionLabel =
            SherpaSpeechClient.currentModelVersionLabel(context, localEngine)
        anyModelReady = SherpaSpeechClient.isModelReady(context)
    }

    val scope = rememberCoroutineScope()

    val checkUpdate: () -> Unit = check@{
        if (updateCheckState is UpdateCheckState.Checking) return@check
        updateCheckState = UpdateCheckState.Checking
        val engine = localEngine
        val gen = ++modelOpGen
        scope.launch {
            val result = SherpaSpeechClient.checkModelUpdate(context, engine)
            // 期间切了引擎（代次已变）：旧结果丢弃，状态已由
            // 切引擎处复位，不覆盖新引擎
            if (gen != modelOpGen || engine != localEngine) return@launch
            updateCheckState = when (result) {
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
        val engine = localEngine
        val gen = ++modelOpGen
        scope.launch {
            val ok = runCatching {
                SherpaSpeechClient.downloadModel(
                    context = context,
                    engine = engine,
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
            // 期间切了引擎：完成状态不套到新引擎（模型本身已
            // 落盘，切回时 refreshProviderState 会重读真值）
            if (gen != modelOpGen || engine != localEngine) return@launch
            progressFraction = 0f
            isExtracting = false
            if (ok) {
                modelReady = SherpaSpeechClient.isModelReadyFor(engine)
                modelVersionLabel =
                    SherpaSpeechClient.currentModelVersionLabel(context, engine)
                anyModelReady = SherpaSpeechClient.isModelReady(context)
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
        // （显示名来源见 preferredProviderDisplay 纯函数）。
        val providerDisplay = when (val display = preferredProviderDisplay(preferredId, preferredMeta)) {
            PreferredProviderDisplay.Local -> stringResource(R.string.voice_provider_local)
            is PreferredProviderDisplay.BuiltinName -> stringResource(display.resId)
            is PreferredProviderDisplay.RawId -> display.id
        }
        // 语音页（2026-10-29 23:52 视频行结构，hub／细则替掉后）：
        // 单页行结构，顺序＝启用开关（裸行）→麦克风权限行→
        // 首选语音输入行→本地语音模型行→JS语音插件行。
        // 行在同一张 GroupCard 内（标题＋副标题行式，不画分隔线，
        // 行间空隙照参考：开关行后 12dp）；提示小字保留在行间。

        // 启用开关：原来是一行「裸行」（无卡片）直接放在页面背景上，
        // 而这一页其余所有行都在 GroupCard 里，全应用也只有这一处这样。
        // 收进卡片，和其它设置页统一。
        ScreenComponent.SettingsGroup(title = stringResource(R.string.voice_settings)) {
            SwitchRow(
                title = stringResource(R.string.voice_input_enable),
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
            Spacer(Modifier.height(12.dp))
            // 麦克风权限行（2026-10-29 23:37 推导）：无副标题，状态进标题
            // 文字；未授权点行进权限页，已授权不点按；回来刷新不变
            // （ON_RESUME 的 refreshProviderState 已覆盖）。
            if (micGranted) {
                VoiceStaticRow(title = stringResource(R.string.voice_mic_on))
            } else {
                NavRow(
                    title = stringResource(R.string.voice_mic_grant),
                    onClick = {
                        val intent = Intent(
                            context,
                            com.jobeen.ime.base.speech.SpeechPermissionActivity::class.java,
                        )
                        runCatching { context.startActivity(intent) }
                    },
                )
            }
        }
        ScreenComponent.SettingsGroup(title = stringResource(R.string.voice_provider)) {
            NavRow(
                title = stringResource(R.string.voice_preferred_input),
                subtitle = providerDisplay,
                onClick = { providerDialog = true },
            )
        val providerHint = voiceProviderHint(
            preferredId = preferredId,
            modelReady = anyModelReady,
            optIn = optIn,
            secretsMissingIds = secretsMissingIds,
            preferredInstalled = preferredId == null || preferredMeta != null,
        )
        if (providerHint != VoiceProviderHint.NONE) {
            Spacer(Modifier.height(4.dp))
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
                    prismColors.secondaryLabel
                } else {
                    MaterialTheme.colorScheme.error
                },
                // 这行提示原来连 modifier 都没有：没有横向内边距，
                // 文字从卡片左边框一直铺到右边框（截图实测顶出边界）。
                // 卡内横向 24dp 由 GroupCard 提供，行只给纵向留白。
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
        NavRow(
            title = stringResource(R.string.cloud_voice_plugins),
            subtitle = stringResource(R.string.cloud_voice_plugins_desc),
            onClick = { onOpenCloudVoicePlugins(null) },
        )
        }
        ScreenComponent.SettingsGroup(title = stringResource(R.string.voice_local_model)) {
        // 本地引擎行：单选对话框切 X-ASR（默认）/tinyasr；切换即
        // 杀 :speech 进程重建（SherpaSpeechClient.setLocalEngine）。
        NavRow(
            title = stringResource(R.string.voice_local_engine),
            subtitle = stringResource(
                when (localEngine) {
                    LocalEngine.X_ASR -> R.string.voice_engine_x_asr
                    LocalEngine.TINYASR -> R.string.voice_engine_tinyasr
                },
            ),
            onClick = { engineDialog = true },
        )
        // 本地语音模型行（所选引擎）：未下载/有新版→点按下载，
        // 已就绪→点按检查更新，检查中/下载中无动作，已是最新仍
        // 可点按复查；副标题明示状态、当前版本与点按动作。
        val modelDownloading = downloadState is DownloadUiState.Downloading
        val modelSubtitle = when {
            modelDownloading -> stringResource(R.string.downloading) +
                " ${(progressFraction * 100).toInt()}%"
            updateCheckState is UpdateCheckState.Checking ->
                stringResource(R.string.voice_model_checking_update)
            updateCheckState is UpdateCheckState.HasUpdate ->
                stringResource(R.string.voice_model_update_available_tap)
            updateCheckState is UpdateCheckState.UpToDate ->
                if (modelVersionLabel.isNotEmpty()) {
                    stringResource(
                        R.string.voice_model_up_to_date_recheck, modelVersionLabel,
                    )
                } else {
                    stringResource(R.string.voice_model_up_to_date_recheck_no_version)
                }
            modelReady ->
                if (modelVersionLabel.isNotEmpty()) {
                    stringResource(
                        R.string.voice_model_ready_check_update, modelVersionLabel,
                    )
                } else {
                    stringResource(R.string.voice_model_ready_check_update_no_version)
                }
            else -> stringResource(R.string.voice_model_not_downloaded_tap)
        }
        val onModelCardClick: (() -> Unit)? = when {
            modelDownloading -> null
            updateCheckState is UpdateCheckState.Checking -> null
            !modelReady -> startDownload
            updateCheckState is UpdateCheckState.HasUpdate -> startDownload
            else -> checkUpdate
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
        if (downloadState is DownloadUiState.Failed) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.voice_model_download_failed),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier,
            )
        }
        if (updateCheckState is UpdateCheckState.CheckFailed) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.update_check_failed),
                fontSize = rowSubFontSize,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier,
            )
        }
        if (updateCheckState is UpdateCheckState.Unverified) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.voice_model_update_unverified),
                fontSize = rowSubFontSize,
                color = prismColors.secondaryLabel,
                modifier = Modifier,
            )
        }
        // 降级明示：选了 tinyasr 但模型未就绪、实际回落 X-ASR
        // 时说清，不让用户以为在用所选引擎
        if (localEngine == LocalEngine.TINYASR && !modelReady && anyModelReady) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.voice_engine_fallback_x_asr),
                fontSize = rowSubFontSize,
                color = prismColors.secondaryLabel,
                modifier = Modifier,
            )
        }
        }
            if (engineDialog) {
                SettingsDialog(
                    onDismissRequest = { engineDialog = false },
                    title = stringResource(R.string.voice_local_engine),
                    body = {
                        Column {
                            LocalEngine.entries.forEach { engine ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            engineDialog = false
                                            if (engine != localEngine &&
                                                downloadState !is DownloadUiState.Downloading
                                            ) {
                                                SherpaSpeechClient.setLocalEngine(
                                                    context, engine,
                                                )
                                                // 代次递增：在飞的旧引擎
                                                // 检查/下载结果作废
                                                modelOpGen++
                                                localEngine = engine
                                                modelReady =
                                                    SherpaSpeechClient.isModelReadyFor(engine)
                                                modelVersionLabel = SherpaSpeechClient
                                                    .currentModelVersionLabel(context, engine)
                                                anyModelReady =
                                                    SherpaSpeechClient.isModelReady(context)
                                                updateCheckState = UpdateCheckState.Idle
                                                downloadState = DownloadUiState.Idle
                                            }
                                        }
                                        .padding(vertical = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            when (engine) {
                                                LocalEngine.X_ASR ->
                                                    R.string.voice_engine_x_asr
                                                LocalEngine.TINYASR ->
                                                    R.string.voice_engine_tinyasr
                                            },
                                        ),
                                        style = prismType.callout,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (engine == localEngine) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = listOf(
                        SettingsDialogAction(
                            text = stringResource(R.string.cancel),
                            onClick = { engineDialog = false },
                        ),
                    ),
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
                            modelReady = anyModelReady,
                            plugins = plugins,
                            preferredId = preferred,
                            secretsMissingIds = secretsMissingIds,
                        )
                        val (onlineProviderRows, localProviderRows) =
                            partitionProviderDialogRows(allProviderRows)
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
                                            style = prismType.callout,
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
                                            style = prismType.footnote,
                                            color = prismColors.secondaryLabel,
                                        )
                                    }
                                    if (row.selected) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                        }
                        Column {
                            if (onlineProviderRows.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.voice_tag_online),
                                    fontSize = prismType.footnote.fontSize,
                                    fontWeight = FontWeight.SemiBold,
                                    color = prismColors.label,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                                )
                                onlineProviderRows.forEach { ProviderRow(it) }
                            }
                            if (localProviderRows.isNotEmpty()) {
                                Text(
                                    text = stringResource(R.string.voice_dialog_group_local),
                                    fontSize = prismType.footnote.fontSize,
                                    fontWeight = FontWeight.SemiBold,
                                    color = prismColors.label,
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
 * 不可点按的行（PrismRow 标准：标题 body 17sp/22 label、副标题
 * subheadline 15sp/20 secondaryLabel，单行纵向 15.5dp／双行 10dp、
 * 最小高 54dp，仅无点按）：
 * 用于已授权的权限行（状态即标题）与无动作的本地模型行，
 * 避免出现点按无反应的死涟漪。
 */
@Composable
private fun VoiceStaticRow(
    title: String,
    subtitle: String? = null,
) {
    com.jobeen.ime.ui.theme.prism.PrismRow(
        horizontalPadding = 0.dp,
        title = title,
        subtitle = subtitle,
        modifier = Modifier.rowAnchor(title),
    )
}
