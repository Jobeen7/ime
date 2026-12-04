// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.skin.symbol.SharedPrefsUserSymbolBarStore
import com.jobeen.ime.skin.symbol.UserSymbolBarConfig
import com.jobeen.ime.skin.symbol.UserSymbolBarOps

/**
 * 自定义符号栏编辑区（施工单 11 K3）：键盘布局页末尾“符号栏”区与
 * 独立的 SymbolBarSettingsScreen 共用的同一份实现。
 *
 * 按原文图改：右上新增／保存两个蓝色药丸；每行蓝色铅笔＋可改字的
 * 输入框＋红垃圾桶，行间分隔线。拖拽排序、上下箭头、手柄、拖拽提示
 * 已删（他 2026-12-04 定）；启用 Symbol Action 类型／是否显示符号
 * 添加按键两个开关仍不恢复（他 2026-12-03 定）。
 *
 * - 存取：SharedPrefsUserSymbolBarStore；改动只暂存草稿，点保存才写盘；
 *   保存时整表 normalize（去空白、去重、上限 20），删空回默认 16 符号；
 *   改动下次打开符号面板生效。
 */
@Composable
fun SymbolBarSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SharedPrefsUserSymbolBarStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    var draft by remember { mutableStateOf(config.symbols) }

    fun persist(next: UserSymbolBarConfig) {
        config = next
        draft = next.symbols
        store.save(next)
    }

    fun saveDraft() {
        val normalized = UserSymbolBarOps.normalize(draft)
        val next = if (normalized.isEmpty()) UserSymbolBarOps.defaultConfig()
            else UserSymbolBarConfig(symbols = normalized)
        persist(next)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 右上两药丸：新增（加一空行）／保存（整表写盘）。
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = { draft = draft + "" },
                enabled = draft.size < UserSymbolBarOps.MAX_SYMBOLS,
            ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.symbol_bar_add))
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { saveDraft() }) {
                Icon(imageVector = Icons.Filled.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.symbol_bar_save))
            }
        }
        Text(
            text = stringResource(R.string.symbol_bar_list_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(8.dp))
        // 行包一层玻璃卡（设计 屏 7：一张 card glass 装 16 行；药丸与
        // 两段说明文字留在卡外，位置不动）。
        GroupCard {
            if (draft.isEmpty()) {
                Text(
                    text = stringResource(R.string.symbol_bar_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                SymbolBarRows(
                    symbols = draft,
                    onEdit = { index, text ->
                        draft = UserSymbolBarOps.updateAt(UserSymbolBarConfig(draft), index, text).symbols
                    },
                    onDelete = { index ->
                        draft = UserSymbolBarOps.removeAt(UserSymbolBarConfig(draft), index).symbols
                    },
                )
            }
        }
        Text(
            text = stringResource(R.string.symbol_bar_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** 符号行：蓝铅笔＋可改字的输入框＋红垃圾桶，行间分隔线。 */
@Composable
private fun SymbolBarRows(
    symbols: List<String>,
    onEdit: (index: Int, text: String) -> Unit,
    onDelete: (index: Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        symbols.forEachIndexed { index, symbol ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = FeatherIcons.edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(
                    value = symbol,
                    onValueChange = { onEdit(index, it) },
                    singleLine = true,
                    // v3 口径：输入框不另起白色底，容器透明（默认容器色在实拍里呈白色）。
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    ),
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { onDelete(index) },
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.symbol_bar_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (index < symbols.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}
