// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.ai.AiRepository
import com.jobeen.ime.data.ai.isAllowedBaseUrl
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AIProviderModel
import com.jobeen.ime.data.database.AiSeeds
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 命令面板管理页（WO52 9.1，设置一级入口 `ai`，标题“命令面板”）：
 * 服务商（自填 API Token，字母圆行）＋指令（每条行内服务商选择器药丸）
 * ＋右上重置（重置指令模板）。编辑服务商是独立子页
 * （AiProviderEditScreen，屏 13）。本页不跑指令：运行入口在键盘
 * 命令面板（KawaiiPanel 跑 AiInstructionRunner）。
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
    // 每条指令的服务商选择器：当前展开菜单的指令 id（null＝全收起）。
    var providerMenuForId by rememberSaveable { mutableStateOf<String?>(null) }
    val providerDisabledText = stringResource(R.string.ui_ai_provider_disabled)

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

    // 编辑是独立子页（设计图屏 13）：editing 非空时只渲染编辑页并返回
    // （AboutContent 的 LicenseScreen 同款早返）；删除确认框仍在页末，
    // 编辑页点删除时先清 editingId 再弹框，故主面分支必能渲染到它。
    if (editing != null) {
        AiProviderEditScreen(
            provider = editing,
            initialModel = models[editing.id],
            repository = repository,
            onSaved = { editingId = null; refreshTick++ },
            onCancel = { editingId = null },
            onRequestDelete = {
                confirmDeleteId = editing.id
                editingId = null
            },
        )
        return
    }
    SettingsPageScaffold(
        title = stringResource(R.string.ai_title),
        onBack = onBack,
        actions = {
            // 顶栏右侧纯文字动作（v5r2：16px/600 蓝色）；“重置”
            // 用现成串 skin_lib_reset_confirm（文案即“重置”）。
            Text(
                text = stringResource(R.string.skin_lib_reset_confirm),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { confirmReset = true },
            )
        },
    ) {
        AiGroupHeader(
            text = stringResource(R.string.ai_providers),
            first = true,
        )
        GroupCard {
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
                    // 圆圈里是服务商名首字（设计图屏 12 的字母圆）；点行进编辑子页，
                    // 删除收进编辑页底部，不再行内并排编辑／删除钮。
                    ProviderRow(
                        title = provider.name,
                        subtitle = (models[provider.id]?.modelID ?: provider.baseURL) +
                            " · " + if (provider.isEnabled) {
                                stringResource(R.string.enabled)
                            } else {
                                providerDisabledText
                            },
                        letter = provider.name.firstOrNull()?.toString().orEmpty(),
                        onClick = { editingId = provider.id },
                    )
                }
            }
            val newProviderName = stringResource(R.string.ai_new_provider)
            ProviderRow(
                title = stringResource(R.string.ai_provider_add),
                subtitle = null,
                icon = FeatherIcons.plus,
                showChevron = false,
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
                showDivider = false,
            )
        }
        AiGroupHeader(text = stringResource(R.string.ai_instructions))
        GroupCard {
            for (instruction in instructions) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 设计图屏 12：指令行只有标题＋服务商选择器药丸，
                    // 不画 detail 副标题（标题即指令名）。
                    Text(
                        text = instruction.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    // 每条指令自选服务商（2026-11-30 他令换 GLM）：
                    // 当前服务商名即药丸按钮，点开列出全部服务商，选完即存
                    // 到该指令的 providerID；键盘命令面板的运行器按此 id 取服务商。
                    val selectedProviderName =
                        providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: AiSeeds.providers.firstOrNull { it.id == instruction.providerID }?.name
                            ?: stringResource(R.string.ai_no_provider)
                    // 服务商选择器药丸（设计图屏 12 的 .picker：1.5dp 主色描边
                    // 圆角药丸，主色文字＋下拉箭头；只显服务商名，模型名在菜单项
                    // 副标题里）。名称列 weight 1f，药丸不占弹性宽。
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(
                                    1.5.dp,
                                    MaterialTheme.colorScheme.primary,
                                    CircleShape,
                                )
                                .clickable { providerMenuForId = instruction.id }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                // 首帧库未读完时 providers 为空，用种子
                                // 兜底显示名；都找不到才显示“未配置”。
                                text = selectedProviderName,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                Icons.Filled.ArrowDropDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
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
                }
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
}

/**
 * v5 组头（build-v5.py glabel，RimeScreen.RimeGroupHeader 同款）：
 * 卡外纯文字，17sp/22sp SemiBold 次字色；首组头上 10dp、其余 24dp，下 10dp；无图标。
 */
@Composable
private fun AiGroupHeader(text: String, first: Boolean = false) {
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
 * 编辑服务商子页（设计图屏 13，独立子页，不再是主面里的内嵌卡）：
 * 基本信息／凭据／模型参数 3 组＋底部删除红按钮＋右上保存。
 * 字段与值一字不动（GLM 种子 open.bigmodel.cn／api/paas/v4／
 * glm-4.7-flash；Token 仍用 PasswordVisualTransformation 掩码显示）；
 * “启用”组按 v5r2 并进模型参数组，开关标题用 ai_provider_enabled_this
 * （“启用此服务商”），副标题 ui_ai_provider_enabled_desc 与设计图一致。
 * 保存校验（C-L-15）与写库逻辑照搬原内嵌卡；返回即取消，不单独画
 * 取消按钮；删除只在 builtInCanBeDelete 时出现，点按后由父级先清
 * editingId 再弹删除确认框（与原内嵌卡行为一致）。
 */
@Composable
private fun AiProviderEditScreen(
    provider: AIProvider,
    initialModel: AIProviderModel?,
    repository: AiRepository,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(provider.id) { mutableStateOf(provider.name) }
    var baseUrl by rememberSaveable(provider.id) { mutableStateOf(provider.baseURL) }
    var apiPath by rememberSaveable(provider.id) { mutableStateOf(provider.apiPath) }
    var token by rememberSaveable(provider.id) { mutableStateOf(provider.apiToken) }
    var timeout by rememberSaveable(provider.id) { mutableStateOf(provider.requestTimeout.toString()) }
    var temperature by rememberSaveable(provider.id) { mutableStateOf(provider.temperature?.toString().orEmpty()) }
    var enabled by rememberSaveable(provider.id) { mutableStateOf(provider.isEnabled) }
    var modelId by rememberSaveable(provider.id) { mutableStateOf(initialModel?.modelID.orEmpty()) }
    var baseUrlError by rememberSaveable(provider.id) { mutableStateOf(false) }

    fun doSave() {
        // C-L-15：保存时校验 scheme——https 放行，http 只放行局域网；
        // 不合规则拒存并在地址框下标红提示。
        if (!isAllowedBaseUrl(baseUrl.trim())) {
            baseUrlError = true
            return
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
                val existing = initialModel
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
            onSaved()
        }
    }

    SettingsPageScaffold(
        title = stringResource(R.string.ai_provider_edit),
        onBack = onCancel,
        actions = {
            // 右上纯文字保存（v5r2：16px/600 蓝色）。
            Text(
                text = stringResource(R.string.save),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { doSave() },
            )
        },
    ) {
        AiGroupHeader(text = stringResource(R.string.ui_ai_edit_group_basic), first = true)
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
        AiGroupHeader(text = stringResource(R.string.ui_ai_edit_group_credential))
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
            modifier = Modifier.padding(top = 6.dp),
        )
        AiGroupHeader(text = stringResource(R.string.ui_ai_edit_group_model))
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
        GroupCard {
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.ai_provider_enabled_this),
                subtitle = stringResource(R.string.ui_ai_provider_enabled_desc),
                checked = enabled,
                onCheckedChange = { enabled = it },
                showDivider = false,
            )
        }
        // 底部删除红按钮（设计图屏 13：全宽实心红药丸，上 16dp）；
        // 只有可删的服务商才出现（builtInCanBeDelete，与原内嵌卡一致）。
        if (provider.builtInCanBeDelete) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onRequestDelete,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.delete))
            }
        }
        Spacer(modifier = Modifier.height(20.dp))
    }
}

/**
 * 服务商行（设计图屏 12）：左侧 48dp 圆圈＋标题＋副标题＋尾部 ›。
 * 圆圈里是服务商名首字（字母圆：中性底＋墨色字，mockup .provicon）；
 * 新增服务商行是裸 ＋ 图标、无圆圈、无 ›（v5r4 注：该页每行左侧标记
 * 48px 字母圆／＋，页内统一）。点行进编辑子页的行为与副标题口径
 * （模型／地址 · 已启用／已停用）不变。
 */
@Composable
private fun ProviderRow(
    title: String,
    subtitle: String?,
    letter: String? = null,
    icon: ImageVector? = null,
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
            if (letter != null) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = letter,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            } else if (icon != null) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showChevron) {
                Spacer(Modifier.width(12.dp))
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
                // 标题 x：字母圆／图标框 48dp＋12dp 间距＝60dp；无标记时只有 12dp 间距。
                modifier = Modifier.padding(
                    start = if (letter != null || icon != null) 60.dp else 12.dp,
                ),
            )
        }
    }
}
