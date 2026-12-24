// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.filePageSections
import com.jobeen.ime.ui.screen.mainPageSections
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

    /** 主页：真合并四行一张卡；设置二级页六行两卡。 */
    @Test
    fun mainPage_mergedFourRowsSettingsSixRows() {
        val sections = mainPageSections()
        assertEquals(1, sections.size)
        assertEquals("", sections[0].title)
        assertEquals(
            listOf("schema", "rime", "skin", "settings_hub"),
            sections[0].rows.map { it.key },
        )
        val settings = settingsPageSections()
        assertEquals(2, settings.size)
        assertEquals("", settings[0].title)
        assertEquals(
            listOf("keyboard", "keyboard_behavior", "fonts", "toolbar", "keyboardMenu"),
            settings[0].rows.map { it.key },
        )
        assertEquals(listOf("candidates"), settings[1].rows.map { it.key })
    }

    /** 主页：各行标题／副标题原样，未因合卡改动。 */
    @Test
    fun mainPage_rowTitlesAndSubtitlesUnchanged() {
        val rows = (mainPageSections() + settingsPageSections()).flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        val byKey = rows.associateBy { it.key }
        assertEquals("输入方案", byKey["schema"]?.title)
        assertEquals("切换与导入导出方案", byKey["schema"]?.subtitle)
        assertEquals("键盘设置", byKey["keyboard"]?.title)
        assertEquals("候选栏与按键布局调整", byKey["keyboard"]?.subtitle)
        assertEquals("键盘字体", byKey["fonts"]?.title)
        assertEquals("个性化键盘所使用的字体", byKey["fonts"]?.subtitle)
        assertEquals("工具栏", byKey["toolbar"]?.title)
        assertEquals("工具栏按钮与排列顺序", byKey["toolbar"]?.subtitle)
        assertEquals("键盘皮肤", byKey["skin"]?.title)
        assertEquals("皮肤库与自定义", byKey["skin"]?.subtitle)
    }

    /** 文件页：两组带标题卡，四行顺序不变。 */
    @Test
    fun filePage_singleSectionFourRowsInOrder() {
        val sections = filePageSections()
        assertEquals(2, sections.size)
        assertEquals("文件与传输", sections[0].title)
        assertEquals("数据管理", sections[1].title)
        assertEquals(
            listOf("files", "scheme_update", "userdict", "backup"),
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
        assertEquals("应用文件", byKey["files"]?.title)
        assertEquals("浏览应用数据目录", byKey["files"]?.subtitle)
        assertEquals("备份与还原", byKey["backup"]?.title)
        assertEquals("导出与还原全部设置", byKey["backup"]?.subtitle)
        assertEquals("用户词库", byKey["userdict"]?.title)
        assertEquals("管理自造词与同步", byKey["userdict"]?.subtitle)
    }

    /** 工具页：一张卡，五行，分类重排后顺序。 */
    @Test
    fun toolPage_singleSectionFiveRowsInOrder() {
        val sections = toolPageSections()
        assertEquals(1, sections.size)
        assertEquals("", sections[0].title)
        assertEquals(
            listOf("phrase", "clipboard", "ai", "voice", "stats"),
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
        assertEquals("快捷短语与分组", byKey["phrase"]?.subtitle)
        assertEquals("剪切板", byKey["clipboard"]?.title)
        assertEquals("历史记录与固定项", byKey["clipboard"]?.subtitle)
        assertEquals("输入统计", byKey["stats"]?.title)
        assertEquals("速度字数与热力图", byKey["stats"]?.subtitle)
        assertEquals("命令面板", byKey["ai"]?.title)
        assertEquals("模型与接口配置", byKey["ai"]?.subtitle)
        assertEquals("语音输入", byKey["voice"]?.title)
        assertEquals("语音引擎与权限设置", byKey["voice"]?.subtitle)
    }

    /** 四页行键各自无重复，跨页亦无重复（2026-12-16 核查 D2 补设置二级）。 */
    @Test
    fun hubPages_rowKeysAreUnique() {
        val pages = listOf(
            mainPageSections(), settingsPageSections(),
            filePageSections(), toolPageSections(),
        )
        pages.forEach { sections ->
            val keys = sections.flatMap { it.rows }.map { it.key }
            assertEquals(keys.size, keys.toSet().size)
        }
        val allKeys = pages.flatMap { sections -> sections.flatMap { it.rows } }
            .map { it.key }
        assertEquals(19, allKeys.size)
        assertEquals(allKeys.size, allKeys.toSet().size)
    }

    /** 分组标题：仅文件两组有标题，主页／设置／工具无标题。 */
    @Test
    fun hubPages_noGroupTitles() {
        val titles = (mainPageSections() + settingsPageSections() +
            filePageSections() + toolPageSections()).map { it.title }
        assertEquals(listOf("", "", "", "文件与传输", "数据管理", ""), titles)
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
        val reference = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/ReferencePages.kt",
        )
        assertTrue(reference.contains("iconSize = 22.dp"))
        assertTrue(reference.contains("dividerInset = 64.dp"))
        assertTrue(reference.contains("sectionGap = 12.dp"))
    }

    /** 关于页单卡行序：版本／RIME／外观／许可／日志／诊断／导出／重置。 */
    @Test
    fun aboutScreen_rowOrder() {
        val about = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt",
        )
        val markers = listOf(
            "title = \"应用信息\"",
            "title = \"RIME 版本\"",
            "title = \"外观与主题\"",
            "title = stringResource(R.string.open_source_licenses)",
            "title = stringResource(R.string.app_logs)",
            "title = stringResource(R.string.about_diag_mode)",
            "title = stringResource(R.string.about_diag_export)",
            "title = stringResource(R.string.about_reset)",
        )
        val positions = markers.map { about.indexOf(it) }
        assertTrue(positions.all { it >= 0 })
        assertEquals(positions.sorted(), positions)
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
