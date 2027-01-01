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

/**
 * MCP Streamable HTTP 服务器：手写 ServerSocket HTTP 子集
 * （无新依赖；JDK HttpServer 在 Android 不可用）。
 *
 * 只认 POST /mcp 一条路由：请求头与请求体均限长，连接数封顶，
 * 每连接读超时；来源非局域网或 Host 非局域网字面量直接断开
 * （见 [McpAuth]）；鉴权由调用方在 [handle] 前完成——本类只管
 * HTTP 帧，[handler] 收到 (来源地址, 头表, 请求体) 返回
 * (状态码, 响应体或 null)。
 */
class McpHttpServer(
    private val port: Int,
    private val handler: suspend (InetAddress, Map<String, String>, String) -> Pair<Int, String?>,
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
        val socket = ServerSocket(port)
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
        val remote = client.inetAddress
        // 局域网外来源不应答：直接断开，不泄露服务存在。
        // 本地落点也须是局域网地址：连接经公网接口（蜂窝/公网
        // IPv6）进来时同样断开，等效于只绑局域网。
        val local = client.localAddress
        if (remote == null || !McpAuth.isLanAddress(remote) ||
            local == null || !McpAuth.isLanAddress(local)
        ) {
            return
        }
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
        if (!McpAuth.isLanHost(headers["host"])) {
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
        val (status, responseBody) = handler(remote, headers, body)
        respond(client, status, responseBody)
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
                if (address is java.net.Inet4Address && address.isSiteLocalAddress) {
                    result += address.hostAddress
                }
            }
        }
        return result.distinct()
    }
}
