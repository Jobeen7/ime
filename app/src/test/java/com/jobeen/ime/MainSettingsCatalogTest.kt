// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.catalogPages
import com.jobeen.ime.ui.screen.catalogRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 主设置目录纯逻辑：目录键、静态行、深链键表一致，无幽灵键。 */
class MainSettingsCatalogTest {

    @Test
    fun catalogPages_twentyKeysInOrder() {
        // 20 键：Emoji 设置入口、按键符号页、皮肤脚本页、皮肤编辑器页、
        // LevelDB 页、皮肤库页、脚本页、Wi-Fi 传输页已删；
        // 键盘皮肤页（skin）2026-11-18 恢复（内置选择＋扫码导入）；
        // 外观页中间层 2026-12-08 删：appearance 登记删，改登
        // fonts 与 app_appearance 两个直达入口；
        // 旧期望随单子改（测试期望与单子相背时按单子改期望）。
        val keys = catalogPages().map { it.key }
        assertEquals(
            listOf(
                "schema", "rime", "skin", "keyboard", "keyboard_behavior", "candidates",
                "fonts", "toolbar", "keyboardMenu", "symbol_bar",
                "files", "scheme_update", "userdict", "backup",
                "phrase", "clipboard", "ai", "voice", "stats", "app_appearance",
            ),
            keys,
        )
    }

    @Test
    fun catalogRows_toolbarRows_areStableOnly() {
        // S2：工具栏页补静态行——首行标题是当前工具栏名（动态），
        // 不进索引；只索引主页 4 个标题稳定的行。
        val rows = catalogRows().filter { it.pageKey == "toolbar" }
        assertEquals(
            listOf(
                R.string.toolbar_edit_buttons,
                R.string.toolbar_hide_toolbar,
                R.string.toolbar_custom_toolbars,
                R.string.toolbar_new_toolbar,
            ),
            rows.map { it.titleRes },
        )
    }

    @Test
    fun catalogRows_newS2Pages_rowCounts() {
        // S2 补覆盖的 8 页：每页行数钉死，漏补／多补都报出来。
        val rows = catalogRows()
        assertEquals(5, rows.count { it.pageKey == "scheme_update" })
        assertEquals(7, rows.count { it.pageKey == "rime" })
        assertEquals(1, rows.count { it.pageKey == "keyboardMenu" })
        assertEquals(4, rows.count { it.pageKey == "toolbar" })
        assertEquals(1, rows.count { it.pageKey == "symbol_bar" })
        assertEquals(3, rows.count { it.pageKey == "phrase" })
        // ai 页：2026-12-01 他令删系统提示词／用户提示词两组，行数 4→2；
        // 2026-12-07 加军师记忆锚点，行数 2→3。
        assertEquals(3, rows.count { it.pageKey == "ai" })
        assertEquals(2, rows.count { it.pageKey == "backup" })
    }

    @Test
    fun catalogRows_pageLevelOnlyPages_haveNoRows() {
        // S2 仍只出页结果：方案管理（非脚手架）、皮肤页、统计页
        // （非脚手架）、方案文件（无页可定）不进静态行索引。
        val rows = catalogRows()
        for (key in listOf("schema", "skin", "stats", "files")) {
            assertTrue("页 $key 应只出页结果", rows.none { it.pageKey == key })
        }
    }

    @Test
    fun realCatalog_appAppearanceRow_focusToCategoryRow() {
        // 外观页中间层 2026-12-08 删：应用外观行改挂 app_appearance 键；
        // 视频背景行、全局样式 14 行、皮肤行均已删；应用外观行本身
        // 就在主页层，对焦默认行标题即分类行标题，不设显式对焦。
        val rows = catalogRows().filter { it.pageKey == "app_appearance" }
        assertEquals(1, rows.size)
        val app = rows.single { it.titleRes == R.string.app_appearance }
        assertEquals(null, app.focusTitleRes)
    }

    // ── U-M3：语音行定位标题须是页内真实渲染的行 ──

    @Test
    fun realCatalog_voiceModelRow_focusesRenderedLocalModelRow() {
        // “识别模型”在语音页不存在（模型行标题是“本地语音模型”），
        // 旧值永不到达、3 秒超时后静默放弃；搜索结果标题仍为行标题本身。
        val row = catalogRows().single { it.titleRes == R.string.voice_recognition_model }
        assertEquals("voice", row.pageKey)
        assertEquals(R.string.voice_local_model, row.focusTitleRes)
    }

    // ── S1：设置目录单源化——目录 20 键与深链键表一致、无幽灵键 ──

    @Test
    fun catalogPageKeys_matchCatalogPages_noGhostKeys() {
        // 深链键表由目录派生：20 键齐全（about 已并入底栏，不再是主页页键），已删的 scripts／skin_editor
        // 两页不在目录里，也不得出现在键表里。
        val keys = catalogPageKeys()
        assertEquals(20, keys.size)
        assertEquals(catalogPages().map { it.key }.toSet(), keys)
        assertFalse(keys.contains("scripts"))
        assertFalse(keys.contains("skin_editor"))
    }

    @Test
    fun catalogPages_navKey_isAlwaysACatalogKey() {
        // 导航目标（route 为空即 key 本身）须落在目录键内，
        // 否则主页点按／深链分发找不到目标页。
        val keys = catalogPageKeys()
        for (page in catalogPages()) {
            assertTrue("navKey ${page.navKey} 不在目录内", keys.contains(page.navKey))
        }
    }

    @Test
    fun deepLinkRoutes_everyCatalogKeyToItself_noGhostRoutes() {
        // 深链直配与目录一致：非敏感目录键各路由到自身；敏感页
        // （剪贴板／常用语／备份／文件／用户词库／AI）深链禁达
        // （安全审计 F-41a9932cc1）；幽灵键 scripts／skin_editor
        // 今天点深链也是空跳过，删后仍不导航。
        val sensitive = setOf("clipboard", "phrase", "backup", "files", "userdict", "ai")
        for (key in catalogPages().map { it.key }) {
            val target = DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/$key",
            )
            if (key in sensitive) {
                assertNull(key, target)
            } else {
                assertEquals(key, target?.pageKey)
            }
        }
        assertNull(
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/scripts",
            ),
        )
        assertNull(
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/skin_editor",
            ),
        )
    }

}
