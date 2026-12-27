// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

/**
 * 场景回复（命令面板“场景回复”入口）：模型输出解析＋语气预设。
 * 纯函数，可单测；不碰网络／数据库／系统服务。
 *
 * 流程（自研表述，.52 审查后重写提示词措辞与示例；8 类意图、
 * 风险 0–9 与 6 种语气为事实性结构）：
 * 用户长按复制对方的消息 → 命令面板点“场景回复” → 模型先判断
 * （意图＋风险 0–9＋行动建议）再按 6 种语气各起草 2 条候选
 * （共 12 条）→ 面板显示判断与候选，点一条填进输入框，绝不自动发送。
 *
 * 6 种语气是之前已定的那套（2026-12-07）：行/好的、算了/婉拒、
 * 啥情况/追问、接梗/调侃、硬气回怼/催办、正式得体。
 * 模型输出格式由场景回复系统提示词（AiSeeds）定死，本文件只按
 * 该格式解析；格式对不上时不猜——无候选即解析失败，调用方留原文。
 *
 * 注意：候选行头的方括号在源码里用 \u3010\u3011 转义写（字面量
 * 在写入时会丢字）；运行时仍是方括号加语气加方括号再加正文。
 */
enum class ScenarioTone(val label: String) {
    AGREE("行/好的"),
    DECLINE("算了/婉拒"),
    ASK("啥情况/追问"),
    TEASE("接梗/调侃"),
    FIRM("硬气回怼/催办"),
    FORMAL("正式得体"),
    ;

    companion object {
        /** 6 种语气的显示名（与系统提示词里的写法逐字一致）。 */
        val LABELS: List<String> = entries.map { it.label }

        fun fromLabel(label: String): ScenarioTone? =
            entries.firstOrNull { it.label == label }
    }
}

/** 一条候选回复：语气＋正文。 */
data class ScenarioCandidate(
    val tone: ScenarioTone,
    val text: String,
)

/** 场景回复解析结果：判断（意图／风险／建议）＋按语气分的候选。 */
data class ScenarioReplyResult(
    val intent: String,
    /** 风险 0–9；模型没给或给不出数字时为 null（显示“未评估”）。 */
    val risk: Int?,
    val advice: String,
    val candidates: List<ScenarioCandidate>,
) {
    /** 是否至少有一条候选（解析成功的唯一标准）。 */
    fun hasCandidates(): Boolean = candidates.isNotEmpty()
}

/** 候选行头方括号：左为 \u3010，右为 \u3011。 */
private const val CANDIDATE_OPEN = '\u3010'
private const val CANDIDATE_CLOSE = '\u3011'

/** 候选清洗（自研：剥编号／引号／风格前缀）： */
private val CANDIDATE_NUMBERING = Regex("^[\\d]+[.、)．]\\s*")
/** 「稳妥：」「轻松版：」这类模型偶尔回显的风格前缀。冒号前只允许少量非标点填充。 */
private val CANDIDATE_STYLE_LABEL =
    Regex("^[*_#\\s]*(稳妥|轻松|简短|简洁)[^，。！？；、,.!?;：:]{0,5}[*_#\\s]*[:：]\\s*")
private val CANDIDATE_STYLE_LABEL_SHORT =
    Regex("^[*_#\\s]*(简|稳|轻)\\s*(型|洁)?[*_#\\s]*[:：]\\s*")
private val CANDIDATE_QUOTE_PAIRS: List<Pair<Char, Char>> = listOf(
    '"' to '"', '\'' to '\'', '“' to '”', '‘' to '’', '「' to '」', '『' to '』',
)

private fun stripCandidatePrefix(s: String, re: Regex): String {
    val m = re.find(s) ?: return s
    if (m.range.first != 0) return s
    return s.substring(m.range.last + 1)
}

private fun stripCandidateQuotes(s: String): String {
    var t = s
    for ((open, close) in CANDIDATE_QUOTE_PAIRS) {
        if (t.length >= 2 && t.first() == open && t.last() == close) {
            t = t.substring(1, t.length - 1)
        }
    }
    return t
}

/**
 * 一行原始候选 → 一条干净候选（编号 → 引号 → 风格前缀 → 引号，
 * 与原文同顺序；再剥 Jime 的语气名前缀如“行/好的：……”）。
 * 空串返回 null。
 */
fun cleanScenarioCandidate(raw: String, toneLabel: String): String? {
    var t = raw.trim()
    if (t.isEmpty()) return null
    t = stripCandidatePrefix(t, CANDIDATE_NUMBERING)
    t = stripCandidateQuotes(t)
    t = stripCandidatePrefix(t, CANDIDATE_STYLE_LABEL)
    t = stripCandidatePrefix(t, CANDIDATE_STYLE_LABEL_SHORT)
    t = stripCandidateQuotes(t)
    // 方括号后的语气名回显（“行/好的：……”）是多余行头，剥掉。
    t = t.removePrefix("$toneLabel:").removePrefix("$toneLabel：").trim()
    return t.ifEmpty { null }
}

/**
 * 解析模型输出（纯函数）：行头定死为“意图：／风险：／建议：／
 * 方括号语气候选”。全角／半角冒号都认；风险取行内第一个整数，
 * 越界钳到 0–9；未知语气名的方括号行丢弃；空候选行丢弃。
 * 每种语气最多留 2 条（多出的丢弃，先到的为准），总数因此不超过
 * 12 条；缺语气不补（不编造候选）。无候选时返回 null（调用方留原文、不猜）。
 */
fun parseScenarioReply(text: String): ScenarioReplyResult? {
    var intent = ""
    var risk: Int? = null
    var advice = ""
    val candidates = mutableListOf<ScenarioCandidate>()
    // 多行形态：行头后正文为空时，下一无行头行是其正文
    // （模型把候选/建议折到下一行）；已有正文后的无行头行
    // 按原口径忽略（段标题「候选：」等不拼进上一字段）。
    var pendingField: String? = null
    var pendingTone: ScenarioTone? = null
    var pendingToneLabel = ""
    for (rawLine in text.split('\n')) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        when {
            line.startsWith("意图：") || line.startsWith("意图:") -> {
                intent = line.substringAfter('：').substringAfter(':').trim()
                pendingField = if (intent.isEmpty()) "intent" else null
                pendingTone = null
            }
            line.startsWith("风险：") || line.startsWith("风险:") -> {
                val digits = Regex("-?\\d+").find(
                    line.removePrefix("风险：").removePrefix("风险:"),
                )?.value?.toIntOrNull()
                risk = digits?.coerceIn(0, 9)
                pendingField = null; pendingTone = null
            }
            line.startsWith("建议：") || line.startsWith("建议:") -> {
                advice = line.substringAfter('：').substringAfter(':').trim()
                pendingField = if (advice.isEmpty()) "advice" else null
                pendingTone = null
            }
            line.startsWith(CANDIDATE_OPEN) && line.contains(CANDIDATE_CLOSE) -> {
                val label = line.substringAfter(CANDIDATE_OPEN).substringBefore(CANDIDATE_CLOSE)
                val tone = ScenarioTone.fromLabel(label)
                val candidate = tone?.let {
                    cleanScenarioCandidate(line.substringAfter(CANDIDATE_CLOSE), label)
                }
                pendingField = null
                pendingTone = null
                if (tone == null) continue
                if (candidate == null) {
                    // 行头独占一行、正文在下一行：记待填语气。
                    pendingTone = tone
                    pendingToneLabel = label
                    continue
                }
                // 同一条候选只留首次出现（模型偶尔给两条一模一样的）；
                // 每种语气最多 2 条，多出的丢弃（规约：6 种语气各 2 条，共 12 条）。
                if (candidates.none { it.tone == tone && it.text == candidate } &&
                    candidates.count { it.tone == tone } < 2
                ) {
                    candidates.add(ScenarioCandidate(tone, candidate))
                }
            }
            else -> {
                val tone = pendingTone
                when {
                    tone != null -> {
                        val candidate = cleanScenarioCandidate(line, pendingToneLabel)
                        pendingTone = null
                        if (candidate != null &&
                            candidates.none { it.tone == tone && it.text == candidate } &&
                            candidates.count { it.tone == tone } < 2
                        ) {
                            candidates.add(ScenarioCandidate(tone, candidate))
                        }
                    }
                    pendingField == "intent" -> { intent = line; pendingField = null }
                    pendingField == "advice" -> { advice = line; pendingField = null }
                    else -> Unit
                }
            }
        }
    }
    if (candidates.isEmpty()) return null
    return ScenarioReplyResult(intent = intent, risk = risk, advice = advice, candidates = candidates)
}
