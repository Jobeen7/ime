// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import java.net.InetAddress
import java.net.Socket
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tailscale 转发边界、尾网判定、统计聚合与脱敏。 */
class McpAccessTest {

    private lateinit var server: McpHttpServer
    private var lastMeta: McpRequestMeta? = null

    @Before
    fun setUp() {
        server = McpHttpServer(
            port = 0,
            allowLan = false,
            internalToken = "internal-secret",
        ) { meta, _, _ ->
            lastMeta = meta
            200 to """{"ok":true}"""
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    private fun request(headers: Map<String, String>): String {
        val body = "{}"
        val raw = buildString {
            append("POST /mcp HTTP/1.1\r\n")
            append("Host: 127.0.0.1:${server.boundPort}\r\n")
            for ((k, v) in headers) append("$k: $v\r\n")
            append("Content-Length: ${body.length}\r\n\r\n")
            append(body)
        }
        Socket("127.0.0.1", server.boundPort).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write(raw.toByteArray(Charsets.UTF_8))
            socket.getOutputStream().flush()
            return socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }
    }

    @Test
    fun `tailscale forwarded request with internal token passes`() {
        val response = request(
            mapOf(
                "x-jime-tailscale-token" to "internal-secret",
                "x-jime-remote-addr" to "100.94.124.25:54321",
            ),
        )
        assertTrue(response.startsWith("HTTP/1.1 200"))
        assertEquals(McpSource.TAILSCALE, lastMeta?.source)
        assertEquals("100.94.124.25", lastMeta?.remoteIp)
    }

    @Test
    fun `forged tailscale header without token is loopback only`() {
        val response = request(
            mapOf("x-jime-remote-addr" to "100.94.124.25:54321"),
        )
        // 无内部令牌时按本机回环处理，绝不冒充 Tailscale 来源。
        assertTrue(response.startsWith("HTTP/1.1 200"))
        assertEquals(McpSource.LOOPBACK, lastMeta?.source)
    }

    @Test
    fun `tailscale token with non tailnet remote is rejected`() {
        val response = request(
            mapOf(
                "x-jime-tailscale-token" to "internal-secret",
                "x-jime-remote-addr" to "8.8.8.8:54321",
            ),
        )
        assertTrue(response.startsWith("HTTP/1.1 403"))
    }

    @Test
    fun `tailnet address ranges`() {
        assertTrue(McpAuth.isTailnetAddress(InetAddress.getByName("100.64.0.1")))
        assertTrue(McpAuth.isTailnetAddress(InetAddress.getByName("100.127.255.254")))
        assertFalse(McpAuth.isTailnetAddress(InetAddress.getByName("100.128.0.1")))
        assertFalse(McpAuth.isTailnetAddress(InetAddress.getByName("192.168.1.2")))
        assertTrue(
            McpAuth.isTailnetAddress(
                InetAddress.getByName("fd7a:115c:a1e0::1"),
            ),
        )
        assertFalse(McpAuth.isTailnetAddress(InetAddress.getByName("fd00::1")))
    }

    @Test
    fun `stats aggregate today top tools and records`() {
        val now = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 19)
            set(Calendar.MINUTE, 0)
        }.timeInMillis
        val events = listOf(
            McpAccessEvent(now, "get_status", true, McpSource.TAILSCALE, "100.94.124.25"),
            McpAccessEvent(now + 1000, "get_status", true, McpSource.TAILSCALE, "100.94.124.25"),
            McpAccessEvent(now + 2000, "set_skin", false, McpSource.LAN, "192.168.1.9"),
            McpAccessEvent(now - 86_400_000L, "deploy", true, McpSource.LAN, "192.168.1.9"),
        )
        val detail = McpStatsStore.aggregate(events, now + 3000)
        assertEquals(3, detail.todayCalls)
        assertEquals(2.0 / 3.0, detail.todaySuccessRate!!, 0.0001)
        assertEquals(3, detail.hourly[19])
        assertEquals("get_status", detail.topTools[0].name)
        assertFalse(detail.topTools[0].write)
        assertTrue(detail.topTools.first { it.name == "set_skin" }.write)
        assertEquals(2, detail.records.size)
        assertEquals(2, detail.records.first { it.remoteIp == "100.94.124.25" }.count)
        // 编解码往返
        assertEquals(events, McpStatsStore.decode(McpStatsStore.encode(events)))
    }

    @Test
    fun `redact masks secrets`() {
        val key = "a".repeat(64)
        val text = """{"k":"$key","auth":"Bearer abcdefgh12345678",""" +
            """"password":"hunter2","ts":"tskey-auth-xyz123"}"""
        val redacted = McpRedact.apply(text)
        assertFalse(redacted.contains(key))
        assertFalse(redacted.contains("abcdefgh12345678"))
        assertFalse(redacted.contains("hunter2"))
        assertFalse(redacted.contains("tskey-auth-xyz123"))
    }

    @Test
    fun `tailscale status parse endpoint`() {
        val status = McpTailscaleStatus.parse(
            """{"state":"Running","authURL":"","dnsName":"jime-android.tail1234.ts.net.",""" +
                """"ips":["100.101.102.103"],"certReady":true,"error":""}""",
        )
        assertTrue(status.isRunning)
        assertEquals(
            "https://jime-android.tail1234.ts.net/mcp",
            status.endpoint,
        )
    }
}
