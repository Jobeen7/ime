// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.ai.AiChatMessage
import com.jobeen.ime.data.ai.AiRequestOptions
import com.jobeen.ime.data.ai.ProgressRenderThrottle
import com.jobeen.ime.data.ai.isRetryableHttpCode
import com.jobeen.ime.data.ai.preconnectUrl
import com.jobeen.ime.data.ai.retryDelayMs
import com.jobeen.ime.data.ai.shouldPreconnect
import com.jobeen.ime.data.ai.AiStreamEvent
import com.jobeen.ime.data.ai.OkHttpAiChatClient
import com.jobeen.ime.data.ai.SseParser
import com.jobeen.ime.data.ai.buildChatRequest
import com.jobeen.ime.data.ai.fallbackModelId
import com.jobeen.ime.data.ai.isAllowedBaseUrl
import com.jobeen.ime.data.ai.BoundedSseLineReader
import com.jobeen.ime.data.ai.sseCallTimeoutSeconds
import com.jobeen.ime.data.database.AIProvider
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI 流式请求单测（WO52 9.1）：请求构造（纯函数）＋SSE 解析（纯函数）
 * ＋真 OkHttp 客户端对 JDK 内置 HttpServer（mock 服务端，不引
 * MockWebServer——无此依赖）：验 Bearer 头、body 字段、流式增量、
 * 思考字数、错误分支与缺 token 不发请求。
 */
class AiChatClientTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun provider(
        token: String = "sk-test",
        baseURL: String = "https://api.deepseek.com",
        apiPath: String = "v1",
    ) = AIProvider(
        id = "p1",
        name = "DeepSeek",
        baseURL = baseURL,
        apiPath = apiPath,
        apiToken = token,
        requestTimeout = 5.0,
        contextWindow = 64000,
    )

    @Test
    fun `C-L-15 https allowed, public http rejected, lan http allowed`() {
        assertTrue(isAllowedBaseUrl("https://api.deepseek.com"))
        assertTrue(isAllowedBaseUrl("https://api.example.com:8443/v1"))
        assertFalse(isAllowedBaseUrl("http://api.deepseek.com"))
        assertFalse(isAllowedBaseUrl("http://8.8.8.8"))
        assertFalse(isAllowedBaseUrl("ftp://192.168.1.1"))
        assertFalse(isAllowedBaseUrl("api.deepseek.com"))
        assertFalse(isAllowedBaseUrl(""))
        assertTrue(isAllowedBaseUrl("http://localhost:8080"))
        assertTrue(isAllowedBaseUrl("http://127.0.0.1:8080"))
        assertTrue(isAllowedBaseUrl("http://10.0.0.5"))
        assertTrue(isAllowedBaseUrl("http://192.168.1.100"))
        assertTrue(isAllowedBaseUrl("http://172.16.0.1"))
        assertTrue(isAllowedBaseUrl("http://172.31.255.255"))
        assertFalse(isAllowedBaseUrl("http://172.32.0.1"))
        assertFalse(isAllowedBaseUrl("http://172.15.0.1"))
    }

    @Test
    fun `C-L-15 buildChatRequest rejects public http base url`() {
        try {
            buildChatRequest(provider(baseURL = "http://api.deepseek.com"), "m", emptyList())
            org.junit.Assert.fail("公网 http 应拒")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("仅支持 https 或局域网 http"))
        }
        // 局域网 http 照常拼 URL。
        val built = buildChatRequest(provider(baseURL = "http://192.168.1.10:8080"), "m", emptyList())
        assertTrue(built.url.startsWith("http://192.168.1.10:8080/"))
    }

    @Test
    fun baseUrl_rejectsUserinfoFragmentQueryAndMissingHost() {
        // userinfo 伪装主机、fragment/query、无主机、越界端口一律拒绝。
        assertFalse(isAllowedBaseUrl("https://api.deepseek.com@attacker.example"))
        assertFalse(isAllowedBaseUrl("https://user:pass@api.deepseek.com"))
        assertFalse(isAllowedBaseUrl("https://api.deepseek.com#frag"))
        assertFalse(isAllowedBaseUrl("https://api.deepseek.com?x=1"))
        assertFalse(isAllowedBaseUrl("https:///v1"))
        assertFalse(isAllowedBaseUrl("https://"))
        assertFalse(isAllowedBaseUrl("https://api.deepseek.com:99999"))
        assertFalse(isAllowedBaseUrl("https://api.deepseek.com:0"))
        assertFalse(isAllowedBaseUrl("http://user@192.168.1.1"))
        // 合法形态照常放行：路径、显式端口、局域网 IPv6。
        assertTrue(isAllowedBaseUrl("https://api.example.com:8443/gateway/v1"))
        assertTrue(isAllowedBaseUrl("http://[::1]:8080"))
        // 拼 URL 用解析后的组件：scheme/主机归一小写，尾斜杠去掉，端口与路径保留。
        val built = buildChatRequest(
            provider(baseURL = "HTTPS://API.Example.com:8443/gateway/"),
            "m", emptyList(),
        )
        assertEquals("https://api.example.com:8443/gateway/v1/chat/completions", built.url)
    }

    @Test
    fun boundedSseLine_capsLineLength() {
        val reader = BoundedSseLineReader(
            Buffer().writeUtf8("data: a\r\ndata: b\ndata: tail"), 1024,
        )
        assertEquals("data: a", reader.readLine()?.first)
        assertEquals("data: b", reader.readLine()?.first)
        // 无尾换行的最后一行照常返回；读完返回 null。
        assertEquals("data: tail", reader.readLine()?.first)
        assertEquals(null, reader.readLine())
        // 超长行抛 IOException，不无界读入。
        try {
            BoundedSseLineReader(Buffer().writeUtf8("a".repeat(2048)), 1024).readLine()
            org.junit.Assert.fail("超长 SSE 行应抛错")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("too large"))
        }
        // 恰好上限的行放行。
        assertEquals(
            "a".repeat(1024),
            BoundedSseLineReader(Buffer().writeUtf8("a".repeat(1024) + "\n"), 1024).readLine()?.first,
        )
    }

    @Test
    fun sseCallTimeout_hasAbsoluteBound() {
        assertEquals(600L, sseCallTimeoutSeconds(60.0))
        assertEquals(600L, sseCallTimeoutSeconds(0.0))
        assertEquals(900L, sseCallTimeoutSeconds(900.0))
    }

    @Test
    fun client_oversizedSseLineEmitsError() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.requestBody.readBytes()
            exchange.responseHeaders.set("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, 0)
            runCatching {
                exchange.responseBody.write("a".repeat(1024 * 1024 + 100).toByteArray())
                exchange.responseBody.flush()
            }
            runCatching { exchange.responseBody.close() }
        }
        server.start()
        try {
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:${server.address.port}"),
                "m", listOf(AiChatMessage("user", "hi")),
            ).toList()
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("response_too_large", error.code)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun client_oversizedSseTotalEmitsError() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.requestBody.readBytes()
            exchange.responseHeaders.set("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, 0)
            runCatching {
                // 每行在行上限内（注释行，解析忽略），总量超过总上限后客户端应停。
                val line = (": " + "a".repeat(1_000_000) + "\n").toByteArray()
                repeat(20) { exchange.responseBody.write(line) }
                exchange.responseBody.flush()
            }
            runCatching { exchange.responseBody.close() }
        }
        server.start()
        try {
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:${server.address.port}"),
                "m", listOf(AiChatMessage("user", "hi")),
            ).toList()
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("response_too_large", error.code)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun buildRequest_urlAndHeaders() {
        val built = buildChatRequest(
            provider(),
            "deepseek-v4-flash",
            listOf(AiChatMessage("user", "你好")),
        )
        assertEquals("https://api.deepseek.com/v1/chat/completions", built.url)
        assertEquals("Bearer sk-test", built.authorization)
        val body = json.parseToJsonElement(built.bodyJson).jsonObject
        assertEquals("deepseek-v4-flash", body["model"]!!.jsonPrimitive.content)
        assertEquals(true, body["stream"]!!.jsonPrimitive.boolean)
        // usage 无消费方，不再发 stream_options.include_usage（砍死载荷）。
        assertFalse(body.containsKey("stream_options"))
        assertFalse(body.containsKey("thinking"))
        val messages = body["messages"]!!.jsonArray
        assertEquals(1, messages.size)
        assertEquals("user", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("你好", messages[0].jsonObject["content"]!!.jsonPrimitive.content)
        // max_tokens 未设（0）时不发该字段
        assertFalse(body.containsKey("max_tokens"))
        assertFalse(body.containsKey("temperature"))
    }

    @Test
    fun buildRequest_trailingSlashAndOptionalFields() {
        val built = buildChatRequest(
            provider(baseURL = "https://example.com/", apiPath = "/v1/").copy(
                maxOutputTokens = 1024,
                temperature = 0.7,
            ),
            "m",
            listOf(AiChatMessage("system", "s"), AiChatMessage("user", "u")),
        )
        assertEquals("https://example.com/v1/chat/completions", built.url)
        val body = json.parseToJsonElement(built.bodyJson).jsonObject
        assertEquals(1024, body["max_tokens"]!!.jsonPrimitive.int)
        assertEquals(0.7, body["temperature"]!!.jsonPrimitive.double, 0.0)
        // apiPath 为空时不产生双斜杠
        val noPath = buildChatRequest(provider(apiPath = ""), "m", emptyList())
        assertEquals("https://api.deepseek.com/chat/completions", noPath.url)
    }

    @Test
    fun sseParser_deltaReasoningDone() {
        val parser = SseParser()
        assertEquals(emptyList<AiStreamEvent>(), parser.feed(": ping"))
        assertEquals(emptyList<AiStreamEvent>(), parser.feed(""))
        assertEquals(
            listOf(AiStreamEvent.Delta("你好")),
            parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}"),
        )
        assertEquals(
            listOf(AiStreamEvent.Delta("世界")),
            parser.feed("data:{\"choices\":[{\"delta\":{\"content\":\"世界\"}}]}"),
        )
        // 思考增量只产字数、不带原文；同 chunk 先思考后正文。
        assertEquals(
            listOf(AiStreamEvent.Reasoning(4)),
            parser.feed(
                "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"想一想想\"}}]}",
            ),
        )
        assertEquals(
            listOf(AiStreamEvent.Reasoning(2), AiStreamEvent.Delta("答")),
            parser.feed(
                "data: {\"choices\":[{\"delta\":" +
                    "{\"reasoning_content\":\"想想\",\"content\":\"答\"}}]}",
            ),
        )
        // 空 content 不产事件；脏行与 usage 行跳过不中断
        assertEquals(
            emptyList<AiStreamEvent>(),
            parser.feed("data: {\"choices\":[{\"delta\":{}}]}"),
        )
        assertEquals(emptyList<AiStreamEvent>(), parser.feed("data: {not json"))
        assertEquals(
            emptyList<AiStreamEvent>(),
            parser.feed("data: {\"usage\":{\"prompt_tokens\":10}}"),
        )
        assertEquals(listOf(AiStreamEvent.Done), parser.feed("data: [DONE]"))
    }

    @Test
    fun buildRequest_disableThinkingForAllProviders() {
        val options = AiRequestOptions(disableThinking = true, maxOutputTokens = 1024)
        // 已知支持：域名命中或模型名前缀命中才发 thinking disabled。
        val known = buildChatRequest(provider(), "deepseek-v4-flash", emptyList(), options)
        val knownBody = json.parseToJsonElement(known.bodyJson).jsonObject
        assertEquals(
            "disabled",
            knownBody["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content,
        )
        assertEquals(1024, knownBody["max_tokens"]!!.jsonPrimitive.int)
        val glm = buildChatRequest(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
            "glm-4.7-flash", emptyList(), options,
        )
        // 智谱免费档不认 disabled（真机实证）：改写类改走免费
        // 无思考模型，不再发 thinking 字段。
        val glmBody = json.parseToJsonElement(glm.bodyJson).jsonObject
        assertEquals("glm-4-flash-250414", glmBody["model"]!!.jsonPrimitive.content)
        assertFalse(glmBody.containsKey("thinking"))
        // 场景回复（不关思考）仍用原模型。
        val scenario = buildChatRequest(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
            "glm-4.7-flash", emptyList(), AiRequestOptions(maxOutputTokens = 8192),
        )
        assertEquals(
            "glm-4.7-flash",
            json.parseToJsonElement(scenario.bodyJson).jsonObject["model"]!!
                .jsonPrimitive.content,
        )
        // 火山方舟接入点（模型名 ep-… 不含模型族名）：按域名发，
        // 否则关思考不生效、思考涨千字首字超时（.60 真机诊断包）。
        val ark = buildChatRequest(
            provider(baseURL = "https://ark.cn-beijing.volces.com/api/v3"),
            "ep-20261130231620-xg7np", emptyList(), options,
        )
        val arkBody = json.parseToJsonElement(ark.bodyJson).jsonObject
        assertEquals(
            "disabled",
            arkBody["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content,
        )
        assertEquals(
            "ep-20261130231620-xg7np",
            arkBody["model"]!!.jsonPrimitive.content,
        )
        // 未知网关＋未知模型：所有接入点一律发三路等价参数，
        // 不再按域名／模型名白名单（严格校验 400 由降级重试兜底）。
        val unknown = buildChatRequest(
            provider(baseURL = "https://gateway.example.com").copy(name = "Gateway"),
            "some-model", emptyList(), options,
        )
        val unknownBody = json.parseToJsonElement(unknown.bodyJson).jsonObject
        assertEquals(
            "disabled",
            unknownBody["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content,
        )
        assertEquals(false, unknownBody["enable_thinking"]!!.jsonPrimitive.boolean)
        assertEquals(
            false,
            unknownBody["chat_template_kwargs"]!!.jsonObject["enable_thinking"]!!
                .jsonPrimitive.boolean,
        )
        // 场景回复（不关思考）：三路参数一律不发，保留思考。
        val scenarioBody = json.parseToJsonElement(
            buildChatRequest(
                provider(baseURL = "https://gateway.example.com"),
                "some-model", emptyList(), AiRequestOptions(maxOutputTokens = 8192),
            ).bodyJson,
        ).jsonObject
        for (key in listOf("thinking", "enable_thinking", "chat_template_kwargs")) {
            assertFalse("场景回复不应发 $key", scenarioBody.containsKey(key))
        }
        // 已装机行自定义参数残留 thinking enabled：改写类强制覆盖为 disabled。
        val custom = buildChatRequest(
            provider().copy(
                customParametersJSON = "{\"thinking\":{\"type\":\"enabled\"}}",
            ),
            "deepseek-v4-flash", emptyList(), options,
        )
        assertEquals(
            "disabled",
            json.parseToJsonElement(custom.bodyJson).jsonObject["thinking"]!!
                .jsonObject["type"]!!.jsonPrimitive.content,
        )
        // 输出封顶取 provider 与指令的小者。
        val capped = buildChatRequest(
            provider().copy(maxOutputTokens = 512),
            "m", emptyList(), options,
        )
        assertEquals(
            512,
            json.parseToJsonElement(capped.bodyJson).jsonObject["max_tokens"]!!
                .jsonPrimitive.int,
        )
    }

    @Test
    fun buildRequest_noThinkingSwitchVariantsStrippingAndClamp() {
        val options = AiRequestOptions(disableThinking = true, maxOutputTokens = 99999)
        val zhipu = provider(baseURL = "https://open.bigmodel.cn/api/paas/v4").copy(
            presencePenalty = 0.5,
            frequencyPenalty = 0.5,
            customParametersJSON = "{\"thinking\":{\"type\":\"enabled\"}," +
                "\"enable_thinking\":true,\"reasoning_effort\":\"high\"," +
                "\"reasoning\":{\"effort\":\"high\"},\"presence_penalty\":0.1," +
                "\"frequency_penalty\":0.1,\"max_tokens\":99999,\"top_p\":0.9}",
        )
        // 模型名带空格/大小写、4.5 免费思考型、裸域与子域：一律改走无思考模型。
        for ((baseURL, model) in listOf(
            "https://open.bigmodel.cn/api/paas/v4" to " glm-4.7-flash ",
            "https://open.bigmodel.cn/api/paas/v4" to "GLM-4.7-Flash",
            "https://bigmodel.cn/api/paas/v4" to "glm-4.5-flash",
            "https://api.bigmodel.cn/v4" to "glm-4.5-flash-250414",
        )) {
            val body = json.parseToJsonElement(
                buildChatRequest(zhipu.copy(baseURL = baseURL), model, emptyList(), options).bodyJson,
            ).jsonObject
            assertEquals("glm-4-flash-250414", body["model"]!!.jsonPrimitive.content)
            // 不兼容参数全剥：思考类、惩罚类（custom 与 provider 两路）。
            for (key in listOf(
                "thinking", "enable_thinking", "reasoning_effort", "reasoning",
                "presence_penalty", "frequency_penalty",
            )) {
                assertFalse("$key 应剥掉", body.containsKey(key))
            }
            // 兼容参数保留；max_tokens 钳到无思考模型上限内。
            assertEquals(0.9, body["top_p"]!!.jsonPrimitive.double, 0.0)
            assertTrue(body["max_tokens"]!!.jsonPrimitive.int <= 16000)
        }
        // 已是无思考模型：模型不动，但不兼容参数照剥、封顶照钳。
        val already = json.parseToJsonElement(
            buildChatRequest(zhipu, " glm-4-flash-250414 ", emptyList(), options).bodyJson,
        ).jsonObject
        assertEquals("glm-4-flash-250414", already["model"]!!.jsonPrimitive.content)
        assertFalse(already.containsKey("presence_penalty"))
        assertTrue(already["max_tokens"]!!.jsonPrimitive.int <= 16000)
        // 付费思考型不降级到免费模型；场景回复（不关思考）不动模型与参数。
        val paid = json.parseToJsonElement(
            buildChatRequest(zhipu, "glm-4.7-plus", emptyList(), options).bodyJson,
        ).jsonObject
        assertEquals("glm-4.7-plus", paid["model"]!!.jsonPrimitive.content)
        val scenario = json.parseToJsonElement(
            buildChatRequest(
                zhipu, "glm-4.7-flash", emptyList(),
                AiRequestOptions(maxOutputTokens = 8192),
            ).bodyJson,
        ).jsonObject
        assertEquals("glm-4.7-flash", scenario["model"]!!.jsonPrimitive.content)
        assertTrue(scenario.containsKey("presence_penalty"))
        // 非智谱域同名模型同样切换（失败有回退兜底）；带网关前缀时保留前缀。
        val gateway = json.parseToJsonElement(
            buildChatRequest(
                zhipu.copy(baseURL = "https://gateway.example.com"),
                "zhipu/glm-4.7-flash", emptyList(), options,
            ).bodyJson,
        ).jsonObject
        assertEquals("zhipu/glm-4-flash-250414", gateway["model"]!!.jsonPrimitive.content)
        // penalty 只剥免费 GLM：其它模型关思考也保留惩罚参数。
        val other = json.parseToJsonElement(
            buildChatRequest(
                zhipu.copy(baseURL = "https://gateway.example.com"),
                "some-model", emptyList(), options,
            ).bodyJson,
        ).jsonObject
        assertTrue(other.containsKey("presence_penalty"))
        assertTrue(other.containsKey("frequency_penalty"))
    }

    @Test
    fun retryPolicy_429And5xxOnly() {
        assertTrue(isRetryableHttpCode(429))
        assertTrue(isRetryableHttpCode(500))
        assertTrue(isRetryableHttpCode(503))
        assertFalse(isRetryableHttpCode(401))
        assertFalse(isRetryableHttpCode(400))
        // 5xx：500/1000ms；429 无 Retry-After：2s/4s；有则以它为准钳 1–15s。
        assertEquals(500L, retryDelayMs(500, 1, null))
        assertEquals(1000L, retryDelayMs(500, 2, null))
        assertEquals(2000L, retryDelayMs(429, 1, null))
        assertEquals(4000L, retryDelayMs(429, 2, null))
        assertEquals(3000L, retryDelayMs(429, 1, 3))
        assertEquals(1000L, retryDelayMs(429, 1, 0))
        assertEquals(15000L, retryDelayMs(429, 1, 999))
    }

    @Test
    fun preconnect_urlAndTtl() {
        assertEquals("https://api.deepseek.com/", preconnectUrl(provider()))
        assertEquals(
            "https://open.bigmodel.cn/",
            preconnectUrl(provider(baseURL = "https://open.bigmodel.cn/api/paas/v4")),
        )
        // 没填 token／地址不合规：不发无谓请求。
        assertEquals(null, preconnectUrl(provider(token = "")))
        assertEquals(null, preconnectUrl(provider(baseURL = "http://api.deepseek.com")))
        assertTrue(shouldPreconnect(null, 1000L))
        assertFalse(shouldPreconnect(1000L, 1000L + 60_000L))
        assertTrue(shouldPreconnect(1000L, 1000L + 4 * 60_000L))
    }

    @Test
    fun progressRenderThrottle_firstImmediateThenInterval() {
        val throttle = ProgressRenderThrottle(intervalMs = 50)
        assertTrue(throttle.shouldRender(1000L))
        assertFalse(throttle.shouldRender(1010L))
        assertFalse(throttle.shouldRender(1049L))
        assertTrue(throttle.shouldRender(1050L))
        assertFalse(throttle.shouldRender(1051L))
        assertTrue(throttle.shouldRender(2000L))
    }

    @Test
    fun client_streamsAgainstMockServer() = runBlocking {
        var seenAuth: String? = null
        var seenBody = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            seenAuth = exchange.requestHeaders.getFirst("Authorization")
            seenBody = exchange.requestBody.bufferedReader().readText()
            exchange.responseHeaders.set("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, 0)
            val out = exchange.responseBody.bufferedWriter()
            out.write("data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n")
            out.write("data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\n")
            out.write("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"想想\"}}]}\n\n")
            out.write("data: [DONE]\n\n")
            out.flush()
            out.close()
        }
        server.start()
        try {
            val port = server.address.port
            val client = OkHttpAiChatClient()
            val events = client.stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "你好")),
            ).toList()
            assertEquals("Bearer sk-test", seenAuth)
            val body = json.parseToJsonElement(seenBody).jsonObject
            assertEquals("deepseek-v4-flash", body["model"]!!.jsonPrimitive.content)
            assertEquals(true, body["stream"]!!.jsonPrimitive.boolean)
            assertTrue(events.contains(AiStreamEvent.Delta("你")))
            assertTrue(events.contains(AiStreamEvent.Delta("好")))
            assertTrue(events.contains(AiStreamEvent.Reasoning(2)))
            assertTrue(events.contains(AiStreamEvent.Done))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun client_httpErrorEmitsErrorEvent() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            val body = "{\"error\":{\"message\":\"invalid token\"}}".toByteArray()
            exchange.sendResponseHeaders(401, body.size.toLong())
            exchange.responseBody.write(body)
            exchange.responseBody.close()
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("http", error.code)
            assertEquals("invalid token", error.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun defaultClientsShareOneConnectionPool() {
        // 连接复用：默认构造的 client 共用同一连接池，跨次运行
        // 不再每次重做 TCP＋TLS；newBuilder() 也共享该池。
        val a = OkHttpAiChatClient()
        val b = OkHttpAiChatClient()
        assertSame(a.okHttp.connectionPool, b.okHttp.connectionPool)
        assertSame(OkHttpAiChatClient.sharedClient.connectionPool, a.okHttp.connectionPool)
    }

    @Test
    fun customClientIsStillRespected() {
        val custom = OkHttpClient()
        assertSame(custom, OkHttpAiChatClient(custom).okHttp)
    }

    @Test
    fun client_missingTokenEmitsErrorWithoutRequest() = runBlocking {
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            hits++
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(token = "", baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("missing_token", error.code)
            assertEquals(0, hits)
        } finally {
            server.stop(0)
        }
    }

    /** 首包前重试：500 两次后 200，应重试成功、共 3 次请求。 */
    @Test
    fun client_retriesOn500ThenSucceeds() = runBlocking {
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            hits++
            if (hits < 3) {
                val body = "{\"error\":{\"message\":\"boom\"}}".toByteArray()
                exchange.sendResponseHeaders(500, body.size.toLong())
                exchange.responseBody.write(body)
                exchange.responseBody.close()
            } else {
                exchange.responseHeaders.set("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, 0)
                val out = exchange.responseBody.bufferedWriter()
                out.write("data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n")
                out.write("data: [DONE]\n\n")
                out.flush()
                out.close()
            }
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            assertEquals(3, hits)
            assertTrue(events.contains(AiStreamEvent.Delta("你")))
            assertTrue(events.contains(AiStreamEvent.Done))
            assertTrue(events.none { it is AiStreamEvent.Error })
        } finally {
            server.stop(0)
        }
    }

    /** 429 限流可重试：首包前 429（Retry-After: 1）后 200，应成功、共 2 次请求。 */
    @Test
    fun client_retriesOn429ThenSucceeds() = runBlocking {
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            hits++
            if (hits < 2) {
                val body = "{\"error\":{\"message\":\"rate limited\"}}".toByteArray()
                exchange.responseHeaders.set("Retry-After", "1")
                exchange.sendResponseHeaders(429, body.size.toLong())
                exchange.responseBody.write(body)
                exchange.responseBody.close()
            } else {
                exchange.responseHeaders.set("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, 0)
                val out = exchange.responseBody.bufferedWriter()
                out.write("data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n")
                out.write("data: [DONE]\n\n")
                out.flush()
                out.close()
            }
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            assertEquals(2, hits)
            assertTrue(events.contains(AiStreamEvent.Delta("你")))
            assertTrue(events.none { it is AiStreamEvent.Error })
        } finally {
            server.stop(0)
        }
    }

    /** 首包前重试有上限：一直 500，3 次后报 http 错，不再重试。 */
    @Test
    fun client_givesUpAfterMaxAttemptsOn500() = runBlocking {
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            hits++
            val body = "{\"error\":{\"message\":\"boom\"}}".toByteArray()
            exchange.sendResponseHeaders(500, body.size.toLong())
            exchange.responseBody.write(body)
            exchange.responseBody.close()
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            assertEquals(3, hits)
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("http", error.code)
        } finally {
            server.stop(0)
        }
    }

    /** 4xx 不重试：401 只发 1 次请求，直接报 http 错。 */
    @Test
    fun client_doesNotRetryOn401() = runBlocking {
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            hits++
            val body = "{\"error\":{\"message\":\"invalid token\"}}".toByteArray()
            exchange.sendResponseHeaders(401, body.size.toLong())
            exchange.responseBody.write(body)
            exchange.responseBody.close()
        }
        server.start()
        try {
            val port = server.address.port
            val events = OkHttpAiChatClient().stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            assertEquals(1, hits)
            val error = events.filterIsInstance<AiStreamEvent.Error>().single()
            assertEquals("http", error.code)
            assertEquals("invalid token", error.message)
        } finally {
            server.stop(0)
        }
    }

    /** 首包前重试：前两次 execute 抛 IOException，第三次通，应成功、拦截器共见 3 次调用。 */
    @Test
    fun client_retriesOnIOExceptionThenSucceeds() = runBlocking {
        var calls = 0
        var hits = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            hits++
            exchange.responseHeaders.set("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, 0)
            val out = exchange.responseBody.bufferedWriter()
            out.write("data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n")
            out.write("data: [DONE]\n\n")
            out.flush()
            out.close()
        }
        server.start()
        try {
            val port = server.address.port
            val okHttp = OkHttpClient.Builder().addInterceptor(
                Interceptor { chain ->
                    calls++
                    if (calls < 3) throw IOException("boom")
                    chain.proceed(chain.request())
                },
            ).build()
            val events = OkHttpAiChatClient(okHttp).stream(
                provider(baseURL = "http://127.0.0.1:$port"),
                "deepseek-v4-flash",
                listOf(AiChatMessage("user", "hi")),
            ).toList()
            assertEquals(3, calls)
            assertEquals(1, hits)
            assertTrue(events.contains(AiStreamEvent.Delta("你")))
            assertTrue(events.contains(AiStreamEvent.Done))
        } finally {
            server.stop(0)
        }
    }

    /** 首包后不重试：已发出一个 Delta 后流断掉，只报一次 network 错，不再发第二次请求。 */
    @Test
    fun client_doesNotRetryAfterFirstDelta() = runBlocking {
        var calls = 0
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                calls++
                val body = object : ResponseBody() {
                    override fun contentType(): MediaType? = "text/event-stream".toMediaType()
                    override fun contentLength(): Long = -1
                    override fun source(): BufferedSource {
                        var reads = 0
                        val inner = Buffer().writeUtf8(
                            "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n",
                        )
                        val throwing = object : ForwardingSource(inner) {
                            override fun read(sink: Buffer, byteCount: Long): Long {
                                if (reads++ > 0) throw IOException("stream cut")
                                return super.read(sink, byteCount)
                            }
                        }
                        return throwing.buffer()
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(body)
                    .build()
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp).stream(
            provider(baseURL = "https://api.deepseek.com"),
            "deepseek-v4-flash",
            listOf(AiChatMessage("user", "hi")),
        ).toList()
        assertEquals(1, calls)
        assertEquals(AiStreamEvent.Delta("你"), events[0])
        val error = events.filterIsInstance<AiStreamEvent.Error>().single()
        assertEquals("network", error.code)
        assertTrue(events.none { it is AiStreamEvent.Done })
    }

    /** 回退判定（纯函数）：只对改写类＋免费模型成立，不按域名判定。 */
    @Test
    fun fallbackModel_onlyForRewriteFreeModels() {
        val rewrite = AiRequestOptions(disableThinking = true, maxOutputTokens = 1024)
        val zhipu = provider(baseURL = "https://open.bigmodel.cn/api/paas/v4")
        // 主请求实际走无思考模型，失败回退思考型免费模型。
        assertEquals("glm-4.7-flash", fallbackModelId(zhipu, " glm-4.7-flash ", rewrite))
        assertEquals("glm-4.7-flash", fallbackModelId(zhipu, "glm-4.5-flash", rewrite))
        assertEquals("glm-4.7-flash", fallbackModelId(zhipu, "glm-4-flash-250414", rewrite))
        // 场景回复、付费型不回退。
        assertEquals(null, fallbackModelId(zhipu, "glm-4.7-flash", AiRequestOptions()))
        assertEquals(null, fallbackModelId(zhipu, "glm-4.7-plus", rewrite))
        // 网关转发带前缀：回退保留前缀，只换末段模型名。
        assertEquals(
            "zhipu/glm-4.7-flash",
            fallbackModelId(
                provider(baseURL = "https://gateway.example.com"), "zhipu/glm-4.7-flash", rewrite,
            ),
        )
        assertEquals(
            "zhipu/glm-4.7-flash",
            fallbackModelId(
                provider(baseURL = "https://gateway.example.com"), "zhipu/glm-4-flash-250414", rewrite,
            ),
        )
    }

    private fun requestModelAndBody(chain: okhttp3.Interceptor.Chain): Pair<String, String> {
        val buffer = Buffer()
        chain.request().body!!.writeTo(buffer)
        val body = buffer.readUtf8()
        val model = json.parseToJsonElement(body).jsonObject["model"]!!
            .jsonPrimitive.content
        return model to body
    }

    private fun fakeResponse(
        chain: okhttp3.Interceptor.Chain,
        code: Int,
        bodyText: String,
        retryAfter: String? = null,
    ): Response {
        val builder = Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(code).message("fake")
            .body(object : ResponseBody() {
                override fun contentType(): MediaType? = "text/event-stream".toMediaType()
                override fun contentLength(): Long = -1
                override fun source(): BufferedSource =
                    Buffer().writeUtf8(bodyText)
            })
        if (retryAfter != null) builder.header("Retry-After", retryAfter)
        return builder.build()
    }

    private fun deltaSse(text: String): String =
        "data: {\"choices\":[{\"delta\":{\"content\":\"$text\"}}]}\n\n" +
            "data: [DONE]\n\n"

    /** 首字前 429 重试耗尽：回退另一免费模型（带 thinking disabled）再试一次成功。 */
    @Test
    fun client_fallbackAfter429Exhausted() = runBlocking {
        val models = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val (model, body) = requestModelAndBody(chain)
                models.add(model)
                bodies.add(body)
                if (model == "glm-4-flash-250414") {
                    fakeResponse(
                        chain, 429,
                        "{\"error\":{\"message\":\"rate limited\"}}", retryAfter = "1",
                    )
                } else {
                    fakeResponse(chain, 200, deltaSse("好"))
                }
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp).stream(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4")
                .copy(presencePenalty = 0.5, frequencyPenalty = 0.5),
            "glm-4.7-flash",
            listOf(AiChatMessage("user", "hi")),
            AiRequestOptions(disableThinking = true, maxOutputTokens = 1024),
        ).toList()
        assertEquals(
            listOf(
                "glm-4-flash-250414", "glm-4-flash-250414",
                "glm-4-flash-250414", "glm-4.7-flash",
            ),
            models,
        )
        // 回退轮带 thinking disabled、且不带惩罚参数。
        val fallbackBody = json.parseToJsonElement(bodies.last()).jsonObject
        assertEquals(
            "disabled",
            fallbackBody["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content,
        )
        assertFalse(fallbackBody.containsKey("presence_penalty"))
        assertFalse(fallbackBody.containsKey("frequency_penalty"))
        assertTrue(events.contains(AiStreamEvent.Delta("好")))
        assertTrue(events.none { it is AiStreamEvent.Error })
    }

    /** 严格校验网关不认等价参数：400 逐级降级重试，不报错死。 */
    @Test
    fun client_paramDowngradeOn400() = runBlocking {
        val bodies = mutableListOf<String>()
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val (_, body) = requestModelAndBody(chain)
                bodies.add(body)
                val parsed = json.parseToJsonElement(body).jsonObject
                when {
                    parsed.containsKey("enable_thinking") ->
                        fakeResponse(chain, 400, "{\"error\":{\"message\":\"unknown field\"}}")
                    parsed.containsKey("thinking") ->
                        fakeResponse(chain, 422, "{\"error\":{\"message\":\"unknown field\"}}")
                    else -> fakeResponse(chain, 200, deltaSse("好"))
                }
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp).stream(
            provider(baseURL = "https://gateway.example.com").copy(name = "Gateway"),
            "some-model",
            listOf(AiChatMessage("user", "hi")),
            AiRequestOptions(disableThinking = true, maxOutputTokens = 1024),
        ).toList()
        assertEquals(3, bodies.size)
        val second = json.parseToJsonElement(bodies[1]).jsonObject
        assertTrue(second.containsKey("thinking"))
        assertFalse(second.containsKey("enable_thinking"))
        assertFalse(second.containsKey("chat_template_kwargs"))
        val third = json.parseToJsonElement(bodies[2]).jsonObject
        assertFalse(third.containsKey("thinking"))
        assertTrue(events.contains(AiStreamEvent.Delta("好")))
        assertTrue(events.none { it is AiStreamEvent.Error })
    }

    /** 首个正文 Delta 前超时：放弃本模型、回退另一免费模型，迟到正文不冒充成功。 */
    @Test
    fun client_fallbackOnFirstTokenTimeout() = runBlocking {
        val models = mutableListOf<String>()
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val (model, _) = requestModelAndBody(chain)
                models.add(model)
                if (model == "glm-4-flash-250414") {
                    // 假慢流：900ms 后才出首字（真 socket 会被看门狗 cancel 打断）。
                    val slowBody = object : ResponseBody() {
                        override fun contentType(): MediaType? =
                            "text/event-stream".toMediaType()
                        override fun contentLength(): Long = -1
                        override fun source(): BufferedSource {
                            val slow = object : okio.Source {
                                private var done = false
                                override fun read(sink: Buffer, byteCount: Long): Long {
                                    if (done) return -1
                                    Thread.sleep(900)
                                    done = true
                                    val bytes = deltaSse("迟").toByteArray()
                                    sink.write(bytes)
                                    return bytes.size.toLong()
                                }
                                override fun timeout(): okio.Timeout = okio.Timeout.NONE
                                override fun close() {}
                            }
                            return slow.buffer()
                        }
                    }
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200).message("OK")
                        .body(slowBody)
                        .build()
                } else {
                    fakeResponse(chain, 200, deltaSse("快"))
                }
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp, firstTokenTimeoutMs = 250).stream(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
            "glm-4.7-flash",
            listOf(AiChatMessage("user", "hi")),
            AiRequestOptions(disableThinking = true, maxOutputTokens = 1024),
        ).toList()
        assertEquals(listOf("glm-4-flash-250414", "glm-4.7-flash"), models)
        assertTrue(events.contains(AiStreamEvent.Delta("快")))
        assertFalse(events.contains(AiStreamEvent.Delta("迟")))
        assertTrue(events.none { it is AiStreamEvent.Error })
    }

    /** 场景回复不回退：500 重试耗尽直接报错，模型不变、共 3 次请求。 */
    @Test
    fun client_noFallbackForScenario() = runBlocking {
        val models = mutableListOf<String>()
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val (model, _) = requestModelAndBody(chain)
                models.add(model)
                fakeResponse(chain, 500, "{\"error\":{\"message\":\"boom\"}}")
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp).stream(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
            "glm-4.7-flash",
            listOf(AiChatMessage("user", "hi")),
            AiRequestOptions(maxOutputTokens = 8192),
        ).toList()
        assertEquals(listOf("glm-4.7-flash", "glm-4.7-flash", "glm-4.7-flash"), models)
        assertEquals("http", events.filterIsInstance<AiStreamEvent.Error>().single().code)
    }

    /** 已出首字不回退：改写类首字后流断，只报错、共 1 次请求。 */
    @Test
    fun client_noFallbackAfterFirstDelta() = runBlocking {
        var calls = 0
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                calls++
                val body = object : ResponseBody() {
                    override fun contentType(): MediaType? = "text/event-stream".toMediaType()
                    override fun contentLength(): Long = -1
                    override fun source(): BufferedSource {
                        var reads = 0
                        val inner = Buffer().writeUtf8(
                            "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n",
                        )
                        val throwing = object : ForwardingSource(inner) {
                            override fun read(sink: Buffer, byteCount: Long): Long {
                                if (reads++ > 0) throw IOException("stream cut")
                                return super.read(sink, byteCount)
                            }
                        }
                        return throwing.buffer()
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(body)
                    .build()
            },
        ).build()
        val events = OkHttpAiChatClient(okHttp).stream(
            provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
            "glm-4.7-flash",
            listOf(AiChatMessage("user", "hi")),
            AiRequestOptions(disableThinking = true, maxOutputTokens = 1024),
        ).toList()
        assertEquals(1, calls)
        assertEquals(AiStreamEvent.Delta("你"), events[0])
        assertEquals("network", events.filterIsInstance<AiStreamEvent.Error>().single().code)
    }

    /** 用户取消不回退：首字前取消只停当前轮，不再发回退请求。 */
    @Test
    fun client_noFallbackOnCancel() = runBlocking {
        var calls = 0
        val okHttp = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                calls++
                val slowBody = object : ResponseBody() {
                    override fun contentType(): MediaType? =
                        "text/event-stream".toMediaType()
                    override fun contentLength(): Long = -1
                    override fun source(): BufferedSource {
                        val slow = object : okio.Source {
                            private var done = false
                            override fun read(sink: Buffer, byteCount: Long): Long {
                                if (done) return -1
                                Thread.sleep(900)
                                done = true
                                val bytes = deltaSse("迟").toByteArray()
                                sink.write(bytes)
                                return bytes.size.toLong()
                            }
                            override fun timeout(): okio.Timeout = okio.Timeout.NONE
                            override fun close() {}
                        }
                        return slow.buffer()
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(slowBody)
                    .build()
            },
        ).build()
        val events = java.util.concurrent.CopyOnWriteArrayList<AiStreamEvent>()
        val job = launch {
            OkHttpAiChatClient(okHttp, firstTokenTimeoutMs = 5000).stream(
                provider(baseURL = "https://open.bigmodel.cn/api/paas/v4"),
                "glm-4.7-flash",
                listOf(AiChatMessage("user", "hi")),
                AiRequestOptions(disableThinking = true, maxOutputTokens = 1024),
            ).collect { events.add(it) }
        }
        delay(200)
        job.cancel()
        job.join()
        assertEquals(1, calls)
        assertTrue(events.none { it is AiStreamEvent.Delta })
        assertTrue(events.none { it is AiStreamEvent.Error })
    }
}
