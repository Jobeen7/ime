// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.MAIN_PAGE_TITLE
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.settingsPageSections
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主页／设置页合并（2026-12-08）：旧主页的「输入方案」「键盘皮肤」
 * 并入设置页，设置页改名「主页」；旧主页删后底栏只剩四个页签，
 * FAB 栈留在新「主页」顶层。钉死导航模型：入口存在、标题一致、
 * 键可达、底栏四页签；点按进子页与 FAB 展开／收起需真机验。
 *
 * 可达性走结构解析（2026-12-16 核查 D2）：解析 SettingsRoutes
 * 的 when 分支键与目标 Activity，再对 AndroidManifest 登记表
 * 核对——删 settings_hub 路由或 Manifest 登记都会红，不再只查
 * 目录键集并豁免合并入口。
 */
class HomeMergeTest {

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
     * 去块注释与整行注释：注释里的分支不算数。块注释只认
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

    /** SettingsRoutes 分支表：页键 → 目标 Activity 简单名（无 Intent 的分支为 null）。 */
    private fun routeBranches(): Map<String, String?> {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt")
        val branchRegex = Regex("(?m)^\\s*\"([A-Za-z_]+)\" ->")
        val matches = branchRegex.findAll(code).toList()
        assertTrue("SettingsRoutes 无分支", matches.isNotEmpty())
        val branches = LinkedHashMap<String, String?>()
        for ((index, match) in matches.withIndex()) {
            val key = match.groupValues[1]
            assertTrue("路由分支键重复：$key", key !in branches)
            val end = matches.getOrNull(index + 1)?.range?.first ?: code.length
            val segment = code.substring(match.range.first, end)
            branches[key] = Regex("Intent\\(context, (\\w+)::class\\.java\\)")
                .find(segment)?.groupValues?.get(1)
        }
        return branches
    }

    /** 改名：设置页标题即「主页」。 */
    @Test
    fun mainPage_titleIsHome() {
        assertEquals("主页", MAIN_PAGE_TITLE)
    }

    /** 搬入口：旧主页的两行在新主页里，标题／副标题原样。 */
    @Test
    fun mainPage_containsSchemaAndSkinRows() {
        val rows = settingsPageSections().flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
        val byKey = rows.associateBy { it.key }
        assertEquals("输入方案", byKey["schema"]?.title)
        assertEquals("切换与导入导出方案", byKey["schema"]?.subtitle)
        assertEquals("键盘皮肤", byKey["skin"]?.title)
        assertEquals("皮肤库与自定义", byKey["skin"]?.subtitle)
    }

    /** 主页与设置合并：八分类整套，顺序与含项钉死。 */
    @Test
    fun mergedPage_eightCategoriesInOrder() {
        val sections = settingsPageSections()
        assertEquals(
            listOf("输入方案与引擎", "键盘与按键", "候选与学习", "外观与主题",
                "工具栏与菜单", "语音与 AI", "数据与同步", "高级与关于"),
            sections.map { it.title },
        )
        assertEquals(
            listOf("schema", "rime", "scheme_update", "keyboard", "keyboard_behavior",
                "candidates", "skin", "app_appearance", "fonts", "toolbar",
                "keyboardMenu", "symbol_bar", "voice", "ai", "userdict", "phrase",
                "clipboard", "backup", "files", "stats", "about"),
            sections.flatMap { it.rows }.map { it.key },
        )
    }

    /**
     * 入口键无重复且真可达：主页＋设置二级全部键（含 settings_hub，
     * 不豁免）都有 SettingsRoutes 分支，分支目标 Activity 已在
     * Manifest 登记；目录深链键同样全有路由分支。
     */
    @Test
    fun mainPage_rowKeysAreUniqueAndResolvable() {
        val keys = settingsPageSections()
            .flatMap { it.rows }.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        val branches = routeBranches()
        val manifest = source("app/src/main/AndroidManifest.xml")
        val declared = Regex("android:name=\"\\.ui\\.(\\w+)\"")
            .findAll(manifest).map { it.groupValues[1] }.toSet()
        for (key in keys) {
            assertTrue("入口键 $key 无路由分支", key in branches)
            // files 走系统文件浏览／应用内文件页，无单一目标 Activity。
            if (key == "files") continue
            val target = branches[key]
            assertTrue("入口键 $key 分支无目标 Activity", target != null)
            assertTrue("目标 $target 未在 Manifest 登记", target in declared)
        }
        for (key in catalogPageKeys()) {
            assertTrue("目录键 $key 无路由分支", key in branches)
        }
    }

    /** 底栏五页签照实拍：主页/设置/文件/工具/关于。 */
    @Test
    fun dockTabs_fourTabsHomeFirst() {
        val tabs = dockTabs()
        assertEquals(listOf("主页", "设置", "文件", "工具", "关于"), tabs.map { it.label })
        assertEquals(MainActivity::class.java, tabs[0].target)
        assertEquals(SettingsHubActivity::class.java, tabs[1].target)
        assertEquals(FilesActivity::class.java, tabs[2].target)
        assertEquals(ToolsActivity::class.java, tabs[3].target)
        assertEquals(AboutActivity::class.java, tabs[4].target)
    }

    /** 底栏下标与各 Activity 声明的 dockIndex 一致（实读源码值）。 */
    @Test
    fun dockTabs_indicesMatchActivities() {
        val tabs = dockTabs()
        assertEquals(5, tabs.size)
        val activityFiles = listOf(
            "MainActivity", "SettingsHubActivity", "FilesActivity", "ToolsActivity", "AboutActivity",
        )
        for ((index, name) in activityFiles.withIndex()) {
            assertEquals(name, tabs[index].target.simpleName)
            val code = codeOf("app/src/main/java/com/jobeen/ime/ui/$name.kt")
            val declared = Regex("override val dockIndex: Int get\\(\\) = (\\d+)")
                .find(code)?.groupValues?.get(1)?.toInt()
            assertEquals("$name dockIndex", index, declared)
        }
    }
}
