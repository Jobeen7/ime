// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.catalogRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 设置目录纯逻辑（2026-12-16 核查 C2 瘦身后）：只剩深链键集
 * 与候选页焦点行。旧目录页登记与 78 行非候选静态行生产零读，
 * 已删，不再钉死计数保残留（核查 D4）。
 */
class MainSettingsCatalogTest {

    @Test
    fun catalogPageKeys_twentyTwoKeysNoGhostKeys() {
        // 22 键（含主页「设置」行 settings_hub 与 keyboard_sound 直达键）：已删的 scripts／skin_editor／appearance 中间页
        // 不在键集里，深链不得指向不存在的页。
        assertEquals(
            setOf(
                "schema", "rime", "skin", "settings_hub",
                "keyboard", "keyboard_behavior", "keyboard_sound", "candidates",
                "fonts", "toolbar", "keyboardMenu", "symbol_bar",
                "files", "scheme_update", "userdict", "backup",
                "phrase", "clipboard", "ai", "voice", "stats", "app_appearance",
            ),
            catalogPageKeys(),
        )
        assertFalse(catalogPageKeys().contains("scripts"))
        assertFalse(catalogPageKeys().contains("skin_editor"))
        assertFalse(catalogPageKeys().contains("appearance"))
    }

    @Test
    fun catalogRows_candidateRows_matchRenderedRowsInOrder() {
        // 候选页实际渲染 18 行全登记（内容组 4＋窗口组 14，计算器行已删），顺序即渲染序；
        // 未登记行焦点定位不到（2026-12-16 核查：8 行缺登）。
        val rows = catalogRows().filter { it.pageKey == "candidates" }
        assertEquals(
            listOf(
                R.string.model_prediction_enable,
                R.string.model_rerank_enable,
                R.string.email_suffix_enable,
                R.string.rare_characters_enable,
                R.string.candidate_show_index,
                R.string.candidate_show_comment,
                R.string.candidate_inline_input_mode,
                R.string.candidate_border,
                R.string.candidate_line_limit,
                R.string.candidate_max_lines,
                R.string.candidate_spacing,
                R.string.candidate_scale,
                R.string.candidate_fill_mode,
                R.string.candidate_auto_shrink,
                R.string.candidate_full_display,
                R.string.candidate_inline_suggestion,
                R.string.candidate_swipe_paging,
                R.string.candidate_manual_paging_button,
            ),
            rows.map { it.titleRes },
        )
        assertEquals(
            List(4) { R.string.candidate_content } + List(14) { R.string.candidate_window },
            rows.map { it.sectionRes },
        )
    }

    @Test
    fun catalogRows_onlyCandidateFocusRows() {
        // 焦点行只剩候选页：其余页的行索引生产零读，已删净；
        // 再往目录加非候选行，先证明有生产消费者。
        val rows = catalogRows()
        assertEquals(18, rows.size)
        assertEquals(setOf("candidates"), rows.map { it.pageKey }.toSet())
        assertEquals(rows.size, rows.map { it.titleRes }.toSet().size)
    }

    @Test
    fun deepLinkRoutes_everyCatalogKeyToItself_noGhostRoutes() {
        // 深链直配与键集一致：非敏感键各路由到自身；敏感页
        // （剪贴板／常用语／备份／文件／用户词库／AI／语音／统计）深链禁达
        // （安全审计 F-41a9932cc1）；幽灵键 scripts／skin_editor
        // 不导航。
        val sensitive = setOf("clipboard", "phrase", "backup", "files", "userdict", "ai", "voice", "stats")
        for (key in catalogPageKeys()) {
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
