// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jobeen.ime.R
import com.jobeen.ime.input.panel.menu.KeyboardMenuConfigOps
import com.jobeen.ime.input.panel.menu.KeyboardMenuEntries
import com.jobeen.ime.input.panel.menu.SharedPrefsKeyboardMenuStore
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismGlassMenu
import com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem
import com.jobeen.ime.ui.theme.prism.PrismHairline
import com.jobeen.ime.ui.theme.prism.PrismMoreButton
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import kotlin.math.roundToInt

/** 菜单项副标题：动作说明文案（按入口 id）。 */
private fun keyboardMenuDesc(id: String): String = when (id) {
    "emoji" -> "打开表情键盘"
    "symbol" -> "打开符号键盘"
    "prediction" -> "开关候选预测"
    "candidate_comment" -> "开关候选注释显示"
    "traditional_chinese" -> "简体与繁体切换"
    "ascii_mode" -> "中英文输入切换"
    "emoji_input" -> "开关表情输入"
    "voice" -> "开关语音输入"
    "clipboard" -> "打开剪贴板"
    "phrases" -> "打开常用语"
    "cursor" -> "移动光标位置"
    "schema_settings" -> "打开输入方案设置"
    "settings" -> "打开应用设置"
    "theme" -> "打开主题与调色"
    "reload_engine" -> "重新加载输入引擎"
    "about" -> "查看应用信息"
    "performance" -> "查看性能面板"
    else -> "键盘菜单入口"
}

/**
 * 键盘菜单设置页：无组标题单张 Hc 卡，每行＝22dp 主题色图标＋标题＋
 * 副标题（动作说明）＋复制钮＋›＋拖动手柄（长按整行拖动排序，
 * DragReorderState）；点行进详情页（详情内删除）；右上角横三点：
 * 可添加／恢复默认；卡下说明。
 * 注：复制钮按形态保留并尝试插入副本，但现有配置抉择对重复 id
 * 去重（取首次），复制不产生第二份——不改存储口径，见报告。
 */
@Composable
fun KeyboardMenuSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SharedPrefsKeyboardMenuStore(context) }
    var ids by remember { mutableStateOf(store.load()) }
    var showAddPage by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    fun persist(next: List<String>) {
        ids = KeyboardMenuConfigOps.resolve(next)
        store.save(ids)
    }

    val addable = KeyboardMenuConfigOps.defaultIds().filter { it !in ids }
    val detail = detailId?.takeIf { it in ids }
    val inSubPage = showAddPage || detail != null
    BackHandler(enabled = inSubPage) {
        if (showAddPage) showAddPage = false else detailId = null
    }

    SettingsPageScaffold(
        title = when {
            showAddPage -> stringResource(R.string.keyboard_menu_addable_title)
            detail != null -> stringResource(KeyboardMenuEntries.labelRes(detail))
            else -> stringResource(R.string.keyboard_menu_title)
        },
        onBack = {
            when {
                showAddPage -> showAddPage = false
                detail != null -> detailId = null
                else -> onBack()
            }
        },
        actions = {
            if (!inSubPage) {
                Box {
                    PrismMoreButton(
                        contentDescription = stringResource(R.string.more),
                        onClick = { menuOpen = true },
                    )
                    PrismGlassMenu(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        items = buildList {
                            add(
                                PrismGlassMenuItem(
                                    stringResource(R.string.keyboard_menu_addable_title),
                                ) {
                                    menuOpen = false
                                    showAddPage = true
                                },
                            )
                            add(
                                PrismGlassMenuItem(
                                    stringResource(R.string.keyboard_menu_restore),
                                ) {
                                    menuOpen = false
                                    persist(KeyboardMenuConfigOps.defaultIds())
                                },
                            )
                        },
                    )
                }
            }
        },
    ) {
        if (detail != null) {
            KeyboardMenuDetailContent(
                id = detail,
                onDelete = {
                    persist(KeyboardMenuConfigOps.remove(ids, detail))
                    detailId = null
                },
            )
        } else if (showAddPage) {
            Text(
                text = stringResource(R.string.keyboard_menu_addable_title),
                style = prismType.footnote,
                color = prismColors.secondaryLabel,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp),
            )
            HcCard {
                addable.forEachIndexed { index, id ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 66.dp)
                            .clickable { persist(KeyboardMenuConfigOps.add(ids, id)) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painter = painterResource(KeyboardMenuEntries.iconRes(id)),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(KeyboardMenuEntries.labelRes(id)),
                                style = prismType.callout,
                                color = prismColors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = keyboardMenuDesc(id),
                                style = prismType.footnote,
                                color = prismColors.secondaryLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        PrismChevron()
                    }
                    if (index < addable.lastIndex) PrismHairline()
                }
                if (addable.isEmpty()) {
                    Text(
                        text = stringResource(R.string.keyboard_menu_note),
                        style = prismType.footnote,
                        color = prismColors.secondaryLabel,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        } else {
            if (ids.isEmpty()) {
                Text(
                    text = stringResource(R.string.keyboard_menu_empty),
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            }
            HcCard {
                val dragState = remember { DragReorderState() }
                Column {
                    ids.forEachIndexed { index, id ->
                        val isDragging = dragState.dragIndex == index
                        val dragScale by animateFloatAsState(
                            targetValue = if (isDragging) 1.03f else 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            label = "menuDragScale",
                        )
                        Box(
                            modifier = Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .offset {
                                    IntOffset(
                                        0,
                                        if (isDragging) dragState.dragOffset.roundToInt() else 0,
                                    )
                                }
                                .scale(dragScale)
                                .graphicsLayer {
                                    this.shadowElevation = if (isDragging) 8f else 0f
                                }
                                .onGloballyPositioned {
                                    if (dragState.itemHeight == 0f) {
                                        dragState.itemHeight = it.size.height.toFloat()
                                    }
                                }
                                .pointerInput(index, ids.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragState.onDragStart(index) },
                                        onDragEnd = {
                                            dragState.onDragEnd(ids.size)?.let { (from, target) ->
                                                persist(
                                                    KeyboardMenuConfigOps.move(ids, from, target),
                                                )
                                            }
                                        },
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
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 66.dp)
                                    .clickable { detailId = id }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Image(
                                    painter = painterResource(KeyboardMenuEntries.iconRes(id)),
                                    contentDescription = null,
                                    colorFilter = ColorFilter.tint(
                                        MaterialTheme.colorScheme.primary,
                                    ),
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(KeyboardMenuEntries.labelRes(id)),
                                        style = prismType.callout,
                                        color = prismColors.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = keyboardMenuDesc(id),
                                        style = prismType.footnote,
                                        color = prismColors.secondaryLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clickable {
                                            val next = ids.toMutableList()
                                            next.add(index + 1, id)
                                            persist(next)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = "复制",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                PrismChevron()
                                Spacer(Modifier.width(10.dp))
                                DragHandle()
                            }
                        }
                        if (index < ids.lastIndex) PrismHairline()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.keyboard_menu_note),
                style = prismType.footnote,
                color = prismColors.secondaryLabel,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** 菜单项详情页：图标／名称／动作说明（只读），卡底删除入口。 */
@Composable
private fun KeyboardMenuDetailContent(
    id: String,
    onDelete: () -> Unit,
) {
    HcCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(KeyboardMenuEntries.iconRes(id)),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(KeyboardMenuEntries.labelRes(id)),
                    style = prismType.callout,
                    fontWeight = FontWeight.Medium,
                    color = prismColors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = keyboardMenuDesc(id),
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    HcCard {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.delete),
                style = prismType.callout,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(R.string.keyboard_menu_note),
        style = prismType.footnote,
        color = prismColors.secondaryLabel,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
    Spacer(Modifier.height(20.dp))
}
