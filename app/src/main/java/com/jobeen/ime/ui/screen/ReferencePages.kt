package com.jobeen.ime.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 主页（原设置页改名，2026-12-08）：旧主页的「输入方案」「键盘皮肤」
 * 已并入本页，原主页只剩这两行、移走后变空页，按 2026-12-03「主页组
 * 删除」方向去掉（HomeActivity 已删）；底栏只剩四个页签。
 *
 * 2026-12-16 主页真合并：主页只留输入方案／RIME／键盘皮肤／
 * 设置四行，设置六项合并为一行入口点进二级页，不加页签、不分组堆行；
 * 中文九键符号在输入行为页内，不在主页／设置二级页重复。
 *
 * 分工：这里的 HubRow 是导航来源（各页显示哪些入口）；
 * MainSettingsCatalog.kt 只剩深链键集（catalogPageKeys 供
 * DeepLinkRouter 校验）与候选页焦点行（catalogRows）。
 *
 * FAB 栈（部署／同步）挂在本页顶层：旧主页顶层的位置，功能与展开／收起
 * 行为不变（铁律：FAB 栈不许删、不许取消；空白处点按收起保留）。
 */

/** 主页标题。 */
internal const val MAIN_PAGE_TITLE = "主页"

/**
 * 主页入口（纯数据，可单测）：2026-12-16 真合并——主页四行：
 * 输入方案／RIME／键盘皮肤直达，设置六项（键盘设置／输入行为／
 * 候选与预测／键盘字体／工具栏设置／键盘菜单设置）合并为
 * 一行「设置」入口，点进 [SettingsHubScreen] 二级页。各行标题、副标题、
 * 图标、点击目标一字未动，只减少主页行数。
 */
internal fun mainPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("schema", "输入方案", "切换与导入导出方案", Icons.Outlined.LibraryBooks),
            HubRow("rime", "RIME", "重新部署方案与词库", Icons.Outlined.Refresh),
            HubRow("skin", "键盘皮肤", "皮肤库与自定义", Icons.Outlined.Palette),
            HubRow("settings_hub", "设置", "键盘、行为、候选、字体、工具栏与菜单", Icons.Outlined.Settings),
        ),
    ),
)

/**
 * 设置二级页入口（纯数据，可单测）：六项两卡无组标题——键盘类五项一卡、
 * 候选词单独一卡（对标分类结构：候选与键盘类分卡）；中文九键符号在
 * 输入行为页内（与数字键盘符号并列），不在此重复。入口零增减。
 */
internal fun settingsPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("keyboard", "键盘设置", "候选栏与按键布局调整", Icons.Outlined.Tune),
            HubRow("keyboard_behavior", "输入行为", "符号成对与上屏行为", Icons.Outlined.Gesture),
            HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
            HubRow("toolbar", "工具栏设置", "自定义皮肤工具栏选项", Icons.Outlined.Dashboard),
            HubRow("keyboardMenu", "键盘菜单设置", "键盘菜单选项自定义", Icons.Outlined.Keyboard),
        ),
    ),
    HubSection(
        "",
        listOf(
            HubRow("candidates", "候选与预测", "候选内容、窗口显示与纠错", Icons.Outlined.Spellcheck),
        ),
    ),
)

/** 设置二级页：主页「设置」一行点进，六项两卡，顶栏返回。 */
@Composable
fun SettingsHubScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    PrismHubScreen(
        title = "设置",
        sections = settingsPageSections(),
        onOpen = onOpen,
        onBack = onBack,
        // 设置二级页：图标 22dp、分隔线距卡边 64dp、两卡间 Spacer 12dp。
        iconSize = 22.dp,
        dividerInset = 64.dp,
        sectionGap = 12.dp,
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
    // FAB 扇出态：宿主持有；不跨重建恢复（恢复展开是弹出问题之一），
    // 切页/进子页（ON_STOP）与返回键都先收起。
    var fabExpanded by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = fabExpanded) {
        fabExpanded = false
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                fabExpanded = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        HomeDashboard(
            onOpen = { key ->
                fabExpanded = false
                onOpen(key)
            },
            onMenu = {
                fabExpanded = false
                menuOpen = true
            },
            deployRunning = deployRunning,
            syncRunning = syncRunning,
            onDeploy = onDeploy,
            onSync = onSync,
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
                    fabExpanded = false
                    onOpen("backup_import")
                },
                com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem("导出应用设置") {
                    fabExpanded = false
                    onOpen("backup_export")
                },
            ),
        )
    }
}

/**
 * 文件页入口（纯数据，可单测）：两组带卡内组标题——「文件与传输」
 * （文件管理／方案更新）、「数据管理」（备份与恢复／用户词库，
 * 备份在用户词库前）。行名与副标题照对端共同行，独有行不加，
 * 入口零增减。
 */
internal fun filePageSections(): List<HubSection> = listOf(
    HubSection(
        "文件与传输",
        listOf(
            HubRow("files", "文件管理", "对文件进行浏览、编辑、删除等操作", Icons.Outlined.Folder),
            HubRow("scheme_update", "方案更新", "检查并同步方案更新", Icons.Outlined.Download),
        ),
    ),
    HubSection(
        "数据管理",
        listOf(
            HubRow("backup", "备份与恢复", "应用的备份与恢复", Icons.Outlined.CloudUpload),
            HubRow("userdict", "用户词库", "管理用户词库与同步", Icons.Outlined.LibraryBooks),
        ),
    ),
)

/** 底栏「文件」页：两组带标题卡装四行。 */
@Composable
fun FileHubScreen(onOpen: (String) -> Unit) {
    PrismHubScreen(
        title = "文件",
        sections = filePageSections(),
        onOpen = onOpen,
    )
}

/**
 * 工具页入口（纯数据，可单测）：五行合成一张卡，顺序即呈现顺序。
 * 行名与副标题照对端共同行（剪贴板）；命令面板保留名，副标题照
 * 对端同类行。入口零增减。
 */
internal fun toolPageSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("phrase", "常用语", "常用语及变量、标签、分类管理", Icons.Outlined.TextFields),
            HubRow("clipboard", "剪贴板", "剪贴板监听、历史与规则", Icons.Outlined.ContentPaste),
            HubRow("ai", "命令面板", "AI 服务商、指令与离线翻译", Icons.Outlined.AutoAwesome),
            HubRow("voice", "语音输入", "语音输入、识别服务商与插件", Icons.Outlined.VolumeUp),
            HubRow("stats", "输入统计", "查看输入字数、速度与准确率", Icons.Outlined.BarChart),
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

