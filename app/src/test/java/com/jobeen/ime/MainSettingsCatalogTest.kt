// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.catalogPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 主设置页目录纯逻辑（v3）：目录 21 键与深链键表一致、无幽灵键。
 * 搜索已整个删除（G3）：搜索／行索引／分组／行定位相关的断言随之删除；
 * 页键顺序断言保留（G2：catalogPages() 键＋顺序一字不动）。
 * v3 S3/K3：方案更新页（scheme_update）由方案页菜单接管、
 * 符号栏页（symbol_bar）收进键盘布局页，目录 19 键→17 键。
 * v5：新增 font／sound／network／script 4 键（设计图定稿：
 * 屏1 hub 键盘字体行、屏6 按键音与震动、屏9 网络存储、
 * 屏11 工具 tab 脚本行），目录 17 键→21 键。
 * 2026-12-05：symbolBar 恢复独立页、目录恢复（此前合进键盘设置页
 * 末尾一组的改法被他否掉：不许整页展开，只留一行导航行）。
 */
class MainSettingsCatalogTest {

    @Test
    fun catalogPages_seventeenKeysInOrder() {
        // 21 键：Emoji 设置入口、按键符号页、皮肤脚本页、皮肤编辑器页、
        // LevelDB 页、皮肤库页、脚本页、Wi-Fi 传输页已删；
        // 键盘皮肤页（skin）2026-11-18 恢复（内置选择＋扫码导入）；
        // v5 末尾追加 font／sound／network／script 4 键；
        // symbolBar 2026-12-05 恢复独立页、目录恢复（22 键）；
        // 旧期望随单子改（测试期望与单子相背时按单子改期望）。
        val keys = catalogPages().map { it.key }
        assertEquals(
            listOf(
                "schema", "rime", "candidates", "skin", "keyboard",
                "keyboardMenu", "toolbar", "appearance", "clipboard", "phrase", "ai", "voice", "stats", "userdict",
                "backup", "files", "about",
                "font", "sound", "network", "symbolBar", "script",
            ),
            keys,
        )
    }

    // ── S1：设置目录单源化——目录 17 键与深链键表一致、无幽灵键 ──

    @Test
    fun catalogPageKeys_matchCatalogPages_noGhostKeys() {
        // 深链键表由目录派生：22 键齐全，已删的 scripts／skin_editor
        // 两页不在目录里，也不得出现在键表里；symbolBar 2026-12-05
        // 恢复独立页，回到键表里。
        val keys = catalogPageKeys()
        assertEquals(22, keys.size)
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
        // 深链直配与目录一致：22 个目录键各路由到自身；
        // 幽灵键 scripts／skin_editor 今天点深链也是空跳过，删后仍不导航。
        for (key in catalogPages().map { it.key }) {
            val target = DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/$key",
            )
            assertEquals(key, target?.pageKey)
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
