// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.base.speech.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 流式限长 WebSocket 客户端守卫：本地假服务端（明文 socket 经
 * 注入缝接入，生产走 TLS）逐帧验证——超限帧只发帧头、不发载荷
 * 也必须被断（载荷不进内存的直接证据），分片累计超限同样断，
 * 限内消息／ping／close／排队发送行为与旧传输口径一致。
 */
class WssClientTest {

    private class RecordingListener : NetworkTransport.WsListener {
        val texts = CopyOnWriteArrayList<String>()
        val binaries = CopyOnWriteArrayList<ByteArray>()
        val terminal = CountDownLatch(1)
        @Volatile var closed = false
        @Volatile var failed = false
        override fun onMessage(text: String?, bytes: okio.ByteString?) {
            if (text != null) texts.add(text)
            if (bytes != null) binaries.add(bytes.toByteArray())
        }
        override fun onClosed() {
            closed = true
            terminal.countDown()
        }
        override fun onFailure() {
            failed = true
            terminal.countDown()
        }
    }

    /** 假服务端：握手后把 socket 交给脚本块，块返回即关。 */
    private class FakeServer(
        private val extraResponseHeaders: String = "",
        private val script: (InputStream, OutputStream) -> Unit,
    ) : AutoCloseable {
        private val server = ServerSocket(0)
        val port: Int get() = server.localPort
        @Volatile var requestHead: String = ""
        private val thread = Thread {
            runCatching {
                server.accept().use { socket ->
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()
                    requestHead = readHead(input)
                    val key = requestHead.lineSequence()
                        .first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }
                        .substringAfter(':').trim()
                    val accept = Base64.getEncoder().encodeToString(
                        MessageDigest.getInstance("SHA-1").digest(
                            (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")
                                .toByteArray(Charsets.US_ASCII),
                        ),
                    )
                    output.write(
                        ("HTTP/1.1 101 Switching Protocols\r\n" +
                            "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: $accept\r\n" +
                            extraResponseHeaders + "\r\n").toByteArray(),
                    )
                    output.flush()
                    script(input, output)
                }
            }
        }.apply { isDaemon = true; start() }

        override fun close() {
            runCatching { server.close() }
        }

        companion object {
            fun readHead(input: InputStream): String {
                val out = ByteArrayOutputStream()
                var matched = 0
                while (matched < 4) {
                    val b = input.read()
                    check(b >= 0) { "eof" }
                    out.write(b)
                    matched = when {
                        b == '\r'.code && (matched == 0 || matched == 2) -> matched + 1
                        b == '\n'.code && (matched == 1 || matched == 3) -> matched + 1
                        else -> if (b == '\r'.code) 1 else 0
                    }
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }
    }

    private fun connect(server: FakeServer, listener: RecordingListener) =
        StreamingWssClient { _, _, register -> Socket("127.0.0.1", server.port).also(register) }
            .connect("wss://asr.example.com/ws?x=1", mapOf("Authorization" to "Bearer t"), listener)

    private fun frameHeader(fin: Boolean, opcode: Int, length: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((if (fin) 0x80 else 0) or opcode)
        when {
            length < 126 -> out.write(length.toInt())
            length <= 0xFFFF -> {
                out.write(126)
                out.write((length shr 8).toInt())
                out.write(length.toInt())
            }
            else -> {
                out.write(127)
                for (shift in 56 downTo 0 step 8) out.write((length shr shift).toInt())
            }
        }
        return out.toByteArray()
    }

    private fun readClientFrame(input: InputStream): Pair<Int, ByteArray> {
        val first = input.read()
        val second = input.read()
        check(first >= 0 && second >= 0) { "eof" }
        var length = (second and 0x7F).toLong()
        if (length == 126L) length = (input.read() shl 8 or input.read()).toLong()
        if (length == 127L) {
            length = 0
            repeat(8) { length = length shl 8 or input.read().toLong() }
        }
        val mask = ByteArray(4) { input.read().toByte() }
        val payload = ByteArray(length.toInt())
        var offset = 0
        while (offset < payload.size) {
            val read = input.read(payload, offset, payload.size - offset)
            check(read > 0) { "eof payload" }
            offset += read
        }
        for (i in payload.indices) {
            payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        return (first and 0x0F) to payload
    }

    @Test
    fun oversizedBinaryFrame_rejectedAtHeaderWithoutPayload() {
        // 只发声明超限的帧头、永不发载荷：旧整帧物化口径会一直等
        // 载荷（或物化整帧），流式限长必须在帧头阶段立即断开。
        val listener = RecordingListener()
        FakeServer { _, output ->
            output.write(
                frameHeader(true, 2, PluginHost.MAX_WS_INBOUND_BYTES + 1L),
            )
            output.flush()
            Thread.sleep(5_000)
        }.use { server ->
            connect(server, listener)
            assertTrue(listener.terminal.await(3, TimeUnit.SECONDS))
            assertTrue(listener.failed)
            assertTrue(listener.binaries.isEmpty())
        }
    }

    @Test
    fun fragmentedText_cumulativeOverCapRejected() {
        val listener = RecordingListener()
        val chunk = ByteArray(StreamingWssClient.MAX_TEXT_BYTES / 2 + 1) { 'x'.code.toByte() }
        FakeServer { _, output ->
            output.write(frameHeader(false, 1, chunk.size.toLong()))
            output.write(chunk)
            output.write(frameHeader(true, 0, chunk.size.toLong()))
            output.flush()
            Thread.sleep(5_000)
        }.use { server ->
            connect(server, listener)
            assertTrue(listener.terminal.await(3, TimeUnit.SECONDS))
            assertTrue(listener.failed)
            assertTrue(listener.texts.isEmpty())
        }
    }

    @Test
    fun normalFlow_messagesPingPongQueuedSendAndClose() {
        val listener = RecordingListener()
        val pong = CountDownLatch(1)
        val clientText = CountDownLatch(1)
        var clientPayload = ""
        FakeServer { input, output ->
            // 客户端排队发送的文本先到
            val (opcode, payload) = readClientFrame(input)
            check(opcode == 1)
            clientPayload = String(payload, Charsets.UTF_8)
            clientText.countDown()
            // 分片文本＋二进制＋ping
            output.write(frameHeader(false, 1, 5))
            output.write("hello".toByteArray())
            output.write(frameHeader(true, 0, 5))
            output.write(" worl".toByteArray())
            output.write(frameHeader(true, 2, 3))
            output.write(byteArrayOf(1, 2, 3))
            output.write(frameHeader(true, 9, 2))
            output.write("hi".toByteArray())
            output.flush()
            val (pongOpcode, pongPayload) = readClientFrame(input)
            check(pongOpcode == 10 && String(pongPayload) == "hi")
            pong.countDown()
            output.write(frameHeader(true, 8, 2))
            output.write(byteArrayOf(0x03, 0xE8.toByte()))
            output.flush()
            readClientFrame(input) // close 回应
        }.use { server ->
            val handle = connect(server, listener)
            assertTrue(handle.send("config"))
            assertTrue(clientText.await(3, TimeUnit.SECONDS))
            assertEquals("config", clientPayload)
            assertTrue(pong.await(3, TimeUnit.SECONDS))
            assertTrue(listener.terminal.await(3, TimeUnit.SECONDS))
            assertTrue(listener.closed)
            assertEquals(listOf("hello worl"), listener.texts)
            assertEquals(1, listener.binaries.size)
            assertTrue(listener.binaries[0].contentEquals(byteArrayOf(1, 2, 3)))
            assertTrue(server.requestHead.contains("Authorization: Bearer t"))
            assertTrue(!server.requestHead.contains("permessage-deflate"))
        }
    }

    @Test
    fun unexpectedExtension_rejected() {
        // 未声明扩展却被协商压缩：压缩帧会绕过帧头限长，断开。
        val listener = RecordingListener()
        FakeServer(
            extraResponseHeaders = "Sec-WebSocket-Extensions: permessage-deflate\r\n",
        ) { _, _ -> Thread.sleep(5_000) }.use { server ->
            connect(server, listener)
            assertTrue(listener.terminal.await(3, TimeUnit.SECONDS))
            assertTrue(listener.failed)
        }
    }
}
