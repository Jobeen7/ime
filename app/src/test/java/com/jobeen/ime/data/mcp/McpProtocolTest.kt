// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import java.net.InetAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MCP 协议层：协商、工具清单、权限门、错误口径、鉴权与局域网判定。 */
class McpProtocolTest {

    private val noPermissions = McpPermissions(
        write = false,
        userWordRead = false,
        userWordWrite = false,
    )
    private val allPermissions = McpPermissions(
        write = true,
        userWordRead = true,
        userWordWrite = true,
    )

    private fun handle(
        body: String,
        permissions: McpPermissions = noPermissions,
        execute: suspend (String, JsonObject) -> McpToolResult =
            { name, _ -> McpToolResult("ran:$name") },
    ): JsonObject? = runBlocking {
        McpProtocol.handle(body, "1.1.24.12", permissions, execute)
    }?.let { Json.parseToJsonElement(it).jsonObject }

    @Test
    fun `initialize negotiates supported version and reports server info`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"t","version":"1"}}}""",
        )!!
        val result = response.getValue("result").jsonObject
        assertEquals("2025-03-26", result.getValue("protocolVersion").jsonPrimitive.content)
        assertEquals(
            "Jime",
            result.getValue("serverInfo").jsonObject.getValue("name").jsonPrimitive.content,
        )
        assertEquals(
            "1.1.24.12",
            result.getValue("serverInfo").jsonObject.getValue("version").jsonPrimitive.content,
        )
    }

    @Test
    fun `initialize falls back to newest version for unknown request`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"1999-01-01"}}""",
        )!!
        assertEquals(
            McpProtocol.SUPPORTED_VERSIONS.first(),
            response.getValue("result").jsonObject
                .getValue("protocolVersion").jsonPrimitive.content,
        )
    }

    @Test
    fun `tools list exposes every registered tool with schema`() {
        val response = handle("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")!!
        val tools = response.getValue("result").jsonObject.getValue("tools").jsonArray
        assertEquals(MCP_TOOLS.size, tools.size)
        val names = tools.map { it.jsonObject.getValue("name").jsonPrimitive.content }
        assertEquals(MCP_TOOLS.map { it.name }, names)
        // 剪贴板/军师记忆/密码框不在工具面内
        assertTrue(names.none { "clipboard" in it || "memory" in it || "password" in it })
        for (tool in tools) {
            val schema = tool.jsonObject.getValue("inputSchema").jsonObject
            assertEquals("object", schema.getValue("type").jsonPrimitive.content)
        }
    }

    @Test
    fun `read tool runs without any permission switch`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"get_status","arguments":{}}}""",
        )!!
        val result = response.getValue("result").jsonObject
        assertEquals("false", result.getValue("isError").jsonPrimitive.content)
        val text = result.getValue("content").jsonArray[0].jsonObject
            .getValue("text").jsonPrimitive.content
        assertEquals("ran:get_status", text)
    }

    @Test
    fun `write and user word tools are denied by default`() {
        for (name in listOf("set_skin", "deploy", "sync_user_words",
            "list_user_dicts", "search_user_words", "add_user_word")) {
            var executed = false
            val response = handle(
                """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"$name","arguments":{}}}""",
                execute = { _, _ -> executed = true; McpToolResult("ran") },
            )!!
            val result = response.getValue("result").jsonObject
            assertEquals(name, "true", result.getValue("isError").jsonPrimitive.content)
            assertFalse(name, executed)
        }
    }

    @Test
    fun `write tool runs when its switch is on`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"deploy","arguments":{}}}""",
            permissions = allPermissions,
        )!!
        assertEquals(
            "false",
            response.getValue("result").jsonObject.getValue("isError").jsonPrimitive.content,
        )
    }

    @Test
    fun `unknown tool and unknown method are json-rpc errors`() {
        val unknownTool = handle(
            """{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"nope"}}""",
        )!!
        assertEquals(
            -32602,
            unknownTool.getValue("error").jsonObject.getValue("code").jsonPrimitive.content.toInt(),
        )
        val unknownMethod = handle("""{"jsonrpc":"2.0","id":7,"method":"resources/list"}""")!!
        assertEquals(
            -32601,
            unknownMethod.getValue("error").jsonObject.getValue("code").jsonPrimitive.content.toInt(),
        )
    }

    @Test
    fun `notification gets no response and parse error is reported`() {
        assertNull(
            handle("""{"jsonrpc":"2.0","method":"notifications/initialized"}"""),
        )
        val parseError = handle("not json")!!
        assertEquals(
            -32700,
            parseError.getValue("error").jsonObject.getValue("code").jsonPrimitive.content.toInt(),
        )
        val batch = handle("""[{"jsonrpc":"2.0","id":1,"method":"ping"}]""")!!
        assertEquals(
            -32600,
            batch.getValue("error").jsonObject.getValue("code").jsonPrimitive.content.toInt(),
        )
    }

    @Test
    fun `tool exception becomes isError without stack trace`() {
        val response = handle(
            """{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"get_status"}}""",
            execute = { _, _ -> throw IllegalStateException("boom") },
        )!!
        val result = response.getValue("result").jsonObject
        assertEquals("true", result.getValue("isError").jsonPrimitive.content)
        val text = result.getValue("content").jsonArray[0].jsonObject
            .getValue("text").jsonPrimitive.content
        assertTrue(text.contains("boom"))
        assertFalse(text.contains("at com.jobeen"))
    }

    @Test
    fun `auth requires exact bearer key and never accepts empty expected key`() {
        assertTrue(McpAuth.isAuthorized("Bearer abc123", "abc123"))
        assertTrue(McpAuth.isAuthorized("bearer abc123", "abc123"))
        assertFalse(McpAuth.isAuthorized("Bearer abc124", "abc123"))
        assertFalse(McpAuth.isAuthorized("Bearer ", "abc123"))
        assertFalse(McpAuth.isAuthorized("abc123", "abc123"))
        assertFalse(McpAuth.isAuthorized(null, "abc123"))
        assertFalse(McpAuth.isAuthorized("Bearer ", ""))
        assertFalse(McpAuth.isAuthorized("Bearer anything", ""))
    }

    @Test
    fun `lan address accepts private and loopback only`() {
        assertTrue(McpAuth.isLanAddress(InetAddress.getByName("127.0.0.1")))
        assertTrue(McpAuth.isLanAddress(InetAddress.getByName("192.168.1.20")))
        assertTrue(McpAuth.isLanAddress(InetAddress.getByName("10.0.0.5")))
        assertTrue(McpAuth.isLanAddress(InetAddress.getByName("172.16.3.4")))
        assertTrue(McpAuth.isLanAddress(InetAddress.getByName("fd00::1")))
        assertFalse(McpAuth.isLanAddress(InetAddress.getByName("8.8.8.8")))
        assertFalse(McpAuth.isLanAddress(InetAddress.getByName("172.32.0.1")))
        assertFalse(McpAuth.isLanAddress(InetAddress.getByName("2001:db8::1")))
    }

    @Test
    fun `lan host accepts ip literals and localhost, rejects domains`() {
        assertTrue(McpAuth.isLanHost("192.168.1.20:8765"))
        assertTrue(McpAuth.isLanHost("127.0.0.1:8765"))
        assertTrue(McpAuth.isLanHost("localhost:8765"))
        assertTrue(McpAuth.isLanHost("[fd00::1]:8765"))
        assertFalse(McpAuth.isLanHost("evil.example.com:8765"))
        assertFalse(McpAuth.isLanHost("8.8.8.8:8765"))
        assertFalse(McpAuth.isLanHost(null))
        assertFalse(McpAuth.isLanHost(""))
    }

    @Test
    fun `generated key is 64 hex chars and unique`() {
        val a = McpPrefs.generateKey()
        val b = McpPrefs.generateKey()
        assertEquals(64, a.length)
        assertTrue(a.all { it in "0123456789abcdef" })
        assertTrue(a != b)
    }
}
