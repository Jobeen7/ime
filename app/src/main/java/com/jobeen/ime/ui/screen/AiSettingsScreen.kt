// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.data.ai.AiInstructionRunner
import com.jobeen.ime.data.ai.AiRepository
import com.jobeen.ime.data.ai.AiStreamEvent
import com.jobeen.ime.data.ai.JevMemoryRepository
import com.jobeen.ime.data.ai.MemoryCounts
import com.jobeen.ime.data.ai.dedupInstructionContext
import com.jobeen.ime.data.ai.isAllowedBaseUrl
import com.jobeen.ime.data.ai.newMemoryId
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AIProviderModel
import com.jobeen.ime.data.database.AiSeeds
import com.jobeen.ime.data.database.JevContact
import com.jobeen.ime.data.database.JevHistory
import com.jobeen.ime.data.database.JevNote
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 命令面板管理页（WO52 9.1，设置一级入口 `ai`，标题“命令面板”）：
 * 服务商（自填 API Token）＋指令（直达剪贴板文本＋重置模板）。
 *
 * 411dp 排布：沿用 PhraseSettingsScreen 的家规——标题＋副标题行
 * （16sp／14sp，省略），开关行“标题＋一行说明＋右侧 Switch”，
 * 文本框全宽，无横向溢出。
 *
 * 已知范围：对话历史只存不聊（无完整对话 UI，数据层＋指令直达已接好）。
 */

/** 测速固定句（上游 AiTextSettingsActivity.test 同款固定句）。 */
const val SPEED_TEST_SENTENCE = "你好，很高兴认识你。"

/**
 * 测速结果行（纯函数，可单测）：服务商名 · 首字 X.X 秒，总耗时 Y.Y 秒。
 * 首字未到（出错／未收到 Delta）时只显示总耗时。
 */
fun formatAiSpeedTest(providerName: String, ttftMs: Long?, totalMs: Long): String {
    val seconds = { ms: Long -> "%.1f".format(java.util.Locale.ROOT, ms / 1000.0) }
    val total = "总耗时 ${seconds(totalMs)} 秒"
    val timing = ttftMs?.let { "首字 ${seconds(it)} 秒，$total" } ?: total
    return if (providerName.isNotBlank()) "$providerName · $timing" else timing
}

@Composable
fun AiSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { AiRepository.get(context) }
    val runner = remember { AiInstructionRunner(repository) }

    var providers by remember { mutableStateOf<List<AIProvider>>(emptyList()) }
    var models by remember { mutableStateOf<Map<String, AIProviderModel?>>(emptyMap()) }
    var instructions by remember { mutableStateOf(AiSeeds.instructions) }
    var refreshTick by remember { mutableStateOf(0) }
    // UI-2：自定义类型只存 saveable id，再由列表派生（旋转不丢正在编的条目）。
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = providers.firstOrNull { it.id == editingId }
    var confirmDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val confirmDelete = providers.firstOrNull { it.id == confirmDeleteId }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    // C-L-17：运行前确认——待确认的指令＋点击时快照的剪贴板文本。
    var confirmRunId by rememberSaveable { mutableStateOf<String?>(null) }
    // 每条指令的服务商选择器：当前展开菜单的指令 id（null＝全收起）。
    var providerMenuForId by rememberSaveable { mutableStateOf<String?>(null) }
    // 弹层要按 id 找到被点的那条指令（菜单项是「换服务商」，得带着指令本身）。
    val providerMenuTarget = instructions.firstOrNull { it.id == providerMenuForId }
    // 服务商菜单的锚点：被点那一行的**右缘 x** 与**下沿 y**（dp）。
    // 面板右缘要对齐到行的右缘（而不是屏幕右缘），否则会冲出卡片边框。
    var providerMenuAt by remember { mutableStateOf(DpOffset.Zero) }
    // 被点那一行的上沿：下方放不下时菜单翻到它上方（最后一行「回复」就是这种情况）。
    var providerMenuRowTop by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val confirmRun = instructions.firstOrNull { it.id == confirmRunId }
    var confirmRunInput by rememberSaveable { mutableStateOf("") }
    var runName by remember { mutableStateOf("") }
    var runResult by remember { mutableStateOf("") }
    var runError by remember { mutableStateOf("") }
    var runErrorEvent by remember { mutableStateOf<AiStreamEvent.Error?>(null) }
    var running by remember { mutableStateOf(false) }
    // 测速（上游设置页“测试 AI 润色／测试翻译”按钮口径＋TTFT 计时）：
    // 固定句走首条指令当前选中的服务商，测首字时间（TTFT）和总耗时，
    // 只显示结果，不改默认服务商、不改任何指令。
    var speedTestRunning by remember { mutableStateOf(false) }
    var speedTestLine by remember { mutableStateOf("") }
    var speedTestResult by remember { mutableStateOf("") }
    var speedTestError by remember { mutableStateOf("") }
    // 军师记忆（场景回复的本地记忆）：条数＋三张表＋历史开关＋编辑态。
    val memoryRepository = remember { JevMemoryRepository.get(context) }
    var memoryCounts by remember { mutableStateOf(MemoryCounts(0, 0, 0)) }
    var memoryNotes by remember { mutableStateOf<List<JevNote>>(emptyList()) }
    var memoryContacts by remember { mutableStateOf<List<JevContact>>(emptyList()) }
    var memoryHistory by remember { mutableStateOf<List<JevHistory>>(emptyList()) }
    var historyEnabled by remember { mutableStateOf(false) }
    var editingNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingNote = memoryNotes.firstOrNull { it.id == editingNoteId }
    var confirmDeleteNoteId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingContactId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingContact = memoryContacts.firstOrNull { it.id == editingContactId }
    var confirmDeleteContactId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteHistoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmClearMemory by rememberSaveable { mutableStateOf(false) }
    val untitledText = stringResource(R.string.ai_memory_untitled)
    val aiRunFailedText = stringResource(R.string.ai_run_failed)
    val aiMissingTokenText = stringResource(R.string.ai_missing_token)
    // 测速错误文案在组合期预读（不在协程里调 context.getString：
    // LocalContext 读资源值在配置变化后可能过期，lint 不许）。
    val aiNoProviderText = stringResource(R.string.ai_no_provider)
    val aiNoModelText = stringResource(R.string.ai_no_model)

    // UI-1／L-37：Room 事务（ensureSeeded 内的 withTransaction）与 DAO
    // 读移出主线程——reload 改 suspend，直挂 LaunchedEffect，不再包 scope.launch。
    suspend fun reload() {
        withContext(Dispatchers.IO) {
            repository.ensureSeeded()
            val loadedProviders = repository.getProviders()
            // 一次查询全量模型再按服务商分组，不再每服务商查一次（N+1）。
            val allModels = repository.getAllModels()
            // 每家服务商只展示默认模型（无默认时取第一个）。
            models = loadedProviders.associate { p ->
                p.id to (allModels.firstOrNull { it.id == p.defaultModelId }
                    ?: allModels.firstOrNull { it.providerId == p.id })
            }
            providers = loadedProviders
            instructions = repository.getInstructions()
        }
    }

    suspend fun reloadMemory() {
        withContext(Dispatchers.IO) {
            memoryCounts = memoryRepository.getCounts()
            memoryNotes = memoryRepository.getNotesSnapshot()
            memoryContacts = memoryRepository.getContactsSnapshot()
            memoryHistory = memoryRepository.getHistorySnapshot()
            historyEnabled = memoryRepository.isHistoryEnabled()
        }
    }

    LaunchedEffect(refreshTick) {
        reload()
        reloadMemory()
    }

    fun clipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }

    // 2026-12-06：每条指令的「服务商」选择原来用 Material DropdownMenu ——
    // 它在独立 Popup 窗口里绘制，采样不到主窗口的背板图层，只能是不透明
    // 莫奈色卡片。改成同窗口玻璃弹层，锚点用该行的屏幕坐标算。
    Box(Modifier.fillMaxSize()) {
    SettingsPageScaffold(
        title = stringResource(R.string.ai_title),
        onBack = onBack,
    ) {
        SettingsGroup(
            title = stringResource(R.string.ai_providers),
            defaultExpanded = defaultExpanded(GROUP_AI_PROVIDERS),
        ) {
            for (provider in providers) {
                Row(
                    // 卡内 24dp 横向必须每行自带：GroupCard（PrismCard）只给纵向 6dp。
                    // 原来只有 fillMaxWidth()，服务商名和指令名直接贴在卡片左边框上，
                    // 而同一张卡里的「新增服务器」是缩进的 —— 一张卡里两种左边距。
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                            vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listTwoLineRowVerticalPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = provider.name,
                            style = com.jobeen.ime.ui.theme.prism.prismType.body,
                            // 深色实测 1.48:1：这行原来没指定颜色，吃了 Scaffold 的
                            // 默认 LocalContentColor（近黑），夜里几乎看不见。
                            color = com.jobeen.ime.ui.theme.prism.prismColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = models[provider.id]?.modelID ?: provider.baseURL,
                            style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                            color = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { editingId = provider.id }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
                    }
                    if (provider.builtInCanBeDelete) {
                        IconButton(onClick = { confirmDeleteId = provider.id }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }
            val newProviderName = stringResource(R.string.ai_new_provider)
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_provider_add),
                leadingIcon = Icons.Filled.Add,
                contentColor = MaterialTheme.colorScheme.primary,
                // 与卡内其它行同一条左边缘（PrismCard 只给纵向 6dp，
                // 24dp 横向必须每行自带）。
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                onClick = {
                val fresh = AIProvider(
                    id = UUID.randomUUID().toString(),
                    name = newProviderName,
                    baseURL = "https://api.openai.com",
                    apiPath = "v1",
                )
                scope.launch {
                    repository.insertProvider(fresh)
                    refreshTick++
                    editingId = fresh.id
                }
            })
        }
        editing?.let { provider ->
            ScreenComponent.GroupCard {
                Text(
                    text = stringResource(R.string.ai_provider_edit),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical =  8.dp),
                )
                var name by rememberSaveable(provider.id) { mutableStateOf(provider.name) }
                var baseUrl by rememberSaveable(provider.id) { mutableStateOf(provider.baseURL) }
                var apiPath by rememberSaveable(provider.id) { mutableStateOf(provider.apiPath) }
                var token by rememberSaveable(provider.id) { mutableStateOf(provider.apiToken) }
                var timeout by rememberSaveable(provider.id) { mutableStateOf(provider.requestTimeout.toString()) }
                var temperature by rememberSaveable(provider.id) { mutableStateOf(provider.temperature?.toString().orEmpty()) }
                var enabled by rememberSaveable(provider.id) { mutableStateOf(provider.isEnabled) }
                var modelId by rememberSaveable(provider.id) { mutableStateOf(models[provider.id]?.modelID.orEmpty()) }
                var baseUrlError by rememberSaveable(provider.id) { mutableStateOf(false) }
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ai_provider_name)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = baseUrl, onValueChange = { baseUrl = it; baseUrlError = false },
                    label = { Text(stringResource(R.string.ai_provider_base_url)) },
                    isError = baseUrlError,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                if (baseUrlError) {
                    Text(
                        text = stringResource(R.string.ai_base_url_scheme_error),
                        color = MaterialTheme.colorScheme.error,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        modifier = Modifier.padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                    )
                }
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = apiPath, onValueChange = { apiPath = it },
                    label = { Text(stringResource(R.string.ai_provider_api_path)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = token, onValueChange = { token = it },
                    label = { Text(stringResource(R.string.ai_provider_token)) },
                    placeholder = { Text(stringResource(R.string.ai_provider_token_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                Text(
                    text = stringResource(R.string.ai_provider_token_info),
                    style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                    ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = modelId, onValueChange = { modelId = it },
                    label = { Text(stringResource(R.string.ai_provider_model)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = timeout, onValueChange = { timeout = it },
                    label = { Text(stringResource(R.string.ai_provider_timeout)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = temperature, onValueChange = { temperature = it },
                    label = { Text(stringResource(R.string.ai_provider_temperature)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                ScreenComponent.SwitchRow(
                    title = stringResource(R.string.ai_provider_enabled),
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.cancel),
                        onClick = { editingId = null },
                    )
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.save),
                        contentColor = MaterialTheme.colorScheme.primary,
                        onClick = save@{
                        // C-L-15：保存时校验 scheme——https 放行，http
                        // 只放行局域网；不合规则拒存并在地址框下标红提示。
                        if (!isAllowedBaseUrl(baseUrl.trim())) {
                            baseUrlError = true
                            return@save
                        }
                        scope.launch {
                            val saved = provider.copy(
                                name = name.trim().ifBlank { provider.name },
                                baseURL = baseUrl.trim(),
                                apiPath = apiPath.trim(),
                                apiToken = token,
                                requestTimeout = timeout.toDoubleOrNull() ?: 60.0,
                                temperature = temperature.toDoubleOrNull(),
                                isEnabled = enabled,
                            )
                            repository.updateProvider(saved)
                            val trimmedModel = modelId.trim()
                            if (trimmedModel.isNotEmpty()) {
                                val existing = models[provider.id]
                                if (existing != null) {
                                    repository.updateModel(existing.copy(modelID = trimmedModel, displayName = trimmedModel))
                                } else {
                                    val row = AIProviderModel(
                                        id = UUID.randomUUID().toString(),
                                        providerId = provider.id,
                                        displayName = trimmedModel,
                                        modelID = trimmedModel,
                                    )
                                    repository.insertModel(row)
                                    repository.updateProvider(saved.copy(defaultModelId = row.id))
                                }
                            }
                            editingId = null
                            refreshTick++
                        }
                    },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        SettingsGroup(
            title = stringResource(R.string.ai_instructions),
            defaultExpanded = defaultExpanded(GROUP_AI_INSTRUCTIONS),
        ) {
            for (instruction in instructions) {
                // 本行的下沿与右缘（dp）。必须**每行各存一份**：
                // 之前是每一行都往共用的 providerMenuAt 里写，最后写的是
                // 列表末行，于是点第 1 行的 GLM 弹出来却挂在第 4 行下面
                // （2026-12-06 用户实测截图）。改成行内 remember + 点按时才写入。
                var rowBottomDp by remember(instruction.id) { mutableFloatStateOf(0f) }
                var rowTopDp by remember(instruction.id) { mutableFloatStateOf(0f) }
                var rowRightDp by remember(instruction.id) { mutableFloatStateOf(0f) }
                // 2026-12-07：**保持单行**（标题/副标题左列 + 服务商 + 运行）。
                // 曾经试过让副标题独占整行，结果整卡行高被拉高、和上下两张卡
                // 的节奏对不上（用户：「你改的位置不对了啊，高了」）。改为把
                // 过长的副标题文案本身收短（见 AiSeeds.instructions），
                // 左列 weight(1f) 就不会被长服务商名压到只剩省略号。
                Row(
                    // 卡内 24dp 横向必须每行自带：GroupCard（PrismCard）只给纵向 6dp。
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            rowTopDp = with(density) { pos.y.toDp().value }
                            rowBottomDp = with(density) {
                                (pos.y + coords.size.height).toDp().value
                            }
                            rowRightDp = with(density) {
                                (pos.x + coords.size.width).toDp().value
                            }
                        }
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                            vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listTwoLineRowVerticalPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = instruction.name,
                        style = com.jobeen.ime.ui.theme.prism.prismType.body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = instruction.detail,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    }
                    // 每条指令自选服务商（2026-11-30 他令换 GLM）：
                    // 当前服务商名即按钮，点开列出全部服务商，选完即存
                    // 到该指令的 providerID；运行器按此 id 取服务商。
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: AiSeeds.providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: stringResource(R.string.ai_no_provider),
                        // 深色下 TextButton 默认主色标签压在玻璃上只有 1.48:1，
                        // 改正文色 + 下划线表示可点。
                        contentColor = com.jobeen.ime.ui.theme.prism.prismColors.label,
                        underline = true,
                        onClick = {
                        // 纵向挂在被点那一行下面。
                        // 横向右缘 = 该行右缘 = 卡片右边框（行是 fillMaxWidth，
                        // 一路铺到卡片内容区右边界），与顶栏 ⋯ 菜单同一条线：
                        // 面板右缘压在卡片边框上，不留缝也不越界。
                        providerMenuAt = DpOffset(rowRightDp.dp, rowBottomDp.dp)
                        providerMenuRowTop = rowTopDp.dp
                        providerMenuForId = instruction.id
                    },
                    )
                    // 两个文字按钮之间必须留白：自绘按钮不再有 Material 的
                    // 12dp 内边距，紧挨着会显示成「DeepSeek运行」。
                    Spacer(Modifier.width(10.dp))
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.ai_run),
                        contentColor = MaterialTheme.colorScheme.primary,
                        enabled = !running,
                        onClick = run@{
                            if (running) return@run
                            // C-L-17：运行先弹确认框（目标服务商名＋将发送
                            // 内容前 200 字），确认后才发；剪贴板文本在
                            // 点击时快照，确认期间变了也不改已确认的内容。
                            confirmRunInput = clipboardText()
                            confirmRunId = instruction.id
                        },
                    )
                }
            }
            if (runName.isNotEmpty()) {
                // 结果区与指令行同一条左边缘：GroupCard（PrismCard）只给纵向 6dp，
                // 24dp 横向必须每段自带；原来只有 top，标题与结果贴到卡片左边缘
                // （2026-12-08 用户实拍：润色结果快超出卡片左侧）。
                Text(
                    text = runName,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                        end = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                        top = 8.dp,
                    ),
                )
                // 错误文案在组合作用域派生（collect 体内调不了 stringResource）。
                val runErrorText = runErrorEvent?.let { ev ->
                    ev.messageRes?.let { stringResource(it) }
                        ?: if (ev.code == "missing_token") aiMissingTokenText else ev.message
                } ?: runError
                if (runErrorText.isNotEmpty()) {
                    Text(
                        text = runErrorText,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                    )
                } else if (runResult.isNotEmpty()) {
                    Text(
                        text = runResult,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        modifier = Modifier.padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                    )
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.ai_copy_result),
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                        onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ai", runResult))
                    })
                } else if (running) {
                    Text(
                        text = stringResource(R.string.ai_running),
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                    )
                }
            }
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_speed_test),
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                enabled = !speedTestRunning && !running,
                onClick = speedTest@{
                    if (speedTestRunning || running) return@speedTest
                    val instruction = instructions.firstOrNull() ?: return@speedTest
                    val providerName = providers.firstOrNull { it.id == instruction.providerID }?.name
                        ?: AiSeeds.providers.firstOrNull { it.id == instruction.providerID }?.name
                        ?: ""
                    speedTestRunning = true
                    speedTestLine = ""
                    speedTestResult = ""
                    speedTestError = ""
                    scope.launch {
                        // TTFT 从点下按钮起算（含本地数毫秒的指令解析，网络等待占主导）。
                        val startMs = SystemClock.elapsedRealtime()
                        var ttftMs: Long? = null
                        val acc = StringBuilder()
                        var errorText: String? = null
                        try {
                            val run = runner.run(
                                instructionId = instruction.id,
                                input = SPEED_TEST_SENTENCE,
                                context = dedupInstructionContext(input = SPEED_TEST_SENTENCE),
                            )
                            if (run == null) {
                                errorText = aiRunFailedText
                            } else {
                                run.events.collect { event ->
                                    when (event) {
                                        is AiStreamEvent.Delta -> {
                                            if (ttftMs == null) {
                                                ttftMs = SystemClock.elapsedRealtime() - startMs
                                            }
                                            acc.append(event.text)
                                        }
                                        is AiStreamEvent.Error -> {
                                            // messageRes 只有执行器发的两
                                            // 个（无服务商／无模型），其余
                                            // 用 code／message（见 AiStreamEvent
                                            // 文案口径）。
                                            errorText = when (event.messageRes) {
                                                R.string.ai_no_provider -> aiNoProviderText
                                                R.string.ai_no_model -> aiNoModelText
                                                else -> if (event.code == "missing_token") aiMissingTokenText
                                                else event.message
                                            }
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            errorText = e.message.orEmpty()
                        }
                        val totalMs = SystemClock.elapsedRealtime() - startMs
                        speedTestLine = formatAiSpeedTest(providerName, ttftMs, totalMs)
                        // errorText 是 var、又被 collect 闭包改过，判空后不能智能转型，先取一份 val。
                        val speedErr = errorText
                        if (speedErr != null) speedTestError = speedErr
                        else speedTestResult = acc.toString()
                        speedTestRunning = false
                    }
                },
            )
            Text(
                text = stringResource(R.string.ai_speed_test_note),
                style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
            )
            if (speedTestRunning) {
                Text(
                    text = stringResource(R.string.ai_speed_testing),
                    style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                    ),
                )
            } else if (speedTestLine.isNotEmpty()) {
                Text(
                    text = speedTestLine,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                        top = 8.dp,
                    ),
                )
                if (speedTestError.isNotEmpty()) {
                    Text(
                        text = speedTestError,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(
                            start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                        ),
                    )
                } else if (speedTestResult.isNotEmpty()) {
                    Text(
                        text = speedTestResult,
                        style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                        modifier = Modifier.padding(
                            start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                        ),
                    )
                }
            }
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_reset_instructions),
                contentColor = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                onClick = { confirmReset = true },
            )
        }

        SettingsGroup(
            title = stringResource(R.string.ai_memory),
            defaultExpanded = defaultExpanded(GROUP_AI_MEMORY),
        ) {
            // 摘要行：三类条数（灰色小字）。
            Text(
                text = stringResource(
                    R.string.ai_memory_summary,
                    memoryCounts.notes, memoryCounts.contacts, memoryCounts.history,
                ),
                style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                    top = 8.dp,
                ),
            )
            // 历史开关：标题＋一行说明＋右侧 Switch（默认关）。
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.ai_memory_history),
                subtitle = stringResource(R.string.ai_memory_history_note),
                checked = historyEnabled,
                onCheckedChange = { checked ->
                    historyEnabled = checked
                    scope.launch {
                        withContext(Dispatchers.IO) { memoryRepository.setHistoryEnabled(checked) }
                    }
                },
            )
            // 笔记列表：标题＋标签／内容预览，点铅笔改、点垃圾桶删。
            for (note in memoryNotes) {
                val noteSubtitle = listOf(note.tags, note.content.replace("\n", " "))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                            vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listTwoLineRowVerticalPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = note.title.ifBlank { untitledText },
                            style = com.jobeen.ime.ui.theme.prism.prismType.body,
                            color = com.jobeen.ime.ui.theme.prism.prismColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (noteSubtitle.isNotEmpty()) {
                            Text(
                                text = noteSubtitle,
                                style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                                color = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { editingNoteId = note.id }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
                    }
                    IconButton(onClick = { confirmDeleteNoteId = note.id }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.delete),
                        )
                    }
                }
            }
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_memory_add_note),
                leadingIcon = Icons.Filled.Add,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val fresh = JevNote(
                            id = newMemoryId(), title = "", tags = "", content = "",
                            createdAt = now, updatedAt = now,
                        )
                        memoryRepository.insertNote(fresh)
                        refreshTick++
                        editingNoteId = fresh.id
                    }
                },
            )
            // 联系人列表：姓名＋关系／别名，点铅笔改、点垃圾桶删。
            for (contact in memoryContacts) {
                val contactSubtitle = listOf(
                    contact.relationship,
                    contact.aliases.split("\n").filter { it.isNotBlank() }.joinToString("、"),
                ).filter { it.isNotBlank() }.joinToString(" · ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                            vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listTwoLineRowVerticalPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = contact.name.ifBlank { untitledText },
                            style = com.jobeen.ime.ui.theme.prism.prismType.body,
                            color = com.jobeen.ime.ui.theme.prism.prismColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (contactSubtitle.isNotEmpty()) {
                            Text(
                                text = contactSubtitle,
                                style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                                color = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = { editingContactId = contact.id }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.edit))
                    }
                    IconButton(onClick = { confirmDeleteContactId = contact.id }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.delete),
                        )
                    }
                }
            }
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_memory_add_contact),
                leadingIcon = Icons.Filled.Add,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val fresh = JevContact(
                            id = newMemoryId(), name = "", aliases = "", relationship = "",
                            note = "", createdAt = now, updatedAt = now,
                        )
                        memoryRepository.insertContact(fresh)
                        refreshTick++
                        editingContactId = fresh.id
                    }
                },
            )
            // 历史列表：发言人＋原文，只看只删（历史开关关着时这里为空）。
            for (record in memoryHistory) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                            vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listTwoLineRowVerticalPadding,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = record.speaker,
                            style = com.jobeen.ime.ui.theme.prism.prismType.body,
                            color = com.jobeen.ime.ui.theme.prism.prismColors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = record.text.replace("\n", " "),
                            style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                            color = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { confirmDeleteHistoryId = record.id }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.delete),
                        )
                    }
                }
            }
            if (memoryNotes.isEmpty() && memoryContacts.isEmpty() && memoryHistory.isEmpty()) {
                Text(
                    text = stringResource(R.string.ai_memory_empty),
                    style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        start = com.jobeen.ime.ui.theme.prism.PrismMetrics
                            .listRowHorizontalPadding,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
                )
            }
            com.jobeen.ime.ui.theme.prism.PrismTextButton(
                text = stringResource(R.string.ai_memory_clear),
                contentColor = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(
                    start = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding,
                ),
                onClick = { confirmClearMemory = true },
            )
        }

        // 笔记编辑器：新增时三格全空，编辑时带出原值（与服务商编辑器同一做法）。
        editingNote?.let { note ->
            ScreenComponent.GroupCard {
                Text(
                    text = stringResource(
                        if (note.title.isBlank() && note.tags.isBlank() && note.content.isBlank()) {
                            R.string.ai_memory_add_note
                        } else {
                            R.string.ai_memory_edit_note
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                var title by rememberSaveable(note.id) { mutableStateOf(note.title) }
                var tags by rememberSaveable(note.id) { mutableStateOf(note.tags) }
                var content by rememberSaveable(note.id) { mutableStateOf(note.content) }
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.ai_memory_note_title)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text(stringResource(R.string.ai_memory_note_tags)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = content,
                    onValueChange = { content = it },
                    label = { Text(stringResource(R.string.ai_memory_note_content)) },
                    minLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.cancel),
                        onClick = { editingNoteId = null },
                    )
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.save),
                        contentColor = MaterialTheme.colorScheme.primary,
                        onClick = {
                            scope.launch {
                                memoryRepository.updateNote(
                                    note.copy(
                                        title = title.trim().ifBlank { untitledText },
                                        tags = tags.trim(),
                                        content = content.trim(),
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                )
                                editingNoteId = null
                                refreshTick++
                            }
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        // 联系人编辑器：与笔记编辑器同一做法。
        editingContact?.let { contact ->
            ScreenComponent.GroupCard {
                Text(
                    text = stringResource(
                        if (contact.name.isBlank() && contact.aliases.isBlank()
                            && contact.relationship.isBlank() && contact.note.isBlank()
                        ) {
                            R.string.ai_memory_add_contact
                        } else {
                            R.string.ai_memory_edit_contact
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                var name by rememberSaveable(contact.id) { mutableStateOf(contact.name) }
                var aliases by rememberSaveable(contact.id) { mutableStateOf(contact.aliases) }
                var relationship by rememberSaveable(contact.id) {
                    mutableStateOf(contact.relationship)
                }
                var note by rememberSaveable(contact.id) { mutableStateOf(contact.note) }
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ai_memory_contact_name)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = aliases,
                    onValueChange = { aliases = it },
                    label = { Text(stringResource(R.string.ai_memory_contact_aliases)) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = relationship,
                    onValueChange = { relationship = it },
                    label = { Text(stringResource(R.string.ai_memory_contact_relationship)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.ai_memory_contact_note)) },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                .listRowHorizontalPadding,
                        ),
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.cancel),
                        onClick = { editingContactId = null },
                    )
                    com.jobeen.ime.ui.theme.prism.PrismTextButton(
                        text = stringResource(R.string.save),
                        contentColor = MaterialTheme.colorScheme.primary,
                        onClick = {
                            scope.launch {
                                memoryRepository.updateContact(
                                    contact.copy(
                                        name = name.trim().ifBlank { untitledText },
                                        aliases = aliases.trim(),
                                        relationship = relationship.trim(),
                                        note = note.trim(),
                                        updatedAt = System.currentTimeMillis(),
                                    ),
                                )
                                editingContactId = null
                                refreshTick++
                            }
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    confirmDelete?.let { provider ->
        SettingsConfirmDialog(
            onDismissRequest = { confirmDeleteId = null },
            title = stringResource(R.string.ai_provider_delete),
            text = stringResource(R.string.ai_provider_delete_confirm, provider.name),
            confirmText = stringResource(R.string.delete),
            onConfirm = {
                scope.launch {
                    repository.deleteProvider(provider.id)
                    confirmDeleteId = null
                    refreshTick++
                }
            },
            dismissText = stringResource(R.string.cancel),
        )
    }
    if (confirmReset) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmReset = false },
            title = stringResource(R.string.ai_reset_instructions),
            text = stringResource(R.string.ai_reset_instructions_confirm),
            confirmText = stringResource(R.string.clipboard_confirm),
            onConfirm = {
                scope.launch {
                    repository.resetInstructionsToSeed()
                    confirmReset = false
                    refreshTick++
                }
            },
            dismissText = stringResource(R.string.cancel),
        )
    }
    // 军师记忆：删笔记／删联系人／删历史／清空，四张确认框（与服务商删除同一做法）。
    confirmDeleteNoteId?.let { id ->
        val target = memoryNotes.firstOrNull { it.id == id }
        if (target != null) {
            SettingsConfirmDialog(
                onDismissRequest = { confirmDeleteNoteId = null },
                title = stringResource(R.string.ai_memory_delete_note),
                text = stringResource(
                    R.string.ai_memory_delete_note_confirm,
                    target.title.ifBlank { untitledText },
                ),
                confirmText = stringResource(R.string.delete),
                onConfirm = {
                    scope.launch {
                        memoryRepository.deleteNote(id)
                        confirmDeleteNoteId = null
                        refreshTick++
                    }
                },
                dismissText = stringResource(R.string.cancel),
                confirmColor = MaterialTheme.colorScheme.error,
            )
        }
    }
    confirmDeleteContactId?.let { id ->
        val target = memoryContacts.firstOrNull { it.id == id }
        if (target != null) {
            SettingsConfirmDialog(
                onDismissRequest = { confirmDeleteContactId = null },
                title = stringResource(R.string.ai_memory_delete_contact),
                text = stringResource(
                    R.string.ai_memory_delete_contact_confirm,
                    target.name.ifBlank { untitledText },
                ),
                confirmText = stringResource(R.string.delete),
                onConfirm = {
                    scope.launch {
                        memoryRepository.deleteContact(id)
                        confirmDeleteContactId = null
                        refreshTick++
                    }
                },
                dismissText = stringResource(R.string.cancel),
                confirmColor = MaterialTheme.colorScheme.error,
            )
        }
    }
    confirmDeleteHistoryId?.let { id ->
        SettingsConfirmDialog(
            onDismissRequest = { confirmDeleteHistoryId = null },
            title = stringResource(R.string.ai_memory_delete_history),
            text = stringResource(R.string.ai_memory_delete_history_confirm),
            confirmText = stringResource(R.string.delete),
            onConfirm = {
                scope.launch {
                    memoryRepository.deleteHistory(id)
                    confirmDeleteHistoryId = null
                    refreshTick++
                }
            },
            dismissText = stringResource(R.string.cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }
    if (confirmClearMemory) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmClearMemory = false },
            title = stringResource(R.string.ai_memory_clear),
            text = stringResource(R.string.ai_memory_clear_confirm),
            confirmText = stringResource(R.string.ai_memory_clear),
            onConfirm = {
                scope.launch {
                    memoryRepository.clearAll()
                    confirmClearMemory = false
                    refreshTick++
                }
            },
            dismissText = stringResource(R.string.cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }
    confirmRun?.let { instruction ->
        val targetProvider = providers.firstOrNull { it.id == instruction.providerID }
        SettingsConfirmDialog(
            onDismissRequest = { confirmRunId = null },
            title = stringResource(R.string.ai_run),
            text = stringResource(
                R.string.ai_run_confirm,
                targetProvider?.name.orEmpty(),
                instruction.name,
                confirmRunInput.take(200),
            ),
            confirmText = stringResource(R.string.ai_run),
            onConfirm = {
                val text = confirmRunInput
                confirmRunId = null
                runName = instruction.name
                runResult = ""
                runError = ""
                runErrorEvent = null
                running = true
                scope.launch {
                    val run = runner.run(
                        instructionId = instruction.id,
                        input = text,
                        context = dedupInstructionContext(
                            input = text,
                            pasteboardContent = text,
                        ),
                    )
                    if (run == null) {
                        runError = aiRunFailedText
                        running = false
                        return@launch
                    }
                    val acc = StringBuilder()
                    run.events.collect { event ->
                        when (event) {
                            is AiStreamEvent.Delta -> {
                                acc.append(event.text)
                                runResult = acc.toString()
                            }
                            is AiStreamEvent.Error -> {
                                runErrorEvent = event
                            }
                            else -> Unit
                        }
                    }
                    running = false
                }
            },
            dismissText = stringResource(R.string.cancel),
        )

        // 服务商玻璃弹层：锚在该行左下角。
    }
    }
            com.jobeen.ime.ui.theme.prism.PrismGlassMenu(
                expanded = providerMenuForId != null,
                onDismiss = { providerMenuForId = null },
                anchor = providerMenuAt,
                anchorTopY = providerMenuRowTop,
                items = providers.map { provider ->
                    com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem(
                        label = provider.name,
                    ) {
                        val target = providerMenuTarget ?: return@PrismGlassMenuItem
                        providerMenuForId = null
                        scope.launch {
                            repository.updateInstruction(target.copy(providerID = provider.id))
                            refreshTick++
                        }
                    }
                },
            )
}
