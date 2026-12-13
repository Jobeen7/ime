// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.AIConversation
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.database.AIMessage
import com.jobeen.ime.data.database.AIProvider
import com.jobeen.ime.data.database.AIProviderModel
import com.jobeen.ime.data.database.AISystemPrompt
import com.jobeen.ime.data.database.AIUserPrompt

/** AI 备份数据包（7 表全量；纯数据类，不碰 org.json，可主机单测）。 */
data class AiBackupData(
    val providers: List<AIProvider> = emptyList(),
    val models: List<AIProviderModel> = emptyList(),
    val systemPrompts: List<AISystemPrompt> = emptyList(),
    val userPrompts: List<AIUserPrompt> = emptyList(),
    val instructions: List<AIInstruction> = emptyList(),
    val conversations: List<AIConversation> = emptyList(),
    val messages: List<AIMessage> = emptyList(),
)

/**
 * AI 备份编解码的 token 规则（WO52 9.1，凭据红线）：
 *
 * - 导出：[forExport] 把全部服务商 `apiToken` 清空；BackupManager
 *   的 JSON 层据此**不写 `apiToken` 键**（备份文件里既无 token 值，
 *   也无该键名）。
 * - 还原：[providerForRestore] 强制 `apiToken = ""`——即使外来
 *   备份文件里带了 token 字段也丢弃；写回时本机 token 只在 endpoint 未变时保留
 *   （见 [withRetainedToken]），endpoint 被备份改掉则清空、
 *   由使用者重新自填。
 * - 备份清单（manifest）含 AI 计数键（L-32；旧清单无这些键时
 *   校验跳过，不判损坏）。
 *
 * org.json 的读写只在 BackupManager 里做 plumbing（Android 侧，
 * 不进主机单测）；token 规则本身全在这一层，可单测。
 */
object AiBackupCodec {

    /** 导出前脱敏：服务商 token 一律清空。 */
    fun forExport(data: AiBackupData): AiBackupData =
        data.copy(providers = data.providers.map { it.copy(apiToken = "") })

    /** 还原时强制清空 token（外来备份带 token 也丢弃）。 */
    fun providerForRestore(provider: AIProvider): AIProvider =
        provider.copy(apiToken = "")

    /**
     * 还原写回时保留本机 token（纯函数，可单测）：只在还原服务商
     * 与本机同 id 服务商的 endpoint（baseURL＋apiPath 归一后）
     * 完全一致时才保留。备份改了 endpoint（哪怕 id 沿用种子
     * 服务商的固定 id）即不保留——本机 token 不能被备份改绑到
     * 备份指定的地址，改绑后由使用者重新自填。还原行自带
     * token 时原样保留（只有回滚快照经内存补丁带真 token，
     * 外来备份的 token 已在 [providerForRestore] 清空）。
     */
    fun withRetainedToken(restored: AIProvider, local: AIProvider?): AIProvider {
        if (restored.apiToken.isNotEmpty()) return restored
        val retained = local?.apiToken
            ?.takeIf { it.isNotEmpty() && sameEndpoint(restored, local) }
            .orEmpty()
        return restored.copy(apiToken = retained)
    }

    /** endpoint 身份比较：scheme／主机小写、默认端口省略、路径与 apiPath 去首尾斜杠后逐项相等。 */
    private fun sameEndpoint(a: AIProvider, b: AIProvider): Boolean {
        val keyA = endpointKey(a) ?: return false
        val keyB = endpointKey(b) ?: return false
        return keyA == keyB
    }

    private fun endpointKey(provider: AIProvider): List<String>? {
        val uri = runCatching { java.net.URI(provider.baseURL.trim()) }.getOrNull()
            ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase()?.removeSurrounding("[", "]")
            ?.takeIf { it.isNotEmpty() } ?: return null
        // userinfo／query／fragment 也进身份：带这些的地址与干净
        // 地址不是同一 endpoint，不保留 token。
        val defaultPort = if (scheme == "https") 443 else 80
        val port = if (uri.port == -1 || uri.port == defaultPort) "" else uri.port.toString()
        return listOf(
            scheme,
            host,
            port,
            uri.rawPath.orEmpty().trim('/'),
            uri.rawUserInfo.orEmpty(),
            uri.rawQuery.orEmpty(),
            uri.rawFragment.orEmpty(),
            provider.apiPath.trim('/'),
        )
    }

}
