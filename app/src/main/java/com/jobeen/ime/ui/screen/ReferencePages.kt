package com.jobeen.ime.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Keyboard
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
 * 2026-12-14 分类重排：不加设置页签，设置页选项合并进主页——
 * 输入方案／RIME 部署／键盘皮肤＋键盘设置／输入行为／候选与预测／
 * 键盘字体／工具栏设置／键盘菜单设置／符号栏；常用语／剪贴板挪工具，
 * 文件只留应用文件／方案更新／用户词库／备份与恢复。只挪入口。
 * 2026-12-16 主页真合并：主页只留输入方案／RIME 部署／键盘皮肤／
 * 设置四行，设置七项合并为一行入口点进二级页，不加页签、不分组堆行。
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
 * 主页入口（纯数据，可单测）：2026-12-16 真合并——主页四行：
 * 输入方案／RIME 部署／键盘皮肤直达，设置七项（键盘设置／输入行为／
 * 候选与预测／键盘字体／工具栏设置／键盘菜单设置／符号栏）合并为
 * 一行「设置」入口，点进 [SettingsHubScreen] 二级页。各行标题、副标题、
 * 图标、点击目标一字未动，只减少主页行数。
 */
internal fun mainPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("schema", "输入方案", "切换与导入导出方案", Icons.Outlined.LibraryBooks),
            HubRow("rime", "RIME 部署", "重新部署方案与词库", Icons.Outlined.Settings),
            HubRow("skin", "键盘皮肤", "皮肤库与自定义", Icons.Outlined.TextFormat),
            HubRow("settings_hub", "设置", "键盘、行为、候选与工具栏", Icons.Outlined.Tune),
        ),
    ),
)

/** 设置二级页入口（纯数据，可单测）：原主页设置七项，顺序原样。 */
internal fun settingsPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("keyboard", "键盘设置", "候选栏与按键布局调整", Icons.Outlined.Tune),
            HubRow("keyboard_behavior", "输入行为", "符号成对与上屏行为", Icons.Outlined.Gesture),
            HubRow("candidates", "候选与预测", "候选数量与联想纠错", Icons.Outlined.Spellcheck),
            HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
            HubRow("toolbar", "工具栏设置", "工具栏按钮与排列顺序", Icons.Outlined.GridView),
            HubRow("keyboardMenu", "键盘菜单设置", "键盘菜单选项自定义", Icons.Outlined.Keyboard),
            HubRow("symbol_bar", "符号栏", "常用符号", Icons.Outlined.Code),
        ),
    ),
)

/** 设置二级页：主页「设置」一行点进，七项一张卡，顶栏返回。 */
@Composable
fun SettingsHubScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    PrismHubScreen(
        title = "设置",
        sections = settingsPageSections(),
        onOpen = onOpen,
        onBack = onBack,
    )
}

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
                com.jobeen.ime.ui.theme.prism.PrismMoreButton(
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

/**
 * 文件页入口（纯数据，可单测）：2026-12-08 去分组——分组标题全部删掉，
 * 不留作卡内小标题、不以任何形式保留；六行合成一张卡，顺序即呈现
 * 顺序（与合卡前一致）。各行标题、副标题、图标、点击目标一字未动。
 */
internal fun filePageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("files", "应用文件", "浏览应用数据目录", Icons.Outlined.Folder),
            HubRow("scheme_update", "方案更新", "检查并同步方案更新", Icons.Outlined.Download),
            HubRow("userdict", "用户词库", "管理自造词与同步", Icons.Outlined.LibraryBooks),
            HubRow("backup", "备份与恢复", "导出与还原全部设置", Icons.Outlined.CloudUpload),
        ),
    ),
)

/** 底栏「文件」页：一张卡装四行。 */
@Composable
fun FileHubScreen(onOpen: (String) -> Unit) {
    PrismHubScreen(
        title = "文件",
        sections = filePageSections(),
        onOpen = onOpen,
    )
}

/**
 * 工具页入口（纯数据，可单测）：2026-12-08 去分组——分组标题全部删掉，
 * 不留作卡内小标题、不以任何形式保留；五行合成一张卡，顺序即呈现
 * 顺序（与合卡前一致）。各行标题、副标题、图标、点击目标一字未动。
 */
internal fun toolPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("phrase", "常用语", "快捷短语与分组", Icons.Outlined.TextFields),
            HubRow("clipboard", "剪贴板", "历史记录与固定项", Icons.Outlined.ContentPaste),
            HubRow("ai", "AI 辅助", "模型与接口配置", Icons.Outlined.AutoAwesome),
            HubRow("voice", "语音输入", "语音引擎与权限设置", Icons.Outlined.VolumeUp),
            HubRow("stats", "输入统计", "速度字数与热力图", Icons.Outlined.BarChart),
        ),
    ),
)

/** 底栏「工具」页：一张卡装五行。 */
@Composable
fun ToolHubScreen(onOpen: (String) -> Unit) {
    PrismHubScreen(
        title = "工具",
        sections = toolPageSections(),
        onOpen = onOpen,
    )
}

/**
 * 底栏「主页」页已删除（2026-12-08）：「输入方案」「键盘皮肤」两行并入
 * ReferenceSettingsScreen（改名「主页」），FAB 栈随之搬过去；旧主页
 * 移走后变空页，按 2026-12-03「主页组删除」方向去掉，HomeActivity 已删。
 */
