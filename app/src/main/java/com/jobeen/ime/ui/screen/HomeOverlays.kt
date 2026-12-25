// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import kotlinx.coroutines.launch

/**
 * 设置搜索索引（纯数据，可单测）：全部入口行去重（同 key 同标题只留
 * 首条），带所属分类名作路径副标题。
 */
internal data class SettingsSearchEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val section: String,
)

internal fun settingsSearchIndex(): List<SettingsSearchEntry> {
    val seen = mutableSetOf<Pair<String, String>>()
    val out = mutableListOf<SettingsSearchEntry>()
    val sources = settingsPageSections() + settingsRootSections() +
        filePageSections() + toolPageSections()
    for (section in sources) {
        for (row in section.rows) {
            if (!seen.add(row.key to row.title)) continue
            out += SettingsSearchEntry(
                key = row.key,
                title = row.title,
                subtitle = row.subtitle,
                section = section.title,
            )
        }
    }
    // 二级独有入口补索引（符号栏/造词/启用引导，路由已有分支）。
    out += SettingsSearchEntry("symbol_bar", "符号栏设置", "配置键盘下方符号栏的按键内容与符号类型", "输入行为")
    out += SettingsSearchEntry("word_creation", "独立造词", "手动造词加入用户词库", "数据与同步")
    out += SettingsSearchEntry("setup_guide", "启用输入法", "启用并设为默认输入法", "")
    return out
}

internal fun filterSettingsSearch(
    index: List<SettingsSearchEntry>,
    query: String,
): List<SettingsSearchEntry> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return index.filter {
        it.title.contains(q, ignoreCase = true) ||
            it.subtitle.contains(q, ignoreCase = true) ||
            it.section.contains(q, ignoreCase = true)
    }
}

/**
 * 设置搜索覆盖层：返回钮＋输入框＋结果卡（标题＋分类路径），
 * 点结果直达目标页。形态照参照搜索页。
 */
@Composable
internal fun SettingsSearchOverlay(
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val index = remember { settingsSearchIndex() }
    val results = remember(query) { filterSettingsSearch(index, query) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(prismColors.page)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OverlayRoundButton(Icons.Outlined.Close, "关闭搜索", onClose)
            Spacer(Modifier.size(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                placeholder = { Text("搜索设置") },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null)
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        if (query.isNotBlank()) {
            if (results.isEmpty()) {
                Text(
                    text = "没有找到相关设置",
                    style = prismType.body,
                    color = prismColors.secondaryLabel,
                    modifier = Modifier.padding(vertical = 32.dp),
                )
            } else {
                GroupCard {
                    results.forEach { entry ->
                        NavRow(
                            title = entry.title,
                            subtitle = listOf(entry.section, entry.subtitle)
                                .filter { it.isNotEmpty() }
                                .joinToString(" · "),
                            onClick = {
                                onClose()
                                onOpen(entry.key)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 试打面板：ModalBottomSheet 底部表（照参照 v0.0.1.34
 * TestInputPanelSheet：skipPartiallyExpanded、透明容器、
 * scrim 黑 0.18）+ 输入框，打开即聚焦弹键盘试打。旧瞬时
 * if 挂载与键盘滑动错拍重影；改底表后进出走表自身动画，
 * 关闭在 onDismiss（动画后）才卸载。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TestInputOverlay(onClose: () -> Unit, onOpenSetup: () -> Unit = {}) {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun dismiss(after: () -> Unit = {}) {
        closing = true
        keyboardController?.hide()
        scope.launch {
            sheetState.hide()
            onClose()
            after()
        }
    }
    LaunchedEffect(Unit) {
        // 等底表落位再聚焦弹键盘：同帧触发两段动画错拍重叠。
        kotlinx.coroutines.delay(350)
        if (closing) return@LaunchedEffect
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    ModalBottomSheet(
        onDismissRequest = {
            keyboardController?.hide()
            onClose()
        },
        sheetState = sheetState,
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.18f),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 不加 imePadding：底表窗口本身随键盘上移，再加一层
                // 内边距是双重避让，键盘滑动时逐帧错拍。
                .navigationBarsPadding()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(prismColors.card)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "试打",
                    style = prismType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = prismColors.label,
                    modifier = Modifier.weight(1f),
                )
                OverlayRoundButton(Icons.Outlined.Close, "关闭试打") { dismiss() }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                placeholder = { Text("在这里输入试打") },
                shape = RoundedCornerShape(16.dp),
            )
            if (!isImeEnabledAndDefault()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "未启用或未设为默认？点此启用输入法",
                style = prismType.footnote,
                color = prismColors.secondaryLabel,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { dismiss { onOpenSetup() } },
            )
            }
        }
    }
}

/** 本输入法是否已启用且为默认（试打面板据此决定是否显示启用行）。 */
@Composable
private fun isImeEnabledAndDefault(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember {
        runCatching {
            val imm = context.getSystemService(
                android.content.Context.INPUT_METHOD_SERVICE,
            ) as android.view.inputmethod.InputMethodManager
            val component = android.content.ComponentName(
                context,
                com.jobeen.ime.input.ImeInputMethodService::class.java,
            )
            val enabled = imm.enabledInputMethodList.any {
                it.packageName == component.packageName &&
                    it.serviceName == component.className
            }
            val currentId = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,
            )
            enabled && currentId == component.flattenToShortString()
        }.getOrDefault(false)
    }
}

@Composable
private fun OverlayRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(50))
            .background(prismColors.fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = prismColors.label,
            modifier = Modifier.size(20.dp),
        )
    }
}
