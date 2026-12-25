package com.jobeen.ime.ui.screen

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Spellcheck
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.theme.prism.PrismMotion
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp

/**
 * 主页（原设置页改名，2026-12-08）：旧主页的「输入方案」「键盘皮肤」
 * 已并入本页，原主页只剩这两行、移走后变空页，按 2026-12-03「主页组
 * 删除」方向去掉（HomeActivity 已删）；底栏只剩四个页签。
 *
 * 2026-12-16 主页真合并：主页只留输入方案／RIME／键盘皮肤／
 * 设置四行，设置分类并入主页同页（见 HomeDashboard 段下两卡）；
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
 * 合并页分类（纯数据，可单测）：分类名、顺序、每类含项整套按
 * 参照八任务分类实物（输入方案与引擎／键盘与按键／候选与学习／
 * 外观与主题／工具栏与菜单／语音与 AI／数据与同步／高级与关于），
 * 本应用项归入对应类；参照独有项（外语学习／布局／智能预测等）
 * 不强加。输入行为归键盘与按键、符号栏归工具栏与菜单，
 * 与参照面包屑映射一致。
 */
internal fun settingsPageSections(): List<HubSection> = listOf(
    HubSection(
        "输入方案与引擎",
        listOf(
            HubRow("schema", "输入方案", "切换与导入导出方案", Icons.Outlined.LibraryBooks),
            HubRow("rime", "RIME 部署", "重新部署方案与词库", Icons.Outlined.Refresh),
            HubRow("scheme_update", "方案更新", "检查并同步方案更新", Icons.Outlined.Download),
        ),
    ),
    HubSection(
        "键盘与按键",
        listOf(
            HubRow("keyboard", "键盘设置", "候选栏文字，键盘高度等调节", Icons.Outlined.Tune),
            HubRow("keyboard_behavior", "输入行为", "符号成对、自动空格等上屏行为", Icons.Outlined.TextFields),
        ),
    ),
    HubSection(
        "候选与学习",
        listOf(
            HubRow("candidates", "候选与预测", "候选内容、窗口显示与纠错", Icons.Outlined.Spellcheck),
        ),
    ),
    HubSection(
        "外观与主题",
        listOf(
            HubRow("skin", "键盘皮肤", "内置主题与深浅模式", Icons.Outlined.Palette),
            HubRow("app_appearance", "主题", "应用外观与主题", Icons.Outlined.DarkMode),
            HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
        ),
    ),
    HubSection(
        "工具栏与菜单",
        listOf(
            HubRow("toolbar", "工具栏设置", "自定义皮肤工具栏选项", Icons.Outlined.GridView),
            HubRow("keyboardMenu", "键盘菜单设置", "键盘菜单选项自定义", Icons.Outlined.Menu),
        ),
    ),
    HubSection(
        "语音与 AI",
        listOf(
            HubRow("voice", "语音输入", "语音输入、识别服务商与插件", Icons.Outlined.VolumeUp),
            HubRow("ai", "命令面板", "AI 服务商、指令与离线翻译", Icons.Outlined.AutoAwesome),
        ),
    ),
    HubSection(
        "数据与同步",
        listOf(
            HubRow("userdict", "用户词库", "管理用户词库与同步", Icons.Outlined.LibraryBooks),
            HubRow("phrase", "常用语", "常用语及变量、标签、分类管理", Icons.Outlined.TextFields),
            HubRow("clipboard", "剪贴板", "剪贴板监听、历史与规则", Icons.Outlined.ContentPaste),
            HubRow("backup", "备份与恢复", "应用的备份与恢复", Icons.Outlined.CloudUpload),
            HubRow("files", "文件管理", "对文件进行浏览、编辑、删除等操作", Icons.Outlined.Folder),
        ),
    ),
    HubSection(
        "高级与关于",
        listOf(
            HubRow("stats", "输入统计", "查看输入字数、速度与准确率", Icons.Outlined.BarChart),
            HubRow("about", "关于", "版本、外观、日志与许可", Icons.Outlined.Info),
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
    // FAB 扇出态：宿主持有；不跨重建恢复（恢复展开是弹出问题之一），
    // 切页/进子页（ON_STOP）与返回键都先收起。
    var fabExpanded by remember { mutableStateOf(false) }
    var testInputOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(testInputOpen, searchOpen) {
        com.jobeen.ime.ui.theme.prism.PrismDockMemory.overlayOpen =
            testInputOpen || searchOpen
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            com.jobeen.ime.ui.theme.prism.PrismDockMemory.overlayOpen = false
        }
    }
    // 试打底表自带返回关闭（动画后卸载）；这里只收搜索覆盖层。
    androidx.activity.compose.BackHandler(enabled = searchOpen) {
        searchOpen = false
    }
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
            onKeyboard = {
                fabExpanded = false
                testInputOpen = true
            },
            onSearch = {
                fabExpanded = false
                searchOpen = true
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
        if (showFab && !testInputOpen && !searchOpen) {
            PrismFabOverlay(
                expanded = fabExpanded,
                onExpandedChange = { fabExpanded = it },
                deployRunning = deployRunning,
                syncRunning = syncRunning,
                onDeploy = onDeploy,
                onSync = onSync,
            )
        }
        // 搜索覆盖层淡入 300/淡出 150（退出短于进入，EaseOutCubic）；
        // 分类切换保持瞬时，不在此加交叉淡入。
        androidx.compose.animation.AnimatedVisibility(
            visible = searchOpen,
            enter = androidx.compose.animation.fadeIn(animationSpec = tween(300, easing = PrismMotion.EaseOutCubic)),
            exit = androidx.compose.animation.fadeOut(animationSpec = tween(150, easing = PrismMotion.EaseOutCubic)),
        ) {
            SettingsSearchOverlay(
                onOpen = onOpen,
                onClose = { searchOpen = false },
            )
        }
        if (testInputOpen) {
            TestInputOverlay(
                onClose = { testInputOpen = false },
                onOpenSetup = { onOpen("setup_guide") },
            )
        }
    }
}

/**
 * 设置页（底栏设置签），结构照参照源码 MainScreen 设置签：
 * 根页两卡（键盘设置/输入行为/按键音与震动/键盘字体/工具栏/
 * 键盘菜单/符号栏 ＋ 候选与预测），右上横三点进八分类全览，
 * 八分类组内行直达二级页。主页只放仪表盘四段。
 */
@Composable
fun SettingsHubScreen(onOpen: (String) -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = showAll) { showAll = false }
    if (showAll) {
        PrismHubScreen(
            title = "全部分类",
            sections = settingsPageSections(),
            onOpen = onOpen,
            onBack = { showAll = false },
            iconSize = 22.dp,
            dividerInset = 64.dp,
        )
    } else {
        PrismHubScreen(
            title = "设置",
            sections = settingsRootSections(),
            onOpen = onOpen,
            headerAction = {
                com.jobeen.ime.ui.theme.prism.PrismMoreButton(
                    contentDescription = "全部分类",
                    onClick = { showAll = true },
                )
            },
            iconSize = 22.dp,
            dividerInset = 64.dp,
        )
    }
}

/** 设置根页两卡（纯数据）：行序照参照设置签根页，独有行不加。 */
internal fun settingsRootSections(): List<HubSection> = listOf(
    HubSection(
        "",
        listOf(
            HubRow("keyboard", "键盘设置", "候选栏文字，键盘高度等调节", Icons.Outlined.Tune),
            HubRow("keyboard_behavior", "输入行为", "符号成对、自动空格等上屏行为", Icons.Outlined.TextFields),
            HubRow("keyboard_sound", "按键音与震动", "按键音效与触感反馈", Icons.Outlined.VolumeUp),
            HubRow("fonts", "键盘字体", "个性化键盘所使用的字体", Icons.Outlined.TextFormat),
            HubRow("toolbar", "工具栏设置", "自定义皮肤工具栏选项", Icons.Outlined.GridView),
            HubRow("keyboardMenu", "键盘菜单设置", "键盘菜单选项自定义", Icons.Outlined.Menu),
            HubRow("candidates", "候选与预测", "候选内容、窗口显示与纠错", Icons.Outlined.Spellcheck),
            HubRow("skin", "键盘皮肤", "内置主题与深浅模式", Icons.Outlined.Palette),
        ),
    ),
)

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

