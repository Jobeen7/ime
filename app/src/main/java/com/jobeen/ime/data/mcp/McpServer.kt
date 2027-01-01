// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Semaphore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import timber.log.Timber

/** 一条已通过网络边界校验的请求元信息（来源分类与真实来源 IP）。 */
data class McpRequestMeta(val source: McpSource, val remoteIp: String)

/**
 * MCP Streamable HTTP 服务器：手写 ServerSocket HTTP 子集
 * （JDK HttpServer 在 Android 不可用）。
 *
 * 只认 POST /mcp 一条路由：请求头与请求体均限长，连接数封顶，
 * 每连接读超时。网络边界三路：
 * - 局域网直连：[allowLan] 开且来源/落点/Host 均为局域网；
 * - Tailscale 转发：内嵌 tsnet 节点经回环反代，须带内部令牌头
 *   [internalToken] 且转发头里的真实来源在 tailnet 网段；
 * - 本机回环：同机客户端（Host 为回环字面量）。
 * 其余直接断开不泄露服务存在。鉴权由调用方完成，本类只管帧。
 */
class McpHttpServer(
    private val port: Int,
    private val allowLan: Boolean = true,
    private val internalToken: String = "",
    private val handler: suspend (McpRequestMeta, Map<String, String>, String) -> Pair<Int, String?>,
) {
    @Volatile
    private var serverSocket: ServerSocket? = null

    private var scope: CoroutineScope? = null
    private val connectionPermits = Semaphore(MAX_CONNECTIONS)

    val isRunning: Boolean get() = serverSocket?.isClosed == false

    /** 实际监听端口（测试传 0 时取系统分配值）。 */
    val boundPort: Int get() = serverSocket?.localPort ?: port

    /**
     * 启动监听。绑定失败（端口被占等）抛异常由调用方处理，
     * 不静默重试。重复 start 为空操作。
     */
    @Synchronized
    fun start() {
        if (isRunning) return
        // 局域网关时只绑回环：tailnet 转发与本机客户端走回环，
        // 局域网内根本连不上（关局域网只走 Tailscale）。
        val socket = if (allowLan) {
            ServerSocket(port)
        } else {
            ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
        }
        socket.reuseAddress = true
        serverSocket = socket
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = serverScope
        serverScope.launch {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: Exception) {
                    if (!socket.isClosed) Timber.w(e, "MCP accept failed")
                    break
                }
                if (!connectionPermits.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                launch {
                    try {
                        handleConnection(client)
                    } catch (e: Exception) {
                        Timber.w(e, "MCP connection failed")
                    } finally {
                        connectionPermits.release()
                        runCatching { client.close() }
                    }
                }
            }
        }
        Timber.i("MCP server listening on port ${socket.localPort}")
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        scope?.cancel()
        scope = null
    }

    private suspend fun handleConnection(client: Socket) {
        client.soTimeout = READ_TIMEOUT_MS
        val remote = client.inetAddress ?: return
        val local = client.localAddress ?: return
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input, MAX_LINE_BYTES) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) {
            respond(client, 400, "Bad Request")
            return
        }
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')
        val headers = readHeaders(input) ?: run {
            respond(client, 400, "Bad Request")
            return
        }
        if (path != "/mcp") {
            respond(client, 404, "Not Found")
            return
        }
        val meta = classify(remote, local, headers) ?: run {
            // 网络边界外不应答细节：统一 403，不泄露判定口径。
            respond(client, 403, "Forbidden")
            return
        }
        if (method != "POST") {
            // Streamable HTTP：本实现不提供 GET SSE 流，明确回 405。
            respond(client, 405, "Method Not Allowed")
            return
        }
        val contentLength = headers["content-length"]?.toIntOrNull()
        if (contentLength == null || contentLength < 0 || contentLength > MAX_BODY_BYTES) {
            respond(client, 413, "Payload Too Large")
            return
        }
        if (headers["expect"]?.contains("100-continue", ignoreCase = true) == true) {
            val out = client.getOutputStream()
            out.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
            out.flush()
        }
        val bodyBytes = readExactly(input, contentLength) ?: run {
            respond(client, 400, "Bad Request")
            return
        }
        val body = String(bodyBytes, Charsets.UTF_8)
        val (status, responseBody) = handler(meta, headers, body)
        respond(client, status, responseBody)
    }


    /**
     * 网络边界分类：通过返回元信息，否则 null。
     * Tailscale 路径须同时满足回环来源 + 内部令牌常量时间相等 +
     * 转发来源在 tailnet 网段，局域网攻击者伪造头也过不了回环关。
     */
    private fun classify(
        remote: InetAddress,
        local: InetAddress,
        headers: Map<String, String>,
    ): McpRequestMeta? {
        if (remote.isLoopbackAddress && internalToken.isNotEmpty()) {
            val presented = headers[HEADER_INTERNAL_TOKEN].orEmpty()
            val tokenOk = java.security.MessageDigest.isEqual(
                presented.toByteArray(Charsets.UTF_8),
                internalToken.toByteArray(Charsets.UTF_8),
            )
            if (tokenOk) {
                val forwarded = headers[HEADER_REMOTE_ADDR]
                    ?.substringBefore(':')?.trim()
                val forwardedAddress = forwarded
                    ?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
                if (forwardedAddress != null &&
                    McpAuth.isTailnetAddress(forwardedAddress)
                ) {
                    return McpRequestMeta(McpSource.TAILSCALE, forwarded)
                }
                return null
            }
        }
        if (!McpAuth.isLanHost(headers["host"])) return null
        if (remote.isLoopbackAddress) {
            return McpRequestMeta(McpSource.LOOPBACK, remote.hostAddress)
        }
        if (!allowLan) return null
        // 本地落点也须是局域网：连接经公网接口进来时同样拒绝。
        if (!McpAuth.isLanAddress(remote) || !McpAuth.isLanAddress(local)) {
            return null
        }
        return McpRequestMeta(McpSource.LAN, remote.hostAddress)
    }

    private fun respond(client: Socket, status: Int, body: String?) {
        val reason = when (status) {
            200 -> "OK"
            202 -> "Accepted"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            413 -> "Payload Too Large"
            else -> "Error"
        }
        val bodyBytes = body?.toByteArray(Charsets.UTF_8) ?: ByteArray(0)
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            if (body != null) append("Content-Type: application/json\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        val out = client.getOutputStream()
        out.write(head.toByteArray(Charsets.US_ASCII))
        out.write(bodyBytes)
        out.flush()
    }

    /** 读一行（CRLF 或 LF 结尾），超限或 EOF 返回 null。 */
    private fun readLine(input: InputStream, maxBytes: Int): String? {
        val buffer = StringBuilder()
        while (buffer.length <= maxBytes) {
            val b = input.read()
            if (b < 0) return if (buffer.isEmpty()) null else buffer.toString()
            if (b == '\n'.code) {
                return buffer.toString().removeSuffix("\r")
            }
            buffer.append(b.toChar())
        }
        return null
    }

    private fun readHeaders(input: InputStream): Map<String, String>? {
        val headers = mutableMapOf<String, String>()
        var total = 0
        while (true) {
            val line = readLine(input, MAX_LINE_BYTES) ?: return null
            if (line.isEmpty()) return headers
            total += line.length
            if (total > MAX_HEADER_BYTES || headers.size >= MAX_HEADERS) return null
            val colon = line.indexOf(':')
            if (colon <= 0) return null
            headers[line.substring(0, colon).trim().lowercase()] =
                line.substring(colon + 1).trim()
        }
    }

    private fun readExactly(input: InputStream, length: Int): ByteArray? {
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(bytes, offset, length - offset)
            if (read < 0) return null
            offset += read
        }
        return bytes
    }

    companion object {
        /** tsnet 反代内部令牌头（与 Go 桥同名，改名须两处同步）。 */
        const val HEADER_INTERNAL_TOKEN = "x-jime-tailscale-token"

        /** tsnet 反代真实来源头（tailnet IP:port）。 */
        const val HEADER_REMOTE_ADDR = "x-jime-remote-addr"

        private const val MAX_CONNECTIONS = 8
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_LINE_BYTES = 8 * 1024
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_HEADERS = 64
        private const val MAX_BODY_BYTES = 256 * 1024
    }
}


/** 本机局域网地址探测（AI 页接入地址展示；无局域网时返回空表）。 */
object McpLanAddress {
    fun addresses(): List<String> {
        val result = mutableListOf<String>()
        val interfaces = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()
        }.getOrNull() ?: return result
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback) continue
            for (address in iface.inetAddresses) {
                // 只展示 IPv4 私有地址：外部 Agent 填地址最省事，
                // IPv6 链路本地需 zone id，不适合手填。
                if (address is java.net.Inet4Address && address.isSiteLocalAddress &&
                    !McpAuth.isTailnetAddress(address)
                ) {
                    result += address.hostAddress
                }
            }
        }
        return result.distinct()
    }
}
