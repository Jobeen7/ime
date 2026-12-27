// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin

import com.jobeen.ime.skin.library.BuiltinPreviewLayout
import com.jobeen.ime.skin.library.builtinPreviewRows
import com.jobeen.ime.skin.library.previewLayoutForName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 我的键盘预览：跨行键后续行占位，列网格对齐不左移。 */
class PreviewSpanAlignTest {

    @Test
    fun t9_rowsShareColumnGrid() {
        val rows = builtinPreviewRows(BuiltinPreviewLayout.T9, "万象九键")!!
        assertEquals(4, rows.size)
        // 四行同为 5 列（侧栏/回车跨行占位）。
        assertEquals(listOf(5, 5, 5, 5), rows.map { it.size })
        // 第二行首列是侧栏占位，GHI 在第二列与首行分词同列。
        assertEquals("GHI", rows[1][1].label)
        assertEquals("PQRS", rows[2][1].label)
        // 图标键有字形标签，不留空白。
        assertEquals("⌫", rows[0][4].label)
        assertEquals("⏎", rows[2][4].label)
        // 回车整格跨两行、后续行只占位不画（不拆两格）。
        assertEquals(2, rows[2][4].rowSpan)
        assertTrue(rows[3][4].placeholder)
        assertEquals("", rows[3][4].label)
        // 左栏整格跨三行、竖排符号不是全逗号。
        assertEquals(3, rows[0][0].rowSpan)
        assertEquals("，\n。\n？\n！", rows[0][0].label)
        assertTrue(rows[1][0].placeholder && rows[2][0].placeholder)
        // 九宫格数字副标在下、句号键 !?# 在上、空格显方案名。
        assertEquals("2", rows[0][2].subLabel)
        assertTrue(!rows[0][2].subAbove)
        assertEquals("。", rows[3][1].label)
        assertEquals("!?#", rows[3][1].subLabel)
        assertTrue(rows[3][1].subAbove)
        assertTrue(rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 1.0) < 0.01 })
        assertEquals("万象九键", rows[3][2].label)
    }

    @Test
    fun previewLayoutForName_mapsSchemeLayout() {
        assertEquals(BuiltinPreviewLayout.T9, previewLayoutForName("T9"))
        assertEquals(BuiltinPreviewLayout.T9, previewLayoutForName(null))
        // 方案未写 layout = 全键盘，不是九宫格。
        assertEquals(BuiltinPreviewLayout.QWERTY, previewLayoutForName(""))
        assertEquals(BuiltinPreviewLayout.QWERTY, previewLayoutForName("Qwerty"))
        assertEquals(BuiltinPreviewLayout.T15, previewLayoutForName("T15"))
    }

    @Test
    fun qwerty_rowsCarryRealKeyLabels() {
        val rows = builtinPreviewRows(BuiltinPreviewLayout.QWERTY)!!
        val labels = rows.flatten().map { it.label }
        assertTrue(labels.containsAll(listOf("q", "w", "e", "a", "s", "z", "x")))
    }
}
