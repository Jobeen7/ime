// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

/**
 * 验证码抽取：规则移植自 上游 1.16.8
 * `clipboard/VerificationCodeExtractor.kt:5-38`（Cyletix，tag 1.16.8，
 * commit 1da5128d），Jime 按其规则重写（原 WO52 5.2 实现已替换，不再并存）。
 *
 * 规则（上游）：
 * - 关键词锚定：中/繁/日/英（验证码类＋認証コード／ワンタイム等＋
 *   verification/confirmation/security/authentication/login/one-time
 *   code|password、OTP）。无关键词不提取。
 * - 数字：4–8 位，前后不能紧邻数字字母；全角数字先归一化。
 * - 诱饵排除：数字前是 `数字 + -/.:`（日期/时间/金额的一部分），
 *   或数字后紧跟 年|月|日|円|元|秒|分钟|分間|minutes → 排除。
 * - 打分：取离关键词最近的数字（前后 12 字窗口看诱饵、间隔 ≤48 字、
 *   间隔内无句号/分号、无其他数字）；**两个不同数字同样可信 → 返回
 *   null，绝不猜**。
 *
 * Jime 保留的两处守卫（上游 没有，与其规则不冲突）：
 * - 网址排除：落在网址内、或紧贴网址（与网址无间隔）的数字不算候选。
 * - 空格数字组：关键词后夹空格／横杠的数字组（如 "123 456" 计 6 位）
 *   同样参评；它是数字串的片段时，数字串本身不再单独参评（避免
 *   "1234 5678" 被拆成两个候选打平误判）。
 *
 * 只读入、不写回：输入字符串只作扫描，误抽取的源文本绝不进入
 * 剪贴板历史（历史写入仍走 ClipboardManager.addEntry，与本函数
 * 无关）。命中与否均不记日志——验证码只作提示用。
 */
object VerificationCodeExtractor {

    private const val MAX_SCAN_CHARS = 16_384

    private val URL_REGEX =
        Regex("""(?i)\b(?:https?://|www\.)[^\s<>"'，。；、]+""")

    private val KEYWORD_REGEX = Regex(
        "验证码|驗證碼|校验码|校驗碼|确认码|確認碼|动态码|動態碼" +
            "|激活码|安全码|识别码|取件码|提货码|短信码|动态密码|验证密码|一次性密码" +
            "|認証(?:コード|番号)|確認(?:コード|番号)|認証碼|確認码|ワンタイム(?:パスワード|コード)|セキュリティコード" +
            "|\\b(?:verification|confirmation|security|authentication|login|one[ -]?time)\\s+(?:code|password)\\b" +
            "|\\b(?:verification|passcode|code|otp|pin)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val DIGIT_REGEX = Regex("""(?<![0-9A-Za-z])([0-9]{4,8})(?![0-9A-Za-z])""")

    private val SENTENCE_BOUNDARY = Regex("[。.!?！？;；]")

    private val DECOY_BEFORE = Regex("[0-9][-/.:]$")

    private val DECOY_AFTER = Regex(
        """^[-/.:][0-9]|^\s*(?:年|月|日|円|元|秒|分钟|分間|minutes?\b)""",
        RegexOption.IGNORE_CASE,
    )

    private data class Span(val start: Int, val end: Int, val value: String)

    /** 短信验证码只认 4–8 位纯数字（上游 口径）。 */
    fun isCode(text: String): Boolean = text.length in 4..8 && text.all { it in '0'..'9' }

    fun extract(text: String): String? {
        if (text.isEmpty()) return null
        val scan = text.take(MAX_SCAN_CHARS)
        // 全角数字归一化（1:1 映射，索引不变，后续全部按归一化后文本算）。
        val normalized = scan.map { if (it in '０'..'９') '0' + (it - '０') else it }.joinToString("")
        val urls = URL_REGEX.findAll(normalized)
            .map { Span(it.range.first, it.range.last + 1, it.value) }.toList()
        val keywords = KEYWORD_REGEX.findAll(normalized)
            .map { Span(it.range.first, it.range.last + 1, it.value) }.toList()
        if (keywords.isEmpty()) return null
        // 候选：4–8 位数字串（边界检查）＋ 关键词后夹空格/横杠的数字组。
        val digitSpans = DIGIT_REGEX.findAll(normalized)
            .map { Span(it.range.first, it.range.last + 1, it.value) }.toList()
        val spacedSpans = keywords.mapNotNull { spacedAfter(normalized, it.end) }
        // 空格数字组是数字串的片段时，数字串本身不再单独参评。
        val candidates = digitSpans.filter { digit ->
            spacedSpans.none { spaced -> digit.start >= spaced.start && digit.end <= spaced.end }
        } + spacedSpans
        if (candidates.isEmpty()) return null
        val scored = candidates.mapNotNull { candidate ->
            val before = normalized.take(candidate.start).takeLast(12)
            val after = normalized.drop(candidate.end).take(12)
            if (DECOY_BEFORE.containsMatchIn(before) || DECOY_AFTER.containsMatchIn(after)) return@mapNotNull null
            // Jime 守卫：落在网址内、或紧贴网址的数字不算候选。
            if (urls.any { gap(candidate, it) == 0 }) return@mapNotNull null
            val distance = keywords.mapNotNull { anchor ->
                val gapText = when {
                    candidate.end <= anchor.start -> normalized.substring(candidate.end, anchor.start)
                    anchor.end <= candidate.start -> normalized.substring(anchor.end, candidate.start)
                    else -> ""
                }
                if (gapText.length > 48 || SENTENCE_BOUNDARY.containsMatchIn(gapText) ||
                    DIGIT_REGEX.containsMatchIn(gapText)
                ) null else gapText.length
            }.minOrNull() ?: return@mapNotNull null
            candidate.value to distance
        }
        val best = scored.minOfOrNull { it.second } ?: return null
        // 同样可信的不同数字 → 不猜，返回 null（上游 口径）。
        return scored.filter { it.second == best }.map { it.first }.distinct().singleOrNull()
    }

    /** 两段之间的字符距离：相邻／重叠为 0，否则为间隔字符数。 */
    private fun gap(a: Span, b: Span): Int = when {
        a.end <= b.start -> b.start - a.end
        b.end <= a.start -> a.start - b.end
        else -> 0
    }

    /** 关键词后：跳过至多 10 个非数字字符，随后数字／空格／横杠段去分隔后 4–8 位即命中。 */
    private fun spacedAfter(scan: String, from: Int): Span? {
        var i = from
        var skipped = 0
        while (i < scan.length && scan[i] !in '0'..'9' && skipped < 10) {
            i++
            skipped++
        }
        if (i >= scan.length || scan[i] !in '0'..'9') return null
        // 边界与 DIGIT_REGEX 同口径：数字组前后不能紧邻数字字母
        //（否则 "验证码A123456B" 里的 123456 会被当成空格数字组捡回来）。
        if (i > 0 && scan[i - 1].isDigitOrLetter()) return null
        val digits = StringBuilder()
        var j = i
        var lastDigit = i
        while (j < scan.length && (scan[j] in '0'..'9' || scan[j] == ' ' || scan[j] == '-')) {
            if (scan[j] in '0'..'9') {
                digits.append(scan[j])
                lastDigit = j + 1
            }
            j++
        }
        if (lastDigit < scan.length && scan[lastDigit].isDigitOrLetter()) return null
        val code = digits.toString()
        if (code.length !in 4..8) return null
        return Span(i, lastDigit, code)
    }

    private fun Char.isDigitOrLetter(): Boolean =
        this in '0'..'9' || this in 'A'..'Z' || this in 'a'..'z'
}

/**
 * 验证码提示门禁（WO52 5.2）：
 * 全为真才展示——监听开关开＋不是手动来源＋提示条开关开＋文本
 * 长度 ≤300＋当前内容有工具栏＋提取成功＋写入成功。
 *
 * [shouldShow] 是七门合取；[passesStaticGates] 是除写入外的六门，
 * 供写入前判断（写入成功是第七门，写完才知道）。
 */
object VerificationCodeGate {

    /** 提示条文本长度上限（对端口径）：超长文本不展示验证码提示。 */
    const val MAX_PROMPT_TEXT_LENGTH = 300

    fun shouldShow(
        listeningEnabled: Boolean,
        isManualSource: Boolean,
        promptEnabled: Boolean,
        textLength: Int,
        hasToolbar: Boolean,
        extracted: Boolean,
        written: Boolean,
    ): Boolean = passesStaticGates(
        listeningEnabled, isManualSource, promptEnabled, textLength, hasToolbar, extracted
    ) && written

    fun passesStaticGates(
        listeningEnabled: Boolean,
        isManualSource: Boolean,
        promptEnabled: Boolean,
        textLength: Int,
        hasToolbar: Boolean,
        extracted: Boolean,
    ): Boolean = listeningEnabled &&
        !isManualSource &&
        promptEnabled &&
        textLength <= MAX_PROMPT_TEXT_LENGTH &&
        hasToolbar &&
        extracted
}
