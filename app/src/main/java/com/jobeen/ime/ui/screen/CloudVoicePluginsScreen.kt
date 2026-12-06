package com.jobeen.ime.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.base.speech.cloud.BuiltinPlugins
import com.jobeen.ime.base.speech.cloud.CloudVoiceGate
import com.jobeen.ime.base.speech.cloud.InterfaceProbeFailure
import com.jobeen.ime.base.speech.cloud.KeystoreSecretStore
import com.jobeen.ime.base.speech.cloud.PluginContract
import com.jobeen.ime.base.speech.cloud.PluginInterfaceTest
import com.jobeen.ime.base.speech.cloud.PluginInterfaceTestResult
import com.jobeen.ime.base.speech.cloud.PluginImportError
import com.jobeen.ime.base.speech.cloud.PluginMeta
import com.jobeen.ime.base.speech.cloud.PluginMetaDiff
import com.jobeen.ime.base.speech.cloud.PluginSettingDecl
import com.jobeen.ime.base.speech.cloud.PluginStore
import com.jobeen.ime.base.speech.cloud.SettingType
import com.jobeen.ime.base.speech.cloud.SharedPrefsStore
import com.jobeen.ime.base.speech.cloud.TlsHostProber
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import com.jobeen.ime.ui.screen.ScreenComponent.rowSubFontSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** 导入失败原因码 → 界面文案（只露原因，不露脚本与密钥）。 */
@Composable
private fun importErrorText(error: PluginImportError): String = stringResource(
    when (error) {
        PluginImportError.TOO_LARGE -> R.string.cloud_voice_error_too_large
        PluginImportError.LOAD_FAILED -> R.string.cloud_voice_error_load_failed
        PluginImportError.NO_PLUGIN -> R.string.cloud_voice_error_no_plugin
        PluginImportError.NO_VOICE_FEATURE -> R.string.cloud_voice_error_no_voice_feature
        PluginImportError.INVALID_ID -> R.string.cloud_voice_error_invalid_id
        PluginImportError.RESERVED_ID -> R.string.cloud_voice_error_reserved_id
        PluginImportError.NO_HOSTS -> R.string.cloud_voice_error_no_hosts
        PluginImportError.INVALID_HOSTS -> R.string.cloud_voice_error_invalid_hosts
        PluginImportError.INVALID_SETTINGS -> R.string.cloud_voice_error_invalid_settings
        PluginImportError.INVALID_AUTH -> R.string.cloud_voice_error_invalid_auth
        PluginImportError.UNSUPPORTED_SAMPLE_RATE -> R.string.cloud_voice_error_unsupported_sample_rate
    },
)

/** 腾讯类别→引擎标签表（仅标签，引擎 id 解析在插件脚本内；与脚本表同序）。 */
private val tencentCategoryEngines: Map<String, List<String>> = mapOf(
    "大模型 2.0 · 流式" to listOf("中英语言", "Hy-ASR-3.0-preview"),
    "大模型 1.0 · 流式" to listOf("中英语言", "多语言", "英语通用"),
    "标准版 · 流式" to listOf(
        "中文通用", "中文繁体", "中文教育", "中文医疗", "中文法庭", "粤语",
        "英语通用", "英语游戏", "英语教育", "韩语", "日语", "泰语", "印尼语",
        "越南语", "马来语", "菲律宾语", "葡萄牙语", "土耳其语", "阿拉伯语",
        "西班牙语", "印地语", "法语", "德语",
    ),
    "大模型 · 极速文件" to listOf("中英语言", "多语言"),
    "标准版 · 极速文件" to listOf(
        "中文通用", "中英粤混合", "粤语", "英语通用", "日语", "韩语",
        "越南语", "马来语", "印尼语", "菲律宾语", "泰语", "葡萄牙语",
        "土耳其语", "阿拉伯语", "西班牙语", "印地语", "法语", "德语",
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudVoicePluginsScreen(
    onBack: () -> Unit,
    /**
     * 从服务商对话框点在线服务商带入的目标插件 id（可空＝普通打开）。
     * 种子安装完成后，若该插件任一密钥字段未填，自动打开密钥对话框；
     * 已填齐则只落在插件页，不自动开设置对话框、不自动设首选
     * （只保证入口链，不替用户做选择）。
     */
    targetPluginId: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefs = remember { SharedPrefsStore(context, PluginStore.PREFS_NAME) }
    val store = remember { PluginStore(context.filesDir, prefs) }
    val secrets = remember { KeystoreSecretStore(prefs) }

    var plugins by remember { mutableStateOf(store.list()) }
    var preferred by remember { mutableStateOf(store.getPreferred()) }
    var optIn by remember { mutableStateOf(store.isOptIn()) }
    var status by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    // 页态：详情页插件（空＝列表页）＋详情页设置快照（写后即刷新）。
    // 对话框态：待确认导入／待删插件／密钥对话框插件／行输入／行单选。
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingMeta by remember { mutableStateOf<PluginMeta?>(null) }
    var pendingDiff by remember { mutableStateOf<PluginMetaDiff?>(null) }
    var deleteTarget by remember { mutableStateOf<PluginMeta?>(null) }
    var keysTarget by remember { mutableStateOf<PluginMeta?>(null) }
    var detailPlugin by remember { mutableStateOf<PluginMeta?>(null) }
    var detailSettings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var textDecl by remember { mutableStateOf<PluginSettingDecl?>(null) }
    var selectDecl by remember { mutableStateOf<PluginSettingDecl?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var targetConsumed by remember { mutableStateOf(false) }

    // 接口测试态：按详情插件 id 计键，切插件即重置（不把上个插件的结果带过来）。
    var testRunning by remember(detailPlugin?.id) { mutableStateOf(false) }
    var testResult by remember(detailPlugin?.id) {
        mutableStateOf<PluginInterfaceTestResult?>(null)
    }
    // 在途探测的 Job：不跟 detailPlugin?.id 计键——切插件时
    // DisposableEffect 的 onDispose 还要靠它取消旧任务。
    var testJob by remember { mutableStateOf<Job?>(null) }

    // 接口测试取消：切插件（id 变）或离页（组合离开）时取消在途探测，
    // 并关掉正在握手／连接的 socket；无在途探测时两者皆为空操作。
    // 注意：Job 取消只拦得住挂起点，阻塞的 socket 调用靠关 socket 打断。
    DisposableEffect(detailPlugin?.id) {
        onDispose {
            testJob?.cancel()
            TlsHostProber.cancelActiveProbe()
        }
    }

    fun refresh() {
        plugins = store.list()
        preferred = store.getPreferred()
        optIn = store.isOptIn()
        refreshTick++
    }

    /** 详情页写设置：即写即生效（改动当即落盘并刷新行摘要，不经过保存／取消）。 */
    fun writeDetail(key: String, value: String) {
        val detail = detailPlugin ?: return
        store.setSetting(detail.id, key, value)
        detailSettings = store.getSettings(detail.id)
        refresh()
    }

    /** 腾讯两级联动：类别行选项固定 5 类；引擎行选项随当前类别过滤。 */
    fun tencentEnginesFor(category: String): List<String> =
        tencentCategoryEngines[category] ?: emptyList()

    /** 行单选落值：腾讯类别切换时引擎重置为该类首项；类别未定时选引擎连带定类别。 */
    fun applySelect(decl: PluginSettingDecl, option: String) {
        val detail = detailPlugin ?: return
        if (detail.id == "builtin.tencent" && decl.key == "category") {
            writeDetail("category", option)
            val first = tencentCategoryEngines[option]?.firstOrNull()
            if (first != null) writeDetail("engine", first)
        } else if (detail.id == "builtin.tencent" && decl.key == "engine") {
            val currentCat = detailSettings["category"] ?: ""
            if (tencentCategoryEngines[currentCat]?.contains(option) != true) {
                val containing = tencentCategoryEngines.entries
                    .firstOrNull { option in it.value }?.key
                if (containing != null) writeDetail("category", containing)
            }
            writeDetail("engine", option)
        } else {
            writeDetail(decl.key, option)
        }
        selectDecl = null
    }

    fun openDetail(plugin: PluginMeta) {
        detailPlugin = plugin
        detailSettings = store.getSettings(plugin.id)
    }

    // 内置插件首次打开即种子安装（IO 线程），装完刷新列表。
    LaunchedEffect(Unit) {
        val changed = withContext(Dispatchers.IO) {
            BuiltinPlugins.ensure(store, { name ->
                runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()
            }, secrets)
        }
        if (changed.isNotEmpty()) refresh()
        // 目标插件入口链：种子安装完成后落在目标插件详情页；
        // 缺密钥才自动开密钥框，已填齐不自动开框、不自动设首选。
        if (!targetConsumed && targetPluginId != null) {
            targetConsumed = true
            val target = store.list().singleOrNull { it.id == targetPluginId }
            if (target != null) {
                openDetail(target)
                val missing = target.settings.any { decl ->
                    decl.type == SettingType.SECRET && !secrets.has(target.id, decl.key)
                }
                if (missing) keysTarget = target
            }
        }
    }

    fun showStatus(message: String, error: Boolean = false) {
        status = message
        statusIsError = error
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openInputStream(uri) ?: return@runCatching null
                    stream.use { input ->
                        // 有界读取：超 1MB 即停，绝不把超大文件完整载入内存。
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > PluginContract.MAX_SCRIPT_BYTES) {
                                out.write(buffer, 0, read)
                                break
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toByteArray()
                    }
                }.getOrNull()
            }
            if (bytes == null) {
                showStatus(context.getString(R.string.cloud_voice_error_load_failed), error = true)
                return@launch
            }
            if (bytes.size > PluginContract.MAX_SCRIPT_BYTES) {
                showStatus(context.getString(R.string.cloud_voice_error_too_large), error = true)
                return@launch
            }
            when (val result = withContext(Dispatchers.IO) { store.importScript(bytes) }) {
                is PluginStore.ImportResult.Installed -> {
                    showStatus(
                        context.getString(
                            if (result.upgraded) {
                                R.string.cloud_voice_upgraded
                            } else {
                                R.string.cloud_voice_imported
                            },
                        ),
                    )
                    refresh()
                }
                is PluginStore.ImportResult.NeedsConfirmation -> {
                    pendingBytes = bytes
                    pendingMeta = result.meta
                    pendingDiff = result.diff
                }
                is PluginStore.ImportResult.Failed -> {
                    // 原因码转文案在组合内完成（需 stringResource）。
                    pendingBytes = null
                    showStatus("FAILED:${result.error.name}", error = true)
                }
            }
        }
    }

    // 详情页返回：先回列表，不直接退出。
    BackHandler(enabled = detailPlugin != null) {
        detailPlugin = null
    }

    // 2026-12-06 顶栏统一：原来是 Material TopAppBar（左对齐粗体标题 +
    // 完整回退箭头），改成与其余子页一致的居中小标题 + 细箭头。
    // 正文各自带 verticalScroll，所以用内容自滚的懒列脚手架，
    // 页边距由正文自己给（horizontalPadding = 0）。
    SettingsPageLazyScaffold(
        title = detailPlugin?.let { detail ->
            val displayNameRes = builtinDisplayName(detail.id)
            if (displayNameRes != null) stringResource(displayNameRes) else detail.id
        } ?: stringResource(R.string.cloud_voice_plugins),
        onBack = { if (detailPlugin != null) detailPlugin = null else onBack() },
        horizontalPadding = 0.dp,
    ) {
        val detail = detailPlugin
        if (detail != null) {
            val isPreferred = preferred == detail.id
            val budgetDisabled = store.isBudgetDisabled(detail.id)
            val authFields = detail.authHeaders.map { it.field }.toSet()
            val missingKeys = authFields.any { !secrets.has(detail.id, it) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 设置组首行纯文字“域名 · 版本”（方向稿样式：无“域名：”前缀，
                // 多域名只写首个＋等 N 个，版本加 v 前缀），再按 plugin.js 声明逐条画行。
                Text(
                    text = pluginHostsSummary(detail.hosts, detail.version),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                    for (decl in detail.settings) {
                        when (decl.type) {
                            SettingType.SECRET -> {
                                val filled = secrets.has(detail.id, decl.key)
                                VoiceIconRow(
                                    icon = FeatherIcons.key,
                                    title = decl.label,
                                    subtitle = stringResource(
                                        if (filled) {
                                            R.string.cloud_voice_key_filled
                                        } else {
                                            R.string.cloud_voice_key_empty
                                        },
                                    ),
                                    // 未填副标题红色（NavRow 副标题单色装不下，故走图标行）。
                                    subtitleColor = if (filled) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    trailing = { VoiceChevron() },
                                    onClick = { keysTarget = detail },
                                )
                            }
                            SettingType.SWITCH -> {
                                SwitchRow(
                                    title = decl.label,
                                    checked = detailSettings[decl.key] == "true",
                                    onCheckedChange = {
                                        writeDetail(decl.key, it.toString())
                                    },
                                )
                            }
                            SettingType.SELECT -> {
                                val value = detailSettings[decl.key] ?: decl.defaultValue
                                VoiceIconRow(
                                    icon = FeatherIcons.list,
                                    title = decl.label,
                                    subtitle = value.ifBlank {
                                        stringResource(R.string.cloud_voice_not_set)
                                    },
                                    trailing = { VoiceChevron() },
                                    onClick = { selectDecl = decl },
                                )
                            }
                            else -> {
                                val value = detailSettings[decl.key] ?: decl.defaultValue
                                NavRow(
                                    title = decl.label,
                                    subtitle = value.ifBlank {
                                        stringResource(R.string.cloud_voice_not_set)
                                    },
                                    onClick = { textDecl = decl },
                                    showDivider = false,
                                )
                            }
                        }
                    }
            }
            SettingsGroup(
                title = stringResource(R.string.ui_cloud_detail_group_test),
            ) {
                    VoiceIconRow(
                        icon = FeatherIcons.terminal,
                        title = stringResource(R.string.cloud_voice_test_interface),
                        subtitle = if (testRunning) {
                            stringResource(R.string.cloud_voice_test_testing)
                        } else {
                            stringResource(R.string.ui_cloud_test_desc)
                        },
                        trailing = { VoiceChevron() },
                        onClick = {
                            if (testRunning) return@VoiceIconRow
                            val detail = detailPlugin ?: return@VoiceIconRow
                            val testedId = detail.id
                            testRunning = true
                            testResult = null
                            // U-M9：赋值必须与 launch 同一条语句——旧代码先
                            // val job = scope.launch{...} 再 testJob = job，
                            // 中间窗口内切插件／离页时 onDispose 只取消到旧值，
                            // 新 Job 逃过取消继续跑探针。
                            testJob = scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        PluginInterfaceTest.run(
                                            hosts = detail.hosts,
                                            secretsMissing = missingKeys,
                                            networkAvailable = CloudVoiceGate.networkAvailable(context),
                                            prober = TlsHostProber,
                                            // Job 取消后不再起新探针：阻塞调用无挂起点，
                                            // 只靠 Job 取消拦不住 host 间的循环。
                                            isCancelled = { !isActive },
                                        )
                                    }
                                    // 测试中切了插件：结果不写进新插件的槽位。
                                    if (detailPlugin?.id == testedId) {
                                        testResult = result
                                    }
                                } finally {
                                    // 完成／取消都落下运行态：取消时写回分支不执行，
                                    // finally 保证按钮不卡在“测试中…”。
                                    if (detailPlugin?.id == testedId) {
                                        testRunning = false
                                    }
                                    if (testJob === coroutineContext[Job]) testJob = null
                                }
                            }
                        },
                        showDivider = false,
                    )
                    val testOutcome = testResult
                    if (testOutcome != null) {
                        Text(
                            text = when (testOutcome) {
                                PluginInterfaceTestResult.Reachable ->
                                    stringResource(R.string.cloud_voice_test_ok)
                                PluginInterfaceTestResult.MissingSecrets ->
                                    stringResource(R.string.cloud_voice_test_missing_secrets)
                                PluginInterfaceTestResult.NoNetwork ->
                                    stringResource(R.string.cloud_voice_test_no_network)
                                PluginInterfaceTestResult.NoHosts ->
                                    stringResource(R.string.cloud_voice_test_no_hosts)
                                is PluginInterfaceTestResult.Unreachable ->
                                    stringResource(
                                        R.string.cloud_voice_test_unreachable,
                                        testOutcome.host,
                                        stringResource(
                                            when (testOutcome.failure) {
                                                InterfaceProbeFailure.DNS ->
                                                    R.string.cloud_voice_test_dns
                                                InterfaceProbeFailure.TIMEOUT ->
                                                    R.string.cloud_voice_test_timeout
                                                InterfaceProbeFailure.TLS ->
                                                    R.string.cloud_voice_test_tls
                                                InterfaceProbeFailure.CONNECT ->
                                                    R.string.cloud_voice_test_connect
                                            },
                                        ),
                                    )
                            },
                            fontSize = rowSubFontSize,
                            color = if (testOutcome == PluginInterfaceTestResult.Reachable) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(horizontal = 24.dp, vertical =  4.dp),
                        )
                    }
            }
            SettingsGroup(
                title = stringResource(R.string.ui_cloud_detail_group_actions),
            ) {
                    if (!isPreferred) {
                        VoiceIconRow(
                            icon = FeatherIcons.check,
                            title = stringResource(R.string.cloud_voice_set_preferred),
                            subtitle = stringResource(R.string.ui_cloud_set_preferred_desc),
                            trailing = { VoiceChevron() },
                            onClick = {
                                if (missingKeys) {
                                    keysTarget = detail
                                    showStatus(
                                        context.getString(R.string.cloud_voice_need_keys),
                                        error = true,
                                    )
                                } else {
                                    store.setPreferred(detail.id)
                                    refresh()
                                }
                            },
                            showDivider = budgetDisabled || !BuiltinPlugins.isBuiltin(detail.id),
                        )
                    } else {
                        // 清除首选副标题用展示名：内置取展示名，自定义无展示名时 id 即展示名。
                        val clearDisplayNameRes = builtinDisplayName(detail.id)
                        VoiceIconRow(
                            icon = FeatherIcons.check,
                            title = stringResource(R.string.cloud_voice_clear_preferred),
                            subtitle = if (clearDisplayNameRes != null) {
                                stringResource(clearDisplayNameRes)
                            } else {
                                detail.id
                            },
                            trailing = { VoiceChevron() },
                            onClick = {
                                store.setPreferred(null)
                                showStatus(
                                    context.getString(R.string.cloud_voice_preferred_cleared),
                                )
                                refresh()
                            },
                            showDivider = budgetDisabled || !BuiltinPlugins.isBuiltin(detail.id),
                        )
                    }
                    if (budgetDisabled) {
                        NavRow(
                            title = stringResource(R.string.cloud_voice_reenable),
                            onClick = {
                                store.setBudgetDisabled(detail.id, false)
                                refresh()
                            },
                            showDivider = !BuiltinPlugins.isBuiltin(detail.id),
                        )
                    }
                    if (!BuiltinPlugins.isBuiltin(detail.id)) {
                        VoiceIconRow(
                            icon = FeatherIcons.trash,
                            title = stringResource(R.string.cloud_voice_delete),
                            // 删除行标题红色（方向稿样式），行尾无 ›。
                            titleColor = MaterialTheme.colorScheme.error,
                            onClick = { deleteTarget = detail },
                            showDivider = false,
                        )
                    }
            }
        } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            SettingsGroup(
                title = stringResource(R.string.cloud_voice_plugins),
            ) {
                SwitchRow(
                    title = stringResource(R.string.cloud_voice_opt_in),
                    checked = optIn,
                    onCheckedChange = {
                        optIn = it
                        store.setOptIn(it)
                    },
                    showDivider = true,
                )
                Text(
                    text = stringResource(R.string.cloud_voice_opt_in_desc),
                    fontSize = rowSubFontSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical =  6.dp),
                )
                NavRow(
                    title = stringResource(R.string.cloud_voice_import),
                    onClick = { importLauncher.launch("*/*") },
                )
                if (status != null) {
                    val failed = status!!.startsWith("FAILED:")
                    val text = if (failed) {
                        val code = status!!.removePrefix("FAILED:")
                        val error = runCatching {
                            PluginImportError.valueOf(code)
                        }.getOrNull()
                        if (error != null) {
                            stringResource(
                                R.string.cloud_voice_import_failed,
                                importErrorText(error),
                            )
                        } else {
                            stringResource(
                                R.string.cloud_voice_import_failed,
                                context.getString(R.string.cloud_voice_error_load_failed),
                            )
                        }
                    } else {
                        status!!
                    }
                    Text(
                        text = text,
                        fontSize = rowSubFontSize,
                        color = if (failed || statusIsError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 24.dp, vertical =  4.dp),
                    )
                }
                if (plugins.isEmpty()) {
                    Text(
                        text = stringResource(R.string.cloud_voice_no_plugins),
                        fontSize = rowSubFontSize,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical =  6.dp),
                    )
                }
                for (plugin in plugins) {
                    val isPreferred = preferred == plugin.id
                    val budgetDisabled = store.isBudgetDisabled(plugin.id)
                    val authFields = plugin.authHeaders.map { it.field }.toSet()
                    val missingKeys = authFields.any { !secrets.has(plugin.id, it) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openDetail(plugin) }
                            // 之前只有 vertical：插件行横向贴到卡片边框上，
                            // 右侧「内置 / 需填密钥」两个标签直接顶出边界（截图实测被裁）。
                            // 与同卡片里的 NavRow 对齐，统一用 24dp。
                            .padding(
                                horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                    .listRowHorizontalPadding,
                                vertical = 6.dp,
                            ),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val displayNameRes = builtinDisplayName(plugin.id)
                            Text(
                                text = if (displayNameRes != null) {
                                    stringResource(displayNameRes)
                                } else {
                                    plugin.id
                                },
                                fontSize = rowSubFontSize,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (BuiltinPlugins.isBuiltin(plugin.id)) {
                                Text(
                                    text = stringResource(R.string.cloud_voice_builtin),
                                    fontSize = rowSubFontSize,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                            if (isPreferred) {
                                Text(
                                    text = stringResource(R.string.cloud_voice_preferred),
                                    fontSize = rowSubFontSize,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else if (budgetDisabled) {
                                Text(
                                    text = stringResource(R.string.cloud_voice_budget_disabled),
                                    fontSize = rowSubFontSize,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else if (missingKeys) {
                                Text(
                                    text = stringResource(R.string.cloud_voice_secret_missing),
                                    fontSize = rowSubFontSize,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.cloud_voice_hosts) + "：" +
                                plugin.hosts.joinToString("、") +
                                " · " + plugin.version,
                            fontSize = rowSubFontSize,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        }
    }

    // 导入确认对话框：逐项列出域名与能力，用户确认＝授权。
    val meta = pendingMeta
    val bytes = pendingBytes
    if (meta != null && bytes != null) {
        val diff = pendingDiff
        SettingsDialog(
            onDismissRequest = {
                pendingMeta = null
                pendingBytes = null
                pendingDiff = null
            },
            title = stringResource(
                if (diff != null) {
                    R.string.cloud_voice_confirm_upgrade_title
                } else {
                    R.string.cloud_voice_confirm_import_title
                },
            ),
            scrollable = false,
            body = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    // 对话框正文字号统一：标题行 16sp 半粗、说明 14sp 灰色、
                    // 分组小标题 14sp 半粗、列表项 14sp 灰色。
                    Text(
                        text = meta.id + " · " + meta.version,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_voice_confirm_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_voice_hosts) + "：",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    for (host in meta.hosts) {
                        Text(
                            text = "· $host",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (diff != null) {
                        if (diff.hostsAdded.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.cloud_voice_diff_hosts_added) + "：" +
                                    diff.hostsAdded.joinToString("、"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (diff.hostsRemoved.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.cloud_voice_diff_hosts_removed) + "：" +
                                    diff.hostsRemoved.joinToString("、"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.cloud_voice_capabilities) + "：",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    for (cap in meta.capabilities) {
                        Text(
                            text = "· $cap",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (diff != null) {
                        if (diff.capsAdded.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.cloud_voice_diff_caps_added) + "：" +
                                    diff.capsAdded.joinToString("、"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (diff.capsRemoved.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.cloud_voice_diff_caps_removed) + "：" +
                                    diff.capsRemoved.joinToString("、"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (meta.settings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.cloud_voice_settings_list) + "：",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        for (decl in meta.settings) {
                            Text(
                                text = "· ${decl.label}（${decl.key}）",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (meta.authHeaders.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.cloud_voice_auth_list) + "：",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        for (auth in meta.authHeaders) {
                            Text(
                                text = "· ${auth.header}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_cancel),
                    onClick = {
                        pendingMeta = null
                        pendingBytes = null
                        pendingDiff = null
                    },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_confirm),
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            store.confirmInstall(meta, bytes)
                            withContext(Dispatchers.Main) {
                                pendingMeta = null
                                pendingBytes = null
                                pendingDiff = null
                                showStatus(context.getString(R.string.cloud_voice_imported))
                                refresh()
                            }
                        }
                    },
                ),
            ),
        )
    }

    // 删除确认对话框：清脚本＋沙箱＋设置＋密钥＋首选。
    val toDelete = deleteTarget
    if (toDelete != null) {
        SettingsConfirmDialog(
            onDismissRequest = { deleteTarget = null },
            title = stringResource(R.string.cloud_voice_delete_title),
            text = toDelete.id + "\n" +
                stringResource(R.string.cloud_voice_delete_desc),
            confirmText = stringResource(R.string.cloud_voice_delete_confirm),
            onConfirm = {
                val wasPreferred = preferred == toDelete.id
                scope.launch(Dispatchers.IO) {
                    store.uninstall(toDelete.id, secrets)
                    withContext(Dispatchers.Main) {
                        deleteTarget = null
                        if (detailPlugin?.id == toDelete.id) detailPlugin = null
                        showStatus(
                            if (wasPreferred) {
                                context.getString(R.string.cloud_voice_preferred_cleared)
                            } else {
                                context.getString(R.string.cloud_voice_deleted)
                            },
                        )
                        refresh()
                    }
                }
            },
            dismissText = stringResource(R.string.cloud_voice_cancel),
        )
    }

    // 密钥对话框：只显已填／未填，永不回显值。
    val keysPlugin = keysTarget
    if (keysPlugin != null) {
        SettingsDialog(
            onDismissRequest = { keysTarget = null },
            title = stringResource(R.string.cloud_voice_keys_title),
            scrollable = false,
            body = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.cloud_voice_keys_desc))
                    Spacer(Modifier.height(8.dp))
                    for (decl in keysPlugin.settings.filter { it.type == SettingType.SECRET }) {
                        SecretFieldRow(
                            pluginId = keysPlugin.id,
                            decl = decl,
                            secrets = secrets,
                            onChanged = { refreshTick++ },
                        )
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_cancel),
                    onClick = { keysTarget = null },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_save),
                    onClick = { keysTarget = null },
                ),
            ),
        )
    }

    // 行输入对话框（文本／数字行）：即写即生效，保存当即落盘并刷新行摘要。
    val detailForDialog = detailPlugin
    val inputDecl = textDecl
    if (detailForDialog != null && inputDecl != null) {
        var textValue by remember(inputDecl.key) {
            mutableStateOf(detailSettings[inputDecl.key] ?: inputDecl.defaultValue)
        }
        SettingsDialog(
            onDismissRequest = { textDecl = null },
            title = inputDecl.label,
            scrollable = false,
            body = {
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = textValue,
                    onValueChange = { textValue = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (inputDecl.type == SettingType.NUMBER) {
                            KeyboardType.Number
                        } else {
                            KeyboardType.Text
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_cancel),
                    onClick = { textDecl = null },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_save),
                    onClick = {
                        writeDetail(inputDecl.key, textValue)
                        textDecl = null
                    },
                ),
            ),
        )
    }

    // 行单选对话框：单选显现值；腾讯两级联动在 applySelect 内处理。
    val selectDeclNow = selectDecl
    if (detailForDialog != null && selectDeclNow != null) {
        val options = if (detailForDialog.id == "builtin.tencent" &&
            selectDeclNow.key == "engine"
        ) {
            tencentEnginesFor(detailSettings["category"] ?: "")
                .ifEmpty { selectDeclNow.options }
        } else {
            selectDeclNow.options
        }
        val current = detailSettings[selectDeclNow.key] ?: selectDeclNow.defaultValue
        SettingsDialog(
            onDismissRequest = { selectDecl = null },
            title = selectDeclNow.label,
            scrollable = false,
            body = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    for (option in options) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { applySelect(selectDeclNow, option) }
                                .padding(vertical = 12.dp),
                        ) {
                            Text(
                                text = option,
                                fontSize = rowSubFontSize,
                                color = if (option == current) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (option == current) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stringResource(R.string.cloud_voice_preferred),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cloud_voice_cancel),
                    onClick = { selectDecl = null },
                ),
            ),
        )
    }
}

@Composable
private fun SecretFieldRow(
    pluginId: String,
    decl: PluginSettingDecl,
    secrets: KeystoreSecretStore,
    onChanged: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var filled by remember { mutableStateOf(secrets.has(pluginId, decl.key)) }
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = decl.label,
                fontSize = rowSubFontSize,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (filled) {
                        R.string.cloud_voice_key_filled
                    } else {
                        R.string.cloud_voice_key_empty
                    },
                ),
                fontSize = rowSubFontSize,
                color = if (filled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.jobeen.ime.ui.theme.prism.PrismTextField(
                shape = MaterialTheme.shapes.medium,
                value = text,
                onValueChange = { text = it },
                label = { Text(decl.label) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                text = stringResource(R.string.cloud_voice_save),
                onClick = {
                    if (text.isNotEmpty()) {
                        secrets.put(pluginId, decl.key, text)
                        text = ""
                        filled = true
                        onChanged()
                    }
                },
            )
            com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                text = stringResource(R.string.cloud_voice_clear),
                onClick = {
                    secrets.clear(pluginId, decl.key)
                    text = ""
                    filled = false
                    onChanged()
                },
            )
        }
    }
}

/**
 * v3 语音行：左侧 48dp 圆形图标底（方向稿 .icirc）＋标题＋副标题，
 * 副标题下可挂小药丸（内置），行尾可挂状态药丸／打勾／›。
 * 与 NavRow 同一套字号／纵向留白（16sp 标题、14sp 副标题、纵向 14dp），
 * 仅 NavRow 装不下的图标圆圈＋药丸才用本行；开关行仍用 SwitchRow。
 * 颜色全取主题 token（主色浅底圆圈、状态色浅底药丸），不写死方向稿深色值。
 * VoiceSettingsScreen 的首选列表页共用本行（同包 internal）。
 */
@Composable
internal fun VoiceIconCircle(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(
                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** 小药丸（方向稿 .pill）：7dp 圆点＋12sp 文字，浅底随主题走。 */
@Composable
internal fun VoicePill(text: String, color: Color) {
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            fontSize = 12.sp,
            color = color,
        )
    }
}

/** 行尾 ›（与 SliderRow 同款 20dp 箭头）；选中行的打勾见 [VoiceCheckIcon]。 */
@Composable
internal fun VoiceChevron() {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
    )
}

/** 行尾选中打勾（主色 24dp，与方向稿首选列表页的打勾同款）。 */
@Composable
internal fun VoiceCheckIcon() {
    Icon(
        imageVector = FeatherIcons.check,
        contentDescription = stringResource(R.string.cloud_voice_preferred),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(24.dp),
    )
}

@Composable
internal fun VoiceIconRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    pillBelow: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
            VoiceIconCircle(icon)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Normal,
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
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (pillBelow != null) {
                    Spacer(Modifier.height(6.dp))
                    Row { pillBelow() }
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp))
                trailing()
            }
        }
        if (showDivider && !pressed) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                thickness = 0.75.dp,
                // 标题 x：48dp 图标圆＋14dp 间距＝62dp。
                modifier = Modifier.padding(start = 62.dp),
            )
        }
    }
}

/**
 * “域名 · 版本”一行：单域名直接写，多域名写“首域名 等 N 个域名 · vX.Y”
 *（N＝域名总数，方向稿阿里云行即 2 个域名写“等 2 个域名”）；版本统一加 v 前缀
 *（plugin.js 里版本是 1.4，方向稿写 v1.4）。
 */
@Composable
private fun pluginHostsSummary(hosts: List<String>, version: String): String {
    return if (hosts.size > 1) {
        stringResource(
            R.string.ui_voice_hosts_more_version,
            hosts.first(),
            hosts.size,
            version,
        )
    } else {
        stringResource(
            R.string.ui_voice_hosts_version,
            hosts.firstOrNull().orEmpty(),
            version,
        )
    }
}

/** 内置插件展示名（插件身份显示）；非内置返回 null，用原始 id。 */
internal fun builtinDisplayName(id: String): Int? = when (id) {
    "builtin.doubao" -> R.string.cloud_voice_builtin_doubao
    "builtin.nls" -> R.string.cloud_voice_builtin_nls
    "builtin.tencent" -> R.string.cloud_voice_builtin_tencent
    else -> null
}
