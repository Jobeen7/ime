// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.filePageSections
import com.jobeen.ime.ui.screen.filterSettingsSearch
import com.jobeen.ime.ui.screen.settingsRootSections
import com.jobeen.ime.ui.screen.settingsSearchIndex
import com.jobeen.ime.ui.screen.settingsPageSections
import com.jobeen.ime.ui.screen.toolPageSections
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 文件页、工具页去分组一页一张卡（2026-12-08）；主页 2026-12-16 真合并
 * 为四行一张卡，设置六项进二级页一张卡。钉死：section 数、组标题、
 * 行键与顺序、行标题／副标题原样。卡内行间分隔线由 PrismHubScreen 的
 * 既有口径画（末行不画），这里只钉数据模型；真机卡面需实测。
 */
class HubSingleCardTest {

    /** 合并页：八分类整套，顺序与含项钉死。 */
    @Test
    fun mergedPage_eightCategories() {
        val sections = settingsPageSections()
        assertEquals(
            listOf("输入方案与引擎", "键盘与按键", "候选与学习", "外观与主题",
                "工具栏与菜单", "语音与 AI", "数据与同步", "高级与关于"),
            sections.map { it.title },
        )
        assertEquals(
            listOf("schema", "rime", "scheme_update", "keyboard", "keyboard_behavior",
                "candidates", "skin", "app_appearance", "fonts", "toolbar",
                "keyboardMenu", "voice", "ai", "userdict", "phrase",
                "clipboard", "backup", "files", "about"),
            sections.flatMap { it.rows }.map { it.key },
        )
    }

    /** 主页：各行标题／副标题原样，未因合卡改动。 */
    @Test
    fun mainPage_rowTitlesAndSubtitlesUnchanged() {
        val rows = settingsPageSections().flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        val byKey = rows.associateBy { it.key }
        assertEquals("输入方案", byKey["schema"]?.title)
        assertEquals("切换与导入导出方案", byKey["schema"]?.subtitle)
        assertEquals("键盘设置", byKey["keyboard"]?.title)
        assertEquals("候选栏文字，键盘高度等调节", byKey["keyboard"]?.subtitle)
        assertEquals("键盘字体", byKey["fonts"]?.title)
        assertEquals("个性化键盘所使用的字体", byKey["fonts"]?.subtitle)
        assertEquals("工具栏设置", byKey["toolbar"]?.title)
        assertEquals("自定义皮肤工具栏选项", byKey["toolbar"]?.subtitle)
        assertEquals("键盘皮肤", byKey["skin"]?.title)
        assertEquals("内置主题与深浅模式", byKey["skin"]?.subtitle)
    }

    /** 文件页：两组带标题卡，四行顺序不变。 */
    @Test
    fun filePage_singleSectionFourRowsInOrder() {
        val sections = filePageSections()
        assertEquals(2, sections.size)
        assertEquals("文件与传输", sections[0].title)
        assertEquals("数据管理", sections[1].title)
        assertEquals(
            listOf("files", "scheme_update", "backup", "userdict"),
            sections.flatMap { it.rows }.map { it.key },
        )
    }

    /** 文件页：各行标题／副标题原样，未因合卡改动。 */
    @Test
    fun filePage_rowTitlesAndSubtitlesUnchanged() {
        val rows = filePageSections().flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        val byKey = rows.associateBy { it.key }
        assertEquals("方案更新", byKey["scheme_update"]?.title)
        assertEquals("检查并同步方案更新", byKey["scheme_update"]?.subtitle)
        assertEquals("文件管理", byKey["files"]?.title)
        assertEquals("对文件进行浏览、打开、删除等操作", byKey["files"]?.subtitle)
        assertEquals("备份与恢复", byKey["backup"]?.title)
        assertEquals("应用的备份与恢复", byKey["backup"]?.subtitle)
        assertEquals("用户词库", byKey["userdict"]?.title)
        assertEquals("管理用户词库与同步", byKey["userdict"]?.subtitle)
    }

    /** 工具页：一张卡，六行，末行 AI（MCP 接口）在输入统计下方。 */
    @Test
    fun toolPage_singleSectionSixRowsInOrder() {
        val sections = toolPageSections()
        assertEquals(1, sections.size)
        assertEquals("", sections[0].title)
        assertEquals(
            listOf("phrase", "clipboard", "ai", "voice", "stats", "mcp"),
            sections[0].rows.map { it.key },
        )
    }

    /** 工具页：各行标题／副标题原样，未因合卡改动。 */
    @Test
    fun toolPage_rowTitlesAndSubtitlesUnchanged() {
        val rows = toolPageSections().flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        val byKey = rows.associateBy { it.key }
        assertEquals("常用语", byKey["phrase"]?.title)
        assertEquals("常用语及变量、标签、分类管理", byKey["phrase"]?.subtitle)
        assertEquals("剪贴板", byKey["clipboard"]?.title)
        assertEquals("剪贴板监听、历史与规则", byKey["clipboard"]?.subtitle)
        assertEquals("命令面板", byKey["ai"]?.title)
        assertEquals("AI 服务商、指令与离线翻译", byKey["ai"]?.subtitle)
        assertEquals("语音输入", byKey["voice"]?.title)
        assertEquals("语音输入、识别服务商与插件", byKey["voice"]?.subtitle)
        assertEquals("AI", byKey["mcp"]?.title)
        assertEquals("外部 Agent 接入与权限", byKey["mcp"]?.subtitle)
    }

    /** 四页行键各自无重复，跨页亦无重复（2026-12-16 核查 D2 补设置二级）。 */
    @Test
    fun hubPages_rowKeysAreUnique() {
        val pages = listOf(
            settingsPageSections(),
            filePageSections(), toolPageSections(),
        )
        pages.forEach { sections ->
            val keys = sections.flatMap { it.rows }.map { it.key }
            assertEquals(keys.size, keys.toSet().size)
        }
        // 合并页分类与文件／工具页签入口重复呈现，跨页键可重复。
        val allKeys = pages.flatMap { sections -> sections.flatMap { it.rows } }
            .map { it.key }
        assertEquals(29, allKeys.size)
    }

    /** 分组标题：仅文件两组有标题，主页／设置／工具无标题。 */
    @Test
    fun hubPages_noGroupTitles() {
        val titles = (settingsPageSections() +
            filePageSections() + toolPageSections()).map { it.title }
        assertEquals(
            listOf("输入方案与引擎", "键盘与按键", "候选与学习", "外观与主题",
                "工具栏与菜单", "语音与 AI", "数据与同步", "高级与关于",
                "文件与传输", "数据管理", ""),
            titles,
        )
    }

    /**
     * 空标题的 section 不渲染标题占位（2026-12-08 用户令：合卡后不应再有
     * 分组留白）。读源码断言：PrismHubScreen 里唯一的 section 标题 Text
     * 调用被 `if (section.title.isNotEmpty())` 守卫，空标题时 Text 连同
     * 它的 padding 一起不画；标题非空时原样显示（守卫条件本身即是口径）。
     * （主机无 Robolectric，Compose 布局断言不到，守卫读源码是现有做法。）
     */
    @Test
    fun hubScreen_emptySectionTitleRendersNoTitlePlaceholder() {
        val lines = hubScreenSourceLines()
        assertEquals(1, lines.count { it.contains("text = section.title,") })
        val titleLine = lines.indexOfFirst { it.contains("text = section.title,") }
        val guardLine = lines.subList(0, titleLine)
            .indexOfLast { it.contains("if (section.title.isNotEmpty())") }
        assertTrue("section 标题 Text 未被 isNotEmpty 守卫", guardLine >= 0)
        val between = lines.subList(guardLine + 1, titleLine)
        assertTrue(
            "守卫与标题 Text 之间应只有 Text( 开头一行",
            between.size == 1 && between[0].trimStart().startsWith("Text("),
        )
    }

    /**
     * 一级页骨架数值：内容横 16、spacedBy 4、顶 Spacer 4、底 reserve 104；
     * 一级图标 24、分隔线距卡边 72、文件组间 Spacer 16；
     * 设置二级图标 22、分隔线 64、两卡间 Spacer 12。
     */
    @Test
    fun hubScreen_skeletonMetrics() {
        val hub = hubScreenSourceLines().joinToString("\n")
        assertTrue(hub.contains("padding(horizontal = 16.dp)"))
        assertTrue(hub.contains("Arrangement.spacedBy(4.dp)"))
        assertTrue(hub.contains("Spacer(Modifier.height(4.dp))"))
        assertTrue(hub.contains("padding(bottom = 104.dp)"))
        assertTrue(hub.contains("iconSize: Dp = 24.dp"))
        assertTrue(hub.contains("dividerInset: Dp = 72.dp"))
        assertTrue(hub.contains("sectionGap: Dp = 16.dp"))
        // 设置页分类卡：图标 22dp、分隔 64dp（设置页内，不在主页）。
        val reference = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/HomeDashboard.kt",
        )
        assertTrue(reference.contains("Modifier.size(22.dp)"))
        assertTrue(reference.contains("padding(start = 64.dp)"))
    }

    /** 关于页单卡行序：版本／RIME／外观／许可／日志／导出／重置。 */
    @Test
    fun aboutScreen_rowOrder() {
        val about = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt",
        )
        val markers = listOf(
            "title = \"RIME 版本\"",
            "title = \"主题\"",
            "title = \"使用开源库列表\"",
            "title = stringResource(R.string.app_logs)",
            "title = stringResource(R.string.about_diag_export)",
            "title = stringResource(R.string.about_reset)",
        )
        val positions = markers.map { about.indexOf(it) }
        assertTrue(positions.all { it >= 0 })
        assertEquals(positions.sorted(), positions)
    }

    /** 设置根页一张卡：候选与预测并入主卡，不单独成卡。 */
    @Test
    fun settingsRoot_singleCardWithCandidates() {
        val sections = settingsRootSections()
        assertEquals(1, sections.size)
        assertTrue(sections[0].rows.any { it.key == "candidates" })
        // 键盘皮肤入口须在设置根页可见（曾只剩八分类全览里）
        assertEquals("rime", sections[0].rows.last().key)
        assertEquals(9, sections[0].rows.size)
    }

    /** 设置搜索：按标题/副标题/分类过滤，空查询无结果。 */
    @Test
    fun settingsSearch_filter() {
        val index = settingsSearchIndex()
        assertTrue(filterSettingsSearch(index, "").isEmpty())
        assertTrue(filterSettingsSearch(index, "候选").any { it.key == "candidates" })
        assertTrue(filterSettingsSearch(index, "语音与 AI").any { it.key == "voice" })
    }

    /** 关于页：无「应用信息」行、无「随应用内置」，RIME 版本为编译期常量，
     * 打开关于页不触碰 native（.48 点关于即崩，native 查询整段移除）。 */
    @Test
    fun aboutScreen_noPlaceholderVersion() {
        val about = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt",
        )
        assertTrue(!about.contains("随应用内置"))
        assertTrue(!about.contains("title = \"应用信息\""))
        assertTrue(about.contains("BuildConfig.RIME_VERSION"))
        assertTrue(!about.contains("getVersion()"))
    }

    /** 键盘皮肤页：无顶部双卡，只留皮肤卡网格。 */
    @Test
    fun skinScreen_noTopDoubleCards() {
        val skin = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/BuiltinThemeScreen.kt",
        )
        assertTrue(!skin.contains("浏览皮肤、图标主题与主题样式"))
        assertTrue(!skin.contains("顶部双卡"))
    }

    private fun sourceText(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir"))
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        fail("找不到源码：$relative")
        error("unreachable")
    }

    private fun hubScreenSourceLines(): List<String> {
        var dir: File? = File(System.getProperty("user.dir"))
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(
                current,
                "app/src/main/java/com/jobeen/ime/ui/screen/PrismHubScreen.kt",
            )
            if (candidate.isFile) {
                return candidate.readLines()
                    .filterNot { it.trimStart().startsWith("//") }
            }
            dir = current.parentFile
        }
        fail("找不到 PrismHubScreen.kt（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }
}
