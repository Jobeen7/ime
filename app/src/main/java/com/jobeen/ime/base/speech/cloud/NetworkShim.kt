package com.jobeen.ime.base.speech.cloud

import okhttp3.Call
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * 网络传输抽象：生产用 OkHttp，单测用内存假实现。
 * 传输层只负责发收，不做任何授权判定（判定全在 [NetworkShim]）。
 */
interface NetworkTransport {
    fun httpPost(url: String, headers: Map<String, String>, body: ByteArray): HttpResponse
    fun websocket(url: String, headers: Map<String, String>, listener: WsListener): WsHandle

    interface WsListener {
        /**
         * 入站消息：二进制以 [okio.ByteString] 投递，宿主不得再转
         * [ByteArray] 做第二份整帧复制。超限消息由传输层在帧头
         * 阶段断开（载荷不进内存，见 [StreamingWssClient]），宿主
         * 层上限复核仍保留（假传输与防御纵深）。
         */
        fun onMessage(text: String?, bytes: okio.ByteString?)
        fun onClosed()
        fun onFailure()
    }

    interface WsHandle {
        fun send(text: String): Boolean
        fun sendBytes(bytes: ByteArray): Boolean
        fun close()
    }
}

data class HttpResponse(val status: Int, val body: ByteArray)

/** 网络失败（原因码，不含请求体、响应体与任何秘密）。 */
class NetworkException(val reason: String) : RuntimeException()

/**
 * 可取消的传输：实现者须保证从任意线程调 [cancelInflight] 能立即
 * 中断在途 HTTP 调用（关闭 socket），使等待线程以失败返回。
 * 不实现者（内存假传输）取消即空操作（调用方以 as? 取，绝不强转）。
 */
interface CancellableTransport {
    fun cancelInflight()
}

class OkHttpNetworkTransport(
    private val client: OkHttpClient = defaultClient(),
    private val maxResponseBytes: Long = NetworkShim.MAX_RESPONSE_BODY.toLong(),
) : NetworkTransport, CancellableTransport {

    /** 在途 HTTP 调用（供 kill／stop 从调用线程取消，Call.cancel 线程安全）。 */
    private val inFlightCalls = Collections.synchronizedSet(mutableSetOf<Call>())

    override fun httpPost(url: String, headers: Map<String, String>, body: ByteArray): HttpResponse {
        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody(null))
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
        val call = client.newCall(request)
        inFlightCalls.add(call)
        try {
            call.execute().use { response ->
                val responseBody = response.body
                    ?: return HttpResponse(response.code, ByteArray(0))
                // 流式读、逐块计数：超限立即抛弃，不先把整包读进内存。
                // 垫片层的上限检查仍保留（假传输与防御纵深），此处是第一道。
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                responseBody.byteStream().use { stream ->
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxResponseBytes) {
                            throw NetworkException("response_too_large")
                        }
                        out.write(buffer, 0, read)
                    }
                }
                return HttpResponse(response.code, out.toByteArray())
            }
        } finally {
            inFlightCalls.remove(call)
        }
    }

    override fun cancelInflight() {
        val snapshot: List<Call> = synchronized(inFlightCalls) { inFlightCalls.toList() }
        snapshot.forEach { call -> runCatching { call.cancel() } }
    }

    override fun websocket(
        url: String,
        headers: Map<String, String>,
        listener: NetworkTransport.WsListener,
    ): NetworkTransport.WsHandle =
        // WebSocket 不走 OkHttp：其公共 API 无入站帧上限、整帧物化
        // 后才回调。改流式限长客户端，帧头超限即断、载荷不进内存
        // （见 StreamingWssClient）。HTTP 仍走 OkHttp（流式读体）。
        StreamingWssClient().connect(url, headers, listener)

    companion object {
        /**
         * 默认客户端：无 CookieJar（绝不持久化 Cookie）、无缓存、
         * 不跟随重定向（目标未经声明主机白名单校验，跟随即把代附
         * 密钥与请求体送去未声明主机／降级 http／私网地址，
         * F-6858d7bf09；3xx 原样返回，垫片按非 2xx 拒绝）、
         * 连接 15s／读取 30s（与导入 URL 限时同口径）、连接时 SSRF
         * 守卫（见 [SsrfGuardDns]；WebSocket 路在流式客户端内
         * 同样经 SsrfGuardDns 解析，两路同受守卫）。
         */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(false)
            .followSslRedirects(false)
            .dns(SsrfGuardDns())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * 连接时 SSRF 守卫：OkHttp 在建立连接时调 [Dns.lookup]，校验发生在
 * 连接前、解析结果直接用于连接，堵住“先验主机名、后解析 IP”的
 * DNS 重绑定时间差（垫片的白名单只验主机名字符串，见 [NetworkShim]）。
 *
 * 规则：过滤掉解析结果里的私网／回环／链路本地地址，滤完没有
 * 就拒（抛 UnknownHostException，调用方按网络失败处理）。公网
 * 地址原样放行，混合解析只留公网部分。私网 IP 字面量不例外：
 * 声明主机必须是域名（PluginContract 拒 IP 字面量），私网字面量
 * 只可能来自未声明路径（F-6858d7bf09）。HTTP 经 OkHttp 的
 * Dns 口、WebSocket 经流式客户端直调本类，两路同受守卫。
 */
class SsrfGuardDns(
    private val delegate: Dns = Dns.SYSTEM,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        val public = addresses.filterNot { isPrivateOrReservedAddress(it) }
        if (public.isEmpty()) {
            Timber.w("cloudVoice ssrf blocked host=%s", hostname)
            throw UnknownHostException("private_address_blocked: $hostname")
        }
        return public
    }
}

/** 解析出的地址是否属于私网／回环／链路本地／保留段（应被过滤）。 */
internal fun isPrivateOrReservedAddress(address: InetAddress): Boolean {
    val bytes = address.address
    if (bytes.size == 4) {
        return isPrivateIpv4(
            bytes[0].toInt() and 0xFF,
            bytes[1].toInt() and 0xFF,
            bytes[2].toInt() and 0xFF,
            bytes[3].toInt() and 0xFF,
        )
    }
    if (bytes.size == 16) {
        // IPv4 映射的 IPv6（::ffff:a.b.c.d）：按内嵌 IPv4 判定。
        if (bytes.slice(0..9).all { it == 0.toByte() } &&
            bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
        ) {
            return isPrivateIpv4(
                bytes[12].toInt() and 0xFF,
                bytes[13].toInt() and 0xFF,
                bytes[14].toInt() and 0xFF,
                bytes[15].toInt() and 0xFF,
            )
        }
        if (address.isLoopbackAddress || address.isLinkLocalAddress) return true
        if (address.isMulticastAddress) return true // ff00::/8
        val u = IntArray(16) { bytes[it].toInt() and 0xFF }
        if (u[0] == 0xFC || u[0] == 0xFD) return true // fc00::/7 唯一本地
        if (u[0] == 0xFE && (u[1] and 0xC0) == 0xC0) return true // fec0::/10 站本地（已弃用）
        if (bytes.all { it == 0.toByte() }) return true // :: 未指定
        if (u[0] == 0x01 && u[1] == 0 && u[2] == 0 && u[3] == 0) return true // 100::/64 丢弃
        if (u[0] == 0x20 && u[1] == 0x01 && u[2] == 0x0D && u[3] == 0xB8) return true // 2001:db8::/32 文档
        if (u[0] == 0x20 && u[1] == 0x01 && u[2] == 0x00 && (u[3] and 0xF0) == 0x10) return true // 2001:10::/28 ORCHID（弃用）
        if (u[0] == 0x20 && u[1] == 0x01 && u[2] == 0x00 && (u[3] and 0xF0) == 0x20) return true // 2001:20::/28 ORCHIDv2
        if (u[0] == 0x20 && u[1] == 0x01 && u[2] == 0x00 && u[3] == 0x02) return true // 2001:2::/48 基准测试
        // NAT64 64:ff9b::/96 与 64:ff9b:1::/48：按内嵌 IPv4 判定
        if (u[0] == 0x00 && u[1] == 0x64 && u[2] == 0xFF && u[3] == 0x9B) {
            return isPrivateIpv4(u[12], u[13], u[14], u[15])
        }
        // 6to4 2002::/16：内嵌 IPv4 在第 2-5 字节
        if (u[0] == 0x20 && u[1] == 0x02) return isPrivateIpv4(u[2], u[3], u[4], u[5])
        // Teredo 2001::/32：内嵌服务器 IPv4 在第 4-7 字节
        if (u[0] == 0x20 && u[1] == 0x01 && u[2] == 0 && u[3] == 0) {
            return isPrivateIpv4(u[4], u[5], u[6], u[7])
        }
        return address.isSiteLocalAddress // 兜底（含实现相关的站本地判定）
    }
    return false
}

/** IPv4 非全球单播段（IANA 特殊用途表，.52 审查补全）。 */
internal fun isPrivateIpv4(a: Int, b: Int, c: Int, d: Int): Boolean {
    return a == 10 || // 私网
        (a == 172 && b in 16..31) ||
        (a == 192 && b == 168) ||
        a == 127 || // 回环
        (a == 169 && b == 254) || // 链路本地
        a == 0 || // 本网络
        (a == 100 && b in 64..127) || // 100.64/10 共享地址（CGNAT）
        (a == 192 && b == 0 && c == 0) || // 192.0.0.0/24 协议分配
        (a == 192 && b == 0 && c == 2) || // TEST-NET-1
        (a == 198 && b == 51 && c == 100) || // TEST-NET-2
        (a == 203 && b == 0 && c == 113) || // TEST-NET-3
        (a == 198 && b in 18..19) || // 198.18/15 基准测试
        (a == 192 && b == 88 && c == 99) || // 6to4 中继（弃用）
        a in 224..255 // 组播＋保留（含广播）
}

/**
 * 宿主侧网络垫片：脚本不见原始 socket，一切请求必经此口。
 *
 * 校验（任一项不过即拒，绝不发请求）：
 * - scheme 只认 https（POST）／wss（WebSocket）；
 * - URL 不得带 userinfo，不得带非默认端口；
 * - host 必须在插件 hosts 表内精确命中（无通配、无隐含子域）；
 * - 脚本自带头剥离禁转头（含 Authorization、Cookie——凭证只走声明代附）；
 * - 声明代附头由宿主用密钥组装，缺密钥即拒；
 * - 请求体 ≤1MB、响应体 ≤5MB、单条 WS 发送 ≤256KB。
 */
class NetworkShim(
    private val allowedHosts: Set<String>,
    private val authHeaders: List<AuthHeaderDecl>,
    private val secretResolver: (field: String) -> String?,
    private val transport: NetworkTransport,
) {
    /** 脚本自带头禁转表（小写比对）。 */
    private val forbiddenHeaders = setOf(
        "host", "content-length", "content-type", "connection",
        "transfer-encoding", "proxy-authorization", "upgrade",
        "cookie", "set-cookie", "authorization",
    )

    private val contentTypeRegex =
        Regex("^[A-Za-z0-9!#\$&^_.+-]+/[A-Za-z0-9!#\$&^_.+-]+$")

    fun httpPost(
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
        contentType: String?,
    ): HttpResponse {
        val checked = checkUrl(url, "https")
        if (body.size > MAX_REQUEST_BODY) throw NetworkException("body_too_large")
        val clean = stripForbidden(headers)
        val withAuth = clean + resolveAuth()
        val finalHeaders = if (contentType != null) {
            if (!contentTypeRegex.matches(contentType)) throw NetworkException("bad_content_type")
            withAuth + ("Content-Type" to contentType)
        } else {
            withAuth
        }
        val response = transport.httpPost(checked, finalHeaders, body)
        if (response.status !in 200..299) throw NetworkException("http_status")
        if (response.body.size > MAX_RESPONSE_BODY) throw NetworkException("response_too_large")
        return response
    }

    fun websocket(
        url: String,
        headers: Map<String, String>,
        listener: NetworkTransport.WsListener,
    ): NetworkTransport.WsHandle {
        val checked = checkUrl(url, "wss")
        val clean = stripForbidden(headers)
        val withAuth = clean + resolveAuth()
        return transport.websocket(checked, withAuth, listener)
    }

    fun wsSend(handle: NetworkTransport.WsHandle, text: String): Boolean {
        if (text.toByteArray(Charsets.UTF_8).size > MAX_WS_MESSAGE) return false
        return handle.send(text)
    }

    fun wsSendBytes(handle: NetworkTransport.WsHandle, bytes: ByteArray): Boolean {
        if (bytes.size > MAX_WS_MESSAGE) return false
        return handle.sendBytes(bytes)
    }

    private fun checkUrl(url: String, scheme: String): String {
        // 注意：OkHttp 的 HttpUrl 只认 http/https，wss 解析返 null，
        // 此处若沿用它则所有 WebSocket 插件永远连不上（本轮单测捕获）。
        // 改用 java.net.URI 校验，规则不变：方案精确匹配、禁 userinfo、
        // 禁非默认端口、域名精确匹配（小写比对）。
        val parsed = runCatching { java.net.URI(url) }.getOrNull()
            ?: throw NetworkException("bad_url")
        val actualScheme = parsed.scheme?.lowercase()
            ?: throw NetworkException("bad_url")
        if (actualScheme != scheme) throw NetworkException("bad_scheme")
        if (parsed.userInfo != null) throw NetworkException("userinfo_rejected")
        val host = parsed.host?.lowercase()
            ?: throw NetworkException("bad_url")
        val defaultPort = if (scheme == "http") 80 else 443
        val port = if (parsed.port == -1) defaultPort else parsed.port
        if (port != defaultPort) throw NetworkException("port_rejected")
        if (host !in allowedHosts) throw NetworkException("host_not_allowed")
        return url
    }

    private fun stripForbidden(headers: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((k, v) in headers) {
            if (k.lowercase() in forbiddenHeaders) continue
            if (v.length > MAX_HEADER_VALUE) continue
            out[k] = v
        }
        return out
    }

    private fun resolveAuth(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (decl in authHeaders) {
            val secret = secretResolver(decl.field)
                ?: throw NetworkException("secret_missing")
            out[decl.header] = decl.prefix + secret
        }
        return out
    }

    companion object {
        const val MAX_REQUEST_BODY = 1024 * 1024
        const val MAX_RESPONSE_BODY = 5 * 1024 * 1024
        const val MAX_WS_MESSAGE = 256 * 1024

        /**
         * Base64 解码前预检（.52 审查）：按非空白字符数估解码后
         * 字节上限，超限在分配字节数组前拒绝。估算是上界（padding
         * 只会更小），不会误拒限内输入；解码后仍由调用方复核。
         */
        fun base64DecodedWithinLimit(encoded: String, limitBytes: Int): Boolean {
            var chars = 0L
            for (ch in encoded) if (!ch.isWhitespace()) chars++
            return chars / 4 * 3 + 3 <= limitBytes
        }
        const val MAX_HEADER_VALUE = 4096
    }
}
