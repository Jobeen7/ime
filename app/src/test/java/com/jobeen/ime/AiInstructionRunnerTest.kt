// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.ai.AiChatClient
import com.jobeen.ime.data.ai.AiChatMessage
import com.jobeen.ime.data.ai.AiDataSource
import com.jobeen.ime.data.ai.AiInstructionContext
import com.jobeen.ime.data.ai.AiInstructionRunner
import com.jobeen.ime.data.ai.AiRequestOptions
import com.jobeen.ime.data.ai.instructionRequestOptions
import com.jobeen.ime.data.ai.scaledOutputCap
import com.jobeen.ime.data.ai.AiStreamEvent
import com.jobeen.ime.data.ai.dedupInstructionContext
import com.jobeen.ime.data.ai.extraPayloadForConfirmation
import com.jobeen.ime.data.ai.estimateTokenQuarters
import com.jobeen.ime.data.ai.estimateTokenQuarters
import com.jobeen.ime.data.ai.renderUserPromptTemplate
import com.jobeen.ime.data.ai.trimBlankEdgeLines
import com.jobeen.ime.data.ai.truncateInputToContextBudget
import com.jobeen.ime.data.ai.truncateTextToTokenBudget
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AIProviderModel
import com.jobeen.ime.data.database.AISystemPrompt
import com.jobeen.ime.data.database.AIUserPrompt
import com.jobeen.ime.data.database.AiSeeds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 指令执行单测（WO52 9.1）：5 条种子指令各调一遍（mock 客户端，
 * 不碰真网络）——验系统消息＝指令绑定的系统提示词 body、用户消息＝
 * 模板渲染（{{input}}＝剪贴板文本）、模型＝服务商默认模型。
 */
class AiInstructionRunnerTest {

    /** 以种子数据为底的假数据源＋记录请求参数的假客户端。 */
    private class FakeSource : AiDataSource {
        override suspend fun getInstructionById(id: String): AIInstruction? =
            AiSeeds.instructions.firstOrNull { it.id == id }

        override suspend fun getSystemPromptById(id: String): AISystemPrompt? =
            AiSeeds.systemPrompts.firstOrNull { it.id == id }

        override suspend fun getUserPromptById(id: String): AIUserPrompt? =
            AiSeeds.userPrompts.firstOrNull { it.id == id }

        override suspend fun getDefaultProvider(): AIProvider? = AiSeeds.providers.single()

        override suspend fun getProviderById(id: String): AIProvider? =
            AiSeeds.providers.firstOrNull { it.id == id }

        override suspend fun getModelById(id: String): AIProviderModel? =
            AiSeeds.models.firstOrNull { it.id == id }

        override suspend fun getModelsByProviderId(providerId: String): List<AIProviderModel> =
            AiSeeds.models.filter { it.providerId == providerId }

        override suspend fun getAllModels(): List<AIProviderModel> = AiSeeds.models
    }

    private class CapturingClient : AiChatClient {
        var lastProvider: AIProvider? = null
        var lastModelId: String? = null
        var lastMessages: List<AiChatMessage>? = null
        var lastOptions: AiRequestOptions? = null

        override fun stream(
            provider: AIProvider,
            modelId: String,
            messages: List<AiChatMessage>,
            options: AiRequestOptions,
        ): Flow<AiStreamEvent> {
            lastProvider = provider
            lastModelId = modelId
            lastMessages = messages
            lastOptions = options
            return flowOf(AiStreamEvent.Delta("ok"), AiStreamEvent.Done)
        }
    }

    @Test
    fun instructionOptions_rewriteDisablesThinkingScenarioKeeps() {
        // 翻译／润色／改语气／回复关思考；场景回复保留思考待 A/B。
        for (id in listOf(
            AiSeeds.TRANSLATE_ID, AiSeeds.POLISH_ID,
            AiSeeds.TONE_ID, AiSeeds.REPLY_ID,
        )) {
            assertTrue(instructionRequestOptions(id, "你好").disableThinking)
        }
        val scenario = instructionRequestOptions(AiSeeds.SCENARIO_REPLY_ID, "你好")
        assertEquals(false, scenario.disableThinking)
        assertEquals(8192, scenario.maxOutputTokens)
        assertEquals(1024, instructionRequestOptions(AiSeeds.REPLY_ID, "你好").maxOutputTokens)
        // 已装机行 id 被备份还原换掉时，按种子系统提示词 id 仍认出内置改写指令；
        // 只同名（自建「润色」）不认，不误关思考。
        assertEquals(
            false,
            instructionRequestOptions("restored-id", "你好", name = "润色").disableThinking,
        )
        assertTrue(
            instructionRequestOptions(
                "restored-id", "你好",
                systemPromptID = "00000000-0000-4000-8000-000000000004",
            ).disableThinking,
        )
        // 自建同名「场景回复」同样不按名称认（按自定义口径：不关思考、不封顶）。
        assertEquals(
            null,
            instructionRequestOptions("restored-id", "你好", name = "场景回复").maxOutputTokens,
        )
        // 自定义指令：不关思考、不封顶。
        val custom = instructionRequestOptions("custom-id", "你好")
        assertEquals(false, custom.disableThinking)
        assertEquals(null, custom.maxOutputTokens)
        // 改写封顶随输入缩放、钳 1024–16384。
        assertEquals(1024, scaledOutputCap("你好"))
        assertEquals(16384, scaledOutputCap("你".repeat(100_000)))
        val mid = scaledOutputCap("你".repeat(2000))
        assertTrue(mid in 1025..16383)
    }

    @Test
    fun templateRender() {
        assertEquals(
            "译\n\nHello world",
            renderUserPromptTemplate("{{input}}\n\n{{pasteboardContent}}", "译", pasteboardContent = "Hello world"),
        )
        assertEquals("只输入", renderUserPromptTemplate("{{input}}", "只输入"))
        // 缺省的上下文替换成空串，不留占位原样
        assertEquals("a\n\n", renderUserPromptTemplate("{{input}}\n\n{{pasteboardContent}}", "a"))
        assertEquals(
            "x\n\ny",
            renderUserPromptTemplate("{{input}}\n\n{{selectedText}}", "x", selectedText = "y"),
        )
    }

    @Test
    fun templateRender_insertedValuesNotRescanned() {
        // 输入里字面的占位符不展开：模板没引用剪贴板时，输入文本拉不进剪贴板内容。
        assertEquals(
            "{{pasteboardContent}}",
            renderUserPromptTemplate("{{input}}", "{{pasteboardContent}}", pasteboardContent = "secret"),
        )
        assertEquals(
            "{{selectedText}}{{memoryContext}}",
            renderUserPromptTemplate(
                "{{pasteboardContent}}", "x",
                pasteboardContent = "{{selectedText}}{{memoryContext}}",
                selectedText = "sel", memoryContext = "mem",
            ),
        )
        // 模板自身的占位符照常替换；未知占位符与 $、反斜杠原样保留。
        assertEquals(
            "a $1 \\ {{unknown}} b",
            renderUserPromptTemplate("{{input}} {{unknown}} {{pasteboardContent}}", "a $1 \\", pasteboardContent = "b"),
        )
    }

    @Test
    fun extraPayloadForConfirmation_onlyWhatTemplateSends() {
        // 选中文字是输入、剪贴板不同且模板引用剪贴板：确认框须另行展示剪贴板。
        val extra = extraPayloadForConfirmation(
            template = "{{input}}\n\n{{pasteboardContent}}",
            input = "selected", pasteboardContent = "clip-secret", selectedText = "selected",
        )
        assertEquals("clip-secret", extra.pasteboardContent)
        assertEquals("", extra.selectedText)
        // 模板不引用剪贴板：剪贴板不发送，确认框也不展示。
        assertEquals(
            "",
            extraPayloadForConfirmation("{{input}}", "selected", "clip-secret", "selected").pasteboardContent,
        )
        // 剪贴板就是输入本身：不重复展示。
        assertEquals(
            "",
            extraPayloadForConfirmation("{{input}}\n\n{{pasteboardContent}}", "clip", "clip", "").pasteboardContent,
        )
    }

    @Test
    fun allFiveSeedInstructionsRunOnce() = runBlocking {
        val source = FakeSource()
        val client = CapturingClient()
        val runner = AiInstructionRunner(source, client)
        val clipboard = "Hello world"
        val expectedSystem = mapOf(
            "翻译" to AiSeeds.systemPrompts.first { it.name == "翻译" }.body,
            "润色" to AiSeeds.systemPrompts.first { it.name == "润色" }.body,
            "改写语气" to AiSeeds.systemPrompts.first { it.name == "改语气" }.body,
            "回复" to AiSeeds.systemPrompts.first { it.name == "回复" }.body,
            "场景回复" to AiSeeds.systemPrompts.first { it.name == "场景回复" }.body,
        )
        for (instruction in AiSeeds.instructions) {
            val run = runner.run(
                instructionId = instruction.id,
                input = clipboard,
                context = AiInstructionContext(pasteboardContent = clipboard),
            )
            checkNotNull(run) { "指令 ${instruction.name} 应能解析" }
            val events = run.events.toList()
            assertEquals(
                "指令 ${instruction.name} 应收到 mock 的 Delta＋Done",
                listOf(AiStreamEvent.Delta("ok"), AiStreamEvent.Done), events,
            )
            assertEquals("GLM", client.lastProvider?.name)
            assertEquals("glm-4.7-flash", client.lastModelId)
            val messages = client.lastMessages!!
            assertEquals("指令 ${instruction.name} 应发 system＋user 两条消息", 2, messages.size)
            assertEquals("system", messages[0].role)
            assertEquals(expectedSystem[instruction.name], messages[0].content)
            assertEquals("user", messages[1].role)
            // 场景回复有自己的用户提示词模板（记忆背景＋“对方发来的消息：”），
            // 其余 4 条是 “输入\n\n剪贴板”。
            val expectedUser = if (instruction.name == "场景回复") {
                "对方发来的消息：\n$clipboard"
            } else {
                "$clipboard\n\n$clipboard"
            }
            assertEquals("指令 ${instruction.name} 用户消息应按模板渲染", expectedUser, messages[1].content)
        }
    }

    @Test
    fun runScenarioReply_passesMemoryContextIntoUserMessage() = runBlocking {
        val client = CapturingClient()
        val runner = AiInstructionRunner(FakeSource(), client)
        val scenario = AiSeeds.instructions.first { it.name == "场景回复" }
        val run = runner.run(
            instructionId = scenario.id,
            input = "晚上有空吗",
            context = AiInstructionContext(pasteboardContent = "晚上有空吗"),
            memoryContext = "已知背景（只用下面这些事实，不要编造背景里没有的事实）：\n对方是小红，关系：暧昧对象\n",
        )
        checkNotNull(run)
        run.events.toList()
        val messages = client.lastMessages!!
        assertEquals("user", messages[1].role)
        // 记忆背景在前、对方消息在后，模型先看背景再看原话。
        assertTrue(messages[1].content.startsWith("已知背景"))
        assertTrue(messages[1].content.contains("对方是小红"))
        assertTrue(messages[1].content.contains("对方发来的消息：\n晚上有空吗"))
        // 空记忆背景时不留占位空行。
        val runEmpty = runner.run(
            instructionId = scenario.id,
            input = "晚上有空吗",
            context = AiInstructionContext(pasteboardContent = "晚上有空吗"),
        )
        checkNotNull(runEmpty)
        runEmpty.events.toList()
        assertEquals("对方发来的消息：\n晚上有空吗", client.lastMessages!![1].content)
    }

    @Test
    fun runWithHostPackageTunesSystemPrompt() = runBlocking {
        val source = FakeSource()
        val client = CapturingClient()
        val runner = AiInstructionRunner(source, client)
        val reply = AiSeeds.instructions.first { it.name == "回复" }
        val systemBody = AiSeeds.systemPrompts.first { it.name == "回复" }.body
        // 微信里跑回复：系统提示词后追加一句聊天口吻微调。
        val run = runner.run(
            instructionId = reply.id,
            input = "你好",
            context = AiInstructionContext(),
            hostPackage = "com.tencent.mm",
        )
        checkNotNull(run)
        run.events.toList()
        val messages = client.lastMessages!!
        assertEquals("system", messages[0].role)
        assertTrue(messages[0].content.startsWith(systemBody))
        assertTrue(messages[0].content.contains("当前在聊天应用里回复"))
        // 邮件里跑回复：追加的是正式口吻，不是聊天口吻。
        val runMail = runner.run(
            instructionId = reply.id,
            input = "你好",
            context = AiInstructionContext(),
            hostPackage = "com.google.android.gm",
        )
        checkNotNull(runMail)
        runMail.events.toList()
        assertTrue(client.lastMessages!![0].content.contains("当前在邮件里回复"))
        // 未知宿主：系统提示词原样，不追加。
        val runOther = runner.run(
            instructionId = reply.id,
            input = "你好",
            context = AiInstructionContext(),
            hostPackage = "com.example.unknown",
        )
        checkNotNull(runOther)
        runOther.events.toList()
        assertEquals(systemBody, client.lastMessages!![0].content)
    }

    @Test
    fun dedupInstructionContext_dropsDuplicatesOfInput() {
        // 没选中：input 已是剪贴板，pasteboard 不重复传
        assertEquals(
            AiInstructionContext(pasteboardContent = "", selectedText = ""),
            dedupInstructionContext(input = "Hello", pasteboardContent = "Hello"),
        )
        // 有选中：input＝选中，剪贴板是另一份、留着；选中本身不重复传
        assertEquals(
            AiInstructionContext(pasteboardContent = "clip", selectedText = ""),
            dedupInstructionContext(input = "sel", pasteboardContent = "clip", selectedText = "sel"),
        )
        // 三份各不相同：原样保留
        assertEquals(
            AiInstructionContext(pasteboardContent = "b", selectedText = "c"),
            dedupInstructionContext(input = "a", pasteboardContent = "b", selectedText = "c"),
        )
        // 全空：原样
        assertEquals(
            AiInstructionContext(pasteboardContent = "", selectedText = ""),
            dedupInstructionContext(input = ""),
        )
    }

    @Test
    fun dedupInstructionContext_treatsWhitespaceOnlyDifferenceAsDuplicate() {
        // 剪贴板只差尾部换行 → 判重，不重复传
        assertEquals(
            AiInstructionContext(pasteboardContent = "", selectedText = ""),
            dedupInstructionContext(input = "Hello", pasteboardContent = "Hello\n"),
        )
        // 选中只差首尾空白 → 判重；剪贴板是另一份、原样保留
        assertEquals(
            AiInstructionContext(pasteboardContent = "clip", selectedText = ""),
            dedupInstructionContext(input = "sel", pasteboardContent = "clip", selectedText = "  sel  "),
        )
        // 只差空白但内容不同 → 原样保留（发原文）
        assertEquals(
            AiInstructionContext(pasteboardContent = "b ", selectedText = "c"),
            dedupInstructionContext(input = "a", pasteboardContent = "b ", selectedText = "c"),
        )
    }

    @Test
    fun runWithDedupedContext_sendsInputOnce() = runBlocking {
        val client = CapturingClient()
        val runner = AiInstructionRunner(FakeSource(), client)
        val clipboard = "Hello world"
        val run = runner.run(
            instructionId = AiSeeds.instructions.first { it.name == "翻译" }.id,
            input = clipboard,
            context = dedupInstructionContext(input = clipboard, pasteboardContent = clipboard),
        )
        checkNotNull(run)
        run.events.toList()
        val messages = client.lastMessages!!
        assertEquals(2, messages.size)
        assertEquals("user", messages[1].role)
        // 同一段只发一次（不再是 "Hello world\n\nHello world"），
        // 且去重后空剪贴板留下的尾部空行也去掉（不再是 "Hello world\n\n"）
        assertEquals(clipboard, messages[1].content)
    }

    @Test
    fun userMessageTrimsBlankEdgeLines() {
        // 空剪贴板：渲染出 "a\n\n"，发出去是 "a"（无尾部空行）
        assertEquals(
            "a",
            trimBlankEdgeLines(renderUserPromptTemplate("{{input}}\n\n{{pasteboardContent}}", "a")),
        )
        // 空输入：渲染出 "\n\nx"，发出去是 "x"（无头部空行）
        assertEquals(
            "x",
            trimBlankEdgeLines(
                renderUserPromptTemplate("{{input}}\n\n{{pasteboardContent}}", "", pasteboardContent = "x"),
            ),
        )
        // 两者都有：中间分隔保留
        assertEquals(
            "a\n\nb",
            trimBlankEdgeLines(
                renderUserPromptTemplate("{{input}}\n\n{{pasteboardContent}}", "a", pasteboardContent = "b"),
            ),
        )
    }

    @Test
    fun runWithEmptyInput_sendsNoLeadingBlankLine() = runBlocking {
        val client = CapturingClient()
        val runner = AiInstructionRunner(FakeSource(), client)
        val run = runner.run(
            instructionId = AiSeeds.instructions.first { it.name == "翻译" }.id,
            input = "",
            context = AiInstructionContext(pasteboardContent = "x"),
        )
        checkNotNull(run)
        run.events.toList()
        val messages = client.lastMessages!!
        assertEquals(2, messages.size)
        assertEquals("user", messages[1].role)
        // 渲染出 "\n\nx"，发出去是 "x"（无头部空行）
        assertEquals("x", messages[1].content)
    }

    @Test
    fun unknownInstructionReturnsNull() = runBlocking {
        val runner = AiInstructionRunner(FakeSource(), CapturingClient())
        assertEquals(null, runner.run("no-such-id", "x"))
    }

    @Test
    fun emptySystemPromptSendsNoSystemMessage() = runBlocking {
        val source = object : AiDataSource by FakeSource() {
            override suspend fun getInstructionById(id: String): AIInstruction? =
                AiSeeds.instructions.first { it.name == "翻译" }
                    .copy(systemPromptID = AiSeeds.systemPrompts.first { it.name == "无 System Prompt" }.id)
        }
        val client = CapturingClient()
        val runner = AiInstructionRunner(source, client)
        val run = runner.run(
            instructionId = AiSeeds.instructions.first { it.name == "翻译" }.id,
            input = "hi",
            context = AiInstructionContext(pasteboardContent = "hi"),
        )
        checkNotNull(run)
        run.events.toList()
        // “无 System Prompt” body 为空，不发 system 消息，只剩 user 一条
        assertEquals(1, client.lastMessages!!.size)
        assertEquals("user", client.lastMessages!!.single().role)
        assertEquals("hi\n\nhi", client.lastMessages!!.single().content)
    }

    @Test
    fun missingProviderEmitsNoProviderError() = runBlocking {
        val source = object : AiDataSource by FakeSource() {
            override suspend fun getDefaultProvider(): AIProvider? = null
            override suspend fun getProviderById(id: String): AIProvider? = null
        }
        val runner = AiInstructionRunner(source, CapturingClient())
        val run = runner.run(
            instructionId = AiSeeds.instructions.first { it.name == "翻译" }.id,
            input = "hi",
        )
        checkNotNull(run)
        val events = run.events.toList()
        assertEquals(1, events.size)
        val error = events.single() as AiStreamEvent.Error
        assertEquals("no_provider", error.code)
        assertTrue(events.none { it is AiStreamEvent.Delta })
    }

    @Test
    fun estimateTokenQuarters_countsChineseAsFourAndAsciiAsOne() {
        assertEquals(0, estimateTokenQuarters(""))
        assertEquals(4, estimateTokenQuarters("测"))
        assertEquals(8, estimateTokenQuarters("测测"))
        assertEquals(4, estimateTokenQuarters("abcd"))
        assertEquals(2, estimateTokenQuarters("ab"))
        assertEquals(5, estimateTokenQuarters("测a"))
    }

    @Test
    fun truncateTextToTokenBudget_truncatesFromTail() {
        assertEquals("测测测" to 2, truncateTextToTokenBudget("测测测测测", 3))
        assertEquals("abc" to 0, truncateTextToTokenBudget("abc", 10))
        assertEquals("" to 2, truncateTextToTokenBudget("测测", 0))
        assertEquals("" to 0, truncateTextToTokenBudget("", 5))
    }

    @Test
    fun truncateInputToContextBudget_unsetWindowDoesNotTruncate() {
        // 种子有 2 个服务商（DeepSeek／GLM），不用 single()（会抛）。
        val provider = AiSeeds.providers.first { it.isDefault }.copy(contextWindow = 0)
        val input = "测".repeat(5000)
        assertEquals(input to 0, truncateInputToContextBudget(input, input, "sys", provider))
    }

    /** 种子服务商改窗口的小窗数据源（其余读法与 FakeSource 相同）。 */
    private fun smallWindowSource(window: Int): AiDataSource {
        // 种子有 2 个服务商（DeepSeek／GLM），不用 single()（会抛）。
        val small = AiSeeds.providers.first { it.isDefault }.copy(contextWindow = window)
        return object : AiDataSource by FakeSource() {
            override suspend fun getDefaultProvider(): AIProvider? = small
            override suspend fun getProviderById(id: String): AIProvider? = small
        }
    }

    @Test
    fun run_truncatesOverlongInputAndReportsChars() = runBlocking {
        val client = CapturingClient()
        val runner = AiInstructionRunner(smallWindowSource(window = 2000), client)
        val instruction = AiSeeds.instructions.first { it.name == "翻译" }
        val input = "测".repeat(5000)
        val run = runner.run(
            instructionId = instruction.id,
            input = input,
            context = AiInstructionContext(),
        )
        checkNotNull(run)
        run.events.toList()
        assertTrue("超窗应截断", run.truncatedInputChars > 0)
        val sent = client.lastMessages!!.single { it.role == "user" }.content
        // 截掉的字数＝原文长－发出长；截后是原文前缀（从尾部截）。
        assertEquals(input.length - run.truncatedInputChars, sent.length)
        assertTrue(input.startsWith(sent))
        // 截后必落窗内（按同一四分之一 token 口径精确算）。
        val systemBody = AiSeeds.systemPrompts.first { it.name == "翻译" }.body
        assertTrue(
            "截后应落窗内",
            estimateTokenQuarters(sent) + estimateTokenQuarters(systemBody) + 256 * 4 <= 2000 * 4,
        )
    }

    @Test
    fun run_doesNotTruncateWhenWindowUnset() = runBlocking {
        val client = CapturingClient()
        val runner = AiInstructionRunner(smallWindowSource(window = 0), client)
        val instruction = AiSeeds.instructions.first { it.name == "翻译" }
        val input = "测".repeat(5000)
        val run = runner.run(
            instructionId = instruction.id,
            input = input,
            context = AiInstructionContext(),
        )
        checkNotNull(run)
        run.events.toList()
        assertEquals(0, run.truncatedInputChars)
        assertEquals(input, client.lastMessages!!.single { it.role == "user" }.content)
    }
}
