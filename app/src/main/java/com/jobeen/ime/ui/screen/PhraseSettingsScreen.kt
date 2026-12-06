// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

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
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.data.database.PhraseVariable
import com.jobeen.ime.data.manager.PhraseManager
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
    var query by remember { mutableStateOf("") }
    var shortcutEnabled by remember { mutableStateOf(PhraseManager.isShortcutEnabled(context)) }
    var autoSortEnabled by remember { mutableStateOf(PhraseManager.isAutoSortEnabled(context)) }
    var refreshTick by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<PhraseManager.Phrase?>(null) }
    var creating by remember { mutableStateOf(false) }

    // L-37：删内层 scope.launch，reload 改 suspend 直挂 LaunchedEffect。
    // DB 调用本身已在 PhraseManager.db() 内切 Dispatchers.IO。
    suspend fun reload() {
        phrases = if (query.isBlank()) PhraseManager.getAll(context)
        else PhraseManager.search(context, query.trim())
    }

    LaunchedEffect(refreshTick, query) { reload() }
    // deep link 落点：带 id 进页即打开该条的编辑页；id 查不到时留在列表。
    LaunchedEffect(initialPhraseId) {
        if (initialPhraseId > 0) {
            PhraseManager.getById(context, initialPhraseId)?.let { editing = it }
        }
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
            shape = MaterialTheme.shapes.medium,
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            label = { Text(stringResource(R.string.phrase_search_hint)) },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        ScreenComponent.GroupCard {
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.phrase_shortcut_title),
                subtitle = stringResource(R.string.ui_phrase_shortcut_desc),
                checked = shortcutEnabled,
                onCheckedChange = {
                    shortcutEnabled = it
                    PhraseManager.setShortcutEnabled(context, it)
                },
            )
            ScreenComponent.SwitchRow(
                title = stringResource(R.string.phrase_auto_sort_title),
                subtitle = stringResource(R.string.ui_phrase_auto_sort_desc),
                checked = autoSortEnabled,
                onCheckedChange = {
                    autoSortEnabled = it
                    PhraseManager.setAutoSortEnabled(context, it)
                    refreshTick++
                },
                showDivider = false,
            )
        }
        Spacer(Modifier.height(12.dp))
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
                    if (query.isBlank()) R.string.phrase_empty else R.string.phrase_no_match,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 8.dp),
            )
        } else {
            ScreenComponent.GroupCard {
                phrases.forEach { phrase ->
                    // 三个操作收成一个：点行进编辑页（删除在编辑页内），
                    // 行上只留置顶快切；置顶态用实心/描边两种图标区分，
                    // 不只靠颜色（与浮窗置顶表达统一：实心＝已置顶）。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            // GroupCard（PrismCard）只给纵向 6dp，卡内横向 24dp 要每行自带。
                            // 这里原来只有 vertical：条目标题贴着卡片左边框，
                            // 右侧的置顶/编辑/删除图标直接压在右边框上被裁。
                            .padding(
                                horizontal = com.jobeen.ime.ui.theme.prism.PrismMetrics
                                    .listRowHorizontalPadding,
                                vertical = 8.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            // 用设计令牌而不是 MaterialTheme 字阶：标准行（PrismRow）
                            // 是 prismType.body(17sp) + prismColors.label，
                            // 这里原来用 bodyLarge(16sp) 且没给 color，跟上面开关行的
                            // 标题字色字号都对不上，同一页里出现两种字。
                            Text(
                                text = phrase.label,
                                style = com.jobeen.ime.ui.theme.prism.prismType.body,
                                color = com.jobeen.ime.ui.theme.prism.prismColors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append(phrase.text)
                                    if (phrase.shortcut.isNotEmpty()) append(" · ${phrase.shortcut}")
                                    if (phrase.category.isNotEmpty()) append(" · ${phrase.category}")
                                },
                                style = com.jobeen.ime.ui.theme.prism.prismType.subheadline,
                                color = com.jobeen.ime.ui.theme.prism.prismColors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                PhraseManager.setPinned(context, phrase.id, !phrase.pinned)
                                refreshTick++
                            }
                        }) {
                            Icon(
                                if (phrase.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = stringResource(
                                    if (phrase.pinned) R.string.clipboard_unpin
                                    else R.string.clipboard_pin,
                                ),
                                tint = if (phrase.pinned) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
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
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.phrase_text_hint)) },
            placeholder = { Text(stringResource(R.string.phrase_input_hint)) },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = label,
            onValueChange = { label = it },
            label = { Text(stringResource(R.string.phrase_label_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = shortcut,
            onValueChange = {
                shortcut = it.lowercase()
                shortcutError = null
            },
            label = { Text(stringResource(R.string.phrase_shortcut_label)) },
            placeholder = { Text(stringResource(R.string.phrase_shortcut_hint)) },
            singleLine = true,
            isError = shortcutError != null,
            supportingText = shortcutError?.let { { Text(stringResource(it)) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = category,
            onValueChange = { category = it },
            label = { Text(stringResource(R.string.phrase_category_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = tags,
            onValueChange = { tags = it },
            label = { Text(stringResource(R.string.phrase_tags_label)) },
            placeholder = { Text(stringResource(R.string.phrase_tags_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.phrase_variables_label),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(R.string.phrase_variables_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        variables.forEachIndexed { index, draft ->
            VariableRow(
                draft = draft,
                onRemove = { variables.removeAt(index) },
            )
            Spacer(Modifier.height(8.dp))
            variables.forEachIndexed { index, draft ->
                VariableRow(
                    draft = draft,
                    onRemove = { variables.removeAt(index) },
                )
                Spacer(Modifier.height(8.dp))
            }
            TextButton(onClick = { variables.add(VariableDraft("", "", false)) }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.phrase_add))
            }
        }
        com.jobeen.ime.ui.theme.prism.PrismSmallButton(
            text = stringResource(R.string.phrase_add),
            leadingIcon = Icons.Filled.Add,
            onClick = { variables.add(VariableDraft("", "", false)) },
        )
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = draft.key,
            onValueChange = { draft.key = it },
            label = { Text("key") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        com.jobeen.ime.ui.theme.prism.PrismTextField(
            shape = MaterialTheme.shapes.medium,
            value = draft.value,
            onValueChange = { draft.value = it },
            label = { Text("value") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            com.jobeen.ime.ui.theme.prism.PrismSwitch(checked = draft.isSecure, onCheckedChange = { draft.isSecure = it })
            Text(
                text = stringResource(R.string.sensitive_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = null)
        }
    }
}
