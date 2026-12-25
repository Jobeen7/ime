// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin

import com.jobeen.ime.skin.library.BuiltinPreviewLayout
import com.jobeen.ime.skin.library.builtinPreviewRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 我的键盘预览：跨行键后续行占位，列网格对齐不左移。 */
class PreviewSpanAlignTest {

    @Test
    fun t9_rowsShareColumnGrid() {
        val rows = builtinPreviewRows(BuiltinPreviewLayout.T9)!!
        assertEquals(4, rows.size)
        // 四行同为 5 列（侧栏/回车跨行占位）。
        assertEquals(listOf(5, 5, 5, 5), rows.map { it.size })
        // 第二行首列是侧栏占位，GHI 在第二列与首行分词同列。
        assertEquals("GHI", rows[1][1].label)
        assertEquals("PQRS", rows[2][1].label)
        // 图标键有字形标签，不留空白。
        assertEquals("⌫", rows[0][4].label)
        assertEquals("⏎", rows[2][4].label)
        assertTrue(rows.all { row -> kotlin.math.abs(row.sumOf { it.weight.toDouble() } - 1.0) < 0.01 })
    }
}
