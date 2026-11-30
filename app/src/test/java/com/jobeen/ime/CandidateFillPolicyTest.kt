// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.manager.CandidateFillMode
import com.jobeen.ime.data.manager.CandidateFillPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 候选栏填充三档（S7）纯函数单测：档位解析（String→枚举、非法值回落 AUTO）
 * 与横条拉伸／压缩算式（总宽、均分、压缩下限）。均不依赖 Android 框架。
 */
class CandidateFillPolicyTest {

    @Test
    fun parse_knownValues() {
        assertEquals(CandidateFillMode.NEVER, CandidateFillPolicy.parseFillMode("never"))
        assertEquals(CandidateFillMode.AUTO, CandidateFillPolicy.parseFillMode("auto"))
        assertEquals(CandidateFillMode.ALWAYS, CandidateFillPolicy.parseFillMode("always"))
    }

    @Test
    fun parse_unknownOrNull_fallsBackToAuto() {
        assertEquals(CandidateFillMode.AUTO, CandidateFillPolicy.parseFillMode(null))
        assertEquals(CandidateFillMode.AUTO, CandidateFillPolicy.parseFillMode(""))
        assertEquals(CandidateFillMode.AUTO, CandidateFillPolicy.parseFillMode("bogus"))
        // 存储值小写：大写不是合法值，回落 AUTO。
        assertEquals(CandidateFillMode.AUTO, CandidateFillPolicy.parseFillMode("AUTO"))
    }

    @Test
    fun auto_underfilled_stretchesEvenly() {
        // 自然宽 120＋120、间距 10，总 250＜条宽 300：
        // extraEach = (300 - 250) / 2 = 25，同 recomputeLayout 算式。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(100f, 100f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.AUTO,
        )
        assertEquals(listOf(145f, 145f), result.widths)
        assertEquals(10f, result.gap, 0f)
        assertEquals(1f, result.textScale, 0f)
        assertTrue(result.fillsBar)
    }

    @Test
    fun never_underfilled_keepsNaturalLeftAligned() {
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(100f, 100f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.NEVER,
        )
        assertEquals(listOf(120f, 120f), result.widths)
        assertEquals(10f, result.gap, 0f)
        assertEquals(1f, result.textScale, 0f)
        assertFalse(result.fillsBar)
    }

    @Test
    fun auto_overflow_keepsNatural() {
        // 总 450≥条宽 300：自然宽＋横向滚动（今天的行为）。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(200f, 200f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.AUTO,
        )
        assertEquals(listOf(220f, 220f), result.widths)
        assertFalse(result.fillsBar)
    }

    @Test
    fun auto_exactFit_keepsNatural() {
        // 总 310＝条宽 310：不拉伸（只在总宽＜条宽时拉伸）。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(130f, 130f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 310f,
            mode = CandidateFillMode.AUTO,
        )
        assertEquals(listOf(150f, 150f), result.widths)
        assertFalse(result.fillsBar)
    }

    @Test
    fun always_overflow_compressesAboveFloor() {
        // 总 350＞条宽 300：fitScale = (300 - 40) / (300 + 10) ≈ 0.839 ≥ 0.7，
        // 按比例压文字宽与间距直至填满：145.81×2＋8.39＝300。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(150f, 150f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.ALWAYS,
        )
        assertEquals(145.81f, result.widths[0], 0.01f)
        assertEquals(145.81f, result.widths[1], 0.01f)
        assertEquals(8.39f, result.gap, 0.01f)
        assertEquals(0.839f, result.textScale, 0.01f)
        assertTrue(result.fillsBar)
    }

    @Test
    fun always_overflowBelowFloor_fallsBackToScroll() {
        // fitScale = (300 - 40) / (400 + 10) ≈ 0.634＜0.7：压到下限仍放不下，
        // 回落滚动，别继续压。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(200f, 200f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.ALWAYS,
        )
        assertEquals(listOf(220f, 220f), result.widths)
        assertEquals(10f, result.gap, 0f)
        assertEquals(1f, result.textScale, 0f)
        assertFalse(result.fillsBar)
    }

    @Test
    fun always_underfilled_stretchesLikeAuto() {
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(100f, 100f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.ALWAYS,
        )
        assertEquals(listOf(145f, 145f), result.widths)
        assertTrue(result.fillsBar)
    }

    @Test
    fun singlePill_stretchesToFullBar() {
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(100f),
            fixedWidths = listOf(20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.AUTO,
        )
        assertEquals(listOf(300f), result.widths)
        assertTrue(result.fillsBar)
    }

    @Test
    fun always_customMinScale_belowDefaultFloorCompresses() {
        // 同一下溢情形，minScale 放到 0.6 时 fitScale ≈ 0.634 已够：照压填满。
        val result = CandidateFillPolicy.resolveFill(
            textWidths = listOf(200f, 200f),
            fixedWidths = listOf(20f, 20f),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.ALWAYS,
            minScale = 0.6f,
        )
        assertEquals(146.83f, result.widths[0], 0.01f)
        assertEquals(6.34f, result.gap, 0.01f)
        assertEquals(0.634f, result.textScale, 0.01f)
        assertTrue(result.fillsBar)
    }

    @Test
    fun empty_returnsEmptyNotFilled() {
        val result = CandidateFillPolicy.resolveFill(
            textWidths = emptyList(),
            fixedWidths = emptyList(),
            gap = 10f,
            availableWidth = 300f,
            mode = CandidateFillMode.AUTO,
        )
        assertTrue(result.widths.isEmpty())
        assertFalse(result.fillsBar)
    }
}
