// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.content.Context
import androidx.core.content.edit
import java.util.Calendar
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** 访问来源：局域网直连 / Tailscale 内嵌节点转发 / 本机回环。 */
enum class McpSource { LAN, TAILSCALE, LOOPBACK }

/** 一条访问记录（只记时刻、工具、成败、来源与来源 IP，不记参数与 Key）。 */
data class McpAccessEvent(
    val atMs: Long,
    val tool: String?,
    val success: Boolean,
    val source: McpSource,
    val remoteIp: String,
)

/** 常用指令一条（工具名、Read/Write 标、次数）。 */
data class McpTopTool(val name: String, val write: Boolean, val count: Int)

/** 访问记录按来源 IP 聚合一条。 */
data class McpAccessRecord(
    val remoteIp: String,
    val source: McpSource,
    val count: Int,
    val firstAtMs: Long,
    val lastAtMs: Long,
)

/** 统计详情聚合（今日口径，照参考访问统计页）。 */
data class McpStatsDetail(
    val todayCalls: Int,
    val todaySuccessRate: Double?,
    val hourly: List<Int>,
    val topTools: List<McpTopTool>,
    val records: List<McpAccessRecord>,
)

/**
 * 访问事件存取与聚合。事件以 JSON 数组存 mcp_server 偏好，
 * 上限 [MAX_EVENTS] 条滚动淘汰；聚合为纯函数可单测。
 */
object McpStatsStore {
    const val MAX_EVENTS = 500
    private const val KEY_EVENTS = "stat_events"

    @Synchronized
    fun record(context: Context, event: McpAccessEvent) {
        val events = (load(context) + event).takeLast(MAX_EVENTS)
        save(context, events)
    }

    fun load(context: Context): List<McpAccessEvent> {
        val raw = context.getSharedPreferences(McpPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_EVENTS, null) ?: return emptyList()
        return decode(raw)
    }

    @Synchronized
    fun clear(context: Context) {
        context.getSharedPreferences(McpPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit { remove(KEY_EVENTS) }
    }

    private fun save(context: Context, events: List<McpAccessEvent>) {
        context.getSharedPreferences(McpPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_EVENTS, encode(events)) }
    }

    internal fun encode(events: List<McpAccessEvent>): String =
        buildJsonArray {
            for (e in events) {
                add(
                    buildJsonObject {
                        put("t", e.atMs)
                        e.tool?.let { put("tool", it) }
                        put("ok", e.success)
                        put("src", e.source.name)
                        put("ip", e.remoteIp)
                    },
                )
            }
        }.toString()

    internal fun decode(raw: String): List<McpAccessEvent> {
        val array = runCatching { Json.parseToJsonElement(raw) }.getOrNull()
            as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val at = (obj["t"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            McpAccessEvent(
                atMs = at,
                tool = (obj["tool"] as? JsonPrimitive)?.contentOrNull,
                success = (obj["ok"] as? JsonPrimitive)?.booleanOrNull ?: false,
                source = runCatching {
                    McpSource.valueOf(
                        (obj["src"] as? JsonPrimitive)?.contentOrNull ?: "",
                    )
                }.getOrDefault(McpSource.LAN),
                remoteIp = (obj["ip"] as? JsonPrimitive)?.contentOrNull ?: "",
            )
        }
    }

    /**
     * 聚合统计详情。今日＝[nowMs] 所在自然日；时段图 24 桶；
     * 常用指令取工具调用 TOP 10（Read/Write 按工具权限档）；
     * 访问记录按 (IP, 来源) 聚合、最近在前。
     */
    fun aggregate(
        events: List<McpAccessEvent>,
        nowMs: Long = System.currentTimeMillis(),
    ): McpStatsDetail {
        val dayStart = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val today = events.filter { it.atMs >= dayStart }
        val hourly = MutableList(24) { 0 }
        for (e in today) {
            val hour = Calendar.getInstance().apply { timeInMillis = e.atMs }
                .get(Calendar.HOUR_OF_DAY)
            hourly[hour]++
        }
        val writeTools = MCP_TOOLS
            .filter { it.permission != McpPermission.READ }
            .map { it.name }
            .toSet()
        val topTools = events.mapNotNull { it.tool }
            .groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key })
            .take(10)
            .map { McpTopTool(it.key, it.key in writeTools, it.value) }
        val records = events.groupBy { it.remoteIp to it.source }
            .map { (key, list) ->
                McpAccessRecord(
                    remoteIp = key.first,
                    source = key.second,
                    count = list.size,
                    firstAtMs = list.minOf { it.atMs },
                    lastAtMs = list.maxOf { it.atMs },
                )
            }
            .sortedByDescending { it.lastAtMs }
        return McpStatsDetail(
            todayCalls = today.size,
            todaySuccessRate = if (today.isEmpty()) {
                null
            } else {
                today.count { it.success }.toDouble() / today.size
            },
            hourly = hourly,
            topTools = topTools,
            records = records,
        )
    }
}

/** 配置脱敏：响应文本中隐藏密钥类内容（照参考配置脱敏口径）。 */
object McpRedact {
    private val patterns = listOf(
        // Bearer token
        Regex("""(?i)(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}""") to "$1••••",
        // Tailscale auth key
        Regex("""tskey-[A-Za-z0-9\-]+""") to "tskey-••••",
        // 64 位十六进制（授权 Key 形态）
        Regex("""\b[0-9a-fA-F]{64}\b""") to "••••",
        // JSON 里的 password/secret/token 字段值
        Regex("""(?i)("(?:password|secret|token|auth_?key)"\s*:\s*")[^"]*(")""")
            to "$1••••$2",
    )

    fun apply(text: String): String =
        patterns.fold(text) { acc, (regex, replacement) ->
            regex.replace(acc, replacement)
        }
}
