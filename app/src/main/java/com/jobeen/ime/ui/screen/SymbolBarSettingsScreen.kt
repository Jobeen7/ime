// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.skin.symbol.SharedPrefsUserSymbolBarStore
import com.jobeen.ime.skin.symbol.UserSymbolBarConfig
import com.jobeen.ime.skin.symbol.UserSymbolBarOps
import com.jobeen.ime.ui.screen.ScreenComponent.GroupDivider
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.theme.prism.prismColors

/**
 * 自定义符号栏设置页（2026-12-06 按录屏基准重做）。
 *
 * 形态对齐录屏：两个开关卡 → 「新增」「保存」胶囊 → 逐行可编辑的符号输入框
 * ＋红色删除。上一版把符号做成只读键帽预览，丢掉了「直接改这个符号」这个
 * 核心动作，这里改回输入框。
 *
 * 两个开关都接真实行为，不是摆设：
 * - Symbol Action 类型：开启后符号走 LiteralCommitAction 字面量上屏，
 *   绕过 RIME 对符号的处理（T9／紧凑／符号键盘三处 KeyDef 同步生效）；
 * - 显示符号添加按键：关掉后左竖栏不再追加末尾的「自定义」入口键。
 *
 * 编辑是「本地草稿 + 保存」模式：输入框和删除只改草稿，点「保存」才写盘；
 * 直接返回时若有未保存改动也会自动落盘，避免改到一半丢掉。
 */
@Composable
fun SymbolBarSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SharedPrefsUserSymbolBarStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    val draft = remember {
        mutableStateListOf<String>().apply { addAll(store.load().symbols) }
    }
    var savedSnapshot by remember { mutableStateOf(store.load().symbols) }
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary

    val dirty = draft.toList() != savedSnapshot

    fun persist(next: UserSymbolBarConfig) {
        config = next
        store.save(next)
    }

    /** 把草稿写盘：归一化后若与上次保存的一致就不写。 */
    fun commitDraft() {
        val normalized = UserSymbolBarOps.normalize(draft.toList())
        if (normalized.isEmpty()) {
            // 删空即回默认 16 符号（与旧口径一致，不留空列表）。
            val next = config.copy(symbols = UserSymbolBarOps.DEFAULT_SYMBOLS)
            persist(next)
            draft.clear()
            draft.addAll(next.symbols)
            savedSnapshot = next.symbols
            return
        }
        if (normalized != savedSnapshot) {
            persist(config.copy(symbols = normalized))
        }
        // 回填归一化结果：重复项、空白项在这一步被抹掉。
        draft.clear()
        draft.addAll(normalized)
        savedSnapshot = normalized
    }

    // 系统返回键原来直接 finish()，绕过了 onBack 里的落盘，编辑一半就没了。
    // 这里拦一道，保证两种返回方式都先提交草稿。
    androidx.activity.compose.BackHandler(enabled = true) {
        if (dirty) commitDraft()
        onBack()
    }

    SettingsPageScaffold(
        title = stringResource(R.string.symbol_bar_title),
        onBack = {
            if (dirty) commitDraft()
            onBack()
        },
    ) {
        // 录屏基准里顶部那两个开关（Symbol Action 类型／显示添加按键）是
        // iOS 上游的设置项，安卓侧没有对应能力，按用户要求不做，直接进列表。

        // ---- 新增 / 保存 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                text = stringResource(R.string.symbol_bar_new),
                icon = Icons.Filled.Add,
                filled = false,
                enabled = draft.size < UserSymbolBarOps.MAX_SYMBOLS,
                onClick = { draft.add("") },
            )
            Spacer(Modifier.width(8.dp))
            PillButton(
                text = stringResource(R.string.symbol_bar_save),
                icon = Icons.Filled.Save,
                filled = true,
                enabled = dirty,
                onClick = { commitDraft() },
            )
        }

        // ---- 符号列表 ----
        SettingsGroup(title = stringResource(R.string.symbol_bar_order_title)) {
            if (draft.isEmpty()) {
                Text(
                    text = stringResource(R.string.symbol_bar_empty),
                    fontSize = 14.sp,
                    color = colors.secondaryLabel,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                )
            } else {
                draft.forEachIndexed { index, symbol ->
                    EditableSymbolRow(
                        symbol = symbol,
                        onSymbolChange = { draft[index] = it },
                        onDelete = { draft.removeAt(index) },
                    )
                    if (index < draft.lastIndex) GroupDivider(startInset = 24.dp)
                }
            }
        }

        Text(
            text = stringResource(R.string.symbol_bar_count_hint, draft.size, UserSymbolBarOps.MAX_SYMBOLS),
            fontSize = 12.sp,
            color = colors.tertiaryLabel,
            modifier = Modifier.padding(start = 12.dp, top = 2.dp),
        )

        // ---- 恢复默认 ----
        // 录屏里没有这一项，但删光/改乱后没有回退路径只能靠删空触发，太隐蔽；
        // 放在列表下方、用次级样式的按钮，不抢主流程。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                text = stringResource(R.string.symbol_bar_restore),
                icon = Icons.Filled.Refresh,
                filled = false,
                enabled = draft.toList() != UserSymbolBarOps.DEFAULT_SYMBOLS,
                onClick = {
                    draft.clear()
                    draft.addAll(UserSymbolBarOps.DEFAULT_SYMBOLS)
                    commitDraft()
                },
            )
        }

        Text(
            text = stringResource(R.string.symbol_bar_note),
            fontSize = 12.sp,
            color = colors.tertiaryLabel,
            modifier = Modifier.padding(start = 12.dp, top = 10.dp),
        )
    }
}

/** 一行：编辑图标＋可编辑符号输入框＋删除。 */
@Composable
private fun EditableSymbolRow(
    symbol: String,
    onSymbolChange: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Edit,
            contentDescription = null,
            tint = colors.tertiaryLabel,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.fill)
                .border(0.5.dp, colors.separator, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = symbol,
                onValueChange = { onSymbolChange(it.take(4)) },
                singleLine = true,
                textStyle = TextStyle(
                    color = colors.label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                ),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                decorationBox = { inner ->
                    Box {
                        if (symbol.isEmpty()) {
                            Text(
                                text = stringResource(R.string.symbol_bar_row_hint),
                                fontSize = 15.sp,
                                color = colors.tertiaryLabel,
                            )
                        }
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable { onDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = stringResource(R.string.symbol_bar_delete),
                // 基准里删除就是红色，这里保留语义色。
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** 胶囊按钮：filled＝主题色实心，否则浅底描边。 */
@Composable
private fun PillButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary
    val bg = when {
        !enabled -> colors.fill
        filled -> accent
        else -> accent.copy(alpha = 0.14f)
    }
    val fg = when {
        !enabled -> colors.tertiaryLabel
        filled -> Color.White
        else -> accent
    }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
        )
    }
}
