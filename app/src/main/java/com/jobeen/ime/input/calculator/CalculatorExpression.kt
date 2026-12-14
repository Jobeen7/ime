// SPDX-License-Identifier: Apache-2.0
package com.jobeen.ime.input.calculator

/**
 * F15 候选栏计算器：无编码或特定算式输入时计算四则表达式。
 * 支持 + - * /（× ÷ − 同义）、括号、一元正负号、小数、前缀 √ 与后缀 %；不支持函数、幂。
 * 纯函数：不读输入法状态、不做 UI 注入。调用方在拿到非 null 结果后
 * 把结果写入首屏/扩展候选；null 表示不是合法算式或除零/非法，调用方按普通输入处理。
 * 除零返回 null（不抛、不返回 Infinity），避免误把除零当作合法候选。
 *
 * 接线说明：候选栏入口为 [candidateForCandidateBar]，生产热路径由
 * RimeEngine.restoreCandidates 直接注入候选帧首（text=结果、comment=表达式）；
 * 真机候选验证未验。
 */
object CalculatorExpression {
    private const val MAX_INPUT_LEN = 64

    /**
     * 直送提交后已上屏算式的求值结果（F15 数字键盘补线）：
     * [result] 为计算结果（点选上屏的文本），[expression] 为光标前
     * 已上屏的算式原文（点选时要先删掉的字符数即其长度）。
     */
    data class CommittedCalculator(val result: String, val expression: String)

    /** 候选栏入口别名：与 [resolveCandidate] 同口径，供候选栏/接线桥调用。 */
    fun candidateForCandidateBar(input: String): String? = resolveCandidate(input)

    /**
     * 直送提交（数字键盘等 CommitAction）后的计算器候选：落屏后
     * 前文尾部是合法四则算式时返回结果与算式；否则 null。
     * 只取尾部算式字符（数字 / `.` / `+ - * / × ÷ − √ % ( )` / 空白 / 末尾 `=`），
     * 遇其他字符即断；首尾空白不计入算式（点选只删算式本身，留分隔空格）。
     * 末尾空白表示用户已离开算式（继续打了空格），返回 null。
     * 纯函数：不读输入法状态。复用 [resolveCandidate] 的运算口径
     * （只认四则、括号、一元正负、小数；纯数字不是算式；除零 null）。
     */
    fun resolveCommittedCandidate(beforeCursor: String): CommittedCalculator? {
        if (beforeCursor.isEmpty() || beforeCursor.last().isWhitespace()) return null
        var start = beforeCursor.length
        while (start > 0) {
            val c = beforeCursor[start - 1]
            if (c.isDigit() || c == '.' || c in "+-*/×÷−√%()" || c.isWhitespace() || c == '='
            ) {
                start--
            } else {
                break
            }
        }
        val expression = beforeCursor.substring(start).trim()
        if (expression.isEmpty()) return null
        val result = resolveCandidate(expression) ?: return null
        return CommittedCalculator(result, expression)
    }

    fun isLikelyExpression(input: String): Boolean {
        val s = input.trim().trimEnd('=')
        if (s.isEmpty() || s.length > MAX_INPUT_LEN) return false
        if (s.none { it.isDigit() }) return false
        // 裸数字不是算式：九键原始输入恒为数字串，无运算符的输入
        // 不应被当作表达式求值拼到候选首。
        if (s.none { it in "+-*/×÷−√%" }) return false
        return s.all { it.isDigit() || it == '.' || it in "+-*/×÷−√%()" || it.isWhitespace() }
    }

    /** 计算 [input]（可带末尾 '='）；非法或除零返回 null。 */
    fun evaluate(input: String): Double? {
        val s = input.trim().trimEnd('=').trim()
        if (!isLikelyExpression(s)) return null
        return try {
            val normalized = s.replace(" ", "")
                .replace('×', '*').replace('÷', '/').replace('−', '-')
            val v = Parser(normalized).parse()
            if (v.isFinite()) v else null
        } catch (e: Exception) {
            null
        }
    }

    /** 调用方直接可用的候选文本：格式化后的结果，失败返回 null。 */
    fun resolveCandidate(input: String): String? {
        val v = evaluate(input) ?: return null
        // 整数去尾零；非整数保留至多 6 位小数（HALF_UP），避免 0.1+0.2 长尾。
        val s = if (v == v.toLong().toDouble() && v in -9e15..9e15) {
            v.toLong().toString()
        } else {
            val scaled = java.math.BigDecimal.valueOf(v)
                .setScale(6, java.math.RoundingMode.HALF_UP)
            if (scaled.signum() == 0 && v != 0.0) {
                java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString()
            } else {
                scaled.stripTrailingZeros().toPlainString()
            }
        }
        return s.ifEmpty { null }
    }

    private class Parser(val s: String) {
        private var pos = 0
        fun parse(): Double {
            val v = parseExpr()
            if (pos != s.length) throw IllegalArgumentException("trailing")
            return v
        }
        private fun parseExpr(): Double {
            var v = parseTerm()
            while (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                val op = s[pos++]
                val rhs = parseTerm()
                v = if (op == '+') v + rhs else v - rhs
            }
            return v
        }
        private fun parseTerm(): Double {
            var v = parseFactor()
            while (pos < s.length && (s[pos] == '*' || s[pos] == '/')) {
                val op = s[pos++]
                val rhs = parseFactor()
                if (op == '*') v *= rhs else {
                    if (rhs == 0.0) throw IllegalArgumentException("div0")
                    v /= rhs
                }
            }
            return v
        }
        private fun parseFactor(): Double {
            var v = parsePrimary()
            while (pos < s.length && s[pos] == '%') { pos++; v /= 100.0 }
            return v
        }
        private fun parsePrimary(): Double {
            if (pos >= s.length) throw IllegalArgumentException("eof")
            if (s[pos] == '-') { pos++; return -parsePrimary() }
            if (s[pos] == '+') { pos++; return parsePrimary() }
            if (s[pos] == '√') {
                pos++
                val v = parsePrimary()
                if (v < 0) throw IllegalArgumentException("sqrtNeg")
                return kotlin.math.sqrt(v)
            }
            if (s[pos] == '(') {
                pos++
                val v = parseExpr()
                if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("paren")
                pos++
                return v
            }
            val start = pos
            var dot = false
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                if (s[pos] == '.') {
                    if (dot) throw IllegalArgumentException("dot")
                    dot = true
                }
                pos++
            }
            if (start == pos) throw IllegalArgumentException("number")
            return s.substring(start, pos).toDouble()
        }
    }
}
