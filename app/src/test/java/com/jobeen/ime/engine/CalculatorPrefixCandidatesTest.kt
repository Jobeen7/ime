// SPDX-License-Identifier: Apache-2.0
package com.jobeen.ime.engine

import com.jobeen.ime.engine.data.EngineMessage.Candidate
import com.jobeen.ime.input.calculator.CalculatorExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 计算器候选注入：九键裸数字不出首候选，真算式出两个候选（结果在前、等式在后）。 */
class CalculatorPrefixCandidatesTest {

    @Test fun t9BareDigitsProduceNoCalculatorCandidate() {
        // 九键原始输入是按键码不是算式："4"、"4826" 都不应拼到候选首。
        assertTrue(calculatorPrefixCandidates("4", "huan").isEmpty())
        assertTrue(calculatorPrefixCandidates("4826", "huan").isEmpty())
    }

    @Test fun realExpressionProducesTwoCandidates() {
        val out = calculatorPrefixCandidates("12+34", "12+34")
        assertEquals(2, out.size)
        // 候选 1：只显示结果。
        assertEquals("46", out[0].text)
        assertEquals("12+34", out[0].comment)
        assertEquals(Candidate.CALCULATOR_INDEX_BASE, out[0].index)
        assertEquals(Candidate.TYPE_CALCULATOR, out[0].type)
        assertEquals(0, out[0].committedLength)
        // 候选 2：算式+结果。
        assertEquals("12+34=46", out[1].text)
        assertEquals("", out[1].comment)
        assertEquals(Candidate.CALCULATOR_INDEX_BASE + 1, out[1].index)
        assertEquals(Candidate.TYPE_CALCULATOR, out[1].type)
        assertEquals(0, out[1].committedLength)
    }

    @Test fun multiSyllableExpressionWithSegmentSymbolProducesTwoCandidates() {
        // P2-3：多音节算式在分段处可带用户分词符 '（如 "12'+34"）：
        // 须按完整算式求值出 46、comment 为去分词符后的表达式；
        // 只取首音节 "12'" 或不去分词符时静默不触发。
        val out = calculatorPrefixCandidates("12'+34", "12+34")
        assertEquals(2, out.size)
        assertEquals("46", out[0].text)
        assertEquals("12+34", out[0].comment)
        assertEquals("12+34=46", out[1].text)
        assertEquals("", out[1].comment)
    }

    @Test fun multiSyllableExpressionWithoutOperatorProducesNoCandidate() {
        // 对照：多音节纯数字（无运算符）仍不是算式，不注入。
        assertTrue(calculatorPrefixCandidates("12'34", "12'34").isEmpty())
    }

    // 直送提交后补线：两个候选的 committedLength 都等于算式长度，
    // 点选任一候选都先删掉已上屏的算式，再上屏该候选的 text。
    @Test fun committedCandidatesTwoCandidates() {
        val resolved = CalculatorExpression.resolveCommittedCandidate("3+5")!!
        val out = calculatorCommittedCandidates(resolved)
        assertEquals(2, out.size)
        assertEquals("8", out[0].text)
        assertEquals("3+5", out[0].comment)
        assertEquals(Candidate.CALCULATOR_INDEX_BASE, out[0].index)
        assertEquals(Candidate.TYPE_CALCULATOR, out[0].type)
        assertEquals(3, out[0].committedLength)
        assertEquals("3+5=8", out[1].text)
        assertEquals("", out[1].comment)
        assertEquals(Candidate.CALCULATOR_INDEX_BASE + 1, out[1].index)
        assertEquals(Candidate.TYPE_CALCULATOR, out[1].type)
        assertEquals(3, out[1].committedLength)
    }

    @Test fun committedCandidatesTailOnly() {
        // 前文有其他文字时只取尾部算式；committedLength 为算式长度。
        val resolved = CalculatorExpression.resolveCommittedCandidate("hello 12+3")!!
        val out = calculatorCommittedCandidates(resolved)
        assertEquals(2, out.size)
        assertEquals("15", out[0].text)
        assertEquals("12+3", out[0].comment)
        assertEquals(4, out[0].committedLength)
        assertEquals("12+3=15", out[1].text)
        assertEquals(4, out[1].committedLength)
    }

    @Test fun expressionToDeleteCandidate2TakesFromText() {
        // 候选 2 的 comment 为空，删前复核用的算式须从 text 的 `=` 之前取；
        // 否则 isNotEmpty 恒假、永不删已上屏算式，点选后算式重复上屏
        //（2+5+4+3+5+4 后又跟 2+5+4+3+5+4=23）。
        val resolved = CalculatorExpression.resolveCommittedCandidate("2+5+4+3+5+4")!!
        val out = calculatorCommittedCandidates(resolved)
        assertEquals("2+5+4+3+5+4", calculatorExpressionToDelete(out[0]))
        assertEquals("2+5+4+3+5+4", calculatorExpressionToDelete(out[1]))
    }

    @Test fun expressionToDeleteNoEqualsReturnsEmpty() {
        // 既无 comment、text 里又无 `=` 时返回空串，调用方不删。
        val candidate = Candidate(
            index = Candidate.CALCULATOR_INDEX_BASE + 1,
            text = "23",
            comment = "",
            type = Candidate.TYPE_CALCULATOR,
            committedLength = 11,
        )
        assertEquals("", calculatorExpressionToDelete(candidate))
    }
}
