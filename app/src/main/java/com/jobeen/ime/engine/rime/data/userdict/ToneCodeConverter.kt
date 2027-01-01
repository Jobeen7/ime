// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.rime.data.userdict

import java.io.File
import java.text.Normalizer

/**
 * 无调编码 → 带调编码转换（Lite→Base 用户词修复）。
 *
 * Base 词典音节带声调，librime 用户词典查询用带调音节拼键
 * （user_dictionary.cc TranslateCodeToString）；Lite 时期学的词键是
 * 无调的，迁移原样复制、同步下载又剥声调，整批词在库里却永远
 * 查不到（2027-01-01 诊断：恒健达 heng jian da 查不到）。
 *
 * 转换按字查共享层字表 dicts/zi.dict.yaml（字⇥带调音节⇥权重）：
 * 词字数与编码音节数相等、每字都有与无调音节对应的带调读法时
 * 才转，多音同无调形取字表权重最高者消歧；对不上的原样保留
 * （自定义码、英文码不猜）。已带调的编码原样返回。
 */
object ToneCodeConverter {

    /** 字 → (带调音节, 权重) 列表。 */
    class CharTable internal constructor(
        private val byChar: Map<String, List<Pair<String, Int>>>,
    ) {
        val size: Int get() = byChar.size

        /** 无调编码转带调；已带调原样返回；转不了返回 null。 */
        fun convert(phrase: String, code: String): String? {
            val syllables = code.trim().split(' ').filter { it.isNotEmpty() }
            if (syllables.isEmpty()) return null
            if (syllables.any { stripTones(it) != it }) return code.trim()
            val chars = phrase.codePoints().toArray().map { String(Character.toChars(it)) }
            if (chars.size != syllables.size) return null
            val out = ArrayList<String>(syllables.size)
            for (i in chars.indices) {
                val syllable = syllables[i]
                if (!syllable.all { it in 'a'..'z' }) return null
                val candidates = byChar[chars[i]] ?: return null
                val best = candidates
                    .filter { stripTones(it.first) == syllable }
                    .maxByOrNull { it.second } ?: return null
                out += best.first
            }
            return out.joinToString(" ")
        }
    }

    /** 解析 zi.dict.yaml 内容（纯函数，供单测）。 */
    internal fun parseCharTable(text: String): CharTable {
        val byChar = mutableMapOf<String, MutableList<Pair<String, Int>>>()
        for (line in text.lineSequence()) {
            if (line.isEmpty() || line.startsWith("#") || line == "---" || line == "...") {
                continue
            }
            val cols = line.split('\t')
            if (cols.size < 2) continue
            val ch = cols[0].trim()
            val syllable = cols[1].trim()
            if (ch.isEmpty() || syllable.isEmpty() || syllable.contains(' ')) continue
            val weight = cols.getOrNull(2)?.trim()?.toIntOrNull() ?: 0
            byChar.getOrPut(ch) { mutableListOf() } += syllable to weight
        }
        return CharTable(byChar)
    }

    /** 从共享层字表文件加载；文件缺失/解析为空返回 null（调用方保留原码）。 */
    fun loadCharTable(ziDictFile: File): CharTable? {
        if (!ziDictFile.isFile) return null
        val table = parseCharTable(ziDictFile.readText(Charsets.UTF_8))
        return table.takeIf { it.size > 0 }
    }

    /**
     * 就地转换导入文件（词⇥码⇥权重）里的无调编码为带调，转不了的
     * 行原样保留。返回转换行数。流式逐行，不整段入内存。
     */
    internal fun convertFileInPlace(file: File, table: CharTable): Int {
        val tmp = File(file.parentFile, file.name + ".tone-converted")
        var converted = 0
        try {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                tmp.bufferedWriter(Charsets.UTF_8).use { writer ->
                    reader.lineSequence().forEach { raw ->
                        val line = raw.trimEnd()
                        val cols = line.split('\t')
                        val newCode = if (cols.size >= 2 &&
                            !line.startsWith("#") && line.isNotEmpty()
                        ) {
                            table.convert(cols[0].trim(), cols[1].trim())
                        } else {
                            null
                        }
                        if (newCode != null && newCode != cols[1].trim()) {
                            converted++
                            writer.write(
                                (listOf(cols[0], newCode) + cols.drop(2))
                                    .joinToString("\t"),
                            )
                        } else {
                            writer.write(line)
                        }
                        writer.write("\n")
                    }
                }
            }
            if (!tmp.renameTo(file)) {
                tmp.inputStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        return converted
    }

    /** 去声调：yào→yao，ü 按 Rime 习惯转 v（与 WebDavSync 同口径）。 */
    internal fun stripTones(s: String): String {
        if (s.isEmpty()) return s
        val pre = s.replace('ü', 'v').replace('Ü', 'V')
            .replace('ǖ', 'v').replace('ǘ', 'v').replace('ǚ', 'v').replace('ǜ', 'v')
        val decomposed = Normalizer.normalize(pre, Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (ch !in '̀'..'ͯ') sb.append(ch)
        }
        return sb.toString()
    }
}
