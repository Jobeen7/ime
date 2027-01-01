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

    /** 监听端口（固定，接入地址展示与文档口径一致）。 */
    const val PORT = 8765

    private const val KEY_ENABLED = "enabled"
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
