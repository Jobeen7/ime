package com.jobeen.ime.base.speech

/**
 * tinyasr 流式事件的文本累积（纯函数式状态机，可单测）。
 *
 * 事件 JSON 数组形态（tinyasr.h）：
 * - commit：words 为定稿词，追加到已定稿文本；
 * - partial：open+tail 为未定稿词，整段替换上一 partial；
 * - replace：words 替换全部已定稿（段落模型才发，本应用未加载，
 *   仍按协议处理）；
 * - eou：句终信号，不改文本。
 *
 * 解析只抽取 type 与各词 text，不依赖 org.json（主机单测的
 * android.jar 里 org.json 是桩实现）；畸形 JSON 一律按无事件
 * 处理，绝不抛错打断解码管线。
 */
internal class TinyAsrTranscript {
    private val committed = StringBuilder()
    private var partial: String = ""

    /** 当前整句文本（定稿＋未定稿），供 partial 发射。 */
    val currentText: String
        get() = joinParts(committed.toString(), partial)

    /** 喂入一批事件 JSON，返回更新后的整句文本。 */
    fun apply(eventsJson: String?): String {
        if (eventsJson.isNullOrBlank()) return currentText
        for (event in parseTinyAsrEvents(eventsJson)) {
            when (event.type) {
                "commit" -> {
                    val addition = joinWords(event.words)
                    if (addition.isNotEmpty()) {
                        val merged = joinParts(committed.toString(), addition)
                        committed.setLength(0)
                        committed.append(merged)
                    }
                    partial = ""
                }
                "partial" -> partial = joinWords(event.words)
                "replace" -> {
                    committed.setLength(0)
                    committed.append(joinWords(event.words))
                    partial = ""
                }
                else -> Unit // eou 与未知事件不改文本
            }
        }
        return currentText
    }

    /** 收尾文本：定稿＋残留未定稿（finish 事件已先经 [apply]）。 */
    fun finalText(): String = currentText
}

internal data class TinyAsrEvent(val type: String, val words: List<String>)

/**
 * 从事件 JSON 数组中抽取 (type, 词文本列表)。词文本按出现顺序
 * 收集 words/open/tail 三个数组里的 "text" 值；结构对不上时
 * 返回已抽到的部分或空列表，不抛错。
 */
internal fun parseTinyAsrEvents(json: String): List<TinyAsrEvent> {
    val events = mutableListOf<TinyAsrEvent>()
    var i = 0
    val n = json.length
    while (i < n) {
        // 找下一个 "type" 键（词文本里转义的 \"type\" 前有反斜杠，跳过）
        var typeKey = json.indexOf("\"type\"", i)
        while (typeKey > 0 && json[typeKey - 1] == '\\') {
            typeKey = json.indexOf("\"type\"", typeKey + 6)
        }
        if (typeKey < 0) break
        val typeValue = readJsonStringValue(json, typeKey + 6)
        if (typeValue == null) {
            i = typeKey + 6
            continue
        }
        val (type, afterType) = typeValue
        // 本事件范围：到下一个 "type" 键或数组结束为止
        var nextType = json.indexOf("\"type\"", afterType)
        while (nextType > 0 && json[nextType - 1] == '\\') {
            nextType = json.indexOf("\"type\"", nextType + 6)
        }
        val end = if (nextType < 0) n else nextType
        val words = mutableListOf<String>()
        var j = afterType
        while (j < end) {
            var textKey = json.indexOf("\"text\"", j)
            while (textKey > 0 && textKey < end && json[textKey - 1] == '\\') {
                textKey = json.indexOf("\"text\"", textKey + 6)
            }
            if (textKey < 0 || textKey >= end) break
            val value = readJsonStringValue(json, textKey + 6)
            if (value == null) {
                j = textKey + 6
                continue
            }
            if (value.first.isNotEmpty()) words.add(value.first)
            j = value.second
        }
        events.add(TinyAsrEvent(type, words))
        i = end
    }
    return events
}

/** 在 [from] 之后找 ':' 再读一个 JSON 字符串，返回 (值, 结束下标)；读不到返回 null。 */
private fun readJsonStringValue(json: String, from: Int): Pair<String, Int>? {
    var i = from
    val n = json.length
    while (i < n && json[i].isWhitespace()) i++
    if (i >= n || json[i] != ':') return null
    i++
    while (i < n && json[i].isWhitespace()) i++
    if (i >= n || json[i] != '"') return null
    i++
    val out = StringBuilder()
    while (i < n) {
        val c = json[i]
        when {
            c == '"' -> return out.toString() to (i + 1)
            c == '\\' && i + 1 < n -> {
                when (val esc = json[i + 1]) {
                    '"' -> { out.append('"'); i += 2 }
                    '\\' -> { out.append('\\'); i += 2 }
                    '/' -> { out.append('/'); i += 2 }
                    'b' -> { out.append('\b'); i += 2 }
                    'f' -> { out.append('\u000C'); i += 2 }
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append('\r'); i += 2 }
                    't' -> { out.append('\t'); i += 2 }
                    'u' -> {
                        val hex = json.substring(i + 2, minOf(i + 6, n))
                        val code = hex.toIntOrNull(16)
                        if (code != null && hex.length == 4) {
                            out.append(code.toChar())
                            i += 6
                        } else {
                            return null
                        }
                    }
                    else -> { out.append(esc); i += 2 }
                }
            }
            else -> { out.append(c); i++ }
        }
    }
    return null
}

private fun joinWords(words: List<String>): String =
    words.fold("") { acc, word -> joinParts(acc, word) }

/** 两段拼接：两侧都是 ASCII 字母/数字时补一个空格（英文词间），中文直接相连。 */
internal fun joinParts(left: String, right: String): String {
    if (left.isEmpty()) return right
    if (right.isEmpty()) return left
    val a = left.last()
    val b = right.first()
    val needSpace = (a.isAsciiAlnum() && b.isAsciiAlnum())
    return if (needSpace) "$left $right" else left + right
}

private fun Char.isAsciiAlnum(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
