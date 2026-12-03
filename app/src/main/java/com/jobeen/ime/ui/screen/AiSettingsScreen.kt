// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.ai.AiInstructionRunner
import com.jobeen.ime.data.ai.AiRepository
import com.jobeen.ime.data.ai.AiStreamEvent
import com.jobeen.ime.data.ai.dedupInstructionContext
import com.jobeen.ime.data.ai.isAllowedBaseUrl
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AIProviderModel
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.database.AiSeeds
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
@Composable
fun AiSettingsScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { AiRepository.get(context) }
    val runner = remember { AiInstructionRunner(repository) }

    var providers by remember { mutableStateOf<List<AIProvider>>(emptyList()) }
    var providersLoading by remember { mutableStateOf(true) }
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
    val confirmRun = instructions.firstOrNull { it.id == confirmRunId }
    var confirmRunInput by rememberSaveable { mutableStateOf("") }
    var runName by remember { mutableStateOf("") }
    var runResult by remember { mutableStateOf("") }
    var runError by remember { mutableStateOf("") }
    var runErrorEvent by remember { mutableStateOf<AiStreamEvent.Error?>(null) }
    var running by remember { mutableStateOf(false) }
    val providerDisabledText = stringResource(R.string.ui_ai_provider_disabled)
    val aiRunFailedText = stringResource(R.string.ai_run_failed)
    val aiMissingTokenText = stringResource(R.string.ai_missing_token)

    // UI-1／L-37：Room 事务（ensureSeeded 内的 withTransaction）与 DAO
    // 读移出主线程——reload 改 suspend，直挂 LaunchedEffect，不再包 scope.launch。
    suspend fun reload() {
        providersLoading = true
        withContext(Dispatchers.IO) {
            repository.ensureSeeded()
            val loadedProviders = repository.getProviders()
            val allModels = loadedProviders.flatMap { p ->
                repository.getModelsByProviderId(p.id)
            }
            // 每家服务商只展示默认模型（无默认时取第一个）。
            models = loadedProviders.associate { p ->
                p.id to (allModels.firstOrNull { it.id == p.defaultModelId }
                    ?: allModels.firstOrNull { it.providerId == p.id })
            }
            providers = loadedProviders
            instructions = repository.getInstructions()
        }
        providersLoading = false
    }

    LaunchedEffect(refreshTick) { reload() }

    fun clipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    }

    SettingsPageScaffold(
        title = stringResource(R.string.ai_title),
        onBack = onBack,
    ) {
        SettingsGroup(
            title = stringResource(R.string.ai_providers),
            defaultExpanded = defaultExpanded(GROUP_AI_PROVIDERS),
        ) {
            if (providersLoading) {
                Text(
                    text = stringResource(R.string.ui_ai_providers_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                if (providers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ai_no_provider),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                for (provider in providers) {
                    // 列表上直接可见启用状态：副标题＝模型／地址 · 已启用／已停用；
                    // 点行进编辑，删除收进编辑卡，不再行内并排编辑／删除钮。
                    ProviderRow(
                        title = provider.name,
                        subtitle = (models[provider.id]?.modelID ?: provider.baseURL) +
                            " · " + if (provider.isEnabled) {
                                stringResource(R.string.enabled)
                            } else {
                                providerDisabledText
                            },
                        icon = FeatherIcons.server,
                        onClick = { editingId = provider.id },
                    )
                }
            }
            val newProviderName = stringResource(R.string.ai_new_provider)
            ProviderRow(
                title = stringResource(R.string.ai_provider_add),
                subtitle = null,
                icon = FeatherIcons.plus,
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
                },
            )
        }
        editing?.let { provider ->
            // 编辑卡拆 4 组（基本信息／凭据／模型参数／启用），每组 ≤4 项；
            // 外层标题即 SettingsGroup 式样（13sp Bold 主色），组内小标题同款。
            // 删除收进启用组，不再占列表行内位置。
            SettingsGroup(
                title = stringResource(R.string.ai_provider_edit),
            ) {
                Text(
                    text = stringResource(R.string.ui_ai_edit_group_basic),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 4.dp),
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
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ai_provider_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = baseUrl, onValueChange = { baseUrl = it; baseUrlError = false },
                    label = { Text(stringResource(R.string.ai_provider_base_url)) },
                    isError = baseUrlError,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (baseUrlError) {
                    Text(
                        text = stringResource(R.string.ai_base_url_scheme_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = apiPath, onValueChange = { apiPath = it },
                    label = { Text(stringResource(R.string.ai_provider_api_path)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ui_ai_edit_group_credential),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = token, onValueChange = { token = it },
                    label = { Text(stringResource(R.string.ai_provider_token)) },
                    placeholder = { Text(stringResource(R.string.ai_provider_token_hint)) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.ai_provider_token_info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ui_ai_edit_group_model),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = modelId, onValueChange = { modelId = it },
                    label = { Text(stringResource(R.string.ai_provider_model)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = timeout, onValueChange = { timeout = it },
                    label = { Text(stringResource(R.string.ai_provider_timeout)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = temperature, onValueChange = { temperature = it },
                    label = { Text(stringResource(R.string.ai_provider_temperature)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ui_ai_edit_group_enable),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                ScreenComponent.SwitchRow(
                    title = stringResource(R.string.ai_provider_enabled),
                    subtitle = stringResource(R.string.ui_ai_provider_enabled_desc),
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    if (provider.builtInCanBeDelete) {
                        TextButton(onClick = {
                            confirmDeleteId = provider.id
                            editingId = null
                        }) {
                            Text(
                                text = stringResource(R.string.delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = { editingId = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                    TextButton(onClick = {
                        // C-L-15：保存时校验 scheme——https 放行，http
                        // 只放行局域网；不合规则拒存并在地址框下标红提示。
                        if (!isAllowedBaseUrl(baseUrl.trim())) {
                            baseUrlError = true
                            return@TextButton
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
                    }) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
        SettingsGroup(
            title = stringResource(R.string.ai_instructions),
            defaultExpanded = defaultExpanded(GROUP_AI_INSTRUCTIONS),
        ) {
            for (instruction in instructions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = instruction.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = instruction.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // 每条指令自选服务商（2026-11-30 他令换 GLM）：
                    // 当前服务商名即按钮，点开列出全部服务商，选完即存
                    // 到该指令的 providerID；运行器按此 id 取服务商。
                    // 按钮文案＝“名称 · 模型名”（模型名灰色），带下拉箭头；
                    // 名称列与选择器各占一份弹性宽，服务商名再长也不挤“运行”。
                    val selectedProviderName =
                        providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: AiSeeds.providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: stringResource(R.string.ai_no_provider)
                    val selectedProviderModel = models[instruction.providerID]?.modelID
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        TextButton(onClick = { providerMenuForId = instruction.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    // 首帧库未读完时 providers 为空，用种子
                                    // 兜底显示名；都找不到才显示“未配置”。
                                    text = buildAnnotatedString {
                                        append(selectedProviderName)
                                        if (selectedProviderModel != null) {
                                            withStyle(
                                                SpanStyle(
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                ),
                                            ) { append(" · $selectedProviderModel") }
                                        }
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = providerMenuForId == instruction.id,
                            onDismissRequest = { providerMenuForId = null },
                        ) {
                            for (provider in providers) {
                                val isCurrent = provider.id == instruction.providerID
                                val providerModel = models[provider.id]?.modelID
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                provider.name,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = (providerModel ?: provider.baseURL) +
                                                    if (!provider.isEnabled) " · $providerDisabledText" else "",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    trailingIcon = if (isCurrent) {
                                        {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = stringResource(R.string.cloud_voice_preferred),
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        providerMenuForId = null
                                        scope.launch {
                                            repository.updateInstruction(
                                                instruction.copy(providerID = provider.id),
                                            )
                                            refreshTick++
                                        }
                                    },
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            if (running) return@TextButton
                            // C-L-17：运行先弹确认框（目标服务商名＋将发送
                            // 内容前 200 字），确认后才发；剪贴板文本在
                            // 点击时快照，确认期间变了也不改已确认的内容。
                            confirmRunInput = clipboardText()
                            confirmRunId = instruction.id
                        },
                        enabled = !running,
                    ) {
                        Text(stringResource(R.string.ai_run))
                    }
                }
            }
            if (runName.isNotEmpty()) {
                Text(
                    text = runName,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
                // 错误文案在组合作用域派生（collect 体内调不了 stringResource）。
                val runErrorText = runErrorEvent?.let { ev ->
                    ev.messageRes?.let { stringResource(it) }
                        ?: if (ev.code == "missing_token") aiMissingTokenText else ev.message
                } ?: runError
                if (runErrorText.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = runErrorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            // 重试＝按“运行”同款流程重走一次（先弹确认框）：
                            // 按运行记录的名字找回指令，剪贴板文本重新快照。
                            val target = instructions.firstOrNull { it.name == runName }
                            if (target != null) {
                                confirmRunInput = clipboardText()
                                confirmRunId = target.id
                            }
                        }) {
                            Text(stringResource(R.string.schema_switch_retry))
                        }
                    }
                } else if (runResult.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = runResult,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ai", runResult))
                    }) {
                        Text(stringResource(R.string.ai_copy_result))
                    }
                } else if (running) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ai_running),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            TextButton(onClick = { confirmReset = true }) {
                Text(stringResource(R.string.ai_reset_instructions))
            }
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
    }
}

/**
 * 服务商行（v3 方向稿 .icirc）：左侧 48dp 图标圆圈＋标题＋副标题＋尾部 ›。
 * NavRow 只画 20dp 裸图标、画不出圆圈，故此处自画行（只改呈现）；
 * 点行进编辑卡的行为与副标题口径（模型／地址 · 已启用／已停用）不变。
 * 圆圈配色取主题 primaryContainer／primary，随 G5 配色重做自动变蓝。
 */
@Composable
private fun ProviderRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
