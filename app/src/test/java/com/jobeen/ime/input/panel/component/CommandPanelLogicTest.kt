// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.component

import com.jobeen.ime.data.ai.AiStreamEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 命令面板纯逻辑单测：输入取数口径（选中优先）／流错误文案口径
 * （与设置页同款）／空白结果不回填／回填先删光标前原文口径
 * （无选区且光标前是刚跑的原文时删原文再放结果）。
 */
class CommandPanelLogicTest {

    @Test
    fun resolveInputPrefersSelectedText() {
        assertEquals("选中", CommandPanelView.resolveInput("选中", "剪贴板"))
        assertEquals("剪贴板", CommandPanelView.resolveInput("", "剪贴板"))
        assertEquals("剪贴板", CommandPanelView.resolveInput("   ", "剪贴板"))
        assertEquals("", CommandPanelView.resolveInput("", ""))
    }

    @Test
    fun resolveErrorTextMatchesSettingsPage() {
        // messageRes 优先
        assertEquals(
            "res:123",
            CommandPanelView.resolveErrorText(
                AiStreamEvent.Error(message = "m", code = "network", messageRes = 123),
                "缺 token",
            ) { "res:$it" },
        )
        // missing_token 用缺 token 文案
        assertEquals(
            "缺 token",
            CommandPanelView.resolveErrorText(
                AiStreamEvent.Error(message = "", code = "missing_token"),
                "缺 token",
            ) { "res:$it" },
        )
        // 其余用事件自带 message
        assertEquals(
            "断网了",
            CommandPanelView.resolveErrorText(
                AiStreamEvent.Error(message = "断网了", code = "network"),
                "缺 token",
            ) { "res:$it" },
        )
    }

    @Test
    fun shouldCommitOnlyNonBlankResult() {
        assertTrue(CommandPanelView.shouldCommit("润色后"))
        assertFalse(CommandPanelView.shouldCommit(""))
        assertFalse(CommandPanelView.shouldCommit("   "))
    }

    @Test
    fun shouldReplaceSourceBeforeCursor_onlyWhenNoSelectionAndBeforeMatches() {
        // 光标前是原文、无选区 → 删原文再放结果
        assertTrue(CommandPanelView.shouldReplaceSourceBeforeCursor("", "原文", "原文"))
        assertTrue(CommandPanelView.shouldReplaceSourceBeforeCursor(null, "原文", "原文"))
        // 光标前不是原文 → 直接插入
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", "别的文字", "原文"))
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", null, "原文"))
        // 光标前只有原文的一部分 → 直接插入（删一半比不删更糟）
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", "原", "原文"))
        // 有选区 → 提交替换选区，不删
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("原文", "原文", "原文"))
        // 原文为空 → 不删
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", "", ""))
    }

    @Test
    fun shouldReplaceSourceBeforeCursor_matchesIgnoringEdgeWhitespace() {
        // 光标前只差尾部换行 → 判替换
        assertTrue(CommandPanelView.shouldReplaceSourceBeforeCursor("", "原文\n", "原文"))
        assertTrue(CommandPanelView.shouldReplaceSourceBeforeCursor("", "原文", "原文\n"))
        // 只差空白但内容不同 → 直接插入
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", "别的文字\n", "原文"))
        // 光标前只有原文的一部分（即使去空白后仍是部分）→ 直接插入
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", "原\n", "原文"))
        // 光标前读不到 → 直接插入
        assertFalse(CommandPanelView.shouldReplaceSourceBeforeCursor("", null, "原文\n"))
    }

    /** 等待态计时（松烟式）：m:ss 格式，3 秒后才显示已过时间。 */
    @Test
    fun elapsedFormatAndThreshold() {
        assertEquals("0:00", CommandPanelView.formatElapsed(0))
        assertEquals("0:03", CommandPanelView.formatElapsed(3))
        assertEquals("0:59", CommandPanelView.formatElapsed(59))
        assertEquals("1:00", CommandPanelView.formatElapsed(60))
        assertEquals("1:05", CommandPanelView.formatElapsed(65))
        assertEquals("10:08", CommandPanelView.formatElapsed(608))
        assertFalse(CommandPanelView.shouldShowElapsed(0))
        assertFalse(CommandPanelView.shouldShowElapsed(2))
        assertTrue(CommandPanelView.shouldShowElapsed(3))
        assertTrue(CommandPanelView.shouldShowElapsed(60))
        assertEquals(3L, CommandPanelView.ELAPSED_SHOWN_AFTER_SECONDS)
    }

    /** 首字耗时格式：秒、一位小数。 */
    @Test
    fun firstTokenFormat() {
        assertEquals("0.0s", CommandPanelView.formatFirstToken(0))
        assertEquals("0.4s", CommandPanelView.formatFirstToken(400))
        assertEquals("2.3s", CommandPanelView.formatFirstToken(2300))
        assertEquals("12.0s", CommandPanelView.formatFirstToken(12000))
    }
}
