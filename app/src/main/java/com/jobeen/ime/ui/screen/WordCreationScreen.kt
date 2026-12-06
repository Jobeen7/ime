// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog

/** 独立造词页状态（2026-10-29 批量第 5 项）：词语＋编码 → 导入当前词库 */
class WordCreationUiState {
    var word by mutableStateOf("")
    var code by mutableStateOf("")
    var dicts by mutableStateOf<List<String>?>(null)
    var selectedDict by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var result by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordCreationScreen(
    state: WordCreationUiState,
    onBack: () -> Unit,
    onSelectDict: (String) -> Unit,
    onImport: () -> Unit,
) {
    var showDictDialog by remember { mutableStateOf(false) }
    // 行横向留白（PrismRow 默认内边距）：输入框、导入按钮共用，提至函数级，
    // 免得 SettingsGroup 里的按钮够不着 GroupCard 内的局部 val。
    val rowPad = com.jobeen.ime.ui.theme.prism.PrismMetrics.listRowHorizontalPadding
    SettingsPageScaffold(
        title = stringResource(R.string.word_creation_title),
        onBack = onBack,
    ) {
            GroupCard {
                // GroupCard（PrismCard）本身只有纵向 6dp，卡内横向 24dp 要由每行自己给
                // （PrismRow 的默认内边距）。这里两个输入框和一个按钮原来只写了
                // vertical，结果横向直接顶到卡片边框上：输入框比下面的词库行宽一截，
                // 按钮更是压出边框、底边还被卡片圆角切掉。
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = state.word,
                    onValueChange = { state.word = it },
                    label = { Text(stringResource(R.string.word_creation_word)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = rowPad, vertical = 8.dp),
                )
                com.jobeen.ime.ui.theme.prism.PrismTextField(
                    shape = MaterialTheme.shapes.medium,
                    value = state.code,
                    onValueChange = { state.code = it },
                    label = { Text(stringResource(R.string.word_creation_code)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = rowPad, vertical = 8.dp),
                )
            }
            SettingsGroup(title = stringResource(R.string.ui_wordcreation_dict_group)) {
                when (val dicts = state.dicts) {
                    null -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ui_wordcreation_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> if (dicts.isEmpty()) {
                        Text(
                            text = stringResource(R.string.word_creation_no_dict),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical =  10.dp),
                        )
                    } else if (dicts.size > 1) {
                        NavRow(
                            title = state.selectedDict.orEmpty(),
                            subtitle = stringResource(R.string.user_dict_switch_dict),
                            onClick = { if (!state.busy) showDictDialog = true },
                        )
                    } else {
                        Text(
                            text = state.selectedDict.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical =  10.dp),
                        )
                    }
                }
                com.jobeen.ime.ui.theme.prism.PrismWideButton(
                    text = stringResource(R.string.word_creation_import),
                    onClick = onImport,
                    enabled = !state.busy &&
                        state.word.isNotBlank() &&
                        state.code.isNotBlank() &&
                        state.selectedDict != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = rowPad, vertical = 12.dp),
                    height = 44.dp,
                )
            }
            state.error?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            state.result?.let { result ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = result,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
    }

    if (showDictDialog) {
        val dicts = state.dicts.orEmpty()
        SingleChoiceDialog(
            title = stringResource(R.string.word_creation_dict),
            options = dicts,
            selectedIndex = dicts.indexOf(state.selectedDict),
            onSelect = { index ->
                onSelectDict(dicts[index])
                showDictDialog = false
            },
            onDismiss = { showDictDialog = false },
        )
    }
}
