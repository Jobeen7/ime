// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import java.net.Socket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** MCP HTTP 服务器真 socket 往返：路由、方法、Host 校验、响应帧。 */
class McpServerTest {

    private lateinit var server: McpHttpServer

    @Before
    fun setUp() {
        server = McpHttpServer(0, internalToken = "test-internal-token") { _, headers, body ->
            if (headers["authorization"] == "Bearer test-key") {
                200 to """{"echo":${body.length}}"""
            } else {
                401 to """{"error":"unauthorized"}"""
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    private fun request(raw: String): String {
        Socket("127.0.0.1", server.boundPort).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write(raw.toByteArray(Charsets.UTF_8))
            socket.getOutputStream().flush()
            return socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }
    }

    private fun post(path: String, host: String, auth: String?, body: String): String =
        buildString {
            append("POST $path HTTP/1.1\r\n")
            append("Host: $host\r\n")
            if (auth != null) append("Authorization: $auth\r\n")
            append("Content-Type: application/json\r\n")
            append("Content-Length: ${body.toByteArray(Charsets.UTF_8).size}\r\n")
            append("\r\n")
            append(body)
        }

    @Test
    fun `post mcp with key returns handler response`() {
        val response = request(
            post("/mcp", "127.0.0.1:${server.boundPort}", "Bearer test-key", """{"a":1}"""),
        )
        assertTrue(response.startsWith("HTTP/1.1 200"))
        assertTrue(response.contains("""{"echo":7}"""))
    }

    @Test
    fun `post mcp without key returns 401 from handler`() {
        val response = request(
            post("/mcp", "127.0.0.1:${server.boundPort}", null, "{}"),
        )
        assertTrue(response.startsWith("HTTP/1.1 401"))
    }

    @Test
    fun `get returns 405 and wrong path returns 404`() {
        val get = request(
            "GET /mcp HTTP/1.1\r\nHost: 127.0.0.1:${server.boundPort}\r\n\r\n",
        )
        assertTrue(get.startsWith("HTTP/1.1 405"))
        val wrong = request(
            post("/other", "127.0.0.1:${server.boundPort}", "Bearer test-key", "{}"),
        )
        assertTrue(wrong.startsWith("HTTP/1.1 404"))
    }

    @Test
    fun `domain host is rejected for dns rebinding protection`() {
        val response = request(
            post("/mcp", "evil.example.com:${server.boundPort}", "Bearer test-key", "{}"),
        )
        assertTrue(response.startsWith("HTTP/1.1 403"))
    }

    @Test
    fun `oversized body is rejected before reading`() {
        val response = request(
            "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:${server.boundPort}\r\n" +
                "Content-Length: 999999999\r\n\r\n",
        )
        assertTrue(response.startsWith("HTTP/1.1 413"))
    }

    @Test
    fun `server reports running state`() {
        assertTrue(server.isRunning)
        assertTrue(server.boundPort > 0)
        server.stop()
        assertEquals(false, server.isRunning)
    }
}

