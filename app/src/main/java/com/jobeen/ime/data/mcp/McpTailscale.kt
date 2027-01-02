// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.content.Context
import com.jobeen.ime.tsbridge.Tsbridge
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber

/** 内嵌 Tailscale 节点状态（Go 桥 Status JSON 的解析结果）。 */
data class McpTailscaleStatus(
    val state: String = "stopped",
    val authUrl: String = "",
    val dnsName: String = "",
    val ips: List<String> = emptyList(),
    val certReady: Boolean = false,
    val error: String = "",
) {
    val isRunning: Boolean get() = state == "Running"
    val needsLogin: Boolean get() = state == "NeedsLogin" || authUrl.isNotEmpty()

    /** HTTPS 接入地址（证书就绪且有 MagicDNS 名时才给）。 */
    val endpoint: String?
        get() = if (certReady && dnsName.isNotEmpty()) {
            "https://$dnsName/mcp"
        } else {
            null
        }

    companion object {
        fun parse(raw: String): McpTailscaleStatus {
            val obj = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
                as? JsonObject ?: return McpTailscaleStatus(error = "状态解析失败")
            fun str(key: String) =
                (obj[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val ips = (obj["ips"] as? JsonArray)?.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull
            } ?: emptyList()
            return McpTailscaleStatus(
                state = str("state").ifEmpty { "stopped" },
                authUrl = str("authURL"),
                dnsName = str("dnsName").trimEnd('.'),
                ips = ips,
                certReady = (obj["certReady"] as? JsonPrimitive)
                    ?.booleanOrNull ?: false,
                error = str("error"),
            )
        }
    }
}

/**
 * 内嵌 Tailscale 节点（tsnet userspace，不占系统 VPN 槽位，
 * 不需要 VpnService 权限）：Go 桥以 gomobile AAR 形式随包，
 * 节点状态存应用私有目录 files/tsnet（不进备份，含节点密钥）。
 *
 * 节点只做一件事：ListenTLS 443 收 tailnet HTTPS，反代到本机
 * MCP 端口并加内部令牌头；Bearer Key 鉴权仍由 McpService 做。
 */
object McpTailscale {
    /**
     * 是否曾真正启动过节点。未启动时 stop/status 必须是空操作：
     * 触碰 Tsbridge 即加载 libgojni.so 并初始化 Go 运行时，与键盘
     * 同进程时 Go 致命错误会带崩整个输入法（2027-01-02 崩溃
     * 核查）；Tailscale 关着的用户不应承担这个风险面。
     */
    @Volatile
    internal var everStarted: Boolean = false
        private set

    fun stateDir(context: Context): File = File(context.filesDir, "tsnet")

    /**
     * 启动节点（异步入网，立即返回；进度看 [status]）。
     * authKey 为空时走交互登录，status.authUrl 给出授权链接。
     */
    fun start(
        context: Context,
        hostname: String,
        authKey: String,
        upstreamPort: Int,
        internalToken: String,
    ): Boolean {
        val dir = stateDir(context)
        if (!dir.exists()) dir.mkdirs()
        everStarted = true
        return runCatching {
            Tsbridge.start(dir.absolutePath, hostname, authKey, upstreamPort, internalToken)
            true
        }.onFailure { Timber.w(it, "tsnet start failed") }.getOrDefault(false)
    }

    fun status(): McpTailscaleStatus {
        if (!everStarted) return McpTailscaleStatus()
        return runCatching { McpTailscaleStatus.parse(Tsbridge.status()) }
            .getOrElse { McpTailscaleStatus(error = it.message.orEmpty()) }
    }

    fun stop() {
        if (!everStarted) return
        runCatching { Tsbridge.stop() }
            .onFailure { Timber.w(it, "tsnet stop failed") }
    }

    /** 清除节点状态（退出 tailnet，下次启用须重新登录）。调用前须先 stop。 */
    fun resetState(context: Context): Boolean {
        stop()
        val dir = stateDir(context)
        return !dir.exists() || dir.deleteRecursively()
    }
}
