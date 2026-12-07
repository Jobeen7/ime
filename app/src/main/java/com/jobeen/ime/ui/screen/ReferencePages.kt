package com.jobeen.ime.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * 主页（原设置页改名，2026-12-08）：旧主页的「输入方案」「键盘皮肤」
 * 已并入本页，原主页只剩这两行、移走后变空页，按 2026-12-03「主页组
 * 删除」方向去掉（HomeActivity 已删）；底栏只剩四个页签。
 *
 * 2026-12-06 收口：「键盘菜单设置」「符号栏设置」原来各占一级一行，但它们
 * 本质是键盘的子项，和「键盘设置」并列没有道理；现在并入键盘设置的二级
 * 列表（KeyboardSettingsScreen 里两行入口），主页只留真正的一级功能。
 *
 * 两套目录的分工（P2-12）：这里的 HubRow 是导航来源（主页显示哪些入口）；
 * 深链与焦点定位的来源是 MainSettingsCatalog.kt（catalogPageKeys 供
 * DeepLinkRouter 校验深链键，catalogRows 供焦点标题）。加页时两处都要对上。
 *
 * FAB 栈（部署／同步）挂在本页顶层：旧主页顶层的位置，功能与展开／收起
 * 行为不变（铁律：FAB 栈不许删、不许取消；空白处点按收起保留）。
 */

/** 主页标题。 */
internal const val MAIN_PAGE_TITLE = "主页"

/**
 * 主页入口（纯数据，可单测）：分组顺序即主页呈现顺序。
 * 「当前方案」「外观」两组是从旧主页原样搬来的（标题、副标题、图标不变）；
 * 中间一组是原设置页的三行（键盘设置／键盘字体／工具栏设置），顺序不变。
 */
internal fun mainPageSections(): List<HubSection> = listOf(
    HubSection(
        "当前方案",
        listOf(
            HubRow("schema", "输入方案", "切换与导入导出方案", Icons.Outlined.LibraryBooks),
        ),
    ),
    HubSection(
        "",
        listOf(
            HubRow("keyboard", "键盘设置", "候选栏与按键布局调整", Icons.Outlined.Tune),
            HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
            HubRow("toolbar", "工具栏设置", "工具栏按钮与排列顺序", Icons.Outlined.GridView),
        ),
    ),
    HubSection(
        "外观",
        listOf(
            HubRow("skin", "键盘皮肤", "皮肤库与自定义", Icons.Outlined.TextFormat),
        ),
    ),
)

@Composable
fun ReferenceSettingsScreen(
    onOpen: (String) -> Unit,
    showFab: Boolean = false,
    deployRunning: Boolean = false,
    syncRunning: Boolean = false,
    onDeploy: () -> Unit = {},
    onSync: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    // FAB 扇出态：宿主持有，内容区点空白才能收起（见 PrismHubScreen.onContentTap）。
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        PrismHubScreen(
            title = MAIN_PAGE_TITLE,
            sections = mainPageSections(),
            onOpen = { key ->
                fabExpanded = false
                onOpen(key)
            },
            headerAction = {
                com.jobeen.ime.ui.theme.prism.PrismIconButton(
                    icon = Icons.Outlined.MoreHoriz,
                    contentDescription = "更多",
                    onClick = { menuOpen = true },
                )
            },
            onContentTap = if (showFab && fabExpanded) {
                { fabExpanded = false }
            } else {
                null
            },
        )
        // FAB 栈：旧主页的「辅助触控式悬浮钮」原样搬来（见 PrismFabStack）。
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
 * 底栏「主页」页已删除（2026-12-08）：「输入方案」「键盘皮肤」两行并入
 * ReferenceSettingsScreen（改名「主页」），FAB 栈随之搬过去；旧主页
 * 移走后变空页，按 2026-12-03「主页组删除」方向去掉，HomeActivity 已删。
 */
