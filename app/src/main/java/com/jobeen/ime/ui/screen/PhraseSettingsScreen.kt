// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.data.database.PhraseVariable
import com.jobeen.ime.data.manager.PhraseManager
import com.jobeen.ime.ui.theme.prism.prismType
import com.jobeen.ime.ui.theme.prism.prismColors
import kotlinx.coroutines.launch

/**
 * 常用语管理页（WO52 6.1，设置一级入口 `phrase`，标题“常用语”）：
 * 列表＋编辑页；`phrase?id=` deep link 的落点是本页的编辑态
 * （id 由 [PhraseActivity] 经 [initialPhraseId] 传入，路由本身由
 * 第 5 组 4.2 接，本组只做到“详情页可按 id 打开”）。
 *
 * 411dp 排布：行标题＋副标题（标题＋一行说明＋右侧 Switch 的家规；
 * 开关行与列表行均为单行标题＋省略副标题，无横向溢出）。
 */
@Composable
fun PhraseSettingsScreen(
    onBack: () -> Unit,
    initialPhraseId: Long = -1L,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phrases by remember { mutableStateOf<List<PhraseManager.Phrase>>(emptyList()) }
    var loadFailed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var shortcutEnabled by remember { mutableStateOf(PhraseManager.isShortcutEnabled(context)) }
    var autoSortEnabled by remember { mutableStateOf(PhraseManager.isAutoSortEnabled(context)) }
    var refreshTick by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<PhraseManager.Phrase?>(null) }
    var creating by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<PhraseManager.Phrase?>(null) }

    // L-37：删内层 scope.launch，reload 改 suspend 直挂 LaunchedEffect。
    // DB 调用本身已在 PhraseManager.db() 内切 Dispatchers.IO。
    suspend fun reload() {
        val result = if (query.isBlank()) PhraseManager.loadAll(context)
        else PhraseManager.searchResult(context, query.trim())
        loadFailed = result.isFailure
        phrases = result.getOrDefault(emptyList())
    }

    LaunchedEffect(refreshTick, query) { reload() }
    // deep link 落点：带 id 进页即打开该条的编辑页；id 查不到时留在列表。
    LaunchedEffect(initialPhraseId) {
        if (initialPhraseId > 0) {
            PhraseManager.getById(context, initialPhraseId)?.let { editing = it }
        }
    }

    // 系统返回先退编辑态回列表，不直接出页（2026-12-16 核查 B10；
    // 与编辑页顶栏返回同口径）。
    BackHandler(enabled = editing != null || creating) {
        editing = null; creating = false; refreshTick++
    }

    if (editing != null || creating) {
        PhraseEditPage(
            phrase = editing,
            onBack = { editing = null; creating = false; refreshTick++ },
            onSaved = { editing = null; creating = false; refreshTick++ },
            onDeleted = { editing = null; creating = false; refreshTick++ },
        )
        return
    }

    SettingsPageScaffold(
        title = stringResource(R.string.phrase_title),
        onBack = onBack,
    ) {
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = {
                Text(
                    stringResource(R.string.phrase_search_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        ScreenComponent.SettingsGroup(title = "设置") {
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.phrase_shortcut_title),
                checked = shortcutEnabled,
                onCheckedChange = {
                    shortcutEnabled = it
                    PhraseManager.setShortcutEnabled(context, it)
                },
            )
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.phrase_auto_sort_title),
                checked = autoSortEnabled,
                onCheckedChange = {
                    autoSortEnabled = it
                    PhraseManager.setAutoSortEnabled(context, it)
                    refreshTick++
                },
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                text = stringResource(R.string.phrase_add),
                leadingIcon = Icons.Filled.Add,
                onClick = { creating = true },
                modifier = Modifier.rowAnchor(stringResource(R.string.phrase_add)),
            )
        }
        if (phrases.isEmpty()) {
            Text(
                text = stringResource(
                    when {
                        loadFailed -> R.string.phrase_load_failed
                        query.isBlank() -> R.string.phrase_empty
                        else -> R.string.phrase_no_match
                    },
                ),
                style = prismType.footnote,
                color = prismColors.secondaryLabel,
                modifier = Modifier.padding(start = 24.dp, top = 8.dp),
            )
        } else {
            ScreenComponent.SettingsGroup(title = stringResource(R.string.phrase_title)) {
                phrases.forEach { phrase ->
                    // 标准行（PrismRow）：双行纵向 10dp、标题与副标题间距 2dp、
                    // 最小高 54dp、横向 24dp，尾随位与标题列之间 12dp。
                    com.jobeen.ime.ui.theme.prism.PrismRow(
                        horizontalPadding = 0.dp,
                        title = phrase.label,
                        subtitle = buildString {
                            append(phrase.text)
                            if (phrase.shortcut.isNotEmpty()) append(" · ${phrase.shortcut}")
                            if (phrase.category.isNotEmpty()) append(" · ${phrase.category}")
                        },
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable {
                                            scope.launch {
                                                PhraseManager.setPinned(context, phrase.id, !phrase.pinned)
                                                refreshTick++
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.PushPin,
                                        contentDescription = null,
                                        tint = if (phrase.pinned) MaterialTheme.colorScheme.primary
                                        else com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { editing = phrase },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = null,
                                        tint = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clickable { confirmDelete = phrase },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    val toDelete = confirmDelete
    if (toDelete != null) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmDelete = null },
            title = stringResource(R.string.phrase_delete),
            text = stringResource(R.string.phrase_delete_confirm, toDelete.label),
            confirmText = stringResource(R.string.phrase_delete),
            onConfirm = {
                confirmDelete = null
                scope.launch {
                    PhraseManager.delete(context, toDelete.id)
                    refreshTick++
                }
            },
            dismissText = stringResource(R.string.phrase_cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }
}

/** 常用语编辑页（新建／编辑同一张表）：内容、标签、输入码、分类、标签、变量。 */
@Composable
private fun PhraseEditPage(
    phrase: PhraseManager.Phrase?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(phrase?.text.orEmpty()) }
    var label by remember { mutableStateOf(phrase?.label.orEmpty()) }
    var shortcut by remember { mutableStateOf(phrase?.shortcut.orEmpty()) }
    var category by remember { mutableStateOf(phrase?.category.orEmpty()) }
    var tags by remember { mutableStateOf(phrase?.tags.orEmpty()) }
    val variables = remember {
        mutableStateListOf<VariableDraft>().also { list ->
            phrase?.variables?.forEach { list.add(VariableDraft(it.key, it.value, it.isSecure)) }
        }
    }
    var shortcutError by remember { mutableStateOf<Int?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun save() {
        val error = PhraseManager.validateShortcut(shortcut.trim().lowercase())
        shortcutError = error
        if (error != null) return
        scope.launch {
            val vars = variables.filter { it.key.isNotBlank() }
                .map { PhraseVariable(it.key.trim(), it.value, it.isSecure) }
            if (phrase == null) {
                PhraseManager.insert(
                    context, text, label,
                    shortcut = shortcut.trim().lowercase(),
                    category = category, tags = tags, variables = vars,
                )
            } else {
                PhraseManager.update(
                    context,
                    phrase.copy(
                        text = text, label = label,
                        shortcut = shortcut.trim().lowercase(),
                        category = category, tags = tags, variables = vars,
                    ),
                )
            }
            onSaved()
        }
    }

    SettingsPageScaffold(
        title = stringResource(
            if (phrase == null) R.string.phrase_add_title else R.string.phrase_edit_title,
        ),
        onBack = onBack,
    ) {
        ScreenComponent.SettingsGroup(title = "内容") {
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = text,
            onValueChange = { text = it },
            label = {
                Text(
                    stringResource(R.string.phrase_text_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            placeholder = {
                Text(
                    stringResource(R.string.phrase_input_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            minLines = 2,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = label,
            onValueChange = { label = it },
            label = {
                Text(
                    stringResource(R.string.phrase_label_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        }
        ScreenComponent.SettingsGroup(title = "输入码与分类") {
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = shortcut,
            onValueChange = {
                shortcut = it.lowercase()
                shortcutError = null
            },
            label = {
                Text(
                    stringResource(R.string.phrase_shortcut_label),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            placeholder = {
                Text(
                    stringResource(R.string.phrase_shortcut_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            singleLine = true,
            isError = shortcutError != null,
            supportingText = shortcutError?.let { { Text(stringResource(it)) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = category,
            onValueChange = { category = it },
            label = {
                Text(
                    stringResource(R.string.phrase_category_label),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            value = tags,
            onValueChange = { tags = it },
            label = {
                Text(
                    stringResource(R.string.phrase_tags_label),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            placeholder = {
                Text(
                    stringResource(R.string.phrase_tags_hint),
                    style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                )
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        }
        ScreenComponent.SettingsGroup(title = stringResource(R.string.phrase_variables_label)) {
            Text(
                text = stringResource(R.string.phrase_variables_hint),
                style = prismType.footnote,
                color = prismColors.secondaryLabel,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            variables.forEachIndexed { index, draft ->
                VariableRow(
                    draft = draft,
                    onRemove = { variables.removeAt(index) },
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(modifier = Modifier.padding(vertical = 4.dp)) {
                com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                    text = stringResource(R.string.phrase_add),
                    leadingIcon = Icons.Filled.Add,
                    onClick = { variables.add(VariableDraft("", "", false)) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                text = stringResource(R.string.phrase_save),
                onClick = { save() },
                enabled = text.isNotBlank(),
                selected = true,
            )
            Spacer(Modifier.width(8.dp))
            if (phrase != null) {
                com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                    text = stringResource(R.string.phrase_delete),
                    onClick = { showDeleteConfirm = true },
                    contentColor = MaterialTheme.colorScheme.error,
                )
            }
        }
    }

    if (showDeleteConfirm && phrase != null) {
        SettingsConfirmDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = stringResource(R.string.phrase_delete),
            text = stringResource(R.string.phrase_delete_confirm, phrase.label),
            confirmText = stringResource(R.string.phrase_delete),
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    PhraseManager.delete(context, phrase.id)
                    onDeleted()
                }
            },
            dismissText = stringResource(R.string.phrase_cancel),
            confirmColor = MaterialTheme.colorScheme.error,
        )
    }
}

private class VariableDraft(
    key: String,
    value: String,
    isSecure: Boolean,
) {
    var key by mutableStateOf(key)
    var value by mutableStateOf(value)
    var isSecure by mutableStateOf(isSecure)
}

@Composable
private fun VariableRow(
    draft: VariableDraft,
    onRemove: () -> Unit,
) {
    // 标准行：每条变量一张分组卡，卡内横向 24dp、纵向 10dp、最小高 54dp。
    ScreenComponent.GroupCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(
                    min = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowMinHeight,
                )
                .padding(vertical = com.jobeen.ime.ui.theme.prism.PrismMetrics
                        .listTwoLineRowVerticalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            com.jobeen.ime.ui.theme.prism.PrismTextField(
                value = draft.key,
                onValueChange = { draft.key = it },
                label = {
                    Text(
                        "key",
                        style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                    )
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            com.jobeen.ime.ui.theme.prism.PrismTextField(
                value = draft.value,
                onValueChange = { draft.value = it },
                label = {
                    Text(
                        "value",
                        style = com.jobeen.ime.ui.theme.prism.prismType.callout,
                    )
                },
                singleLine = true,
                // 标了敏感的值打码显示（安全审计 F-03e6bf73db；
                // isSecure 本就是展示口径，见 PhraseVariable）。
                // 要看原文关掉右侧敏感开关即可，不另加眼睛钮改排版。
                visualTransformation = if (draft.isSecure) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (draft.isSecure) {
                        KeyboardType.Password
                    } else {
                        KeyboardType.Text
                    },
                ),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = null,
                    tint = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        ScreenComponent.SwitchRow(
            title = stringResource(R.string.sensitive_label),
            checked = draft.isSecure,
            onCheckedChange = { draft.isSecure = it },
        )
    }
}
