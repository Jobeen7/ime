// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.input.panel.menu.KeyboardMenuConfigOps
import com.jobeen.ime.input.panel.menu.KeyboardMenuEntries
import com.jobeen.ime.input.panel.menu.SharedPrefsKeyboardMenuStore
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupDivider
import com.jobeen.ime.ui.screen.ScreenComponent.SettingsGroup
import com.jobeen.ime.ui.theme.prism.prismColors

/**
 * 键盘菜单管理页（2026-12-06 重做版）。
 *
 * 旧版是「一段裸说明 + 十几行裸文字 + 一堆 TextButton 小字」：没有卡片、
 * 没有图标、可添加区是一团按钮，和其余设置页的形态完全不搭。重做后：
 *
 * - 三段式：菜单顺序（列表卡）／可添加（列表卡）／其他（重置卡）；
 * - 每行带该入口自己的图标（与键盘菜单视图同一份 iconRes 映射），
 *   左图标 + 名称 + 右侧操作，行高 56dp，发丝线自文字列起；
 * - 可添加区由 FlowRow 小按钮改为列表行 + 圆形「＋」，与上行结构同构；
 * - 上移／下移合成一个分段控件，删除独立靠右；
 * - 底部留白由 SettingsPageScaffold 统一提供。
 */
@Composable
fun KeyboardMenuSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SharedPrefsKeyboardMenuStore(context) }
    var ids by remember { mutableStateOf(store.load()) }
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary

    fun persist(next: List<String>) {
        ids = KeyboardMenuConfigOps.resolve(next)
        store.save(ids)
    }

    val addable = KeyboardMenuConfigOps.defaultIds().filter { it !in ids }

    SettingsPageScaffold(
        title = stringResource(R.string.keyboard_menu_title),
        onBack = onBack,
    ) {
        // ---- 菜单顺序 ----
        SettingsGroup(title = stringResource(R.string.keyboard_menu_order_title)) {
            if (ids.isEmpty()) {
                Text(
                    text = stringResource(R.string.keyboard_menu_empty),
                    fontSize = 14.sp,
                    color = colors.secondaryLabel,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                )
            } else {
                ids.forEachIndexed { index, id ->
                    MenuEntryRow(
                        label = stringResource(KeyboardMenuEntries.labelRes(id)),
                        iconRes = KeyboardMenuEntries.iconRes(id),
                        trailing = {
                            MenuMoveSegment(
                                canUp = index > 0,
                                canDown = index < ids.lastIndex,
                                onUp = { persist(KeyboardMenuConfigOps.move(ids, index, index - 1)) },
                                onDown = { persist(KeyboardMenuConfigOps.move(ids, index, index + 1)) },
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { persist(KeyboardMenuConfigOps.remove(ids, id)) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = stringResource(R.string.symbol_bar_delete),
                                    // 垃圾桶形状已表意，用次级色；深色主题的
                                    // error 是浅粉红，一列排下来太跳。
                                    tint = colors.secondaryLabel,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    if (index < ids.lastIndex) GroupDivider(startInset = 54.dp)
                }
            }
        }

        // ---- 可添加 ----
        if (addable.isNotEmpty()) {
            SettingsGroup(title = stringResource(R.string.keyboard_menu_addable_title)) {
                addable.forEachIndexed { index, id ->
                    MenuEntryRow(
                        label = stringResource(KeyboardMenuEntries.labelRes(id)),
                        iconRes = KeyboardMenuEntries.iconRes(id),
                        trailing = {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.14f))
                                    .clickable {
                                        persist(KeyboardMenuConfigOps.add(ids, id))
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = stringResource(R.string.keyboard_menu_add),
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    if (index < addable.lastIndex) GroupDivider(startInset = 54.dp)
                }
            }
        }

        // ---- 其他 ----
        SettingsGroup(title = stringResource(R.string.keyboard_menu_misc_title)) {
            ActionRow(
                title = stringResource(R.string.keyboard_menu_restore),
                subtitle = stringResource(R.string.keyboard_menu_restore_desc),
                trailing = {
                    val enabled = ids != KeyboardMenuConfigOps.defaultIds()
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (enabled) accent.copy(alpha = 0.14f) else colors.fill)
                            .clickable(enabled = enabled) {
                                persist(KeyboardMenuConfigOps.defaultIds())
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.symbol_bar_restore_action),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) accent else colors.tertiaryLabel,
                        )
                    }
                },
            )
        }

        Text(
            text = stringResource(R.string.keyboard_menu_note),
            fontSize = 12.sp,
            color = colors.tertiaryLabel,
            modifier = Modifier.padding(start = 12.dp, top = 4.dp),
        )
    }
}

/** 菜单行：图标 + 名称 + 右侧操作。 */
@Composable
private fun MenuEntryRow(
    label: String,
    iconRes: Int,
    trailing: @Composable () -> Unit,
) {
    val colors = prismColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(colors.secondaryLabel),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            fontSize = 16.sp,
            color = colors.label,
            modifier = Modifier.weight(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            trailing()
        }
    }
}

/** 上移／下移分段控件：同一浅底胶囊内两个箭头。 */
@Composable
private fun MenuMoveSegment(
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
) {
    val colors = prismColors
    Row(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.fill),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuSegmentArrow(up = true, enabled = canUp, onClick = onUp)
        Box(
            Modifier
                .width(0.5.dp)
                .height(16.dp)
                .background(colors.separator),
        )
        MenuSegmentArrow(up = false, enabled = canDown, onClick = onDown)
    }
}

@Composable
private fun MenuSegmentArrow(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = prismColors
    Box(
        modifier = Modifier
            .size(width = 30.dp, height = 30.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (up) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = stringResource(
                if (up) R.string.toolbar_move_up else R.string.toolbar_move_down,
            ),
            tint = if (enabled) colors.secondaryLabel else colors.separator,
            modifier = Modifier.size(18.dp),
        )
    }
}
