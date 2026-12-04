// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jobeen.ime.R
import com.jobeen.ime.skin.symbol.SharedPrefsUserSymbolBarStore
import com.jobeen.ime.skin.symbol.UserSymbolBarConfig
import com.jobeen.ime.skin.symbol.UserSymbolBarOps
import kotlin.math.roundToInt

/**
 * 自定义符号栏编辑区（施工单 11 K3）：键盘布局页末尾“符号栏”区与
 * 独立的 SymbolBarSettingsScreen 共用的同一份实现。
 *
 * - 逻辑/状态与原独立页一字不动：SharedPrefsUserSymbolBarStore 存取、
 *   UserSymbolBarOps 增删改移（删空回默认 16 符号）、DragReorderState
 *   长按拖拽排序、改动下次打开符号面板生效；
 * - 行结构与原独立页一致：符号（输入框样式展示）＋上移／下移＋删除，
 *   拖拽手势仍接在整行上；与 mockup 的偏离见行内注释（无勾选框、
 *   符号不可逐行改字、行尾多一个 grip 手柄）。
 * - 原独立页是 LazyColumn，这里改成 Column 实现（键盘页是纵向滚动列，
 *   懒列不能嵌进去）；拖拽机制本身与懒列无关，逐行 Box 接线与原来相同。
 */
@Composable
fun SymbolBarSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { SharedPrefsUserSymbolBarStore(context) }
    var config by remember { mutableStateOf(store.load()) }
    var draft by remember { mutableStateOf("") }
    val dragState = remember { DragReorderState() }

    fun persist(next: UserSymbolBarConfig) {
        config = next
        store.save(next)
    }

    fun saveDraft() {
        val next = UserSymbolBarOps.add(config, draft)
        if (next != config) {
            persist(next)
            draft = ""
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            shape = MaterialTheme.shapes.medium,
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            // v3 口径：输入框不另起白色底，容器透明（默认容器色在实拍里呈白色）。
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
            ),
            placeholder = { Text(stringResource(R.string.symbol_bar_add_hint)) },
            trailingIcon = {
                TextButton(
                    onClick = { saveDraft() },
                    enabled = draft.isNotBlank(),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.symbol_bar_save))
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { saveDraft() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.symbol_bar_list_desc) +
                stringResource(R.string.ui_symbol_drag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
        Spacer(Modifier.height(8.dp))
        if (config.symbols.isEmpty()) {
            Text(
                text = stringResource(R.string.symbol_bar_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else {
            SymbolBarRows(
                symbols = config.symbols,
                dragState = dragState,
                onMove = { from, to -> persist(UserSymbolBarOps.move(config, from, to)) },
                onDelete = { index -> persist(UserSymbolBarOps.removeAtOrRestoreDefault(config, index)) },
            )
        }
        Text(
            text = stringResource(R.string.symbol_bar_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/**
 * 符号行：符号（输入框样式展示）＋上移／下移＋删除＋行尾 grip 手柄。
 *
 * 与 mockup 的偏离（施工单 11 K3 已要求写进报告）：
 * - mockup 行首是勾选框（“勾选后可批量操作”），代码里没有选中／批量
 *   操作的模型，加一个空勾选框等于摆假 UI，故不画；
 * - mockup 的符号是输入框样式，Jime 的 UserSymbolBarOps 没有逐行改字
 *   的操作，符号仍按原逻辑展示（删了重加即改），只做输入框样式展示；
 * - mockup 没有拖拽手柄，拖拽排序是保留的既有功能（他尚未定去留），
 *   故在行尾删除钮旁加一个 Feather grip 手柄作拖拽示意；
 *   拖拽手势仍接在整行上（长按拖动），与原独立页一致。
 * 上移／下移按钮是原独立页的既有功能（WO30），一并保留。
 */
@Composable
private fun SymbolBarRows(
    symbols: List<String>,
    dragState: DragReorderState,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDelete: (index: Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        symbols.forEachIndexed { index, symbol ->
            val isDragging = dragState.dragIndex == index
            val dragScale by animateFloatAsState(
                targetValue = if (isDragging) 1.03f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "dragScale",
            )

            Box(
                modifier = Modifier
                    .zIndex(if (isDragging) 1f else 0f)
                    .offset { IntOffset(0, if (isDragging) dragState.dragOffset.roundToInt() else 0) }
                    .scale(dragScale)
                    .graphicsLayer {
                        this.shadowElevation = if (isDragging) 8f else 0f
                    }
                    .onGloballyPositioned {
                        if (dragState.itemHeight == 0f) {
                            dragState.itemHeight = it.size.height.toFloat()
                        }
                    }
                    .pointerInput(index) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragState.onDragStart(index) },
                            onDragEnd = {
                                dragState.onDragEnd(symbols.size)?.let { (from, target) ->
                                    onMove(from, target)
                                }
                            },
                            // U-S7：取消同样复位拖拽态，否则被打断的行永久卡在
                            // 放大＋阴影＋偏移态。
                            onDragCancel = { dragState.onDragCancel() },
                            onDrag = { change, amount ->
                                if (!dragState.isDragging) return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragState.onDrag(amount.y)
                            },
                        )
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            // v3 口径：符号行不另起白色底，透明＋1dp 描边，
                            // 与玻璃卡一致（原 surfaceContainerHigh 在浅色下
                            // 呈白色，与卡片底色不一）。
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outline,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = symbol,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    // WO30 §3(6)：上下移动按钮（拖动保留）；两端禁用，
                    // 与 onMove 同款 move(index, index±1)。
                    IconButton(
                        onClick = { onMove(index, index - 1) },
                        enabled = index > 0,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.toolbar_move_up),
                        )
                    }
                    IconButton(
                        onClick = { onMove(index, index + 1) },
                        enabled = index < symbols.lastIndex,
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.toolbar_move_down),
                        )
                    }
                    IconButton(
                        onClick = { onDelete(index) },
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.symbol_bar_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    Icon(
                        imageVector = FeatherIcons.grip,
                        contentDescription = stringResource(R.string.ui_symbol_drag_reorder),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (index < symbols.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}
