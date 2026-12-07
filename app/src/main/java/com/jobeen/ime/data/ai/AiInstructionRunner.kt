// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.R
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AISystemPrompt
import com.jobeen.ime.data.database.AIUserPrompt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** 模板占位替换（纯函数，可单测）：`{{input}}`→输入文本；`{{pasteboardContent}}`→剪贴板；`{{selectedText}}`→选中文本；`{{memoryContext}}`→军师记忆背景（无命中时为空串，见 JevMemoryRepository.buildMemoryContext）。缺省的上下文一律替换成空串，不留占位原样。 */
fun renderUserPromptTemplate(
    template: String,
    input: String,
    pasteboardContent: String = "",
    selectedText: String = "",
    memoryContext: String = "",
): String = template
    .replace("{{input}}", input)
    .replace("{{pasteboardContent}}", pasteboardContent)
    .replace("{{selectedText}}", selectedText)
    .replace("{{memoryContext}}", memoryContext)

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

/**
 * token 数粗估（纯函数，可单测）：中文／全角字符按 1 token，
 * 其余字符按 1/4 token（英文约 4 字符 1 token）；以四分之一
 * token 为单位累加、最后向上取整。只是防超上下文窗口的粗估，
 * 不是分词器实测——宁可高估（早截）不可低估（超窗）。
 * 宽字符口径：码点 ≥ 0x2E00（CJK、韩文、全角区）。
 */
fun estimateTokenCount(text: String): Int = (estimateTokenQuarters(text) + 3) / 4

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
            client.stream(provider, modelId, messages), truncatedChars,
        )
    }
}
