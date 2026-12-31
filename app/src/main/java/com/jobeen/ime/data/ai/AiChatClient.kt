// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.ai

import com.jobeen.ime.data.database.AIProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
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
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import timber.log.Timber

/** Chat Completions 的一条消息（role：system／user／assistant）。 */
data class AiChatMessage(val role: String, val content: String)

/** 流式事件。`Error.code` 供 UI 映射文案：`missing_token`／`http`／`network`；`messageRes` 非空时 UI 优先用它解析文案（L-44）。 */
sealed interface AiStreamEvent {
    data class Delta(val text: String) : AiStreamEvent

    /**
     * 思考增量（只带字数、不带思考原文）：状态行显示「思考 N 字」，
     * 让等待可见；思考原文不进 UI、不落盘。
     */
    data class Reasoning(val chars: Int) : AiStreamEvent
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
 * body：`model`、`messages: [{role, content}]`、`stream: true`，
 * 另有 max_tokens／温度等可选字段（只在设了值时发）。不发
 * `stream_options.include_usage`：usage 无消费方，纯属多一帧载荷。
 *
 * 走现有 OkHttp 4.12.1，不新增网络库。`buildRequest` 与 [SseParser] 是
 * 纯函数，可主机单测；只有 [OkHttpAiChatClient] 碰网络。
 */
interface AiChatClient {
    fun stream(
        provider: AIProvider,
        modelId: String,
        messages: List<AiChatMessage>,
        options: AiRequestOptions = AiRequestOptions(),
    ): Flow<AiStreamEvent>
}

/**
 * 单次请求的生成选项（指令层决定，见 AiInstructionRunner）：
 * - [disableThinking]：所有接入点一律发关思考参数（翻译／润色／
 *   改语气／回复这类改写活不需要推理，思考只拖首字），不再按
 *   域名／模型名白名单——白名单外接入点（方舟 ep-… 等）关思考
 *   不生效、思考涨千字（真机实证）。各协议等价参数同发
 *   （[ThinkingParamMode]）；严格校验的网关 400／422 时逐级
 *   降级重试兜底，不报错死。用户在已装机行 customParametersJSON
 *   残留 thinking enabled 时强制覆盖，否则关思考形同虚设。
 * - [maxOutputTokens]：本次输出封顶（按指令算）；与 provider 的
 *   maxOutputTokens 同时存在时取小者。
 */
data class AiRequestOptions(
    val disableThinking: Boolean = false,
    val maxOutputTokens: Int? = null,
)

/**
 * 关思考参数发送档位（纯枚举，可单测）：所有接入点一律发，
 * 不按域名／模型名白名单。各协议等价参数：
 * - [FULL]：`thinking:{type:disabled}`（智谱／DeepSeek／方舟等）
 *   ＋`enable_thinking:false`（通义等）＋
 *   `chat_template_kwargs:{enable_thinking:false}`（自建推理服务）；
 * - [THINKING_ONLY]：只发 `thinking:{type:disabled}`；
 * - [NONE]：不发。
 * 严格校验的网关对未知字段 400／422 时逐级降级重试
 * （FULL→THINKING_ONLY→NONE），最终档仍失败才报错，
 * 不因多发等价参数把请求报错死。
 */
internal enum class ThinkingParamMode {
    FULL, THINKING_ONLY, NONE;

    /** 降一级；已是 [NONE] 返回 null（无可降）。 */
    fun downgraded(): ThinkingParamMode? = when (this) {
        FULL -> THINKING_ONLY
        THINKING_ONLY -> NONE
        NONE -> null
    }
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

/** 改写类改走的免费无思考模型（官方免费、最大输出 16K、无思考模式）。 */
internal const val NO_THINKING_FREE_MODEL = "glm-4-flash-250414"

/** 无思考模型首字前失败时回退的免费思考型模型（带 thinking disabled 再试一次）。 */
internal const val THINKING_FREE_FALLBACK_MODEL = "glm-4.7-flash"

/** 无思考模型输出上限内钳制值：官方最大输出 16K，取 16000 在两种口径下都不越界。 */
internal const val NO_THINKING_MAX_OUTPUT_TOKENS = 16000

/** 模型名归一（纯函数）：已装机行可能带空格/大小写差异，判定与发送都用归一后形态。 */
internal fun normalizedModelId(modelId: String): String = modelId.trim().lowercase()

/**
 * 模型名前缀（纯函数）：网关转发常带 `zhipu/glm-…` 式前缀，
 * 前缀是网关路由的一部分，切换/回退模型时必须原样保留，
 * 只换末段模型名。无前缀返回空串。
 */
internal fun modelIdPrefix(modelId: String): String {
    val trimmed = modelId.trim()
    val slash = trimmed.lastIndexOf('/')
    return if (slash >= 0) trimmed.substring(0, slash + 1) else ""
}

/** 末段模型名（归一后）：判定一律看末段，前缀不参与（判定口径统一）。 */
internal fun modelIdBaseName(modelId: String): String =
    normalizedModelId(modelId).substringAfterLast('/')

/** 免费思考型模型（纯函数）：末段 glm-4.7-flash*／glm-4.5-flash*；付费型（plus/air 等）不降级。 */
internal fun isThinkingFreeModel(normalizedModelId: String): Boolean {
    val base = normalizedModelId.substringAfterLast('/')
    return base.startsWith("glm-4.7-flash") || base.startsWith("glm-4.5-flash")
}

/** 免费无思考模型（纯函数）：末段 glm-4-flash*（不含 glm-4.5-flash，后者是思考型）。 */
internal fun isNoThinkingFreeModel(normalizedModelId: String): Boolean =
    normalizedModelId.substringAfterLast('/').startsWith("glm-4-flash")

/**
 * 改写类请求实际发送的模型（纯函数）：关思考＋免费思考型一律
 * 改走无思考模型（真机实证免费档不认 thinking disabled，靠
 * 换模型构造性不再思考），保留原模型名前缀；已是无思考模型、
 * 付费型、场景回复（不关思考）一律不动（只 trim 已装机行的空格）。
 * 不按域名判定：网关转发同名模型同样切换（失败有回退兜底）。
 */
internal fun effectivePrimaryModelId(
    provider: AIProvider,
    modelId: String,
    options: AiRequestOptions,
): String =
    if (options.disableThinking &&
        isThinkingFreeModel(normalizedModelId(modelId))
    ) {
        modelIdPrefix(modelId) + NO_THINKING_FREE_MODEL
    } else {
        modelId.trim()
    }

/**
 * 首字前失败时的回退模型（纯函数），无回退返回 null：只对改写类
 * （关思考）＋免费模型（思考型/无思考型）成立，场景回复与付费型
 * 不回退，不按域名判定。主请求实际模型是无思考型则回退思考型
 * 免费模型（带 thinking disabled），反之回退无思考型——两边都是
 * 免费档，回退不改变计费口径；原模型名前缀保留。
 */
internal fun fallbackModelId(
    provider: AIProvider,
    modelId: String,
    options: AiRequestOptions,
): String? {
    if (!options.disableThinking) return null
    val normalized = normalizedModelId(modelId)
    if (!isThinkingFreeModel(normalized) && !isNoThinkingFreeModel(normalized)) return null
    val effective = normalizedModelId(effectivePrimaryModelId(provider, modelId, options))
    val target = if (isNoThinkingFreeModel(effective)) {
        THINKING_FREE_FALLBACK_MODEL
    } else {
        NO_THINKING_FREE_MODEL
    }
    return modelIdPrefix(modelId) + target
}

/** 拼 Chat Completions 请求：URL、Bearer 头、body JSON。 */
fun buildChatRequest(
    provider: AIProvider,
    modelId: String,
    messages: List<AiChatMessage>,
    options: AiRequestOptions = AiRequestOptions(),
): BuiltChatRequest = buildChatRequestInternal(provider, modelId, messages, options, null)

/**
 * [buildChatRequest] 的内部形态：[forcedModelId] 非空时直接用该
 * 模型（首字前失败回退另一免费模型时用），不再走主请求切换判定；
 * 参数剥离与封顶钳制按实际发送的模型照常生效。
 */
internal fun buildChatRequestInternal(
    provider: AIProvider,
    modelId: String,
    messages: List<AiChatMessage>,
    options: AiRequestOptions,
    forcedModelId: String?,
    thinkingParamMode: ThinkingParamMode = ThinkingParamMode.FULL,
): BuiltChatRequest {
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
    val custom = provider.customParametersJSON?.takeIf { it.isNotBlank() }?.let { raw ->
        runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    }
    val effectiveModelId = forcedModelId
        ?: effectivePrimaryModelId(provider, modelId, options)
    // 实际发送无思考模型时剥不兼容参数：思考类字段该模型不认，
    // presence/frequency penalty 该平台不认（custom 与 provider
    // 两路都剥，任一路残留都可能整请求 400）；max_tokens 钳到
    // 该模型输出上限内。关思考时 custom 残留的思考类字段一律
    // 剥掉（回退思考型时再由下方 thinking disabled 覆盖口径），
    // 场景回复不关思考、参数原样保留。
    val useNoThinkingFreeModel = options.disableThinking &&
        isNoThinkingFreeModel(normalizedModelId(effectiveModelId))
    // penalty 只在实际发送免费 GLM 模型时剥（该平台不认）；
    // 其余服务商/模型保留用户设的惩罚参数，不因关思考一并剥掉。
    val stripPenalty = options.disableThinking &&
        (useNoThinkingFreeModel ||
            isThinkingFreeModel(normalizedModelId(effectiveModelId)))
    val body = buildJsonObject {
        // customParametersJSON 先合入，再写死 model/messages/stream 等
        // 关键字段——自定义参数改不了这几个（防把 stream 关掉）。
        custom?.forEach { (k, v) ->
            val key = k.lowercase()
            if (options.disableThinking &&
                (key == "thinking" || key == "enable_thinking" ||
                    key == "chat_template_kwargs" || key == "thinking_budget" ||
                    key.startsWith("reasoning"))
            ) {
                return@forEach
            }
            if (stripPenalty && (key == "presence_penalty" || key == "frequency_penalty")) {
                return@forEach
            }
            if (useNoThinkingFreeModel && key == "max_tokens") return@forEach
            put(k, v)
        }
        put("model", effectiveModelId)
        putJsonArray("messages") {
            for (m in messages) {
                add(buildJsonObject { put("role", m.role); put("content", m.content) })
            }
        }
        put("stream", true)
        // 关思考：所有接入点一律发（档位见 ThinkingParamMode）；
        // 改走无思考模型时不发（该模型无思考模式、也不认该字段），
        // 回退思考型时照发。网关 400／422 由调用方降级重试。
        if (options.disableThinking && !useNoThinkingFreeModel) {
            when (thinkingParamMode) {
                ThinkingParamMode.FULL -> {
                    putJsonObject("thinking") { put("type", "disabled") }
                    put("enable_thinking", false)
                    putJsonObject("chat_template_kwargs") {
                        put("enable_thinking", false)
                    }
                }
                ThinkingParamMode.THINKING_ONLY ->
                    putJsonObject("thinking") { put("type", "disabled") }
                ThinkingParamMode.NONE -> Unit
            }
        }
        // 输出封顶：provider 设定与指令封顶取小者；都没设时保留
        // custom 的 max_tokens（非无思考路径已由 custom 合入），
        // 无思考路径把 custom 值一并纳入钳制后写回。
        val cappedTokens = listOfNotNull(
            provider.maxOutputTokens.takeIf { it > 0 },
            options.maxOutputTokens?.takeIf { it > 0 },
        ).minOrNull()
        if (useNoThinkingFreeModel) {
            val customTokens = runCatching {
                custom?.get("max_tokens")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            }.getOrNull()?.takeIf { it > 0 }
            (cappedTokens ?: customTokens)
                ?.let { put("max_tokens", it.coerceAtMost(NO_THINKING_MAX_OUTPUT_TOKENS)) }
        } else if (cappedTokens != null) {
            put("max_tokens", cappedTokens)
        }
        provider.temperature?.let { put("temperature", it) }
        if (!stripPenalty) {
            provider.presencePenalty?.let { put("presence_penalty", it) }
            provider.frequencyPenalty?.let { put("frequency_penalty", it) }
        }
    }
    return BuiltChatRequest(
        url = url,
        authorization = "Bearer ${provider.apiToken}",
        bodyJson = Json.encodeToString(JsonObject.serializer(), body),
    )
}

/**
 * SSE 行解析器（纯函数，可单测）：每次喂一行，返回事件列表（可空）。
 * 处理 `data: {...}`（choices[0].delta.reasoning_content →
 * Reasoning 字数、delta.content → Delta；同一 chunk 两者都有时
 * 先思考后正文）、`data: [DONE]` → Done；其余行忽略；
 * 解析失败的 chunk 跳过不中断流（服务端偶发脏行不应断掉整段回复）。
 */
class SseParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun feed(line: String): List<AiStreamEvent> {
        if (!line.startsWith("data:")) return emptyList()
        val data = line.removePrefix("data:").trimStart()
        if (data == "[DONE]") return listOf(AiStreamEvent.Done)
        if (data.isEmpty()) return emptyList()
        val element = runCatching { json.parseToJsonElement(data) as? JsonObject }
            .getOrNull() ?: return emptyList()
        val delta = element["choices"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("delta")?.jsonObject ?: return emptyList()
        val events = mutableListOf<AiStreamEvent>()
        delta["reasoning_content"]?.takeIf { it !is JsonNull }
            ?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotEmpty() }
            ?.let { events.add(AiStreamEvent.Reasoning(it.length)) }
        delta["content"]?.takeIf { it !is JsonNull }
            ?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotEmpty() }
            ?.let { events.add(AiStreamEvent.Delta(it)) }
        return events
    }
}

/** SSE 单行字节上限：一条 delta 的 JSON 远小于此，超限即停（防无换行长行无界读入）。 */
/** 关思考时正文前思考字数上限：超过即中止本轮（回退/报错）。 */
internal const val REASONING_ABORT_CHARS = 200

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
    /** 改写类首个正文 Delta 的时限（毫秒）：超时未出首字即回退另一免费模型，见 [runPhase]。 */
    internal val firstTokenTimeoutMs: Long = FIRST_TOKEN_TIMEOUT_MS,
) : AiChatClient {

    companion object {
        /** 全应用共用的 OkHttpClient：连接池唯一，各处 stream 共用。 */
        internal val sharedClient: OkHttpClient by lazy { OkHttpClient() }

        /**
         * 首包前重试：流式调用只在首个 Delta 发出前可重试（首包后
         * 响应流已消费、无法重放）。只重试三类：网络异常
         * （IOException，如连接失败）、服务端 5xx 与 429 限流
         * （免费档并发满时常见，退避后重试常能过）；其余 4xx
         * 不重试（客户端问题，重试无用）。最多 3 次尝试（1 次
         * 初试＋2 次重试）；退避见 [retryDelayMs]，用 delay，
         * 取消时直接抛 CancellationException，不吞取消。
         */
        internal const val MAX_STREAM_ATTEMPTS = 3
        internal const val RETRY_BASE_DELAY_MS = 500L

        /**
         * 改写类首字时限：免费档拥塞时排队可拖到分钟级且无首字，
         * readTimeout（默认 60 秒）＋429/5xx 重试叠加更久。18 秒
         * 未出首个正文 Delta 就放弃本模型、回退另一免费模型再试
         * 一次（回退同样受此限），总等待封顶在半分钟量级，不再
         * 让用户对着空白等分钟级。场景回复不设此限（保留思考，
         * 首字本就晚）。
         */
        internal const val FIRST_TOKEN_TIMEOUT_MS = 18_000L

        /** 首字看门狗共用调度器：单守护线程只做 cancel，全部请求共用不逐次建池。 */
        internal val watchdogExecutor: ScheduledThreadPoolExecutor by lazy {
            ScheduledThreadPoolExecutor(1) { r ->
                Thread(r, "ai-first-token-watchdog").apply { isDaemon = true }
            }.apply { removeOnCancelPolicy = true }
        }
    }

    /** 一轮请求（主请求或回退请求）的结局。 */
    private enum class PhaseOutcome { COMPLETED, FALLBACK, PARAM_FALLBACK, CANCELLED }

    override fun stream(
        provider: AIProvider,
        modelId: String,
        messages: List<AiChatMessage>,
        options: AiRequestOptions,
    ): Flow<AiStreamEvent> = flow {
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
        // 取消时关掉当前这次尝试的 call（重试/回退会换 call，故用
        // AtomicReference 始终指向最新一次；取消只关当前这次）。
        val currentCall = AtomicReference<okhttp3.Call?>()
        // onCancelling：阻塞在 execute/readLine 时协程取消不会先
        // 完成，须在取消开始时就关 Call 打断阻塞读。
        @OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
        currentCoroutineContext().job.invokeOnCompletion(
            onCancelling = true,
        ) { currentCall.get()?.cancel() }
        val fallback = fallbackModelId(provider, modelId, options)
        // 诊断包证据（脱敏：只域名与模型名）：下次思考异常可直接
        // 核实际配置与切换是否命中，不再靠猜。
        Timber.w(
            "ai request host=%s model=%s effective=%s disableThinking=%s fallback=%s",
            runCatching { java.net.URI(provider.baseURL.trim()).host }.getOrNull(),
            modelId, effectivePrimaryModelId(provider, modelId, options),
            options.disableThinking, fallback,
        )
        val hostLabel = runCatching { java.net.URI(provider.baseURL.trim()).host }
            .getOrNull()
        // 主请求：关思考参数全档位发；网关 400／422（严格校验
        // 不认等价参数）逐级降级重试，最终档失败才报错/回退模型。
        var thinkingParamMode = ThinkingParamMode.FULL
        var outcome: PhaseOutcome
        // 首字截止全程共享：参数降级的多轮共用同一个截止时刻，
        // 不再每轮重置 18 秒叠加等待；回退组另起一个共享截止。
        val primaryDeadlineNanos =
            System.nanoTime() + firstTokenTimeoutMs * 1_000_000L
        while (true) {
            val primary = buildChatRequestInternal(
                provider, modelId, messages, options, null, thinkingParamMode,
            )
            outcome = runPhase(
                client, primary, currentCall,
                fallbackAvailable = fallback != null,
                paramFallbackAvailable = options.disableThinking &&
                    !isNoThinkingFreeModel(
                        normalizedModelId(
                            effectivePrimaryModelId(provider, modelId, options),
                        ),
                    ) && thinkingParamMode.downgraded() != null,
                firstTokenDeadline = options.disableThinking,
                deadlineNanos = primaryDeadlineNanos,
                disableThinking = options.disableThinking,
                configLabel = "$hostLabel/$modelId",
            )
            if (outcome != PhaseOutcome.PARAM_FALLBACK) break
            thinkingParamMode = thinkingParamMode.downgraded() ?: break
            if (!currentCoroutineContext().isActive) break
        }
        if (outcome == PhaseOutcome.FALLBACK && fallback != null &&
            currentCoroutineContext().isActive
        ) {
            // 首字前失败回退另一免费模型再试一次：参数剥离/封顶/
            // 关思考参数按回退模型重新构造（全档位，400／422 同样
            // 逐级降级）；回退轮不再回退模型、同样受首字时限，
            // 失败即报错，不无限拖。
            var fallbackMode = ThinkingParamMode.FULL
            val fallbackDeadlineNanos =
                System.nanoTime() + firstTokenTimeoutMs * 1_000_000L
            while (true) {
                val fallbackBuilt = buildChatRequestInternal(
                    provider, modelId, messages, options, fallback, fallbackMode,
                )
                val fallbackOutcome = runPhase(
                    client, fallbackBuilt, currentCall,
                    fallbackAvailable = false,
                    paramFallbackAvailable = options.disableThinking &&
                        !isNoThinkingFreeModel(normalizedModelId(fallback)) &&
                        fallbackMode.downgraded() != null,
                    firstTokenDeadline = true,
                    deadlineNanos = fallbackDeadlineNanos,
                    disableThinking = options.disableThinking,
                    configLabel = "$hostLabel/$fallback",
                )
                if (fallbackOutcome != PhaseOutcome.PARAM_FALLBACK) break
                fallbackMode = fallbackMode.downgraded() ?: break
                if (!currentCoroutineContext().isActive) break
            }
        }
    }.flowOn(Dispatchers.IO)

    /**
     * 跑一轮流式请求（含首包前重试）：Delta/Reasoning/Done/Error
     * 直接 emit；只有首个正文 Delta 前的失败（首字超时、429/5xx
     * 重试耗尽、网络异常耗尽、400 参数/模型不兼容、空响应）且
     * [fallbackAvailable] 时返回 [PhaseOutcome.FALLBACK] 不 emit
     * 终端事件，由调用方换模型再试。已出首字、用户取消一律不
     * 回退。首字时限用看门狗线程到点 cancel 当前 call 打断阻塞
     * 读（协程 delay 打不断 OkHttp 阻塞 IO）；看门狗只在
     * [firstTokenDeadline] 时启用，首字到达后到点自动失效。
     */
    private suspend fun kotlinx.coroutines.flow.FlowCollector<AiStreamEvent>.runPhase(
        client: OkHttpClient,
        built: BuiltChatRequest,
        currentCall: AtomicReference<okhttp3.Call?>,
        fallbackAvailable: Boolean,
        paramFallbackAvailable: Boolean = false,
        firstTokenDeadline: Boolean,
        deadlineNanos: Long = 0L,
        disableThinking: Boolean = false,
        configLabel: String = "",
    ): PhaseOutcome {
        val request = Request.Builder()
            .url(built.url)
            .header("Content-Type", "application/json")
            .header("Authorization", built.authorization)
            .post(built.bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        val deltaSeen = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)
        // 本轮自己的 call 引用：看门狗只 cancel 本轮的 call，迟到
        // 触发也不会误伤回退轮/下一轮的新 call（currentCall 是跨轮的）。
        val phaseCall = AtomicReference<okhttp3.Call?>()
        // 单调时钟算剩余时限，系统时间跳变不影响首字判定。
        // 截止时刻由调用方共享传入（参数降级多轮共用）；未传时
        // 本轮自起一个。已过期则剩余为 0，看门狗立即触发。
        val effectiveDeadlineNanos = if (deadlineNanos != 0L) {
            deadlineNanos
        } else {
            System.nanoTime() + firstTokenTimeoutMs * 1_000_000L
        }
        fun remainingMs(): Long =
            if (firstTokenDeadline) {
                (effectiveDeadlineNanos - System.nanoTime()) / 1_000_000L
            } else {
                Long.MAX_VALUE
            }
        // 首字与超时的认领锁：看门狗线程与读流线程谁先认领谁
        // 生效，杜绝「已出首字又被 cancel」/「已超时又放行残流」竞态。
        val firstTokenLock = Any()
        val watchdog = if (firstTokenDeadline) {
            watchdogExecutor.schedule(
                {
                    val cancel = synchronized(firstTokenLock) {
                        if (!deltaSeen.get() && !timedOut.get()) {
                            timedOut.set(true)
                            true
                        } else {
                            false
                        }
                    }
                    if (cancel) phaseCall.get()?.cancel()
                },
                remainingMs().coerceAtLeast(0L), TimeUnit.MILLISECONDS,
            )
        } else {
            null
        }
        try {
            attemptLoop@ for (attempt in 1..MAX_STREAM_ATTEMPTS) {
                if (!currentCoroutineContext().isActive) return PhaseOutcome.CANCELLED
                if (timedOut.get() && !deltaSeen.get()) {
                    if (fallbackAvailable) return PhaseOutcome.FALLBACK
                    emit(AiStreamEvent.Error("请求超时，请重试", "network"))
                    return PhaseOutcome.COMPLETED
                }
                val call = client.newCall(request)
                phaseCall.set(call)
                currentCall.set(call)
                val response = try {
                    call.execute()
                } catch (e: IOException) {
                    if (!currentCoroutineContext().isActive) return PhaseOutcome.CANCELLED
                    val delayMs = RETRY_BASE_DELAY_MS shl (attempt - 1).coerceIn(0, 2)
                    if (!timedOut.get() && attempt < MAX_STREAM_ATTEMPTS &&
                        delayMs < remainingMs()
                    ) {
                        delay(minOf(delayMs, remainingMs().coerceAtLeast(0L)))
                        continue@attemptLoop
                    }
                    if (fallbackAvailable) return PhaseOutcome.FALLBACK
                    emit(
                        AiStreamEvent.Error(
                            if (timedOut.get()) "请求超时，请重试"
                            else e.message ?: "network error",
                            "network",
                        ),
                    )
                    return PhaseOutcome.COMPLETED
                }
                response.use { resp ->
                    if (!currentCoroutineContext().isActive) return PhaseOutcome.CANCELLED
                    if (timedOut.get() && !deltaSeen.get()) {
                        if (fallbackAvailable) return PhaseOutcome.FALLBACK
                        emit(AiStreamEvent.Error("请求超时，请重试", "network"))
                        return PhaseOutcome.COMPLETED
                    }
                    if (!resp.isSuccessful) {
                        // 5xx／429 才重试（服务端瞬时故障／限流），且
                        // 退避不能越过首字时限（越过就直接回退/报错，
                        // 不把等待拖过时限）；429 退避尊重 Retry-After。
                        val delayMs = retryDelayMs(
                            resp.code, attempt,
                            resp.header("Retry-After")?.toLongOrNull(),
                        )
                        if (isRetryableHttpCode(resp.code) &&
                            attempt < MAX_STREAM_ATTEMPTS &&
                            currentCoroutineContext().isActive &&
                            !timedOut.get() && delayMs < remainingMs()
                        ) {
                            delay(minOf(delayMs, remainingMs().coerceAtLeast(0L)))
                            continue@attemptLoop
                        }
                        // 首字前 400／422：多半严格校验不认关思考
                        // 等价参数，先降级参数档位重试（不报错死）；
                        // 无可降时 429/5xx 耗尽或 400 且可回退模型
                        // 则换另一免费模型（参数/模型不兼容可能过）。
                        if (paramFallbackAvailable && !deltaSeen.get() &&
                            (resp.code == 400 || resp.code == 422)
                        ) {
                            return PhaseOutcome.PARAM_FALLBACK
                        }
                        if (fallbackAvailable &&
                            (isRetryableHttpCode(resp.code) || resp.code == 400)
                        ) {
                            return PhaseOutcome.FALLBACK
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
                        return PhaseOutcome.COMPLETED
                    }
                    val parser = SseParser()
                    val source = resp.body?.source() ?: run {
                        if (fallbackAvailable && !deltaSeen.get()) {
                            return PhaseOutcome.FALLBACK
                        }
                        return PhaseOutcome.COMPLETED
                    }
                    // 行长与全流总量都有上限，超限停流报错，不无界读入。
                    var totalBytes = 0L
                    var reasoningChars = 0
                    val lineReader = BoundedSseLineReader(source, MAX_SSE_LINE_BYTES)
                    while (currentCoroutineContext().isActive) {
                        val (line, lineBytes) = try {
                            lineReader.readLine() ?: break
                        } catch (e: IOException) {
                            if (!currentCoroutineContext().isActive) {
                                return PhaseOutcome.CANCELLED
                            }
                            if (e.message == "SSE line too large") {
                                emit(AiStreamEvent.Error("", "response_too_large", com.jobeen.ime.R.string.ai_response_too_large))
                                return PhaseOutcome.COMPLETED
                            }
                            // 已出首字：流断只报错不回退（已发 Delta 无法重放）；
                            // 首字前流断/超时：可回退换模型。
                            if (!deltaSeen.get() && fallbackAvailable) {
                                return PhaseOutcome.FALLBACK
                            }
                            emit(
                                AiStreamEvent.Error(
                                    if (timedOut.get() && !deltaSeen.get()) "请求超时，请重试"
                                    else e.message ?: "network error",
                                    "network",
                                ),
                            )
                            return PhaseOutcome.COMPLETED
                        }
                        totalBytes += lineBytes
                        if (totalBytes > MAX_SSE_TOTAL_BYTES) {
                            emit(AiStreamEvent.Error("", "response_too_large", com.jobeen.ime.R.string.ai_response_too_large))
                            return PhaseOutcome.COMPLETED
                        }
                        for (event in parser.feed(line)) {
                            // 思考看门狗：关思考却在正文前收到大段思考
                            // （服务商忽略关思考/配置未命中切换），立即
                            // 中止本轮回退或明确报错指出配置，不再等
                            // 思考涨到千字、分钟级无正文。
                            if (disableThinking && !deltaSeen.get() &&
                                event is AiStreamEvent.Reasoning
                            ) {
                                reasoningChars += event.chars
                                if (reasoningChars > REASONING_ABORT_CHARS) {
                                    Timber.w(
                                        "ai reasoning despite disableThinking config=%s chars=%d",
                                        configLabel, reasoningChars,
                                    )
                                    if (fallbackAvailable) return PhaseOutcome.FALLBACK
                                    emit(AiStreamEvent.Error(
                                        "当前模型仍在思考（$configLabel），请在服务商设置里换无思考模型",
                                        "thinking_not_disabled",
                                    ))
                                    return PhaseOutcome.COMPLETED
                                }
                            }
                            if (!currentCoroutineContext().isActive) {
                                return PhaseOutcome.CANCELLED
                            }
                            // 首字时限已到且正文未出：迟到的事件丢弃，
                            // 回退/报错，不让超时轮的残流冒充成功。
                            // Delta 认领与看门狗同锁：认领成功后看门狗
                            // 不再 cancel，认领失败即已超时。
                            val deltaClaimed = if (event is AiStreamEvent.Delta) {
                                synchronized(firstTokenLock) {
                                    if (timedOut.get() && !deltaSeen.get()) {
                                        false
                                    } else {
                                        deltaSeen.set(true)
                                        true
                                    }
                                }
                            } else {
                                !(timedOut.get() && !deltaSeen.get())
                            }
                            if (!deltaClaimed) {
                                if (fallbackAvailable) return PhaseOutcome.FALLBACK
                                emit(AiStreamEvent.Error("请求超时，请重试", "network"))
                                return PhaseOutcome.COMPLETED
                            }
                            when (event) {
                                is AiStreamEvent.Delta -> emit(event)
                                is AiStreamEvent.Done -> {
                                    // 空响应（无正文就结束）：可回退换模型，
                                    // 否则按原口径 emit Done。
                                    if (!deltaSeen.get() && fallbackAvailable) {
                                        return PhaseOutcome.FALLBACK
                                    }
                                    emit(event)
                                    return PhaseOutcome.COMPLETED
                                }
                                else -> emit(event)
                            }
                        }
                    }
                    if (!currentCoroutineContext().isActive) return PhaseOutcome.CANCELLED
                    if (!deltaSeen.get() && fallbackAvailable) return PhaseOutcome.FALLBACK
                    if (timedOut.get() && !deltaSeen.get()) {
                        emit(AiStreamEvent.Error("请求超时，请重试", "network"))
                        return PhaseOutcome.COMPLETED
                    }
                    emit(AiStreamEvent.Done)
                    return PhaseOutcome.COMPLETED
                }
            }
            return PhaseOutcome.COMPLETED
        } finally {
            watchdog?.cancel(false)
        }
    }
}

/** HTTP 状态是否值得首包前重试（纯函数，可单测）：429 限流与 5xx。 */
internal fun isRetryableHttpCode(code: Int): Boolean = code == 429 || code >= 500

/**
 * 重试退避（纯函数，可单测）：5xx／网络类 500ms、1000ms 指数；
 * 429 退得更久（2s、4s，限流窗口通常以秒计，500ms 重试只会
 * 再撞限流），服务端给了 Retry-After 秒数时以它为准、钳在
 * 1–15 秒（防服务端给天文数字把等待拖死）。
 */
internal fun retryDelayMs(code: Int, attempt: Int, retryAfterSeconds: Long?): Long {
    if (code == 429) {
        retryAfterSeconds?.let { return it.coerceIn(1L, 15L) * 1000L }
        return 2000L shl (attempt - 1).coerceIn(0, 2)
    }
    return OkHttpAiChatClient.RETRY_BASE_DELAY_MS shl (attempt - 1).coerceIn(0, 2)
}

/**
 * 流式进度渲染节流：Delta 可能每几毫秒来一个，逐个整段重赋
 * TextView／重组 Compose 是纯浪费（人眼也看不过来）。首个
 * Delta 立即渲染（首字感知不打折），其后至多每 [intervalMs]
 * 渲染一次；流结束时调用方把全文再赋一次收尾，不丢尾巴。
 */
class ProgressRenderThrottle(private val intervalMs: Long = 50L) {
    private var lastRenderMs: Long = Long.MIN_VALUE

    fun shouldRender(nowMs: Long): Boolean {
        if (lastRenderMs == Long.MIN_VALUE || nowMs - lastRenderMs >= intervalMs) {
            lastRenderMs = nowMs
            return true
        }
        return false
    }
}

/**
 * 预连接目标（纯函数，可单测）：服务商 origin 的根地址。
 * 地址不合规（C-L-15）或没填 token（跑不了指令）时返回 null，
 * 不发无谓请求。预连接只建 TCP＋TLS、不带 token、不带任何
 * 内容——面板打开时先把连接热好，用户点运行＋确认的几秒里
 * 连接已在池中，正式请求省掉握手那一段。
 */
internal fun preconnectUrl(provider: AIProvider): String? {
    if (provider.apiToken.isBlank() || !isAllowedBaseUrl(provider.baseURL)) return null
    val uri = java.net.URI(provider.baseURL.trim())
    val host = uri.host.lowercase()
    val hostPart = if (':' in host && !host.startsWith("[")) "[$host]" else host
    val portPart = if (uri.port == -1) "" else ":${uri.port}"
    return "${uri.scheme.lowercase()}://$hostPart$portPart/"
}

/** 同一 origin 两次预连接的最小间隔：OkHttp 连接池保活约 5 分钟，4 分钟内不重复热。 */
internal const val PRECONNECT_TTL_MS = 4L * 60 * 1000

/** 是否该预连接（纯函数，可单测）：从未热过或已过 TTL。 */
internal fun shouldPreconnect(lastWarmedMs: Long?, nowMs: Long): Boolean =
    lastWarmedMs == null || nowMs - lastWarmedMs >= PRECONNECT_TTL_MS

/**
 * 命令面板预连接：面板打开时对指令将用的服务商 origin 发一个
 * 无鉴权 HEAD 把连接建进共享连接池。失败静默（正式请求自会
 * 报错），失败时清掉时间戳，下次开面板再试。同一 origin
 * TTL 内只热一次，防反复开关面板刷请求。
 */
object AiPreconnect {
    private val warmedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** 发起预连接返回 true；TTL 内已热／不该热返回 false。 */
    fun warm(provider: AIProvider, nowMs: Long = System.currentTimeMillis()): Boolean {
        val url = preconnectUrl(provider) ?: return false
        // 原子认领：并发 warm 同一 origin 只放行一个，不重复发 HEAD。
        var claimed = false
        warmedAt.compute(url) { _, prev ->
            if (shouldPreconnect(prev, nowMs)) {
                claimed = true
                nowMs
            } else {
                prev
            }
        }
        if (!claimed) return false
        val client = OkHttpAiChatClient.sharedClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val request = Request.Builder().url(url).head().build()
        client.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) {
                warmedAt.remove(url, nowMs)
            }

            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.close()
            }
        })
        return true
    }
}
