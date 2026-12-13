// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.AIProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Chat Completions 的一条消息（role：system／user／assistant）。 */
data class AiChatMessage(val role: String, val content: String)

/** 流式事件。`Error.code` 供 UI 映射文案：`missing_token`／`http`／`network`；`messageRes` 非空时 UI 优先用它解析文案（L-44）。 */
sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent
    data class Usage(val promptTokens: Int, val completionTokens: Int, val totalTokens: Int) : AiStreamEvent
    data object Done : AiStreamEvent
    data class Error(
        val message: String = "",
        val code: String = "network",
        @androidx.annotation.StringRes val messageRes: Int? = null,
    ) : AiStreamEvent
}

/**
 * OpenAI 兼容 Chat Completions 流式客户端（WO52 9.1）。
 *
 * 请求（单子原文）：`baseURL`＋`apiPath` 追加 `chat`／`completions`；
 * 请求头 `Content-Type: application/json` 与 `Authorization: Bearer <apiToken>`；
 * body：`model`、`messages: [{role, content}]`、`stream: true`、
 * `stream_options: {include_usage: true}`，另有 maxOutputTokens／温度
 * 等可选字段（只在 provider 设了值时发）。
 *
 * 走现有 OkHttp 4.12.1，不新增网络库。`buildRequest` 与 [SseParser] 是
 * 纯函数，可主机单测；只有 [OkHttpAiChatClient] 碰网络。
 */
interface AiChatClient {
    fun stream(provider: AIProvider, modelId: String, messages: List<AiChatMessage>): Flow<AiStreamEvent>
}

/** [AiChatClient.stream] 的纯请求构造结果（不发请求，可单测）。 */
data class BuiltChatRequest(val url: String, val authorization: String, val bodyJson: String)

/**
 * C-L-15：baseURL 准入——https 放行；http 只放行局域网
 * （A-29 口径：localhost／127.0.0.1／::1、10.*、192.168.*、
 * 172.16–31.*），其余 scheme／无 scheme／公网 http 一律拒绝。
 * 两种 scheme 都须有主机，且不许带 userinfo／query／fragment、
 * 端口须在 1–65535：`https://期望主机@攻击主机` 这类写法会把
 * Bearer token 发去与表面不同的主机。保存时
 * （AiSettingsScreen）与拼 URL 前（[buildChatRequest]）各校验一次。
 */
fun isAllowedBaseUrl(raw: String): Boolean {
    val uri = runCatching { java.net.URI(raw.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    if (scheme != "https" && scheme != "http") return false
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) return false
    if (uri.port != -1 && uri.port !in 1..65535) return false
    val host = uri.host?.lowercase()?.removeSurrounding("[", "]")
        ?.takeIf { it.isNotEmpty() } ?: return false
    if (scheme == "https") return true
    if (host == "localhost" || host == "127.0.0.1" || host == "::1") return true
    val parts = host.split('.')
    if (parts.size != 4) return false
    val octets = parts.map { it.toIntOrNull() ?: return false }
    if (octets.any { it < 0 || it > 255 }) return false
    return when {
        octets[0] == 10 -> true
        octets[0] == 192 && octets[1] == 168 -> true
        octets[0] == 172 && octets[1] in 16..31 -> true
        else -> false
    }
}

/** 拼 Chat Completions 请求：URL、Bearer 头、body JSON。 */
fun buildChatRequest(provider: AIProvider, modelId: String, messages: List<AiChatMessage>): BuiltChatRequest {
    // C-L-15：拼 URL 前同样校验（备份还原的老配置也可能带公网 http）。
    require(isAllowedBaseUrl(provider.baseURL)) { "仅支持 https 或局域网 http" }
    // URL 从解析后的组件拼（scheme／主机归一小写、IPv6 主机补
    // 方括号、显式端口与路径保留），不拿原始字符串拼接——
    // 原始串里的伪装成分已在校验段拒绝，这里再保证发出的
    // 主机就是校验过的主机。
    val uri = java.net.URI(provider.baseURL.trim())
    val host = uri.host.lowercase()
    val hostPart = if (':' in host && !host.startsWith("[")) "[$host]" else host
    val portPart = if (uri.port == -1) "" else ":${uri.port}"
    val basePath = uri.rawPath.orEmpty().trimEnd('/')
    val base = "${uri.scheme.lowercase()}://$hostPart$portPart$basePath"
    val path = provider.apiPath.trim('/').let { if (it.isEmpty()) "" else "/$it" }
    val url = "$base$path/chat/completions"
    val body = buildJsonObject {
        // customParametersJSON 先合入，再写死 model/messages/stream 等
        // 关键字段——自定义参数改不了这几个（防把 stream 关掉）。
        provider.customParametersJSON?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { Json.parseToJsonElement(raw) as? JsonObject }
                .getOrNull()?.forEach { (k, v) -> put(k, v) }
        }
        put("model", modelId)
        putJsonArray("messages") {
            for (m in messages) {
                add(buildJsonObject { put("role", m.role); put("content", m.content) })
            }
        }
        put("stream", true)
        putJsonObject("stream_options") { put("include_usage", true) }
        if (provider.maxOutputTokens > 0) put("max_tokens", provider.maxOutputTokens)
        provider.temperature?.let { put("temperature", it) }
        provider.presencePenalty?.let { put("presence_penalty", it) }
        provider.frequencyPenalty?.let { put("frequency_penalty", it) }
    }
    return BuiltChatRequest(
        url = url,
        authorization = "Bearer ${provider.apiToken}",
        bodyJson = Json.encodeToString(JsonObject.serializer(), body),
    )
}

/**
 * SSE 行解析器（纯函数，可单测）：每次喂一行，返回事件或 null。
 * 处理 `data: {...}`（choices[0].delta.content → Delta；
 * usage → Usage）、`data: [DONE]` → Done；其余行忽略；
 * 解析失败的 chunk 跳过不中断流（服务端偶发脏行不应断掉整段回复）。
 */
class SseParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun feed(line: String): AiStreamEvent? {
        val data = line.removePrefix("data:").trimStart().takeIf { line.startsWith("data:") } ?: return null
        if (data == "[DONE]") return AiStreamEvent.Done
        if (data.isEmpty()) return null
        val element = runCatching { json.parseToJsonElement(data) as? JsonObject }.getOrNull() ?: return null
        element["usage"]?.takeIf { it !is JsonNull }?.jsonObject?.let { usage ->
            val prompt = usage["prompt_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            val completion = usage["completion_tokens"]?.jsonPrimitive?.intOrNull ?: 0
            val total = usage["total_tokens"]?.jsonPrimitive?.intOrNull ?: prompt + completion
            return AiStreamEvent.Usage(prompt, completion, total)
        }
        val delta = element["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("delta")?.jsonObject?.get("content")
            ?.jsonPrimitive?.contentOrNull
        return delta?.takeIf { it.isNotEmpty() }?.let { AiStreamEvent.Delta(it) }
    }
}

/** SSE 单行字节上限：一条 delta 的 JSON 远小于此，超限即停（防无换行长行无界读入）。 */
internal const val MAX_SSE_LINE_BYTES = 1024L * 1024

/** SSE 全流字节上限：正常回复远小于此，超限即停（防慢速无限流耗内存／流量／计费）。 */
internal const val MAX_SSE_TOTAL_BYTES = 16L * 1024 * 1024

/**
 * SSE 绝对时限（秒，纯函数，可单测）：requestTimeout 是单次
 * 操作（连接／读／写）的不活动上限，慢速滴流能一直续命；
 * 另给整次调用一个绝对上限——至少 10 分钟（正常长生成不
 * 受影响），用户把 requestTimeout 设得更大时随之放大。
 */
internal fun sseCallTimeoutSeconds(requestTimeout: Double): Long =
    maxOf(requestTimeout.takeIf { it > 0 }?.toLong() ?: 60L, 600L)

/**
 * 有界 SSE 行读取器（可单测）：逐行返回行文本（去行尾 \r\n）
 * 与该行原始字节数；流末尾无数据返回 null，无尾换行的最后
 * 一行照常返回。行长超过 [maxLineBytes] 抛 IOException，绝不
 * 无界读入一整行。每次只向底层读一小块（不等缓冲填满），
 * 含换行的块一到就交付该行，不拖慢流式显示；块里多出的
 * 下一行开头留在累积缓冲里。
 */
internal class BoundedSseLineReader(
    private val source: okio.BufferedSource,
    private val maxLineBytes: Long,
) {
    private val buffer = okio.Buffer()

    fun readLine(): Pair<String, Long>? {
        while (true) {
            val newline = buffer.indexOf('\n'.code.toByte())
            if (newline != -1L) {
                if (newline > maxLineBytes) throw IOException("SSE line too large")
                val raw = buffer.readUtf8(newline + 1)
                return raw.trimEnd('\n', '\r') to (newline + 1)
            }
            if (buffer.size > maxLineBytes) throw IOException("SSE line too large")
            if (source.read(buffer, 8192) == -1L) {
                // EOF：缓冲里剩下的是无尾换行的最后一行（已在上限内）。
                if (buffer.size == 0L) return null
                val size = buffer.size
                return buffer.readUtf8(size).trimEnd('\r') to size
            }
        }
    }
}

/**
 * OkHttp 实现：流式读 body，行行喂 [SseParser]；取消时关 call。
 *
 * 连接复用：默认用全应用共用的一个 OkHttpClient（同一连接池），
 * 每次 stream 只经 newBuilder() 改超时／重定向口径——newBuilder
 * 共享原 client 的连接池与调度器，所以换超时不丢复用。此前每个
 * AiInstructionRunner 默认 new 一个 OkHttpClient（新池），键盘
 * 面板与设置页各建各的，跨次运行复用不上连接，每次跑指令都要
 * 重做 TCP＋TLS。实测本机到 open.bigmodel.cn 的 TLS 一次约
 * 0.13–0.33 秒，复用只省这一小段；14 秒大头在服务端（免费档
 * 排队＋生成），本地省不出来，感知靠流式实时显示。
 */
class OkHttpAiChatClient(
    internal val okHttp: OkHttpClient = sharedClient,
) : AiChatClient {

    companion object {
        /** 全应用共用的 OkHttpClient：连接池唯一，各处 stream 共用。 */
        internal val sharedClient: OkHttpClient by lazy { OkHttpClient() }

        /**
         * 首包前重试：流式调用只在首个 Delta 发出前可重试（首包后
         * 响应流已消费、无法重放）。只重试两类：网络异常
         * （IOException，如连接失败）与服务端 5xx；4xx 不重试
         * （客户端问题，重试无用）。最多 3 次尝试（1 次初试＋
         * 2 次重试），退避 500ms、1000ms（指数）；退避用 delay，
         * 取消时直接抛 CancellationException，不吞取消。
         */
        internal const val MAX_STREAM_ATTEMPTS = 3
        internal const val RETRY_BASE_DELAY_MS = 500L
    }

    override fun stream(provider: AIProvider, modelId: String, messages: List<AiChatMessage>): Flow<AiStreamEvent> = flow {
        // C-L-15：地址不合规则不发请求（与保存时校验同口径）。
        if (!isAllowedBaseUrl(provider.baseURL)) {
            emit(AiStreamEvent.Error("", "bad_base_url", com.jobeen.ime.R.string.ai_base_url_scheme_error))
            return@flow
        }
        if (provider.apiToken.isBlank()) {
            // 未填 token：不发请求。message 是兜底文案，UI 按 code
            // `missing_token` 映射 strings.xml 的正式文案。
            emit(AiStreamEvent.Error("请先在服务商设置里填写 API Token", "missing_token"))
            return@flow
        }
        val built = buildChatRequest(provider, modelId, messages)
        val timeoutSeconds = provider.requestTimeout.takeIf { it > 0 }?.toLong() ?: 60L
        val client = okHttp.newBuilder()
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds, TimeUnit.SECONDS)
            // C-L-16：不跟随重定向——重定向会把 Bearer 头带去别站，
            // 且能把 https 请求降级到 http；要换站由用户改 baseURL。
            .followRedirects(false)
            .followSslRedirects(false)
            // 绝对时限：慢速滴流也不能把一次调用无限拖住。
            .callTimeout(sseCallTimeoutSeconds(provider.requestTimeout), TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(built.url)
            .header("Content-Type", "application/json")
            .header("Authorization", built.authorization)
            .post(built.bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        // 取消时关掉当前这次尝试的 call（重试会换 call，故用
        // AtomicReference 始终指向最新一次；取消只关当前这次）。
        val currentCall = AtomicReference<okhttp3.Call?>()
        currentCoroutineContext().job.invokeOnCompletion { currentCall.get()?.cancel() }
        attemptLoop@ for (attempt in 1..MAX_STREAM_ATTEMPTS) {
            val call = client.newCall(request)
            currentCall.set(call)
            val response = try {
                call.execute()
            } catch (e: IOException) {
                // 首包前连接失败才重试；已取消不重试、不报错。
                if (attempt < MAX_STREAM_ATTEMPTS && currentCoroutineContext().isActive) {
                    delay(RETRY_BASE_DELAY_MS shl (attempt - 1))
                    continue@attemptLoop
                }
                if (currentCoroutineContext().isActive) {
                    emit(AiStreamEvent.Error(e.message ?: "network error", "network"))
                }
                return@flow
            }
            response.use { resp ->
                if (!resp.isSuccessful) {
                    // 5xx 才重试（服务端瞬时故障）；4xx 直接报 http 错。
                    // use 的 finally 会先关响应体，再执行 continue。
                    if (resp.code >= 500 && attempt < MAX_STREAM_ATTEMPTS &&
                        currentCoroutineContext().isActive
                    ) {
                        delay(RETRY_BASE_DELAY_MS shl (attempt - 1))
                        continue@attemptLoop
                    }
                    // 错误体最多读 4KB：网关出错时可能返回整页 HTML，全量读入是无谓的内存分配。
                    // request(4096) 到流末尾返回 false 不抛错，再按实际缓冲长度读；
                    // 直接 readUtf8(4096) 会在体长不足时抛 EOF。
                    val body = resp.body?.source()?.let { src ->
                        runCatching { src.request(4096); src.buffer.readUtf8(src.buffer.size) }.getOrNull()
                    }.orEmpty()
                    val detail = runCatching {
                        Json.parseToJsonElement(body).jsonObject["error"]
                            ?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    }.getOrNull() ?: body.take(200)
                    emit(AiStreamEvent.Error(detail?.ifBlank { null } ?: "HTTP ${resp.code}", "http"))
                    return@flow
                }
                val parser = SseParser()
                val source = resp.body?.source() ?: return@flow
                // 首包已出：流内再失败不重试（已发出的 Delta 无法重放）。
                // 行长与全流总量都有上限，超限停流报错，不无界读入。
                var totalBytes = 0L
                val lineReader = BoundedSseLineReader(source, MAX_SSE_LINE_BYTES)
                while (currentCoroutineContext().isActive) {
                    val (line, lineBytes) = try {
                        lineReader.readLine() ?: break
                    } catch (e: IOException) {
                        if (e.message == "SSE line too large") {
                            emit(AiStreamEvent.Error("", "response_too_large", com.jobeen.ime.R.string.ai_response_too_large))
                        } else {
                            emit(AiStreamEvent.Error(e.message ?: "network error", "network"))
                        }
                        return@flow
                    }
                    totalBytes += lineBytes
                    if (totalBytes > MAX_SSE_TOTAL_BYTES) {
                        emit(AiStreamEvent.Error("", "response_too_large", com.jobeen.ime.R.string.ai_response_too_large))
                        return@flow
                    }
                    parser.feed(line)?.let { emit(it) }
                }
                emit(AiStreamEvent.Done)
                return@flow
            }
        }
    }.flowOn(Dispatchers.IO)
}
