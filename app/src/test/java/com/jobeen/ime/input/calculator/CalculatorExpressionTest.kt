// SPDX-License-Identifier: Apache-2.0
package com.jobeen.ime.input.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorExpressionTest {
    @Test fun simple() { assertEquals(80.0, CalculatorExpression.evaluate("12+34*2=")!!, 1e-9) }
    @Test fun paren() { assertEquals(92.0, CalculatorExpression.evaluate("(12+34)*2")!!, 1e-9) }
    @Test fun divide() { assertEquals(2.5, CalculatorExpression.evaluate("10/4")!!, 1e-9) }
    @Test fun negative() { assertEquals(-3.0, CalculatorExpression.evaluate("5-8")!!, 1e-9) }
    @Test fun decimal() { assertEquals(0.5, CalculatorExpression.evaluate("0.25+0.25")!!, 1e-9) }
    @Test fun divZeroNull() { assertNull(CalculatorExpression.evaluate("1/0")); assertNull(CalculatorExpression.evaluate("1/(2-2)")) }
    @Test fun invalidNull() { assertNull(CalculatorExpression.evaluate("12++")); assertNull(CalculatorExpression.evaluate("abc")); assertNull(CalculatorExpression.evaluate("(12")); assertNull(CalculatorExpression.evaluate("")) }
    @Test fun candidateFormat() { assertEquals("80", CalculatorExpression.resolveCandidate("12+34*2=")); assertEquals("2.5", CalculatorExpression.resolveCandidate("10/4")) }
    @Test fun likely() { assertTrue(CalculatorExpression.isLikelyExpression("12+34*2=")); assertTrue(!CalculatorExpression.isLikelyExpression("hello")) }
    @Test fun candidateBarAlias() { assertEquals("80", CalculatorExpression.candidateForCandidateBar("12+34*2=")); assertNull(CalculatorExpression.candidateForCandidateBar("abc")) }
    @Test fun bareNumberIsNotExpression() {
        // P0 打字卡住其二：九键原始输入恒为数字串，裸数字不是算式，
        // 不应被求值拼到候选首；真算式不受影响。
        assertTrue(!CalculatorExpression.isLikelyExpression("4"))
        assertTrue(!CalculatorExpression.isLikelyExpression("4826"))
        assertNull(CalculatorExpression.evaluate("4826"))
        assertNull(CalculatorExpression.resolveCandidate("4"))
        assertNull(CalculatorExpression.candidateForCandidateBar("4826"))
        assertEquals(46.0, CalculatorExpression.evaluate("12+34")!!, 1e-9)
    }

    // F15 数字键盘直送提交：落屏后前文尾部是算式时给结果 + 算式；
    // 否则 null。复现 Lee 2026-12-08 截图：数字键盘打 3+5 不出 8。
    @Test fun committedCandidate_numberKeyboard() {
        assertEquals(
            CalculatorExpression.CommittedCalculator("8", "3+5"),
            CalculatorExpression.resolveCommittedCandidate("3+5"),
        )
        assertEquals(
            CalculatorExpression.CommittedCalculator("46", "12+34"),
            CalculatorExpression.resolveCommittedCandidate("12+34"),
        )
        assertEquals(
            CalculatorExpression.CommittedCalculator("12", "3*4"),
            CalculatorExpression.resolveCommittedCandidate("3*4"),
        )
        assertEquals(
            CalculatorExpression.CommittedCalculator("20", "(2+3)*4"),
            CalculatorExpression.resolveCommittedCandidate("(2+3)*4"),
        )
        assertEquals(
            CalculatorExpression.CommittedCalculator("8", "3+5="),
            CalculatorExpression.resolveCommittedCandidate("3+5="),
        )
    }

    @Test fun committedCandidate_rejects() {
        assertNull(CalculatorExpression.resolveCommittedCandidate(""))
        assertNull(CalculatorExpression.resolveCommittedCandidate("4826")) // 纯数字不是算式
        assertNull(CalculatorExpression.resolveCommittedCandidate("abc"))
        assertNull(CalculatorExpression.resolveCommittedCandidate("1/0")) // 除零
        assertNull(CalculatorExpression.resolveCommittedCandidate("3+5 ")) // 末尾空白 = 已离开算式
        assertNull(CalculatorExpression.resolveCommittedCandidate("(2+3")) // 括号未闭合
        assertNull(CalculatorExpression.resolveCommittedCandidate("3+")) // 尾运算符
        assertNull(CalculatorExpression.resolveCommittedCandidate("3=5")) // 等号不在末尾
    }

    @Test fun committedCandidate_tailOnly() {
        // 前文有其他文字时只取尾部算式；分隔空格不计入算式。
        assertEquals(
            CalculatorExpression.CommittedCalculator("15", "12+3"),
            CalculatorExpression.resolveCommittedCandidate("hello 12+3"),
        )
        assertEquals(
            CalculatorExpression.CommittedCalculator("8", "3 + 5"),
            CalculatorExpression.resolveCommittedCandidate("3 + 5"),
        )
    }

    @Test fun sqrtPercentAndAliases() {
        assertEquals("99.1", CalculatorExpression.resolveCandidate("12×8+6-√9+10%"))
        assertEquals(3.0, CalculatorExpression.evaluate("√9")!!, 1e-9)
        assertEquals(4.0, CalculatorExpression.evaluate("√(9+7)")!!, 1e-9)
        assertEquals(0.5, CalculatorExpression.evaluate("50%")!!, 1e-9)
        assertEquals(2.5, CalculatorExpression.evaluate("10÷4")!!, 1e-9)
        assertEquals(2.0, CalculatorExpression.evaluate("5−3")!!, 1e-9)
        assertNull(CalculatorExpression.evaluate("√-9"))
    }
    @Test fun roundingSixDecimals() {
        assertEquals("0.3", CalculatorExpression.resolveCandidate("0.1+0.2"))
        assertEquals("0.333333", CalculatorExpression.resolveCandidate("1/3"))
    }
    @Test fun dateIsNotExpression() {
        // 日期串含 '-'/'/'，不得当减法/除法出计算器候选（2026-12-16≠1998）。
        assertNull(CalculatorExpression.evaluate("2026-12-16"))
        assertNull(CalculatorExpression.resolveCandidate("2026-12-16"))
        assertNull(CalculatorExpression.resolveCandidate("2026/12/16"))
        assertNull(CalculatorExpression.resolveCandidate("2026-1-5"))
        assertNull(CalculatorExpression.resolveCommittedCandidate("日期 2026-12-16"))
        // 非日期形状的减法不受影响：月/日越界即普通算式。
        assertEquals(1998.0, CalculatorExpression.evaluate("2026-13-15")!!, 1e-9)
        assertEquals(-4.0, CalculatorExpression.evaluate("12-16")!!, 1e-9)
    }
    @Test fun tabWhitespaceEvaluates() {
        // 制表符与空格同为空白：isLikely 放行，归一化须一并剥掉。
        assertEquals("8", CalculatorExpression.resolveCandidate("3\t+5"))
        assertEquals(
            CalculatorExpression.CommittedCalculator("8", "3\t+5"),
            CalculatorExpression.resolveCommittedCandidate("3\t+5"),
        )
    }
    @Test fun committedSqrtPercent() {
        assertEquals(
            CalculatorExpression.CommittedCalculator("99.1", "12×8+6-√9+10%"),
            CalculatorExpression.resolveCommittedCandidate("算式 12×8+6-√9+10%"),
        )
    }
}
