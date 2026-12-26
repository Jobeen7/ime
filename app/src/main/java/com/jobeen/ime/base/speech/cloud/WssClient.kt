// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.base.speech.cloud

import okio.ByteString.Companion.toByteString
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * 流式限长 WebSocket 客户端（只认 wss，垫片已校验 scheme／主机白名单）。
 *
 * 为什么自写：传输库的公共 API 没有入站帧大小设置，帧在回调前整帧
 * 物化进内存，恶意／被攻陷的声明主机可用一个超大帧把输入法进程
 * 内存打爆；物化后拦截（旧口径）堵不住物化峰值。本客户端逐帧读
 * 帧头：数据帧（含分片累计）载荷一超上限，在读载荷之前即断开，
 * 超限帧的载荷字节根本不进内存。限内消息的物化上限即
 * [MAX_TEXT_BYTES]／[PluginHost.MAX_WS_INBOUND_BYTES]，接受集与
 * 旧口径一致（文本字符上限、 二进制字节上限仍由宿主复核）。
 *
 * 不声明 permessage-deflate 扩展：服务端无从协商压缩，入站载荷
 * 即明文长度，帧头限长就是消息限长，不存在解压膨胀绕过。
 *
 * TLS：系统默认 SSLSocketFactory＋SNI＋端点识别（HTTPS 主机名
 * 校验）；连接地址经 [SsrfGuardDns] 解析（私网过滤，与 HTTP 路
 * 同口径），连 IP、验主机名，堵 DNS 重绑定。
 *
 * 线程：一条守护读线程做连接／握手／读帧；send 可从任意线程调，
 * 握手完成前的发送进有界队列、握手后按序刷出（与旧传输库排队
 * 语义一致）；close 幂等。回调只发一次终局（onClosed 或
 * onFailure），本地 close 不发终局回调（与旧口径一致）。
 */
internal class StreamingWssClient(
    private val socketOpener: (
        host: String,
        port: Int,
        register: (Socket) -> Unit,
    ) -> Socket = ::openTlsSocket,
) {
    fun connect(
        url: String,
        headers: Map<String, String>,
        listener: NetworkTransport.WsListener,
    ): NetworkTransport.WsHandle {
        val uri = URI(url)
        val host = uri.host ?: throw NetworkException("bad_url")
        val port = if (uri.port == -1) 443 else uri.port
        val path = buildString {
            append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/")
            uri.rawQuery?.let { append('?').append(it) }
        }
        // 头名／头值注入校验：旧传输库在 header() 处拒 CRLF，自写
        // 握手必须同口径拒，绝不把脚本给的头原样拼进请求行。
        for ((name, value) in headers) {
            if (!HEADER_NAME_REGEX.matches(name) || value.any { it == '\r' || it == '\n' }) {
                throw NetworkException("bad_header")
            }
        }
        val handle = Handle(host, port, path, headers, listener)
        handle.start()
        return handle
    }

    private inner class Handle(
        private val host: String,
        private val port: Int,
        private val path: String,
        private val headers: Map<String, String>,
        private val listener: NetworkTransport.WsListener,
    ) : NetworkTransport.WsHandle {
        private val lock = Any()
        private val random = SecureRandom()
        private var socket: Socket? = null
        private var output: OutputStream? = null
        private var opened = false
        private var terminated = false
        private var closeSent = false
        private val pending = ArrayDeque<Pair<Int, ByteArray>>()
        private var pendingBytes = 0

        fun start() {
            Thread({ run() }, "cloudVoice-wss").apply { isDaemon = true }.start()
        }

        override fun send(text: String): Boolean =
            enqueue(OP_TEXT, text.toByteArray(Charsets.UTF_8))

        override fun sendBytes(bytes: ByteArray): Boolean = enqueue(OP_BINARY, bytes)

        private fun enqueue(opcode: Int, payload: ByteArray): Boolean {
            synchronized(lock) {
                if (terminated) return false
                if (!opened) {
                    if (pending.size >= MAX_PENDING_MESSAGES ||
                        pendingBytes + payload.size > MAX_PENDING_BYTES
                    ) {
                        return false
                    }
                    pending.addLast(opcode to payload)
                    pendingBytes += payload.size
                    return true
                }
                return runCatching { writeFrameLocked(opcode, payload) }.isSuccess
            }
        }

        override fun close() {
            val toClose: Socket?
            synchronized(lock) {
                if (terminated) return
                terminated = true
                if (opened && !closeSent) {
                    closeSent = true
                    runCatching { writeFrameLocked(OP_CLOSE, CLOSE_NORMAL) }
                }
                toClose = socket
            }
            runCatching { toClose?.close() }
        }

        private fun run() {
            var peerClosed = false
            try {
                // socket 一创建即登记：close() 在 DNS/TCP/TLS 握手
                // 期间也能关掉它打断阻塞（.52 审查）。
                val openedSocket = socketOpener(host, port) { created ->
                    val closeNow = synchronized(lock) {
                        socket = created
                        terminated
                    }
                    if (closeNow) runCatching { created.close() }
                }
                synchronized(lock) {
                    if (terminated) {
                        runCatching { openedSocket.close() }
                        return
                    }
                    socket = openedSocket
                    output = openedSocket.getOutputStream()
                }
                openedSocket.soTimeout = HANDSHAKE_TIMEOUT_MS
                val input = BufferedInputStream(openedSocket.getInputStream())
                handshake(input)
                synchronized(lock) {
                    if (terminated) return
                    opened = true
                    while (pending.isNotEmpty()) {
                        val (opcode, payload) = pending.removeFirst()
                        writeFrameLocked(opcode, payload)
                    }
                    pendingBytes = 0
                }
                openedSocket.soTimeout = IDLE_TIMEOUT_MS
                peerClosed = readFrames(input)
            } catch (e: Exception) {
                // 含超限断开、协议错误、TLS／网络失败：统一走失败终局，
                // 不记异常消息（可能带主机响应内容）。
                peerClosed = false
            } finally {
                val notify: (() -> Unit)?
                synchronized(lock) {
                    notify = if (terminated) {
                        null
                    } else {
                        terminated = true
                        if (peerClosed) listener::onClosed else listener::onFailure
                    }
                    runCatching { socket?.close() }
                }
                notify?.invoke()
            }
        }

        private fun handshake(input: InputStream) {
            val keyBytes = ByteArray(16).also { random.nextBytes(it) }
            val key = keyBytes.toByteString().base64()
            val request = buildString {
                append("GET ").append(path).append(" HTTP/1.1\r\n")
                append("Host: ").append(if (':' in host) "[$host]" else host)
                if (port != 443) append(':').append(port)
                append("\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Key: ").append(key).append("\r\n")
                append("Sec-WebSocket-Version: 13\r\n")
                for ((name, value) in headers) {
                    append(name).append(": ").append(value).append("\r\n")
                }
                append("\r\n")
            }
            synchronized(lock) {
                val out = output ?: throw IOException("not connected")
                out.write(request.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            // 响应头有界读：状态行＋头块总量封顶，超了即断，不整包物化。
            val head = readHeaderBlock(input)
            val lines = head.split("\r\n")
            val status = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull()
            if (status != 101) throw IOException("upgrade rejected")
            val responseHeaders = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                responseHeaders[line.substring(0, colon).trim().lowercase()] =
                    line.substring(colon + 1).trim()
            }
            val expectedAccept = MessageDigest.getInstance("SHA-1")
                .digest((key + WS_GUID).toByteArray(Charsets.US_ASCII))
                .toByteString().base64()
            if (responseHeaders["sec-websocket-accept"] != expectedAccept) {
                throw IOException("bad accept")
            }
            // 未声明任何扩展：服务端回了扩展即协议外行为，断开，
            // 免得压缩帧绕过帧头限长（见类注释）。
            if (responseHeaders.containsKey("sec-websocket-extensions")) {
                throw IOException("unexpected extension")
            }
        }

        private fun readHeaderBlock(input: InputStream): String {
            val out = ByteArrayOutputStream()
            var matched = 0
            while (true) {
                val b = input.read()
                if (b < 0) throw IOException("eof in handshake")
                out.write(b)
                if (out.size() > MAX_HEADER_BYTES) throw IOException("header too large")
                matched = when {
                    b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                    b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                    else -> if (b == '\r'.code) 1 else 0
                }
                if (matched == 4) break
            }
            return out.toString(Charsets.UTF_8.name())
        }

        /** 读帧循环；返回 true 表示对端正常发 close 帧。 */
        private fun readFrames(input: InputStream): Boolean {
            var fragmentOpcode = -1
            var fragment = ByteArrayOutputStream()
            var pingOutstanding = false
            while (true) {
                val first = try {
                    input.read()
                } catch (e: java.net.SocketTimeoutException) {
                    // 空闲超时（帧边界）：发 ping 探活；已发 ping 仍
                    // 无任何数据回来即判定对端静默死亡，断开不挂线程。
                    if (pingOutstanding) throw IOException("idle timeout")
                    pingOutstanding = true
                    synchronized(lock) {
                        if (!terminated && !closeSent) {
                            runCatching { writeFrameLocked(OP_PING, ByteArray(0)) }
                        }
                    }
                    continue
                }
                pingOutstanding = false
                if (first < 0) return false
                val second = readByteOrThrow(input)
                val fin = first and 0x80 != 0
                val opcode = first and 0x0F
                if (first and 0x70 != 0) throw IOException("rsv set")
                if (second and 0x80 != 0) throw IOException("server masked frame")
                var length = (second and 0x7F).toLong()
                if (length == 126L) {
                    length = (readByteOrThrow(input) shl 8 or readByteOrThrow(input)).toLong()
                } else if (length == 127L) {
                    length = 0
                    repeat(8) { length = length shl 8 or readByteOrThrow(input).toLong() }
                    if (length < 0) throw IOException("bad length")
                }
                when (opcode) {
                    OP_PING, OP_PONG, OP_CLOSE -> {
                        if (!fin || length > 125) throw IOException("bad control frame")
                        val payload = readExactly(input, length.toInt())
                        when (opcode) {
                            OP_PING -> synchronized(lock) {
                                if (!terminated && !closeSent) {
                                    runCatching { writeFrameLocked(OP_PONG, payload) }
                                }
                            }
                            OP_CLOSE -> {
                                synchronized(lock) {
                                    if (!closeSent) {
                                        closeSent = true
                                        runCatching { writeFrameLocked(OP_CLOSE, payload) }
                                    }
                                }
                                return true
                            }
                            else -> Unit // pong 忽略
                        }
                    }
                    OP_TEXT, OP_BINARY, OP_CONTINUATION -> {
                        val messageOpcode = if (opcode == OP_CONTINUATION) {
                            if (fragmentOpcode < 0) throw IOException("stray continuation")
                            fragmentOpcode
                        } else {
                            if (fragmentOpcode >= 0) throw IOException("interleaved message")
                            opcode
                        }
                        val cap = if (messageOpcode == OP_TEXT) {
                            MAX_TEXT_BYTES
                        } else {
                            PluginHost.MAX_WS_INBOUND_BYTES
                        }
                        // 帧头限长：累计超限在读载荷前断开，超限载荷不进内存。
                        if (length > cap - fragment.size()) {
                            throw IOException("frame too large")
                        }
                        val payload = readExactly(input, length.toInt())
                        fragment.write(payload)
                        if (!fin) {
                            fragmentOpcode = messageOpcode
                            continue
                        }
                        val message = fragment.toByteArray()
                        fragment = ByteArrayOutputStream()
                        fragmentOpcode = -1
                        if (messageOpcode == OP_TEXT) {
                            listener.onMessage(decodeUtf8Strict(message), null)
                        } else {
                            listener.onMessage(null, message.toByteString())
                        }
                    }
                    else -> throw IOException("bad opcode")
                }
            }
        }

        private fun readByteOrThrow(input: InputStream): Int {
            val b = input.read()
            if (b < 0) throw IOException("eof in frame")
            return b
        }

        private fun readExactly(input: InputStream, count: Int): ByteArray {
            val out = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(out, offset, count - offset)
                if (read < 0) throw IOException("eof in payload")
                offset += read
            }
            return out
        }

        private fun decodeUtf8Strict(bytes: ByteArray): String =
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()

        /** 写一帧（客户端帧必须掩码）；调用方须持 [lock]。 */
        private fun writeFrameLocked(opcode: Int, payload: ByteArray) {
            val out = output ?: throw IOException("not connected")
            val mask = ByteArray(4).also { random.nextBytes(it) }
            val header = ByteArrayOutputStream()
            header.write(0x80 or opcode)
            when {
                payload.size < 126 -> header.write(0x80 or payload.size)
                payload.size <= 0xFFFF -> {
                    header.write(0x80 or 126)
                    header.write(payload.size shr 8)
                    header.write(payload.size)
                }
                else -> {
                    header.write(0x80 or 127)
                    for (shift in 56 downTo 0 step 8) {
                        header.write((payload.size.toLong() shr shift).toInt())
                    }
                }
            }
            header.write(mask)
            out.write(header.toByteArray())
            val masked = ByteArray(payload.size)
            for (i in payload.indices) {
                masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            out.write(masked)
            out.flush()
        }
    }

    companion object {
        private const val OP_CONTINUATION = 0
        private const val OP_TEXT = 1
        private const val OP_BINARY = 2
        private const val OP_CLOSE = 8
        private const val OP_PING = 9
        private const val OP_PONG = 10
        private val CLOSE_NORMAL = byteArrayOf(0x03, 0xE8.toByte())
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val HANDSHAKE_TIMEOUT_MS = 30_000
        private const val IDLE_TIMEOUT_MS = 120_000
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_PENDING_MESSAGES = 128
        private const val MAX_PENDING_BYTES = 4 * 1024 * 1024
        private val HEADER_NAME_REGEX = Regex("^[!#\$%&'*+\\-.^_`|~0-9A-Za-z]+$")

        /**
         * 文本消息字节上限：字符上限的 UTF-8 最坏情形（BMP 字符
         * 3 字节／字）——限内文本绝不误断，物化峰值封在 3MiB。
         */
        const val MAX_TEXT_BYTES = PluginHost.MAX_WS_INBOUND_CHARS * 3

        /**
         * 生产连接：SSRF 守卫解析（滤私网）→ 逐地址连 IP → SNI＋
         * 端点识别验主机名。任一地址通即用，全败抛最后一个错误。
         */
        private fun openTlsSocket(
            host: String,
            port: Int,
            register: (Socket) -> Unit,
        ): Socket {
            val addresses = SsrfGuardDns().lookup(host)
            var lastError: Exception? = null
            for (address in addresses) {
                var socket: SSLSocket? = null
                try {
                    socket = SSLSocketFactory.getDefault().createSocket() as SSLSocket
                    register(socket)
                    socket.sslParameters = socket.sslParameters.apply {
                        serverNames = arrayListOf<javax.net.ssl.SNIServerName>(SNIHostName(host))
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    socket.connect(InetSocketAddress(address, port), 15_000)
                    // TLS 握手读超时须在 startHandshake 前设（.52 审查：
                    // 此前握手无超时，对端不发 ServerHello 即永久阻塞）。
                    socket.soTimeout = 15_000
                    socket.startHandshake()
                    return socket
                } catch (e: Exception) {
                    lastError = e
                    runCatching { socket?.close() }
                }
            }
            throw lastError ?: IOException("no address")
        }
    }
}
