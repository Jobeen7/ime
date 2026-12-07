// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.R
import com.jobeen.ime.data.database.AIInstruction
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

/** 指令执行结果：流式事件原样透传；`resolved` 记录实际用到的三方行（供调用方存对话快照）。 */
data class AiInstructionRun(
    val instruction: AIInstruction,
    val systemPrompt: AISystemPrompt?,
    val userPrompt: AIUserPrompt?,
    val events: Flow<AiStreamEvent>,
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
        val messages = buildList {
            systemPrompt?.body?.takeIf { it.isNotBlank() }?.let { body ->
                // 按宿主微调只追加一句；无系统提示词的指令不凭空多 system 消息。
                val tuned = HostAppInstructionTuning.tunedSystemPrompt(body, hostPackage, instruction.id)
                add(AiChatMessage("system", tuned))
            }
            val userText = trimBlankEdgeLines(
                renderUserPromptTemplate(
                    template = userPrompt?.templateBody ?: "{{input}}",
                    input = input,
                    pasteboardContent = context.pasteboardContent,
                    selectedText = context.selectedText,
                    memoryContext = memoryContext,
                ),
            )
            add(AiChatMessage("user", userText))
        }
        return AiInstructionRun(instruction, systemPrompt, userPrompt, client.stream(provider, modelId, messages))
    }
}
