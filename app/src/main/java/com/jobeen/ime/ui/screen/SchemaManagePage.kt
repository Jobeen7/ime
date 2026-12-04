// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jobeen.ime.R
import com.jobeen.ime.engine.rime.core.SchemaItem
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import kotlin.math.roundToInt

/**
 * 方案列表管理页（从 SchemaSettingsScreen 拆出，业务逻辑不动）：
 * 4 个方案一张卡（设计图屏 18）：已选在首位带蓝勾＋长按拖动排序
 * （行 = 勾选钮 + 名 + 拖拽柄，点圈取消勾选），未选随后、点行即回
 * 已选末尾。草稿只活在本页，保存才提交；返回放弃。当前方案不锁：
 * 取消勾选当前方案后首位剩余方案接任当前；草稿为空时保存禁用
 * （至少保留一个方案，不可出现无当前方案状态）。
 *
 * v3 S4 选 (b)：RimeScreen 不只部署/同步（另有重置、通知开关、同步文件
 * 夹/路径编辑、旧残留清理），故不拆成两行收进本页，底部只放一条 RIME
 * 导航行、进原 RimeScreen；部署/同步功能随原页保留。
 */
@Composable
fun SchemaManageContent(
    allItems: List<SchemaItem>,
    initialEnabled: List<SchemaItem>,
    onSave: (List<SchemaItem>) -> Unit,
    onOpenRime: (() -> Unit)? = null,
) {
    // 草稿按 initialEnabled 重建：RIME 页直达管理页时，列表可能在
    // 首次合成后才加载完；无 key 的 remember 会把空列表锁成草稿。
    // （initialEnabled 只在加载/保存时变，编辑中途不会变，故不丢用户编辑。）
    val draftEnabled = remember(initialEnabled) {
        mutableStateListOf<SchemaItem>().apply { addAll(initialEnabled) }
    }
    val draftIds = draftEnabled.map { it.id }.toSet()
    val draftAvailable = allItems.filter { it.id !in draftIds }

    Column {
        // 4 个方案一张卡（设计图屏 18）：已选在首位带蓝勾（ManageEnabledList
        // 长按拖动排序照搬），未选随后、空心圆圈；两行组头（已选方案／全部方案）
        // 不要。脚注是拖拽提示＋接任规则两句现成串拼成设计图同一句话。
        GroupCard {
            ManageEnabledList(
                items = draftEnabled,
                onUncheck = { item -> draftEnabled.removeAll { it.id == item.id } },
            )
            draftAvailable.forEach { item ->
                val selectDesc = stringResource(
                    R.string.ui_schema_manage_select_desc,
                    item.name.ifBlank { item.id },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = selectDesc }
                        .clickable { draftEnabled.add(item) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .border(
                                1.5.dp,
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                CircleShape,
                            ),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = item.name.ifBlank { item.id },
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.name.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.id,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // 拖拽柄与已选行同款外观（设计图每行都有柄）；未选行不接
                    // 拖拽手势，只作示意，点行即加入已选。
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.DragHandle,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.ui_schema_manage_drag_hint) + "。" +
                stringResource(R.string.schema_manage_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
        )
        // 保存全宽药丸上 16dp（v5r4：全宽药丸上边距统一 16px）。
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onSave(draftEnabled.toList()) },
            enabled = draftEnabled.isNotEmpty(),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.schema_manage_save))
        }
        // v3 S4(b)：RIME 导航行（进原 RimeScreen，部署/同步/重置/
        // 通知/同步文件夹等全在原页，不拆、不丢）。
        onOpenRime?.let { openRime ->
            Spacer(Modifier.height(20.dp))
            GroupCard {
                NavRow(
                    title = stringResource(R.string.rime_title),
                    subtitle = stringResource(R.string.row_sub_rime),
                    onClick = openRime,
                    showDivider = false,
                )
            }
        }
    }
}

/**
 * 已选卡的拖拽列表：行 = 勾选钮（48dp 点击区，点按取消勾选）+ 名 +
 * 拖拽柄（48dp 点击区，长按拖动排序）。拖拽机制与旧 ReorderableSchemaList
 * 同款（长按后跟手位移、落点按行高取整、拖动时微放大 + 阴影）。
 * 拖拽用 LazyColumn 会打断长按位移计算，故此处保留 Column。
 */
@Composable
private fun ManageEnabledList(
    items: MutableList<SchemaItem>,
    onUncheck: (SchemaItem) -> Unit,
) {
    val dragState = remember { DragReorderState() }
    val dragDesc = stringResource(R.string.ui_schema_manage_drag_desc)

    Column {
        items.forEachIndexed { index, schema ->
            val isDragging = dragState.dragIndex == index
            val dragScale by animateFloatAsState(
                targetValue = if (isDragging) 1.03f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "dragScale",
            )
            val uncheckDesc = stringResource(
                R.string.ui_schema_manage_uncheck_desc,
                schema.name.ifBlank { schema.id },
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
                                dragState.onDragEnd(items.size)?.let { (from, target) ->
                                    val item = items.removeAt(from)
                                    items.add(target, item)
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
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onUncheck(schema) },
                            modifier = Modifier
                                .size(48.dp)
                                .semantics { contentDescription = uncheckDesc },
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = schema.name.ifBlank { schema.id },
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (schema.name.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = schema.id,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                )
                                .semantics { contentDescription = dragDesc },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.DragHandle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (index < items.lastIndex) {
                    }
                }
            }
        }
    }
}
