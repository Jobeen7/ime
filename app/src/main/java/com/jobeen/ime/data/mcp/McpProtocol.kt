// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import java.net.InetAddress
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * MCP（Model Context Protocol）协议层纯逻辑：JSON-RPC 2.0 分发、
 * 工具清单、鉴权与局域网判定。不碰 Android API，可 JVM 单测。
 *
 * 传输形态：Streamable HTTP，单端点 POST /mcp，一条请求一条
 * JSON 响应（不做 SSE 流、不做批量数组）。支持的方法：
 * initialize / ping / tools/list / tools/call，以及
 * notifications 通知（无 id，受理后无响应体）。
 */

/** 工具所需权限档：只读恒开，其余由 AI 页权限开关控制、默认关。 */
enum class McpPermission { READ, WRITE, USER_WORD_READ, USER_WORD_WRITE }

/** 一个 MCP 工具的静态定义（名称、说明、入参 schema、权限档）。 */
data class McpToolDef(
    val name: String,
    val description: String,
    val permission: McpPermission,
    val inputSchema: JsonObject,
)

private fun schema(
    properties: Map<String, JsonObject> = emptyMap(),
    required: List<String> = emptyList(),
): JsonObject = buildJsonObject {
    put("type", "object")
    putJsonObject("properties") {
        for ((key, value) in properties) put(key, value)
    }
    if (required.isNotEmpty()) {
        putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
    }
    put("additionalProperties", false)
}

private fun stringProp(description: String, enum: List<String>? = null): JsonObject =
    buildJsonObject {
        put("type", "string")
        put("description", description)
        if (enum != null) {
            putJsonArray("enum") { enum.forEach { add(JsonPrimitive(it)) } }
        }
    }

private fun intProp(description: String): JsonObject = buildJsonObject {
    put("type", "integer")
    put("description", description)
}

/**
 * 全部工具清单（单一注册表）：tools/list 原样下发，执行侧按
 * name 分发。剪贴板、军师记忆、密码框内容不在任何工具范围内。
 */
val MCP_TOOLS: List<McpToolDef> = listOf(
    McpToolDef(
        "get_status",
        "查 Jime 当前状态：版本、当前方案、皮肤、部署/同步是否在跑、引擎是否就绪",
        McpPermission.READ,
        schema(),
    ),
    McpToolDef(
        "get_version",
        "查 Jime 版本号、versionCode 与引擎版本",
        McpPermission.READ,
        schema(),
    ),
    McpToolDef(
        "list_schemas",
        "列出已启用的输入方案（id 与名称）及当前方案",
        McpPermission.READ,
        schema(),
    ),
    McpToolDef(
        "get_skin",
        "查当前键盘皮肤（家族、深浅模式、浅/深槽位主题 id）",
        McpPermission.READ,
        schema(),
    ),
    McpToolDef(
        "get_input_stats",
        "查输入统计汇总（今日与近 30 天字数、速度、准确率推断）",
        McpPermission.READ,
        schema(),
    ),
    McpToolDef(
        "set_skin",
        "切换键盘皮肤家族与深浅模式，与皮肤页点卡同一写入口",
        McpPermission.WRITE,
        schema(
            mapOf(
                "family" to stringProp(
                    "皮肤家族：default=默认，monet=莫奈色，claude=Claude",
                    listOf("default", "monet", "claude"),
                ),
                "color_mode" to stringProp(
                    "深浅模式：system=跟随系统，light=浅色，dark=深色；不传则不动",
                    listOf("system", "light", "dark"),
                ),
            ),
            required = listOf("family"),
        ),
    ),
    McpToolDef(
        "deploy",
        "触发一次部署（与主页部署按钮同一路径，异步执行，立即返回是否已启动）",
        McpPermission.WRITE,
        schema(),
    ),
    McpToolDef(
        "sync_user_words",
        "触发一次用户词同步（与主页同步按钮同一路径，异步执行，立即返回是否已启动）",
        McpPermission.WRITE,
        schema(),
    ),
    McpToolDef(
        "list_user_dicts",
        "列出用户词典名与当前方案默认词典",
        McpPermission.USER_WORD_READ,
        schema(),
    ),
    McpToolDef(
        "search_user_words",
        "在用户词典中按词或编码子串搜索（最多返回 limit 条，默认 50，上限 200）",
        McpPermission.USER_WORD_READ,
        schema(
            mapOf(
                "query" to stringProp("搜索子串，匹配词或编码"),
                "limit" to intProp("返回条数上限，默认 50，上限 200"),
                "dict" to stringProp("词典名，不传则用当前方案默认词典"),
            ),
            required = listOf("query"),
        ),
    ),
    McpToolDef(
        "add_user_word",
        "向用户词典添加一个词（词 + 编码），与造词页同一合并导入路径，立即生效",
        McpPermission.USER_WORD_WRITE,
        schema(
            mapOf(
                "word" to stringProp("要添加的词"),
                "code" to stringProp("编码（如拼音）"),
                "dict" to stringProp("词典名，不传则用当前方案默认词典"),
            ),
            required = listOf("word", "code"),
        ),
    ),
)

/** 工具执行结果：文本内容 + 是否错误（MCP isError 口径）。 */
data class McpToolResult(val text: String, val isError: Boolean = false)

/** 当前权限开关快照（执行侧每次调用现读，不缓存）。 */
data class McpPermissions(
    val write: Boolean,
    val userWordRead: Boolean,
    val userWordWrite: Boolean,
) {
    fun allows(permission: McpPermission): Boolean = when (permission) {
        McpPermission.READ -> true
        McpPermission.WRITE -> write
        McpPermission.USER_WORD_READ -> userWordRead
        McpPermission.USER_WORD_WRITE -> userWordWrite
    }
}

object McpProtocol {
    /** 本实现支持的协议版本（新到旧）；initialize 时协商。 */
    val SUPPORTED_VERSIONS = listOf("2025-06-18", "2025-03-26", "2024-11-05")

    const val SERVER_NAME = "Jime"

    /**
     * 处理一条 JSON-RPC 请求文本。
     *
     * @param execute 工具执行回调（name, arguments）→ 结果；权限判定
     *   已在本层按 [permissions] 做完，回调只管执行。
     * @return 响应 JSON 文本；通知（无 id）返回 null（HTTP 202 无体）。
     */
    suspend fun handle(
        body: String,
        serverVersion: String,
        permissions: McpPermissions,
        execute: suspend (String, JsonObject) -> McpToolResult,
    ): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
            ?: return errorResponse(JsonNull, -32700, "Parse error")
        if (root !is JsonObject) {
            return errorResponse(JsonNull, -32600, "Invalid Request: batch not supported")
        }
        val id = root["id"]
        val method = (root["method"] as? JsonPrimitive)?.contentOrNull
            ?: return if (id == null) null else errorResponse(id, -32600, "Invalid Request")
        if (id == null) {
            // 通知（含 notifications/initialized、notifications/cancelled）：受理无响应。
            return null
        }
        val params = root["params"] as? JsonObject ?: JsonObject(emptyMap())
        return when (method) {
            "initialize" -> resultResponse(id, initializeResult(params, serverVersion))
            "ping" -> resultResponse(id, JsonObject(emptyMap()))
            "tools/list" -> resultResponse(id, toolsListResult())
            "tools/call" -> toolsCall(id, params, permissions, execute)
            else -> errorResponse(id, -32601, "Method not found: $method")
        }
    }

    private fun initializeResult(params: JsonObject, serverVersion: String): JsonObject {
        val requested = (params["protocolVersion"] as? JsonPrimitive)?.contentOrNull
        val negotiated = if (requested in SUPPORTED_VERSIONS) {
            requested!!
        } else {
            SUPPORTED_VERSIONS.first()
        }
        return buildJsonObject {
            put("protocolVersion", negotiated)
            putJsonObject("capabilities") {
                putJsonObject("tools") { put("listChanged", false) }
            }
            putJsonObject("serverInfo") {
                put("name", SERVER_NAME)
                put("version", serverVersion)
            }
            put(
                "instructions",
                "Jime 输入法的 MCP 接口。只读工具恒可用；写操作与用户词工具" +
                    "需在 Jime 工具页「AI」中打开对应权限开关。",
            )
        }
    }

    private fun toolsListResult(): JsonObject = buildJsonObject {
        putJsonArray("tools") {
            for (tool in MCP_TOOLS) {
                add(
                    buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("inputSchema", tool.inputSchema)
                        putJsonObject("annotations") {
                            put("readOnlyHint", tool.permission == McpPermission.READ)
                        }
                    },
                )
            }
        }
    }

    private suspend fun toolsCall(
        id: JsonElement,
        params: JsonObject,
        permissions: McpPermissions,
        execute: suspend (String, JsonObject) -> McpToolResult,
    ): String {
        val name = (params["name"] as? JsonPrimitive)?.contentOrNull
            ?: return errorResponse(id, -32602, "Invalid params: name required")
        val tool = MCP_TOOLS.firstOrNull { it.name == name }
            ?: return errorResponse(id, -32602, "Unknown tool: $name")
        val arguments = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
        if (!permissions.allows(tool.permission)) {
            return resultResponse(
                id,
                toolResultJson(
                    McpToolResult(
                        "权限未开启：请在 Jime 工具页「AI」中打开对应权限开关后重试",
                        isError = true,
                    ),
                ),
            )
        }
        val result = runCatching { execute(name, arguments) }
            .getOrElse { e ->
                // 工具内部异常按 MCP 口径回 isError，不泄露堆栈与内部细节。
                McpToolResult("执行失败：${e.message ?: e.javaClass.simpleName}", isError = true)
            }
        return resultResponse(id, toolResultJson(result))
    }

    private fun toolResultJson(result: McpToolResult): JsonObject = buildJsonObject {
        putJsonArray("content") {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", result.text)
                },
            )
        }
        put("isError", result.isError)
    }

    private fun resultResponse(id: JsonElement, result: JsonObject): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }.toString()

    private fun errorResponse(id: JsonElement, code: Int, message: String): String =
        buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            putJsonObject("error") {
                put("code", code)
                put("message", message)
            }
        }.toString()
}

/** 鉴权与网络边界纯判定（可单测）。 */
object McpAuth {
    /**
     * Authorization 头是否携带正确 Bearer Key。常量时间比较；
     * 期望 Key 为空（未生成/解密失败）时恒拒绝，绝不放行空 Key。
     */
    fun isAuthorized(authorizationHeader: String?, expectedKey: String): Boolean {
        if (expectedKey.isEmpty()) return false
        val header = authorizationHeader?.trim() ?: return false
        if (!header.startsWith("Bearer ", ignoreCase = true)) return false
        val presented = header.substring(7).trim()
        if (presented.isEmpty()) return false
        return MessageDigest.isEqual(
            presented.toByteArray(Charsets.UTF_8),
            expectedKey.toByteArray(Charsets.UTF_8),
        )
    }

    /**
     * 来源地址是否在局域网内：回环、私有网段（RFC1918）、
     * 链路本地、IPv6 唯一本地（fc00::/7）。公网来源恒拒绝——
     * 服务器只服务局域网，端口被映射到公网也不应答。
     */
    fun isLanAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress
        ) {
            return true
        }
        val bytes = address.address
        // IPv6 唯一本地 fc00::/7（isSiteLocalAddress 只覆盖已废弃的 fec0::/10）
        return bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC
    }

    /**
     * 地址是否在 Tailscale 网段：IPv4 100.64.0.0/10（CGNAT 段，
     * isSiteLocalAddress 不覆盖）、IPv6 fd7a:115c:a1e0::/48。
     */
    fun isTailnetAddress(address: InetAddress): Boolean {
        val bytes = address.address
        if (bytes.size == 4) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            return first == 100 && second in 64..127
        }
        if (bytes.size == 16) {
            val prefix = intArrayOf(0xFD, 0x7A, 0x11, 0x5C, 0xA1, 0xE0)
            return prefix.indices.all { (bytes[it].toInt() and 0xFF) == prefix[it] }
        }
        return false
    }

    /** Host 头是否指向本机/局域网（防 DNS rebinding：浏览器里
     * 的恶意页面把域名解析到手机 IP 时 Host 是域名，直接拒绝）。
     * 接受 localhost 与 IP 字面量（且为局域网地址）。
     */
    fun isLanHost(hostHeader: String?): Boolean {
        val raw = hostHeader?.trim()?.lowercase() ?: return false
        // IPv6 字面量带方括号与端口：[fd00::1]:8765，先剥括号再取内芯，
        // 不能直接 substringBefore(':')（会截成 "[fd00"）。
        val host = if (raw.startsWith("[")) {
            raw.substringAfter('[').substringBefore(']')
        } else {
            raw.substringBefore(':')
        }
        if (host == "localhost") return true
        // 只接受 IP 字面量：含字母且非十六进制冒号形态的一律是域名
        val isIpv4 = host.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
        val isIpv6 = host.contains(':') && host.all { it in "0123456789abcdef:." }
        if (!isIpv4 && !isIpv6) return false
        val address = runCatching { InetAddress.getByName(host) }.getOrNull()
            ?: return false
        return isLanAddress(address)
    }
}

/** 从 arguments 取字符串参数（缺失/类型不符返回 null）。 */
internal fun JsonObject.stringArg(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

/** 从 arguments 取整数参数（缺失/类型不符返回 null）。 */
internal fun JsonObject.intArg(key: String): Int? =
    (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()

/** 工具结果文本的 JSON 构造小工具（执行侧回结构化文本用）。 */
internal fun jsonText(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
    buildJsonObject(block).toString()

