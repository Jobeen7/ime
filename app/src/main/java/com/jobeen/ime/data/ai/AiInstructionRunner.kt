// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.R
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AISystemPrompt
import com.jobeen.ime.data.database.AIUserPrompt
import com.jobeen.ime.data.database.AiSeeds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

private val TEMPLATE_PLACEHOLDER =
    Regex("""\{\{(input|pasteboardContent|selectedText|memoryContext)\}\}""")

/**
 * 模板占位替换（纯函数，可单测）：`{{input}}`→输入文本；
 * `{{pasteboardContent}}`→剪贴板；`{{selectedText}}`→选中文本；
 * `{{memoryContext}}`→军师记忆背景（无命中时为空串，见
 * JevMemoryRepository.buildMemoryContext）。缺省的上下文一律
 * 替换成空串，不留占位原样。
 *
 * 单趟替换：只扫模板本身，插入的值不再重扫——输入文本里字面的
 * `{{pasteboardContent}}` 不会展开成剪贴板内容（模板没引用
 * 剪贴板时，待处理文本拉不进剪贴板／选中／记忆）。
 */
fun renderUserPromptTemplate(
    template: String,
    input: String,
    pasteboardContent: String = "",
    selectedText: String = "",
    memoryContext: String = "",
): String = TEMPLATE_PLACEHOLDER.replace(template) { match ->
    when (match.groupValues[1]) {
        "input" -> input
        "pasteboardContent" -> pasteboardContent
        "selectedText" -> selectedText
        else -> memoryContext
    }
}

/**
 * 去首尾空行（纯函数，可单测）：模板空变量会在渲染结果首尾留下空行
 * （空剪贴板时 `{{input}}\n\n{{pasteboardContent}}` 渲成“文字\n\n”，
 * 空输入时渲成“\n\n文字”），发给模型前去掉；中间的分隔空行原样保留。
 * 空行指空串或只含空白字符的行。
 */
fun trimBlankEdgeLines(text: String): String {
    val lines = text.split('\n')
    val first = lines.indexOfFirst { it.isNotBlank() }
    if (first == -1) return ""
    val last = lines.indexOfLast { it.isNotBlank() }
    return lines.subList(first, last + 1).joinToString("\n")
}

/** token 粗估的四分之一单位版（纯函数）：宽字符 4，其余 1；加和精确，便于预算换算不丢舍入。 */
fun estimateTokenQuarters(text: String): Int {
    var quarters = 0
    for (c in text) {
        quarters += if (c.code >= 0x2E00) 4 else 1
    }
    return quarters
}

/**
 * 按 token 预算截短文本（纯函数，可单测）：从尾部截、保留头部；
 * 返回截后文本与删掉的字符数。预算内原样返回，删 0。
 */
fun truncateTextToTokenBudget(text: String, budgetTokens: Int): Pair<String, Int> =
    truncateTextToQuarterBudget(text, budgetTokens.toLong() * 4)

/** 按四分之一 token 预算截短（纯函数）：与 [truncateTextToTokenBudget] 同合同，预算单位是四分之一 token。 */
fun truncateTextToQuarterBudget(text: String, budgetQuarters: Long): Pair<String, Int> {
    if (budgetQuarters < 0 || estimateTokenQuarters(text).toLong() <= budgetQuarters) return text to 0
    var quarters = 0L
    var end = 0
    for (i in text.indices) {
        quarters += if (text[i].code >= 0x2E00) 4 else 1
        if (quarters > budgetQuarters) break
        end = i + 1
    }
    return text.substring(0, end) to (text.length - end)
}

/**
 * 请求帧开销预留（token 数）：消息 role、JSON 结构等帧开销；
 * 相对 64000／200000 的窗口很小，只防“正好卡线”被拒与粗估舍入。
 */
private const val INPUT_TRUNCATION_SAFETY_MARGIN_TOKENS = 256

/**
 * 输入截断（纯函数，可单测）：输入超上下文窗口时截短输入本身，
 * 返回截后输入与删掉的字符数；窗口内原样返回，删 0。
 *
 * 预算口径全取自服务商现有字段，不凭空定数：总预算＝
 * contextWindow（0＝未设定，不截断）－ maxOutputTokens
 * （>0 时预留给输出；0＝未设定，不预留）－系统提示词估算
 * －帧开销预留。输入之外的部分（模板、剪贴板、记忆背景）
 * 已含在渲染后用户消息的估算里，按实测扣。换算全程用
 * 四分之一 token（整数）；输入尾部空白行极多时，截掉的
 * 可能只是去首尾空行本就会清掉的部分，截后仍以提供方
 * 返回为准（该情形不崩溃，走现有 provider 报错路径）。
 */
fun truncateInputToContextBudget(
    input: String,
    renderedUserText: String,
    systemBody: String?,
    provider: AIProvider,
): Pair<String, Int> {
    val window = provider.contextWindow
    if (window <= 0 || input.isEmpty()) return input to 0
    val reservedOutput = provider.maxOutputTokens.takeIf { it > 0 } ?: 0
    val totalQuarters = estimateTokenQuarters(renderedUserText).toLong() +
        (systemBody?.let(::estimateTokenQuarters)?.toLong() ?: 0L) +
        reservedOutput.toLong() * 4 +
        INPUT_TRUNCATION_SAFETY_MARGIN_TOKENS.toLong() * 4
    val excessQuarters = totalQuarters - window.toLong() * 4
    if (excessQuarters <= 0) return input to 0
    val inputBudgetQuarters = (estimateTokenQuarters(input).toLong() - excessQuarters).coerceAtLeast(0L)
    return truncateTextToQuarterBudget(input, inputBudgetQuarters)
}

/** 指令执行上下文：UI／调用方提供剪贴板与选中文本，执行器本身不碰系统服务。 */
data class AiInstructionContext(
    val pasteboardContent: String = "",
    val selectedText: String = "",
)

/**
 * 去重建上下文（纯函数，可单测）：调用方只传实际用的那一份——
 * context 里与 `input` 相同那段文字不重复传，否则模板会把同一段
 * 文字拼两遍（如 input 已是剪贴板时 `{{input}}\n\n{{pasteboardContent}}`
 * 会发成“文字\n\n文字”）。与 input 不同的那份原样保留。
 * 比较先做空白归一化：只差首尾空白（如尾部换行）也判重；
 * 判重后丢的是重复那份本身，不同的那份仍发原文。
 */
fun dedupInstructionContext(
    input: String,
    pasteboardContent: String = "",
    selectedText: String = "",
): AiInstructionContext = AiInstructionContext(
    pasteboardContent = pasteboardContent.takeIf { it.isNotEmpty() && it.trim() != input.trim() }.orEmpty(),
    selectedText = selectedText.takeIf { it.isNotEmpty() && it.trim() != input.trim() }.orEmpty(),
)

/**
 * 确认框须另行展示的额外载荷（纯函数，可单测）：输入之外、模板
 * 实际会发往服务商的那部分（去重后仍不同于输入、且模板引用了
 * 对应占位符的剪贴板／选中文本）。确认框只展示输入时，剪贴板
 * 内容会被悄悄一并发送；调用方据此在确认文案里另行列出，
 * 模板不引用的不展示（也不会发送）。
 */
fun extraPayloadForConfirmation(
    template: String,
    input: String,
    pasteboardContent: String = "",
    selectedText: String = "",
): AiInstructionContext {
    val deduped = dedupInstructionContext(input, pasteboardContent, selectedText)
    return AiInstructionContext(
        pasteboardContent = deduped.pasteboardContent
            .takeIf { template.contains("{{pasteboardContent}}") }.orEmpty(),
        selectedText = deduped.selectedText
            .takeIf { template.contains("{{selectedText}}") }.orEmpty(),
    )
}

/** 指令执行结果：流式事件原样透传；`resolved` 记录实际用到的三方行（供调用方存对话快照）；`truncatedInputChars`＝输入超上下文窗口被截掉的字符数（0＝没截，调用方据此提示用户）。 */
data class AiInstructionRun(
    val instruction: AIInstruction,
    val systemPrompt: AISystemPrompt?,
    val userPrompt: AIUserPrompt?,
    val events: Flow<AiStreamEvent>,
    val truncatedInputChars: Int = 0,
)

/**
 * AI 指令执行器（WO52 9.1）：4 条内置指令直达剪贴板文本的执行路径。
 * 解析指令 → 系统提示词 body（空＝不发 system 消息）→ 用户提示词模板
 * 渲染（{{input}}＝剪贴板文本）→ 服务商默认模型 → 流式调用。
 * 解析不到服务商／模型时返回单条 Error 事件，不抛异常。
 */
class AiInstructionRunner(
    private val repository: AiDataSource,
    private val client: AiChatClient = OkHttpAiChatClient(),
) {
    suspend fun run(
        instructionId: String,
        input: String,
        context: AiInstructionContext = AiInstructionContext(),
        /**
         * 当前前台应用包名（命令面板传入，见 KawaiiPanel.hostPackageSnapshot）：
         * 按宿主应用微调指令语气／风格（[HostAppInstructionTuning]）；
         * 空串＝未知宿主，不微调。设置页／测速不传，行为与原来一致。
         */
        hostPackage: String = "",
        /**
         * 军师记忆背景（场景回复传入，见 JevMemoryRepository.buildMemoryContext）：
         * 命中的联系人＋笔记＋历史拼成的“已知背景”块；空串＝无命中，
         * 不注入。只经用户提示词模板的 {{memoryContext}} 占位进请求。
         */
        memoryContext: String = "",
    ): AiInstructionRun? {
        val instruction = repository.getInstructionById(instructionId) ?: return null
        val systemPrompt = instruction.systemPromptID?.let { repository.getSystemPromptById(it) }
        val userPrompt = instruction.userPromptID?.let { repository.getUserPromptById(it) }
        val providerId = instruction.providerID
            ?: repository.getDefaultProvider()?.id
            ?: return AiInstructionRun(instruction, systemPrompt, userPrompt, flow {
                emit(AiStreamEvent.Error(code = "no_provider", messageRes = R.string.ai_no_provider))
            })
        val provider = repository.getProviderById(providerId)
            ?: return AiInstructionRun(instruction, systemPrompt, userPrompt, flow {
                emit(AiStreamEvent.Error(code = "no_provider", messageRes = R.string.ai_no_provider))
            })
        val modelId = provider.defaultModelId?.let { repository.getModelById(it)?.modelID }
            ?: repository.getModelsByProviderId(provider.id).firstOrNull { it.isEnabled }?.modelID
            ?: return AiInstructionRun(instruction, systemPrompt, userPrompt, flow {
                emit(AiStreamEvent.Error(code = "no_model", messageRes = R.string.ai_no_model))
            })
        // 按宿主微调只追加一句；无系统提示词的指令不凭空多 system 消息。
        val tunedSystemBody: String? = systemPrompt?.body?.takeIf { it.isNotBlank() }?.let { body ->
            HostAppInstructionTuning.tunedSystemPrompt(body, hostPackage, instruction.id)
        }
        fun renderUserText(inputText: String) = trimBlankEdgeLines(
            renderUserPromptTemplate(
                template = userPrompt?.templateBody ?: "{{input}}",
                input = inputText,
                pasteboardContent = context.pasteboardContent,
                selectedText = context.selectedText,
                memoryContext = memoryContext,
            ),
        )
        val fullUserText = renderUserText(input)
        // 输入超上下文窗口时截短输入本身（预算取自 provider
        // 的 contextWindow／maxOutputTokens），并把截掉的字数
        // 带给调用方提示用户；窗口内不截。
        val (inputToSend, truncatedChars) = truncateInputToContextBudget(
            input, fullUserText, tunedSystemBody, provider,
        )
        val userText = if (truncatedChars > 0) renderUserText(inputToSend) else fullUserText
        val messages = buildList {
            tunedSystemBody?.let { add(AiChatMessage("system", it)) }
            add(AiChatMessage("user", userText))
        }
        return AiInstructionRun(
            instruction, systemPrompt, userPrompt,
            client.stream(
                provider, modelId, messages,
                instructionRequestOptions(instruction.id, inputToSend, instruction.name, instruction.systemPromptID),
            ),
            truncatedChars,
        )
    }
}

/**
 * 按指令的生成选项（纯函数，可单测）：
 * - 翻译／润色／改语气／回复：改写活不需要推理，关思考
 *   （思考 token 全在首字之前，关掉直接省掉那一段等待；
 *   场景回复保留思考待 A/B，不动）。
 * - 输出封顶按指令形态：翻译／润色／改语气输出与输入同量级，
 *   封顶＝输入估算 token×2＋512（中英互译 token 量级相当，
 *   2 倍余量足够），钳在 1024–16384，防模型跑飞长篇；
 *   回复只要 1–3 句，封顶 1024；场景回复固定格式（意图／
 *   风险／建议＋12 条短候选）正文不足千字，但思考 token
 *   计入 max_tokens，封顶放宽到 8192 只防跑飞、不截正文。
 * - 自定义指令：不关思考、不封顶（用户自建的活可能正需要
 *   推理与长输出），只受 provider 自己的 maxOutputTokens 约束。
 */
fun instructionRequestOptions(
    instructionId: String,
    input: String,
    name: String = "",
    systemPromptID: String? = null,
): AiRequestOptions {
    // 已装机行可能经备份还原换了 id：按名称／种子系统提示词 id
    // 同样认出内置指令，关思考不因 id 漂移失效。场景回复除外。
    val kind = when {
        instructionId == AiSeeds.SCENARIO_REPLY_ID || name == "场景回复" ||
            systemPromptID == "00000000-0000-4000-8000-000000000007" -> "scenario"
        instructionId == AiSeeds.REPLY_ID || name == "回复" ||
            systemPromptID == "00000000-0000-4000-8000-000000000006" -> "reply"
        instructionId in setOf(AiSeeds.TRANSLATE_ID, AiSeeds.POLISH_ID, AiSeeds.TONE_ID) ||
            name in setOf("翻译", "润色", "改写语气", "改语气") ||
            systemPromptID in setOf(
                "00000000-0000-4000-8000-000000000003",
                "00000000-0000-4000-8000-000000000004",
                "00000000-0000-4000-8000-000000000005",
            ) -> "rewrite"
        else -> "custom"
    }
    return when (kind) {
        "rewrite" -> AiRequestOptions(disableThinking = true, maxOutputTokens = scaledOutputCap(input))
        "reply" -> AiRequestOptions(disableThinking = true, maxOutputTokens = 1024)
        "scenario" -> AiRequestOptions(disableThinking = false, maxOutputTokens = 8192)
        else -> AiRequestOptions()
    }
}

/** 改写类输出封顶（纯函数）：输入估算 token 的 2 倍＋512，钳 1024–16384。 */
internal fun scaledOutputCap(input: String): Int {
    val inputTokens = (estimateTokenQuarters(input) + 3) / 4
    return (inputTokens * 2 + 512).coerceIn(1024, 16384)
}
