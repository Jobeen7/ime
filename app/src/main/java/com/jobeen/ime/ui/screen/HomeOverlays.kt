// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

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
                shape = RoundedCornerShape(PrismCorner.md),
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
                                // 搜索定位：先写 PendingFocus，目标页脚手架
                                // 首次组合消费并滚动到该行/分段。
                                PendingFocus.request(
                                    entry.title, entry.section, entry.key,
                                )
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
 * 测试输入底部表：形态照对照源码整套抄——底部表 skipPartiallyExpanded
 * （对照 skipCollapsed）+不可拖（无拖拽柄）、标题「测试输入」+关闭、
 * 文本/数字/密码三签切换输入类型、输入框贴键盘上方；面板内边距
 * 12dp、顶角 8dp、标题 18sp 粗体、签文 13sp 圆角 6dp 间隔 8dp、
 * 输入框最小高 48dp 文 16sp 内边距 14dp（对照面板源码逐项数值）。
 * 表为独立窗口，内容不做 imePadding 横穿主页；打开即聚焦弹键盘、
 * 关闭藏键盘同帧卸载，无延迟动画，中间帧不重影。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TestInputOverlay(onClose: () -> Unit, onOpenSetup: () -> Unit = {}) {
    // 三签内容独立：文本／数字 rememberSaveable（旋转不丢），
    // 密码只 remember、绝不进 savedInstanceState，切走或关闭即清，
    // 不让密码明文随状态保存落盘、也不在切到文本签时明文露出。
    var textValue by rememberSaveable { mutableStateOf("") }
    var numberValue by rememberSaveable { mutableStateOf("") }
    var passwordValue by remember { mutableStateOf("") }
    var typeIndex by rememberSaveable { mutableStateOf(0) }
    val text = when (typeIndex) {
        1 -> numberValue
        2 -> passwordValue
        else -> textValue
    }
    fun setText(value: String) {
        when (typeIndex) {
            1 -> numberValue = value
            2 -> passwordValue = value
            else -> textValue = value
        }
    }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun dismiss(after: () -> Unit = {}) {
        passwordValue = ""
        keyboardController?.hide()
        onClose()
        after()
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    val types = listOf(
        Triple("文本", "输入文本", Icons.Outlined.TextFields),
        Triple("数字", "输入数字", Icons.Outlined.Tag),
        Triple("密码", "输入密码", Icons.Outlined.Lock),
    )
    ModalBottomSheet(
        onDismissRequest = { dismiss() },
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        containerColor = prismColors.page,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.TextFields,
                    contentDescription = null,
                    tint = prismColors.secondaryLabel,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "测试输入",
                    style = prismType.title4,
                    fontWeight = FontWeight.Bold,
                    color = prismColors.label,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { dismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭测试输入",
                        tint = prismColors.secondaryLabel,
                        modifier = Modifier
                            .size(24.dp)
                            .padding(0.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                types.forEachIndexed { index, (label, _, icon) ->
                    val selected = index == typeIndex
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(PrismCorner.corner6))
                            .background(if (selected) prismColors.fill else androidx.compose.ui.graphics.Color.Transparent)
                            .then(
                                if (selected) Modifier
                                else Modifier.border(1.dp, prismColors.separator, RoundedCornerShape(PrismCorner.corner6)),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (typeIndex == 2 && index != 2) passwordValue = ""
                                typeIndex = index
                            }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = prismColors.label,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(text = label, style = prismType.footnote, color = prismColors.label)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { setText(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .focusRequester(focusRequester),
                placeholder = { Text(types[typeIndex].second) },
                leadingIcon = {
                    Icon(
                        imageVector = types[typeIndex].third,
                        contentDescription = null,
                        tint = prismColors.secondaryLabel,
                    )
                },
                trailingIcon = if (text.isNotEmpty()) {
                    {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { setText("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "清空",
                                tint = prismColors.secondaryLabel,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(PrismCorner.corner6),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (typeIndex) {
                        1 -> KeyboardType.Number
                        2 -> KeyboardType.Password
                        else -> KeyboardType.Text
                    },
                ),
                visualTransformation = if (typeIndex == 2) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
            )
            if (!isImeEnabledAndDefault()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "未启用或未设为默认？点此启用输入法",
                    style = prismType.footnote,
                    color = prismColors.secondaryLabel,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { dismiss { onOpenSetup() } }
                        .padding(vertical = 12.dp),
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

