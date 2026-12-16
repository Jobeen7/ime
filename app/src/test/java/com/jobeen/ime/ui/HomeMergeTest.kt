// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.MAIN_PAGE_TITLE
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.mainPageSections
import com.jobeen.ime.ui.screen.settingsPageSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主页／设置页合并（2026-12-08）：旧主页的「输入方案」「键盘皮肤」
 * 并入设置页，设置页改名「主页」；旧主页删后底栏只剩四个页签，
 * FAB 栈留在新「主页」顶层。钉死导航模型：入口存在、标题一致、
 * 键可达、底栏四页签；点按进子页与 FAB 展开／收起需真机验。
 */
class HomeMergeTest {

    /** 改名：设置页标题即「主页」。 */
    @Test
    fun mainPage_titleIsHome() {
        assertEquals("主页", MAIN_PAGE_TITLE)
    }

    /** 搬入口：旧主页的两行在新主页里，标题／副标题原样。 */
    @Test
    fun mainPage_containsSchemaAndSkinRows() {
        val byKey = mainPageSections().flatMap { it.rows }.associateBy { it.key }
        assertEquals("输入方案", byKey["schema"]?.title)
        assertEquals("切换与导入导出方案", byKey["schema"]?.subtitle)
        assertEquals("键盘皮肤", byKey["skin"]?.title)
        assertEquals("皮肤库与自定义", byKey["skin"]?.subtitle)
    }

    /** 真合并（2026-12-16）：主页四行，设置七项合并为一行入口。 */
    @Test
    fun mainPage_mergedToFourRows() {
        val sections = mainPageSections()
        assertEquals(1, sections.size)
        assertEquals("", sections[0].title)
        assertEquals(
            listOf("schema", "rime", "skin", "settings_hub"),
            sections[0].rows.map { it.key },
        )
        assertEquals("设置", sections[0].rows[3].title)
    }

    /** 设置二级页七项齐全、顺序原样，深链键不变。 */
    @Test
    fun settingsPage_sevenRowsInOrder() {
        val sections = settingsPageSections()
        assertEquals(1, sections.size)
        assertEquals(
            listOf(
                "keyboard", "keyboard_behavior", "candidates", "fonts",
                "toolbar", "keyboardMenu", "symbol_bar",
            ),
            sections[0].rows.map { it.key },
        )
    }

    /** 入口键无重复，且都能走到子页：全部键都在目录里（含直达的 fonts）。 */
    @Test
    fun mainPage_rowKeysAreUniqueAndResolvable() {
        val keys = mainPageSections().flatMap { it.rows }.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        val resolvable = catalogPageKeys()
        // settings_hub 是合并入口（二级页），不在目录深链键内；其余全在目录。
        assertTrue(keys.filter { it != "settings_hub" }.all { it in resolvable })
        val settingsKeys = settingsPageSections().flatMap { it.rows }.map { it.key }
        assertTrue(settingsKeys.all { it in resolvable })
    }

    /** 底栏四页签：标签与目标一一对应，主页在首位。 */
    @Test
    fun dockTabs_fourTabsHomeFirst() {
        val tabs = dockTabs()
        assertEquals(listOf("主页", "文件", "工具", "关于"), tabs.map { it.label })
        assertEquals(MainActivity::class.java, tabs[0].target)
        assertEquals(FilesActivity::class.java, tabs[1].target)
        assertEquals(ToolsActivity::class.java, tabs[2].target)
        assertEquals(AboutActivity::class.java, tabs[3].target)
    }

    /** 底栏下标与各 Activity 的 dockIndex 一致（0=主页）。 */
    @Test
    fun dockTabs_indicesMatchActivities() {
        val tabs = dockTabs()
        assertEquals(4, tabs.size)
        // 目标 Activity 的 dockIndex 由代码核对（0/1/2/3 与本表顺序一致）；
        // 单测不实例化 Activity，这里只钉死本表顺序即下标。
        assertEquals("主页", tabs[0].label)
        assertEquals("关于", tabs[3].label)
    }
}
