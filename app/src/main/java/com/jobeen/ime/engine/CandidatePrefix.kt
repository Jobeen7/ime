// SPDX-License-Identifier: Apache-2.0
package com.jobeen.ime.engine

import com.jobeen.ime.engine.data.EngineMessage.Candidate
import com.jobeen.ime.engine.data.UserSegmentSymbol
import com.jobeen.ime.input.calculator.CalculatorExpression

/**
 * 候选前缀注入：候选栏首部计算器候选的纯构造。门控与插入位置由调用方
 * [RimeEngine] 在 restoreCandidates 里判定，本文件只做查询与成帧本身。
 */

/**
 * F15 计算器候选的纯函数本体（restoreCandidates 的可测部分）：
 * 全部音节原始输入拼接（缺时回落组字串）为四则表达式且可求值时返回两个候选：
 * 候选 1 text=结果、comment=表达式；候选 2 text=算式=结果、comment 为空；
 * type/index 见 [Candidate]；非算式、除零或超长返回空列表（普通组字零影响）。
 */
internal fun calculatorPrefixCandidates(rawInput: String, preedit: String): List<Candidate> {
    // P2-3：多音节算式的原始输入在分段处可带用户分词符 '（如 "12'+34"），
    // 算式本身不含该字符，求值前去掉。
    val input = rawInput.ifBlank { preedit }.filterNot { it == UserSegmentSymbol }
    val result = CalculatorExpression.resolveCandidate(input) ?: return emptyList()
    val expression = input.trim()
    return listOf(
        Candidate(
            index = Candidate.CALCULATOR_INDEX_BASE,
            text = result,
            comment = expression,
            type = Candidate.TYPE_CALCULATOR,
        ),
        Candidate(
            index = Candidate.CALCULATOR_INDEX_BASE + 1,
            text = "$expression=$result",
            comment = "",
            type = Candidate.TYPE_CALCULATOR,
        ),
    )
}

/**
 * 点选计算器候选前、删已上屏算式用的算式文本：候选 1 取 comment（即算式）；
 * 候选 2 的 comment 为空（算式已在 text 的 `=` 之前），从 text 取；都取不到
 * 返回空串（调用方不删，只上屏候选文本）。
 */
internal fun calculatorExpressionToDelete(candidate: Candidate): String =
    candidate.comment.ifEmpty { candidate.text.substringBefore('=', "") }

/**
 * F15 计算器直送提交后补线的纯函数本体（calculatorCandidateAfterCommit
 * 的可测部分）：已上屏算式 [resolved] 求值后返回两个候选：候选 1 text=结果、
 * comment=算式；候选 2 text=算式=结果、comment 为空；两个候选的
 * committedLength 都等于算式长度（点选任一候选都先删掉已上屏的算式，
 * 再上屏该候选的 text）。
 */
internal fun calculatorCommittedCandidates(
    resolved: CalculatorExpression.CommittedCalculator,
): List<Candidate> {
    return listOf(
        Candidate(
            index = Candidate.CALCULATOR_INDEX_BASE,
            text = resolved.result,
            comment = resolved.expression,
            type = Candidate.TYPE_CALCULATOR,
            committedLength = resolved.expression.length,
        ),
        Candidate(
            index = Candidate.CALCULATOR_INDEX_BASE + 1,
            text = "${resolved.expression}=${resolved.result}",
            comment = "",
            type = Candidate.TYPE_CALCULATOR,
            committedLength = resolved.expression.length,
        ),
    )
}
