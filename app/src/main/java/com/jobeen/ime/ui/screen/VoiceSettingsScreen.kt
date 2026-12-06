package com.jobeen.ime.ui.screen

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.jobeen.ime.base.speech.cloud.PluginMeta
import com.jobeen.ime.base.speech.cloud.PluginStore
import com.jobeen.ime.base.speech.cloud.SharedPrefsStore
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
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
    // P1：首选页是语音页内的子屏（对话框改整页），旋转不丢页态。
    var showProviderList by rememberSaveable { mutableStateOf(false) }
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

    // 首选列表页是语音页内的子屏（P1：对话框改整页）：
    // 同 Activity 内状态切换，不另建 Activity；系统返回键先回语音页，
    // 顶栏返回同理；点行行为与原对话框一字不动，见 VoiceProviderListPage。
    BackHandler(enabled = showProviderList) { showProviderList = false }
    if (showProviderList) {
        VoiceProviderListPage(
            modelReady = modelReady,
            plugins = plugins,
            preferredId = preferred,
            secretsMissingIds = secretsMissingIds,
            onBack = { showProviderList = false },
            onRowClick = { row ->
                if (row.isLocal) {
                    pluginStore.setPreferred(null)
                    refreshProviderState()
                    showProviderList = false
                } else if (row.selected) {
                    // 已选在线行：点按即进该插件页（输 key／改设置）。
                    showProviderList = false
                    onOpenCloudVoicePlugins(row.pluginId)
                } else if (!optIn) {
                    // 选云端插件且开启开关关着：先经隐私确认再同时开开关＋设首选，
                    // 不静默改动用户未确认过的云端 consent；确认后进插件页。
                    optInConfirmTarget = row.pluginId
                    showProviderList = false
                } else {
                    pluginStore.setPreferred(row.pluginId)
                    refreshProviderState()
                    showProviderList = false
                    onOpenCloudVoicePlugins(row.pluginId)
                }
            },
        )
    } else {
    SettingsPageScaffold(
        title = stringResource(R.string.voice_settings),
        onBack = onBack,
    ) {
        // v5 屏 17 方向 B：总开关单独一颗胶囊（图标＋标题＋开关，无副标题），
        // 4 个导航行另成一张卡、无图标；状态不写副标题，一律放行右作值。
        // 首选行点按进首选列表页（P1，原对话框改整页）。
        // 首选服务商状态在行右值与列表页打勾处共用，故定义在分支外。
        val preferredId = preferred
        val preferredMeta = preferredId?.let { id -> plugins.singleOrNull { it.id == id } }
        // 首选行右值与列表页打勾同源：null＝本地离线，不再显示“未设置”
        // （显示名来源见 preferredProviderDisplay 纯函数）；
        // 首选指向已不在列表的插件时显示“未知插件”，不露原始插件 id。
        val providerDisplay = when (val display = preferredProviderDisplay(preferredId, preferredMeta)) {
            PreferredProviderDisplay.Local -> stringResource(R.string.voice_dialog_group_local)
            is PreferredProviderDisplay.BuiltinName -> stringResource(display.resId)
            is PreferredProviderDisplay.RawId -> stringResource(R.string.ui_voice_unknown_plugin)
        }
        // 语音页 v5 屏 17 行结构：
        // 总开关单独一颗胶囊 → 麦克风权限行 → 首选语音输入行 →
        // 本地语音模型行 → JS语音插件行（后 4 行同一张 GroupCard，
        // 无图标；分隔线按 Jime 统一装饰系统不画）；提示小字与用法
        // 说明保留在卡下页底。

        // 启用开关：原来是一行「裸行」（无卡片）直接放在页面背景上，
        // 而这一页其余所有行都在 GroupCard 里，全应用也只有这一处这样。
        // 收进卡片，和其它设置页统一。
        GroupCard {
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
        }
        Spacer(Modifier.height(12.dp))
        // 4 个导航行另成一张卡，无图标；状态放行右作值（VoiceValueRow）。
        GroupCard {
            // 麦克风行：标题固定“麦克风权限”，行右值写实时状态（已授权／
            // 未授权）；未授权点行进权限页，已授权点行同样进权限页查看。
            // 回来刷新不变（ON_RESUME 的 refreshProviderState 已覆盖）。
            VoiceValueRow(
                title = stringResource(R.string.ui_voice_mic_title),
                value = if (micGranted) {
                    stringResource(R.string.ui_voice_mic_granted)
                } else {
                    stringResource(R.string.ui_voice_mic_not_granted)
                },
                onClick = {
                    val intent = Intent(
                        context,
                        com.jobeen.ime.base.speech.SpeechPermissionActivity::class.java,
                    )
                    runCatching { context.startActivity(intent) }
                },
                // 这行提示原来连 modifier 都没有：没有横向内边距，
                // 文字从卡片左边框一直铺到右边框（截图实测顶出边界）。
                // GroupCard 只给纵向 6dp，卡内 24dp 必须每行自带。
                modifier = Modifier.padding(
                    horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                        .listRowHorizontalPadding,
                    vertical = 2.dp,
                ),
            )
            VoiceValueRow(
                title = stringResource(R.string.voice_preferred_input),
                value = providerDisplay,
                onClick = { showProviderList = true },
            )
        // 本地语音模型行：点按即原模型卡动作（未下载／有新版→下载，
        // 未设值／检查失败／未验证→检查更新，下载中／检查中／已是最新
        // →无动作）；状态放行右作值。稳态值即“已就绪”／“未下载，请先下载模型”，
        // 下载中百分比与有更新／已是最新是同一状态位的原有文案，原样放行右。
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
        // 无动作时 onClick 传 null：静态行不给箭头、不给点按涟漪，
        // 与原 VoiceStaticRow 的“避免点按无反应的死涟漪”同口径。
        VoiceValueRow(
            title = stringResource(R.string.voice_local_model),
            value = modelSubtitle,
            onClick = modelClick,
        )
        // JS语音插件行：设计图只留箭头，行右无值；点按进插件管理页。
        VoiceValueRow(
            title = stringResource(R.string.voice_js_plugins),
            onClick = { onOpenCloudVoicePlugins(null) },
            showDivider = false,
        )
        }
        // 条件提示／错误文本移出卡外、放卡下方作脚注：两张卡行数固定，
        // 行数不再随状态跳动。红字警告“暂无可用识别服务：请下载本地模型
        // 或选择云端插件”即 providerHint 的 NO_USABLE_ENGINE 态，
        // 设计图没画它，功能保留，放第二张卡下方（与原位置同口径）。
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
    }
    }
    // 隐私确认框（首选列表页点云端行且 optIn 关时弹出）：放在两页之外，
    // 列表页已关、确认后直接进插件页，行为与原对话框接线一字不动。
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

/**
 * 导航行（v5 屏 17）：标题＋行右灰色值＋行尾 ›，与 NavRow 同一套字号／
 * 纵向留白（标题 16sp、纵向 14dp、箭头 20dp），仅把状态从副标题改到行右作值；
 * 无图标。value 为 null 时只留箭头；onClick 为 null 时是静态行，不给箭头、
 * 不给点按涟漪（用于无动作的本地模型行，避免出现点按无反应的死涟漪，
 * 与原 VoiceStaticRow 同口径）。须放在卡片内。
 */
@Composable
private fun VoiceValueRow(
    title: String,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    showDivider: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (value != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = value,
                    // 当前值用灰色摘要文字（与 NavRow 副标题同为 14sp 灰色）。
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onClick != null) {
                Spacer(Modifier.width(8.dp))
                VoiceChevron()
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
 * 首选语音输入法列表页（P1：原 providerDialog 对话框改整页）：
 * 在线云端组（已装插件：内置在前、自定义在后，组内按展示名排序）
 * ＋本地离线组（本地离线模型）。行副标题＝状态＋能力标签：
 * 在线行“需填密钥／已安装 · 云端”，本地行“已就绪／未下载 · 本地 · 流式”
 * （方向稿三行全是未填态，故写“需填密钥 · 云端”；已填齐时状态如实报“已安装”，
 * 与原对话框同口径，不把填好的报成未填）。内置行挂内置小药丸；
 * 选中行打勾，未选在线行给 ›，未选本地行不给 ›（点按只设首选，不进页）。
 * 点按行为与原对话框一字不动，见调用方 onRowClick。
 */
@Composable
private fun VoiceProviderListPage(
    modelReady: Boolean,
    plugins: List<PluginMeta>,
    preferredId: String?,
    secretsMissingIds: Set<String>,
    onBack: () -> Unit,
    onRowClick: (VoiceProviderRow) -> Unit,
) {
    SettingsPageScaffold(
        title = stringResource(R.string.voice_preferred_input),
        onBack = onBack,
    ) {
        val cloudWord = stringResource(R.string.ui_voice_provider_cloud)
        val localWord = stringResource(R.string.voice_tag_local)
        val streamingWord = stringResource(R.string.voice_tag_streaming)
        val builtinWord = stringResource(R.string.cloud_voice_builtin)
        // 状态文案先在组合作用域解析成表，行内只做纯查表拼接（与原对话框同款做法）。
        val statusTexts = mapOf(
            VoiceProviderStatus.LOCAL_READY to
                stringResource(R.string.voice_model_ready),
            VoiceProviderStatus.LOCAL_NOT_DOWNLOADED to
                stringResource(R.string.voice_model_not_ready),
            VoiceProviderStatus.PLUGIN_READY to
                stringResource(R.string.voice_provider_plugin_ready),
            VoiceProviderStatus.PLUGIN_SECRETS_MISSING to
                stringResource(R.string.cloud_voice_secret_missing),
        )
        val allProviderRows = voiceProviderRows(
            modelReady = modelReady,
            plugins = plugins,
            preferredId = preferredId,
            secretsMissingIds = secretsMissingIds,
        )
        val providerDisplayNames = allProviderRows
            .mapNotNull { row ->
                builtinDisplayName(row.key)?.let { row.key to stringResource(it) }
            }
            .toMap()
        val (onlineProviderRows, localProviderRows) =
            partitionProviderDialogRows(allProviderRows) { key ->
                providerDisplayNames[key] ?: key
            }
        if (onlineProviderRows.isNotEmpty()) {
            SettingsGroup(title = stringResource(R.string.ui_voice_provider_group_online)) {
                onlineProviderRows.withIndex().forEach { (index, row) ->
                    VoiceIconRow(
                        icon = FeatherIcons.server,
                        title = providerDisplayNames[row.key] ?: row.key,
                        subtitle = statusTexts.getValue(row.status) + " · " + cloudWord,
                        pillBelow = if (BuiltinPlugins.isBuiltin(row.key)) {
                            {
                                VoicePill(
                                    text = builtinWord,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        trailing = {
                            if (row.selected) VoiceCheckIcon() else VoiceChevron()
                        },
                        onClick = { onRowClick(row) },
                        showDivider = index < onlineProviderRows.lastIndex,
                    )
                }
            }
        }
        if (localProviderRows.isNotEmpty()) {
            SettingsGroup(title = stringResource(R.string.voice_dialog_group_local)) {
                localProviderRows.withIndex().forEach { (index, row) ->
                    VoiceIconRow(
                        icon = FeatherIcons.mic,
                        title = stringResource(R.string.voice_provider_local),
                        subtitle = statusTexts.getValue(row.status) +
                            " · " + localWord + " · " + streamingWord,
                        trailing = {
                            if (row.selected) VoiceCheckIcon()
                        },
                        onClick = { onRowClick(row) },
                    showDivider = index < localProviderRows.lastIndex,
                )
                }
            }
        }
    }
}
