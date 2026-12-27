// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.AiSeeds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 场景回复解析单测：模型输出格式（意图／风险／建议／6 语气各 2 条）
 * 与 AiSeeds 里的系统提示词同款；解析只认行头，不猜。
 */
class ScenarioReplyTest {

    private fun fullOutput(risk: String = "7"): String = """
        意图：对方在试探你是不是还喜欢她
        风险：$risk
        建议：先别表态，问清楚她的意思再说
        候选：
        【行/好的】好呀，那就这么定了
        【行/好的】行，我这边没问题
        【算了/婉拒】今天不太方便，改天吧
        【算了/婉拒】算了，这事还是先放放
        【啥情况/追问】你这话是什么意思？
        【啥情况/追问】怎么突然问这个？
        【接梗/调侃】你这是在考我吗
        【接梗/调侃】哈哈，被你看穿了
        【硬气回怼/催办】这事你得先给个说法
        【硬气回怼/催办】别绕了，直接说重点
        【正式得体】感谢您的消息，我会尽快确认后回复您
        【正式得体】收到，我这边会认真考虑后给您答复
    """.trimIndent()

    @Test
    fun fullOutputParsesToTwelveCandidates() {
        val result = parseScenarioReply(fullOutput())
        checkNotNull(result)
        assertEquals("对方在试探你是不是还喜欢她", result.intent)
        assertEquals(7, result.risk)
        assertEquals("先别表态，问清楚她的意思再说", result.advice)
        assertEquals(12, result.candidates.size)
        assertTrue(result.hasCandidates())
        // 6 种语气各 2 条，顺序与输出一致。
        val tones = result.candidates.map { it.tone }
        assertEquals(ScenarioTone.entries.flatMap { listOf(it, it) }, tones)
        assertEquals("好呀，那就这么定了", result.candidates[0].text)
        assertEquals("收到，我这边会认真考虑后给您答复", result.candidates[11].text)
    }

    @Test
    fun riskClampedToZeroNine() {
        assertEquals(9, parseScenarioReply(fullOutput("12"))?.risk)
        assertEquals(0, parseScenarioReply(fullOutput("-3"))?.risk)
        assertEquals(0, parseScenarioReply(fullOutput("0"))?.risk)
        assertEquals(9, parseScenarioReply(fullOutput("9"))?.risk)
    }

    @Test
    fun riskWithoutDigitsIsNull() {
        val result = parseScenarioReply(fullOutput("很高"))
        checkNotNull(result)
        assertNull(result.risk)
        assertEquals(12, result.candidates.size)
    }

    @Test
    fun halfWidthColonsAccepted() {
        val result = parseScenarioReply(
            "意图:对方在开玩笑\n风险:3\n建议:跟着接梗就行\n【接梗/调侃】哈哈，你赢了",
        )
        checkNotNull(result)
        assertEquals("对方在开玩笑", result.intent)
        assertEquals(3, result.risk)
        assertEquals("跟着接梗就行", result.advice)
        assertEquals(1, result.candidates.size)
    }

    @Test
    fun intentContainingColonNotTruncated() {
        val result = parseScenarioReply(
            "意图：对方说：明天见\n风险：1\n建议：回一句就行\n【行/好的】好，明天见",
        )
        checkNotNull(result)
        assertEquals("对方说：明天见", result.intent)
    }

    @Test
    fun missingJudgementStillParsesWithCandidates() {
        val result = parseScenarioReply("【行/好的】好呀")
        checkNotNull(result)
        assertEquals("", result.intent)
        assertNull(result.risk)
        assertEquals("", result.advice)
        assertEquals(1, result.candidates.size)
    }

    @Test
    fun noCandidatesReturnsNull() {
        assertNull(parseScenarioReply("意图：对方在闲聊\n风险：0\n建议：随便回一句"))
        assertNull(parseScenarioReply(""))
        assertNull(parseScenarioReply("今天天气不错"))
    }

    @Test
    fun unknownToneAndEmptyCandidateIgnored() {
        val result = parseScenarioReply(
            "意图：x\n风险：2\n建议：y\n" +
                "【不存在的语气】这条不要\n" +
                "【行/好的】\n" +
                "【行/好的】  好呀  \n" +
                "这行没有行头，直接忽略",
        )
        checkNotNull(result)
        assertEquals(1, result.candidates.size)
        assertEquals("好呀", result.candidates[0].text)
    }

    @Test
    fun systemPromptContainsAllToneLabels() {
        // 防漂移：AiSeeds 里的场景回复系统提示词必须逐字含 6 种语气名，
        // 否则模型输出的方括号行头与解析器对不上。
        val prompt = AiSeeds.systemPrompts.first { it.name == "场景回复" }
        for (tone in ScenarioTone.entries) {
            assertTrue("系统提示词应含语气“${tone.label}”", prompt.body.contains("【${tone.label}】"))
        }
    }

    @Test
    fun candidateCleaningStripsNumberingQuotesAndStyleLabels() {
        // 清洗顺序与简版 CandidateParser 同：编号 → 引号 → 风格前缀 → 引号，
        // 再加 Jime 的语气名前缀剥离。
        val result = parseScenarioReply(
            "意图：x\n风险：2\n建议：y\n" +
                "【行/好的】1. 好呀\n" +
                "【行/好的】“行，我这边没问题”\n" +
                "【算了/婉拒】稳妥：今天不太方便\n" +
                "【算了/婉拒】简洁：算了，先放放\n" +
                "【啥情况/追问】啥情况/追问：怎么突然问这个？\n",
        )
        checkNotNull(result)
        assertEquals(5, result.candidates.size)
        assertEquals("好呀", result.candidates[0].text)
        assertEquals("行，我这边没问题", result.candidates[1].text)
        assertEquals("今天不太方便", result.candidates[2].text)
        assertEquals("算了，先放放", result.candidates[3].text)
        assertEquals("怎么突然问这个？", result.candidates[4].text)
    }

    @Test
    fun duplicateCandidatesKeptOnce() {
        val result = parseScenarioReply(
            "【行/好的】好呀\n【行/好的】好呀\n【行/好的】行，没问题",
        )
        checkNotNull(result)
        assertEquals(2, result.candidates.size)
        assertEquals("好呀", result.candidates[0].text)
        assertEquals("行，没问题", result.candidates[1].text)
    }

    @Test
    fun thirdCandidateOfOneToneIsDropped() {
        // 模型多给时每种语气最多留 2 条（先到的为准），总数不超过 12 条。
        val result = parseScenarioReply(
            "【行/好的】第一条\n【行/好的】第二条\n【行/好的】第三条应丢弃\n" +
                "【正式得体】正式一条",
        )
        checkNotNull(result)
        assertEquals(3, result.candidates.size)
        assertEquals(listOf("第一条", "第二条", "正式一条"), result.candidates.map { it.text })
    }

    @Test
    fun systemPromptContainsRiskScaleIntentsAndExamples() {
        val prompt = AiSeeds.systemPrompts.first { it.name == "场景回复" }
        // 风险量表自研表述（0 与 9 两端锚点，.53 重写）。
        assertTrue(prompt.body.contains("0 随便回都不会出事"))
        assertTrue(prompt.body.contains("9 先别急着回，想清楚再说"))
        // 8 类意图（暧昧/对象场景版）都在。
        for (intent in listOf(
            "闲聊", "关心问候", "示好调情", "想你了", "约见面", "抱怨不满", "要解释", "确认关系",
        )) {
            assertTrue("系统提示词应含意图“$intent”", prompt.body.contains(intent))
        }
        // few-shot 例子（中性对话，无真实用户信息）。
        assertTrue(prompt.body.contains("周末去爬山不"))
        assertTrue(prompt.body.contains("你怎么又不回消息"))
    }

    @Test
    fun toneLabelsAreSix() {
        assertEquals(6, ScenarioTone.LABELS.size)
        assertEquals(6, ScenarioTone.LABELS.distinct().size)
    }

    @Test
    fun multilineHeaderAloneBodyOnNextLine() {
        val result = parseScenarioReply(
            "意图：约见面\n建议：\n先确认时间再定地点\n" +
                "【行/好的】\n好啊，周六见\n【正式得体】好的，周六见。",
        )
        checkNotNull(result)
        assertEquals("先确认时间再定地点", result.advice)
        assertEquals("好啊，周六见", result.candidates[0].text)
        assertEquals(2, result.candidates.size)
    }

}
