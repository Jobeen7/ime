// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.jobeen.ime.base.util.SecretStore
import java.security.SecureRandom

/**
 * AI 接口（MCP 服务器）的设置与访问统计，存偏好文件 `mcp_server`。
 *
 * 安全口径：
 * - 默认关闭；权限开关（写操作／用户词读取／用户词添加）默认全关；
 * - 授权 Key 随机生成，落盘为 [SecretStore]（Keystore AES-GCM）
 *   密文，明文只在 AI 页展示与鉴权比对时出现；
 * - 本偏好文件整表不进备份（BackupManager 采集侧跳过、还原侧
 *   设备本地表跳过），Key 不进日志与诊断导出；
 * - 重置应用设置时随白名单清空（AppReset），Key 随之作废。
 */
object McpPrefs {
    const val PREFS_NAME = "mcp_server"

    /** 默认监听端口（AI 页可改，范围见 [MIN_PORT]..[MAX_PORT]）。 */
    const val DEFAULT_PORT = 8765
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535
    const val DEFAULT_HOSTNAME = "jime-android"

    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAN_ENABLED = "lan_enabled"
    private const val KEY_TAILSCALE_ENABLED = "tailscale_enabled"
    private const val KEY_PORT = "port"
    private const val KEY_HOSTNAME = "tailscale_hostname"
    private const val KEY_AUTH_KEY = "tailscale_auth_key"
    private const val KEY_NOTIFY_CONFIG_CHANGE = "notify_config_change"
    private const val KEY_READ_LIMIT_MB = "read_limit_mb"
    private const val KEY_REDACT = "redact_config"
    private const val KEY_ALLOW_WRITE = "allow_write"
    private const val KEY_ALLOW_USER_WORD_READ = "allow_user_word_read"
    private const val KEY_ALLOW_USER_WORD_WRITE = "allow_user_word_write"
    private const val KEY_SECRET = "secret_key"
    private const val KEY_TOTAL_REQUESTS = "stat_total_requests"
    private const val KEY_TOOL_CALLS = "stat_tool_calls"
    private const val KEY_AUTH_FAILURES = "stat_auth_failures"
    private const val KEY_LAST_ACCESS_AT = "stat_last_access_at"
    private const val KEY_LAST_TOOL = "stat_last_tool"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_ENABLED, enabled) }
    }

    /**
     * 允许局域网访问（与总开关独立，照参考形态）。
     * 升级迁移：旧版启用即开局域网，故无此键且总开关开着时视为开；
     * 全新安装总开关关着时视为关，首次启用须用户自己打开。
     */
    fun isLanEnabled(context: Context): Boolean {
        val p = prefs(context)
        return if (p.contains(KEY_LAN_ENABLED)) {
            p.getBoolean(KEY_LAN_ENABLED, false)
        } else {
            isEnabled(context)
        }
    }

    fun setLanEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_LAN_ENABLED, enabled) }
    }

    /** Tailscale HTTPS 接入（内嵌 tsnet 节点，默认关）。 */
    fun isTailscaleEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TAILSCALE_ENABLED, false)

    fun setTailscaleEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_TAILSCALE_ENABLED, enabled) }
    }

    fun port(context: Context): Int =
        prefs(context).getInt(KEY_PORT, DEFAULT_PORT).coerceIn(MIN_PORT, MAX_PORT)

    /** 端口合法性（1024 以下为系统保留端口，非 root 绑不了）。 */
    fun isValidPort(port: Int): Boolean = port in MIN_PORT..MAX_PORT

    fun setPort(context: Context, port: Int): Boolean {
        if (!isValidPort(port)) return false
        prefs(context).edit { putInt(KEY_PORT, port) }
        return true
    }

    /** Tailscale 节点名（MagicDNS 主机名，默认 jime-android）。 */
    fun hostname(context: Context): String =
        prefs(context).getString(KEY_HOSTNAME, DEFAULT_HOSTNAME)
            ?.takeIf { isValidHostname(it) } ?: DEFAULT_HOSTNAME

    fun isValidHostname(hostname: String): Boolean =
        hostname.matches(Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?"))

    fun setHostname(context: Context, hostname: String): Boolean {
        val normalized = hostname.trim().lowercase()
        if (!isValidHostname(normalized)) return false
        prefs(context).edit { putString(KEY_HOSTNAME, normalized) }
        return true
    }

    /** Tailscale auth key 明文（加密落盘；未填返回空串）。 */
    fun tailscaleAuthKey(context: Context): String {
        val stored = prefs(context).getString(KEY_AUTH_KEY, null) ?: return ""
        return SecretStore.decrypt(stored).orEmpty()
    }

    fun hasTailscaleAuthKey(context: Context): Boolean =
        tailscaleAuthKey(context).isNotEmpty()

    /** 保存/清除 auth key。加密失败返回 false，绝不明文落盘。 */
    fun setTailscaleAuthKey(context: Context, authKey: String): Boolean {
        val trimmed = authKey.trim()
        if (trimmed.isEmpty()) {
            prefs(context).edit { remove(KEY_AUTH_KEY) }
            return true
        }
        val encrypted = SecretStore.encrypt(trimmed) ?: return false
        prefs(context).edit { putString(KEY_AUTH_KEY, encrypted) }
        return true
    }

    /** MCP 设置：配置变更通知（写工具执行后发通知，默认开）。 */
    fun notifyConfigChange(context: Context): Boolean =
        prefs(context).getBoolean(KEY_NOTIFY_CONFIG_CHANGE, true)

    fun setNotifyConfigChange(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_NOTIFY_CONFIG_CHANGE, enabled) }
    }

    /** MCP 设置：单次读取上限 MB（响应编码后大小，默认 20，1..100）。 */
    fun readLimitMb(context: Context): Int =
        prefs(context).getInt(KEY_READ_LIMIT_MB, 20).coerceIn(1, 100)

    fun setReadLimitMb(context: Context, mb: Int) {
        prefs(context).edit { putInt(KEY_READ_LIMIT_MB, mb.coerceIn(1, 100)) }
    }

    /** MCP 设置：配置脱敏（响应中隐藏密钥类内容，默认开）。 */
    fun redactConfig(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REDACT, true)

    fun setRedactConfig(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_REDACT, enabled) }
    }

    fun permissions(context: Context): McpPermissions {
        val p = prefs(context)
        return McpPermissions(
            write = p.getBoolean(KEY_ALLOW_WRITE, false),
            userWordRead = p.getBoolean(KEY_ALLOW_USER_WORD_READ, false),
            userWordWrite = p.getBoolean(KEY_ALLOW_USER_WORD_WRITE, false),
        )
    }

    fun setAllowWrite(context: Context, allow: Boolean) {
        prefs(context).edit { putBoolean(KEY_ALLOW_WRITE, allow) }
    }

    fun setAllowUserWordRead(context: Context, allow: Boolean) {
        prefs(context).edit { putBoolean(KEY_ALLOW_USER_WORD_READ, allow) }
    }

    fun setAllowUserWordWrite(context: Context, allow: Boolean) {
        prefs(context).edit { putBoolean(KEY_ALLOW_USER_WORD_WRITE, allow) }
    }

    /**
     * 当前授权 Key 明文；未生成或解密失败返回空串（鉴权恒拒绝，
     * AI 页据此提示重置）。不自动生成——生成只发生在启用或
     * 用户点重置时，避免未启用状态下无谓落盘凭据。
     */
    fun currentKey(context: Context): String {
        val stored = prefs(context).getString(KEY_SECRET, null) ?: return ""
        return SecretStore.decrypt(stored).orEmpty()
    }

    /**
     * 确保有可用 Key：已有则原样返回；没有（或解密失败）则生成
     * 新 Key 落盘。Keystore 不可用导致加密失败时返回空串，
     * 调用方不得启用服务（绝不明文落盘）。
     */
    fun ensureKey(context: Context): String {
        val existing = currentKey(context)
        if (existing.isNotEmpty()) return existing
        return rotateKey(context)
    }

    /** 重置 Key：生成新 Key 覆盖落盘，旧 Key 立即失效。失败返回空串。 */
    fun rotateKey(context: Context): String {
        val key = generateKey()
        val encrypted = SecretStore.encrypt(key) ?: return ""
        prefs(context).edit { putString(KEY_SECRET, encrypted) }
        return key
    }

    /** 32 字节随机数的十六进制串（64 字符；不用 java.util.Base64，minSdk 24 无此 API）。 */
    internal fun generateKey(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /** 访问统计快照（AI 页展示）。 */
    data class Stats(
        val totalRequests: Long,
        val toolCalls: Long,
        val authFailures: Long,
        val lastAccessAtMs: Long,
        val lastTool: String?,
    )

    fun stats(context: Context): Stats {
        val p = prefs(context)
        return Stats(
            totalRequests = p.getLong(KEY_TOTAL_REQUESTS, 0L),
            toolCalls = p.getLong(KEY_TOOL_CALLS, 0L),
            authFailures = p.getLong(KEY_AUTH_FAILURES, 0L),
            lastAccessAtMs = p.getLong(KEY_LAST_ACCESS_AT, 0L),
            lastTool = p.getString(KEY_LAST_TOOL, null),
        )
    }

    /** 记一次已鉴权请求（tools/call 另记工具名）。只记计数与时刻，不记参数与 Key。 */
    @Synchronized
    fun recordRequest(context: Context, toolName: String?) {
        val p = prefs(context)
        p.edit {
            putLong(KEY_TOTAL_REQUESTS, p.getLong(KEY_TOTAL_REQUESTS, 0L) + 1)
            putLong(KEY_LAST_ACCESS_AT, System.currentTimeMillis())
            if (toolName != null) {
                putLong(KEY_TOOL_CALLS, p.getLong(KEY_TOOL_CALLS, 0L) + 1)
                putString(KEY_LAST_TOOL, toolName)
            }
        }
    }

    /** 清除全部访问统计（计数与事件一并清，照参考的清除所有记录）。 */
    @Synchronized
    fun clearStats(context: Context) {
        prefs(context).edit {
            remove(KEY_TOTAL_REQUESTS)
            remove(KEY_TOOL_CALLS)
            remove(KEY_AUTH_FAILURES)
            remove(KEY_LAST_ACCESS_AT)
            remove(KEY_LAST_TOOL)
        }
        McpStatsStore.clear(context)
    }

    /** 记一次鉴权失败（只计数，不记来源与所呈 Key）。 */
    @Synchronized
    fun recordAuthFailure(context: Context) {
        val p = prefs(context)
        p.edit {
            putLong(KEY_AUTH_FAILURES, p.getLong(KEY_AUTH_FAILURES, 0L) + 1)
            putLong(KEY_LAST_ACCESS_AT, System.currentTimeMillis())
        }
    }
}
