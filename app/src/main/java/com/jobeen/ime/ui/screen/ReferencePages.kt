package com.jobeen.ime.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.theme.prism.prismColors

/**
 * 设置主页：一张卡 5 行。
 *
 * 2026-12-06 收口：「键盘菜单设置」「符号栏设置」原来各占一级一行，但它们
 * 本质是键盘的子项，和「键盘设置」并列没有道理；现在并入键盘设置的二级
 * 列表（KeyboardSettingsScreen 里两行入口），主页只留真正的一级功能。
 */
private val SETTINGS_ROWS = listOf(
    HubRow("keyboard", "键盘设置", "候选栏与按键布局调整", Icons.Outlined.Tune),
    HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
    HubRow("toolbar", "工具栏设置", "工具栏按钮与排列顺序", Icons.Outlined.GridView),
)

@Composable
fun ReferenceSettingsScreen(onOpen: (String) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        PrismHubScreen(
            title = "设置",
            sections = listOf(HubSection("", SETTINGS_ROWS)),
            onOpen = onOpen,
            headerAction = {
                com.jobeen.ime.ui.theme.prism.PrismIconButton(
                    icon = Icons.Outlined.MoreHoriz,
                    contentDescription = "更多",
                    onClick = { menuOpen = true },
                )
            },
        )
        // 弹层：同窗口玻璃浮层（DropdownMenu 在独立窗口里采样不到背板）。
        // 2026-12-06 去重：「重置应用设置」原在此处也有一个入口，与关于页
        // 重复（同一个破坏性动作、同一套二次确认）。删掉这里的那个，
        // 破坏性动作只留关于页一处；这里只保留导入／导出的快捷入口。
        com.jobeen.ime.ui.theme.prism.PrismGlassMenu(
            expanded = menuOpen,
            onDismiss = { menuOpen = false },
            items = listOf(
                com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem("导入应用设置") {
                    onOpen("backup_import")
                },
                com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem("导出应用设置") {
                    onOpen("backup_export")
                },
            ),
        )
    }
}

/** 底栏「文件」页：文件与传输 + 数据管理。 */
@Composable
fun FileHubScreen(onOpen: (String) -> Unit) {
    PrismHubScreen(
        title = "文件",
        sections = listOf(
            HubSection(
                "文件与传输",
                listOf(
                    HubRow("scheme_update", "方案更新", "检查并同步方案更新", Icons.Outlined.Download),
                    HubRow("files", "应用文件", "浏览应用数据目录", Icons.Outlined.Folder),
                    HubRow("backup", "备份与恢复", "导出与还原全部设置", Icons.Outlined.CloudUpload),
                ),
            ),
            HubSection(
                "数据管理",
                listOf(
                    HubRow("userdict", "用户词库", "管理自造词与同步", Icons.Outlined.LibraryBooks),
                    HubRow("phrase", "常用语", "快捷短语与分组", Icons.Outlined.TextFields),
                    HubRow("clipboard", "剪贴板", "历史记录与固定项", Icons.Outlined.ContentPaste),
                ),
            ),
        ),
        onOpen = onOpen,
    )
}

/** 底栏「工具」页：方案引擎与辅助能力。 */
@Composable
fun ToolHubScreen(onOpen: (String) -> Unit) {
    PrismHubScreen(
        title = "工具",
        sections = listOf(
            HubSection(
                "引擎",
                listOf(
                    HubRow("rime", "RIME 部署", "重新部署方案与词库", Icons.Outlined.Settings),
                    HubRow("candidates", "候选与预测", "候选数量与联想纠错", Icons.Outlined.Spellcheck),
                ),
            ),
            HubSection(
                "辅助",
                listOf(
                    HubRow("stats", "输入统计", "速度字数与热力图", Icons.Outlined.BarChart),
                    HubRow("ai", "AI 辅助", "模型与接口配置", Icons.Outlined.AutoAwesome),
                    HubRow("voice", "语音输入", "语音引擎与权限设置", Icons.Outlined.VolumeUp),
                ),
            ),
        ),
        onOpen = onOpen,
    )
}

/**
 * 底栏「主页」页：方案与外观的概览入口（对齐上游主页的方案卡与皮肤入口）。
 *
 * FAB 栈（部署 / 同步）挂在这一页，与上游一致：上游 `MainScreen` 就是主页，
 * 部署/同步是主页的悬浮动作，不是设置页的动作。
 */
@Composable
fun HomeHubScreen(
    onOpen: (String) -> Unit,
    showFab: Boolean = false,
    deployRunning: Boolean = false,
    syncRunning: Boolean = false,
    onDeploy: () -> Unit = {},
    onSync: () -> Unit = {},
) {
    // FAB 扇出态：宿主持有，内容区点空白才能收起（见 PrismHubScreen.onContentTap）。
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        PrismHubScreen(
            title = "Jime",
            sections = listOf(
                HubSection(
                    "当前方案",
                    listOf(
                        HubRow("schema", "输入方案", "切换与导入导出方案", Icons.Outlined.LibraryBooks),
                    ),
                ),
                HubSection(
                    "外观",
                    listOf(
                        HubRow("skin", "键盘皮肤", "皮肤库与自定义", Icons.Outlined.TextFormat),
                    ),
                ),
            ),
            onOpen = { key ->
                fabExpanded = false
                onOpen(key)
            },
            onContentTap = if (showFab && fabExpanded) {
                { fabExpanded = false }
            } else {
                null
            },
        )
        // FAB 栈：上游 MainScreen 的「辅助触控式悬浮钮」原样搬来（见 PrismFabStack）。
        // 放在内容之后 = 画在内容上层；底栏玻璃在 Activity 层、不归这里管，
        // 覆盖层自己留了 100dp 底部让位，不会钻到栏下。
        if (showFab) {
            PrismFabOverlay(
                expanded = fabExpanded,
                onExpandedChange = { fabExpanded = it },
                deployRunning = deployRunning,
                syncRunning = syncRunning,
                onDeploy = onDeploy,
                onSync = onSync,
            )
        }
    }
}
