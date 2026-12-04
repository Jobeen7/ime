// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.input.panel.menu.KeyboardMenuConfigOps
import com.jobeen.ime.input.panel.menu.KeyboardMenuEntries
import com.jobeen.ime.input.panel.menu.SharedPrefsKeyboardMenuStore
import kotlin.math.roundToInt

/**
 * 键盘菜单管理页（v5 屏 22＝v4r 屏 5 原样）：
 *
 * - 行＝拖拽手柄＋图标＋标题＋箭头（16 行，顺序即菜单顺序），行间无分隔线；
 *   图标取 [KeyboardMenuEntries.iconRes]（与菜单视图同一映射），无副标题
 *   （入口只有标题，v4r 已核实无副标题文案）；
 * - 排序＝长按手柄拖动（[DragReorderState]，方案管理页同款机制；
 *   拖拽用 LazyColumn 会打断长按位移计算，故本页用 Column＋verticalScroll），
 *   落点提交复用 [KeyboardMenuConfigOps.move]，即改即存；
 * - 增删改／恢复默认全接 ⋮ 菜单（设计定：新建／导入／导出／批量删除／
 *   重置全收进菜单，不占列表行；“可添加”芯片列与底部“恢复默认”按钮
 *   按 v4r 不画，功能进菜单）：
 *   新建→“可添加”对话框，点即 [KeyboardMenuConfigOps.add] 追加到末尾；
 *   批量删除→多选模式，行变勾选框，删除逐项走 [KeyboardMenuConfigOps.remove]；
 *   重置→[KeyboardMenuConfigOps.defaultIds] 回 16 项默认菜单；
 *   导入／导出→代码里没有菜单配置的导入／导出后端（ConfigOps 只有偏好存取
 *   的 serialize／parse，无文件／分享接线），菜单项置灰不编造，见回报；
 * - 点行：设计只画了箭头、没给目的地；代码里 16 个入口是键盘运行时动作
 *   （PanelAction：开关／开键盘／重载引擎等），没有逐项编辑／设置页，
 *   旧行也不可点——故点行无导航，不编造 16 个目的地，见回报；
 * - 旧顶说明（keyboard_menu_desc）写的是“点上移／下移／垃圾桶”，与新行
 *   结构对不上，按设计不画；脚注（keyboard_menu_note）是设计 hint 原文，保留；
 * - C-L-40：删光后菜单为空，不再回落默认，重置回 16 项。
 * 排布（411dp 真机宽）：手柄 48dp＋图标 24dp＋标题占剩余宽＋箭头，放得下。
 */
@Composable
fun KeyboardMenuSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SharedPrefsKeyboardMenuStore(context) }
    var ids by remember { mutableStateOf(store.load()) }
    var showTopMenu by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var batchSelect by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val dragState = remember { DragReorderState() }

    fun persist(next: List<String>) {
        ids = KeyboardMenuConfigOps.resolve(next)
        store.save(ids)
    }

    val addable = KeyboardMenuConfigOps.defaultIds().filter { it !in ids }
    val dragDesc = stringResource(R.string.ui_schema_manage_drag_desc)

    SettingsPageLazyScaffold(
        title = stringResource(R.string.keyboard_menu_title),
        onBack = onBack,
        actions = {
            // 顶栏 ⋮ 菜单（内置主题页同款：Box 包 IconButton＋DropdownMenu，
            // 挂在 actions 的 RowScope 内对齐右上角）。5 项按设计顺序，
            // 危险项（批量删除／重置）红字红图标，行间无分隔线（v4r 按实拍定）。
            Box {
                IconButton(onClick = { showTopMenu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more))
                }
                DropdownMenu(
                    expanded = showTopMenu,
                    onDismissRequest = { showTopMenu = false },
                ) {
                    // 1. 新建：旧“可添加”芯片列的功能，点开对话框选未进菜单的
                    // 入口，点即 add 追加到末尾；全 16 项都在菜单里时置灰。
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.keyboard_menu_new)) },
                        leadingIcon = {
                            Icon(Icons.Filled.Add, contentDescription = null)
                        },
                        enabled = addable.isNotEmpty(),
                        onClick = {
                            showTopMenu = false
                            showAddDialog = true
                        },
                    )
                    // 2. 导入：无后端——菜单配置没有导入接口（ConfigOps 只有
                    // 偏好存取的 serialize／parse，无文件／分享接线），置灰不编造。
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.word_creation_import)) },
                        leadingIcon = {
                            Icon(Icons.Filled.Download, contentDescription = null)
                        },
                        enabled = false,
                        onClick = {},
                    )
                    // 3. 导出：同导入，无后端，置灰不编造。
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.skin_lib_export_skin)) },
                        leadingIcon = {
                            Icon(Icons.Filled.Upload, contentDescription = null)
                        },
                        enabled = false,
                        onClick = {},
                    )
                    // 4. 批量删除（红）：进多选模式，行变勾选框，删除逐项走 remove；
                    // 菜单为空时置灰。
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.keyboard_menu_batch_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        enabled = ids.isNotEmpty(),
                        onClick = {
                            showTopMenu = false
                            selected = emptySet()
                            batchSelect = true
                        },
                    )
                    // 5. 重置（红）：旧底部“恢复默认”按钮，接 defaultIds() 回 16 项。
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(R.string.skin_lib_reset_confirm),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            showTopMenu = false
                            persist(KeyboardMenuConfigOps.defaultIds())
                        },
                    )
                }
            }
        },
    ) {
        // 拖拽用 LazyColumn 会打断长按位移计算（方案管理页同款教训），
        // 此处用 Column＋verticalScroll（16 行封顶，滚得动）。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            // 行包一层玻璃卡（设计 屏 22：一张 card glass 装 16 行；
            // 多选操作行与脚注留在卡外）。
            GroupCard {
                ids.forEachIndexed { index, id ->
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
                            },
                    ) {
                        // 行＝拖拽手柄＋图标＋标题＋箭头，行间无分隔线（v5 屏 22）。
                        // 点行无导航：设计没给目的地，入口无逐项设置页（见文件头）。
                        // 多选模式下点行改勾选，拖拽停用。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (batchSelect) {
                                        Modifier.clickable {
                                            selected = if (id in selected) {
                                                selected - id
                                            } else {
                                                selected + id
                                            }
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (batchSelect) {
                                Checkbox(
                                    checked = id in selected,
                                    onCheckedChange = {
                                        selected = if (id in selected) {
                                            selected - id
                                        } else {
                                            selected + id
                                        }
                                    },
                                    modifier = Modifier.size(48.dp),
                                )
                            } else {
                                // 手柄是拖拽点：长按手柄后跟手上下拖动，落点按行高取整；
                                // 只挂手柄，不挂整行（方案管理页挂整行，此处按设计收窄）。
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .pointerInput(index) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { dragState.onDragStart(index) },
                                                onDragEnd = {
                                                    dragState.onDragEnd(ids.size)?.let { (from, target) ->
                                                        persist(
                                                            KeyboardMenuConfigOps.move(ids, from, target),
                                                        )
                                                    }
                                                },
                                                // 取消同样复位拖拽态，否则被打断的行永久卡在
                                                // 放大＋阴影＋偏移态（DragReorderState U-S7）。
                                                onDragCancel = { dragState.onDragCancel() },
                                                onDrag = { change, amount ->
                                                    if (!dragState.isDragging) {
                                                        return@detectDragGesturesAfterLongPress
                                                    }
                                                    change.consume()
                                                    dragState.onDrag(amount.y)
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.DragHandle,
                                        contentDescription = dragDesc,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Icon(
                                painter = painterResource(KeyboardMenuEntries.iconRes(id)),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(KeyboardMenuEntries.labelRes(id)),
                                style = MaterialTheme.typography.bodyLarge,
                                // 行标题裸 Text 默认落黑色，深色下看不见（与顶栏标题同一类
                                // 缺陷）；NavRow 行标题同款 onSurface。
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            // 多选模式的操作行：删除（逐项 remove）／取消（退出模式，不删）。
            if (batchSelect) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = {
                            val removed = selected.fold(ids) { acc, removeId ->
                                KeyboardMenuConfigOps.remove(acc, removeId)
                            }
                            persist(removed)
                            selected = emptySet()
                            batchSelect = false
                        },
                        enabled = selected.isNotEmpty(),
                    ) {
                        Text(
                            stringResource(R.string.symbol_bar_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    TextButton(
                        onClick = {
                            selected = emptySet()
                            batchSelect = false
                        },
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
            Text(
                text = stringResource(R.string.keyboard_menu_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
        // 新建对话框：列出未进菜单的入口（旧“可添加”芯片列），点即追加。
        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text(stringResource(R.string.keyboard_menu_addable)) },
                text = {
                    Column {
                        addable.forEach { addId ->
                            TextButton(
                                onClick = {
                                    persist(KeyboardMenuConfigOps.add(ids, addId))
                                    showAddDialog = false
                                },
                            ) {
                                Text(stringResource(KeyboardMenuEntries.labelRes(addId)))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAddDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }
}
