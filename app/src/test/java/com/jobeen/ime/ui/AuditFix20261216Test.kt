// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.filePageSections
import com.jobeen.ime.ui.screen.mainPageSections
import com.jobeen.ime.ui.screen.settingsPageSections
import com.jobeen.ime.ui.screen.toolPageSections
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-16 全面核查清单补修守卫：A2/A3/A4/A5、B9/B10/B11、
 * D 行名统一、E 直达转场置零、C14 insets 重查。
 *
 * 主机无 Robolectric，Compose／Activity 行为测不到；守卫改
 * 结构解析（2026-12-16 核查 D1）：先去注释，再按分支／函数体
 * 提取断言配对、顺序与唯一性——标题写进注释、行挪错分支、
 * 种类 extra 配错、重复加行都会红，不再是全文 contains。
 * 能走纯函数的（深链解析、HubRow 数据）一律走行为断言。
 */
class AuditFix20261216Test {

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        error("找不到源码：$relative")
    }

    /**
     * 去块注释与整行注释：注释里的标记不算数。块注释只认
     * 行首的块注释开头（字符串里的同形序列不是注释开头）。
     */
    private fun codeOf(relative: String): String {
        val kept = mutableListOf<String>()
        var inBlockComment = false
        for (line in source(relative).lines()) {
            val trimmed = line.trimStart()
            when {
                inBlockComment -> if (trimmed.contains("*/")) inBlockComment = false
                trimmed.startsWith("/*") -> {
                    if (!trimmed.contains("*/")) inBlockComment = true
                }
                trimmed.startsWith("//") -> Unit
                else -> kept += line
            }
        }
        return kept.joinToString("\n")
    }

    /** 从 [marker] 后第一个 `{` 起按花括号配平提取块体（含外层括号）。 */
    private fun blockAfter(code: String, marker: String): String {
        val markerAt = code.indexOf(marker)
        assertTrue("找不到标记：$marker", markerAt >= 0)
        val open = code.indexOf('{', markerAt)
        assertTrue("标记后无块体：$marker", open >= 0)
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return code.substring(open, i + 1)
                }
            }
        }
        error("块体不配平：$marker")
    }

    private fun occurrences(code: String, needle: String): Int =
        code.split(needle).size - 1

    /** A2：中文九键与数字键盘符号并列在输入行为分支，种类配对、顺序、唯一。 */
    @Test
    fun behaviorPage_bothSymbolBarRows() {
        val code = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt",
        )
        // 全文件各出现一次：重复加行或别处再挂一份都红。
        assertEquals(1, occurrences(code, "R.string.symbol_bar_number_title"))
        assertEquals(1, occurrences(code, "R.string.symbol_bar_t9_title"))
        val branch = blockAfter(code, "KeyboardCategory.BEHAVIOR ->")
        val numberAt = branch.indexOf("R.string.symbol_bar_number_title")
        val t9At = branch.indexOf("R.string.symbol_bar_t9_title")
        assertTrue("数字键盘符号行不在 BEHAVIOR 分支", numberAt >= 0)
        assertTrue("中文九键符号行不在 BEHAVIOR 分支", t9At >= 0)
        assertTrue("顺序须数字键盘在前、中文九键在后", numberAt < t9At)
        // 每行标题与种类 extra 同属一行双行卡块，配错种类红。
        val rows = branch.split("HcTwoLineRowCard(").drop(1)
        val numberRow = rows.single { it.contains("symbol_bar_number_title") }
        assertTrue(numberRow.contains("SymbolBarKind.NUMBER.name"))
        assertFalse(numberRow.contains("SymbolBarKind.T9"))
        val t9Row = rows.single { it.contains("symbol_bar_t9_title") }
        assertTrue(t9Row.contains("SymbolBarKind.T9.name"))
        assertFalse(t9Row.contains("SymbolBarKind.NUMBER"))
        // 设置二级页不重复挂 symbol_bar 行。
        assertFalse(settingsPageSections().flatMap { it.rows }.any { it.key == "symbol_bar" })
    }

    /** A3：键盘面板关于分支直达 AboutActivity，不绕深链。 */
    @Test
    fun panelAbout_directToAboutActivity() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/input/PanelActionListener.kt")
        val branchStart = code.indexOf("PanelAction.About ->")
        assertTrue(branchStart >= 0)
        val branchEnd = code.indexOf("else ->", branchStart)
        val branch = code.substring(branchStart, if (branchEnd > 0) branchEnd else code.length)
        assertTrue(branch.contains("Intent(service, com.jobeen.ime.ui.AboutActivity::class.java)"))
        assertFalse(branch.contains("jime://"))
        assertTrue(branch.contains("FLAG_ACTIVITY_CLEAR_TOP"))
        assertTrue(branch.contains("FLAG_ACTIVITY_SINGLE_TOP"))
    }

    /** A4：振动快捷分支内 Intent 目标与触感分类 extra 配对。 */
    @Test
    fun vibrationShortcut_carriesHapticsCategory() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/input/KeyActionListener.kt")
        val branch = blockAfter(code, "PanelShortcutTarget.VIBRATION_SETTINGS ->")
        assertTrue(
            branch.contains("com.jobeen.ime.ui.KeyboardSettingsActivity::class.java"),
        )
        assertTrue(
            Regex(
                "putExtra\\(\\s*com\\.jobeen\\.ime\\.ui\\.KeyboardSettingsActivity" +
                    "\\.EXTRA_CATEGORY,\\s*\"HAPTICS\",?\\s*\\)",
            ).containsMatchIn(branch),
        )
    }

    /** A5：settings／settings_hub 深链行为可达，且路由分支非空操作。 */
    @Test
    fun settingsDeepLink_reachable() {
        assertEquals(
            "settings_hub",
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/settings_hub",
            )?.pageKey,
        )
        assertEquals(
            "settings",
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/settings",
            )?.pageKey,
        )
        // 路由表里两键各有真分支（目标 Activity），不是 Unit 空操作。
        val routes = codeOf("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt")
        for (key in listOf("settings_hub", "settings")) {
            val branchAt = routes.indexOf("\"$key\" ->")
            assertTrue("路由缺 $key 分支", branchAt >= 0)
            val branch = routes.substring(branchAt, minOf(branchAt + 300, routes.length))
            assertTrue(
                "$key 分支须起设置二级页",
                branch.contains("SettingsHubActivity::class.java") &&
                    (branch.contains("startActivity") || branch.contains("start(context,")),
            )
            assertFalse("$key 分支不得为空操作", branch.contains("-> Unit"))
        }
    }

    /** B9/B10/B11：三页系统返回分层（handler 体内断言）。 */
    @Test
    fun systemBack_layered() {
        val schema = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/SchemaSettingsScreen.kt",
        )
        assertTrue(schema.contains("BackHandler { handleBack() }"))
        val handleBack = blockAfter(schema, "fun handleBack()")
        // 导入／切目录中吞返回须是函数首个守卫，先于一切分层退出。
        val guardAt = handleBack.indexOf("if (importBusy || dirSwitching) return")
        assertTrue(guardAt >= 0)
        assertTrue(guardAt < handleBack.indexOf("when {"))
        assertTrue(handleBack.contains("else ->"))
        val phrase = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PhraseSettingsScreen.kt",
        )
        val phraseBack = blockAfter(phrase, "BackHandler(enabled = editing != null || creating)")
        assertTrue(phraseBack.contains("editing = null"))
        assertTrue(phraseBack.contains("creating = false"))
        val license = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/LicenseScreen.kt",
        )
        val licenseBack = blockAfter(license, "BackHandler {")
        assertTrue(licenseBack.contains("if (selected != null) selected = null else onBack()"))
    }

    /** D：四页 19 行标题全量钉死（顺序即呈现序），键无重复。 */
    @Test
    fun rowTitles_matchLandingTitles() {
        val pages = listOf(
            mainPageSections(), settingsPageSections(),
            filePageSections(), toolPageSections(),
        )
        val rows = pages.flatMap { sections -> sections.flatMap { it.rows } }
        assertEquals(19, rows.size)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        assertEquals(
            listOf(
                "输入方案", "RIME", "键盘皮肤", "设置",
                "键盘设置", "输入行为", "键盘字体", "工具栏设置", "键盘菜单设置", "候选与预测",
                "文件管理", "方案更新", "备份与恢复", "用户词库",
                "常用语", "剪贴板", "命令面板", "语音输入", "输入统计",
            ),
            rows.map { it.title },
        )
        // 落页标题字符串按名解析比对，不查子串位置。
        val strings = Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(source("app/src/main/res/values/strings.xml"))
            .associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals("关于", strings["about_us"])
        assertEquals("键盘字体", strings["keyboard_fonts_title"])
        assertEquals("外观与主题", strings["appearance_theme_title"])
    }

    /** E：基类 startActivity／onNewIntent 体内收口转场与 Intent 更新。 */
    @Test
    fun directNavigation_noSystemTransition() {
        val activity = codeOf("app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt")
        val start = blockAfter(activity, "override fun startActivity(intent: Intent) {")
        assertTrue(start.contains("super.startActivity(intent)"))
        assertTrue(
            start.indexOf("super.startActivity") <
                start.indexOf("overridePendingTransition(0, 0)"),
        )
        val startWithOptions =
            blockAfter(activity, "override fun startActivity(intent: Intent, options: Bundle?) {")
        assertTrue(startWithOptions.contains("overridePendingTransition(0, 0)"))
        val onNewIntent = blockAfter(activity, "override fun onNewIntent(intent: Intent) {")
        assertTrue(onNewIntent.contains("super.onNewIntent(intent)"))
        assertTrue(onNewIntent.contains("setIntent(intent)"))
    }

    /** C14：面板顶边变化的 if 块内先记新值再请重查；服务函数体真请求布局。 */
    @Test
    fun panelTopChange_requestsInsetsRecompute() {
        val view = codeOf(
            "app/src/main/java/com/jobeen/ime/input/keyboard/window/KeyboardWindowView.kt",
        )
        val changed = blockAfter(view, "if (newPanelTopPx != lastNotifiedPanelTopPx)")
        assertTrue(changed.contains("lastNotifiedPanelTopPx = newPanelTopPx"))
        assertTrue(changed.contains("requestInsetsRecompute()"))
        assertTrue(
            changed.indexOf("lastNotifiedPanelTopPx =") <
                changed.indexOf("requestInsetsRecompute()"),
        )
        val service = codeOf("app/src/main/java/com/jobeen/ime/input/ImeInputMethodService.kt")
        val recompute = blockAfter(service, "fun requestInsetsRecompute()")
        assertTrue(recompute.contains("decorView?.requestLayout()"))
    }
}
