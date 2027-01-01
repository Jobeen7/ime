// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.R
import com.jobeen.ime.base.notify.NotificationChannels
import com.jobeen.ime.ui.McpActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber

/**
 * AI 接口前台服务：托管 MCP HTTP 服务器。启用开关打开时由
 * [McpServerManager] 拉起，常驻通知明示运行中（点按回 AI 页）；
 * 关闭开关即停服务、关监听。进程被系统杀掉后 START_STICKY
 * 重启时按开关现值决定是否继续监听（关着则自停）。
 */
class McpService : Service() {

    private var server: McpHttpServer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!McpPrefs.isEnabled(this)) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        NotificationChannels.ensureChannels(this)
        startForeground(
            NotificationChannels.MCP_SERVER_NOTIFICATION_ID,
            runningNotification(),
        )
        if (server?.isRunning != true) {
            val executor = McpToolExecutor(applicationContext)
            val httpServer = McpHttpServer(McpPrefs.PORT) { _, headers, body ->
                handleRequest(executor, headers, body)
            }
            try {
                httpServer.start()
                server = httpServer
                McpServerManager.setRunning(true)
            } catch (e: Exception) {
                // 端口被占等：不假装运行中，停服务并让 AI 页显示未运行。
                Timber.w(e, "MCP server start failed")
                McpServerManager.setRunning(false)
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    /**
     * 一条 HTTP 请求 → (状态码, 响应体)。鉴权先行：Key 不对
     * 回 401 且只计数；通过后交协议层分发，统计只记次数与
     * 工具名，不记参数与 Key。
     */
    private suspend fun handleRequest(
        executor: McpToolExecutor,
        headers: Map<String, String>,
        body: String,
    ): Pair<Int, String?> {
        val expectedKey = McpPrefs.currentKey(this)
        if (!McpAuth.isAuthorized(headers["authorization"], expectedKey)) {
            McpPrefs.recordAuthFailure(this)
            // 鉴权失败固定延迟：拖慢局域网内的 Key 猜测与端口扫描。
            kotlinx.coroutines.delay(200L)
            return 401 to """{"jsonrpc":"2.0","id":null,"error":{"code":-32001,"message":"Unauthorized"}}"""
        }
        val toolName = extractToolName(body)
        McpPrefs.recordRequest(this, toolName)
        val response = McpProtocol.handle(
            body = body,
            serverVersion = BuildConfig.VERSION_NAME,
            permissions = McpPrefs.permissions(this),
            execute = executor::execute,
        )
        return if (response == null) 202 to null else 200 to response
    }

    /** 从请求体摘 tools/call 的工具名（统计用；解析失败返回 null）。 */
    private fun extractToolName(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
            as? JsonObject ?: return null
        if ((root["method"] as? JsonPrimitive)?.contentOrNull != "tools/call") return null
        val params = root["params"] as? JsonObject ?: return null
        return (params["name"] as? JsonPrimitive)?.contentOrNull
    }

    private fun runningNotification(): Notification {
        val intent = Intent(this, McpActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, NotificationChannels.MCP_SERVER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_mcp_server_title))
            .setContentText(getString(R.string.notif_mcp_server_text))
            .setContentIntent(pending)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        McpServerManager.setRunning(false)
        super.onDestroy()
    }
}

/**
 * AI 接口启停单源：AI 页开关、应用启动恢复都走这里，
 * 运行态以 [running] 暴露给 AI 页展示（服务真起来才为 true）。
 */
object McpServerManager {
    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    internal fun setRunning(running: Boolean) {
        _running.value = running
    }

    /**
     * 按开关现值同步服务状态。启用时先确保 Key 已生成
     * （生成失败返回 false，调用方应把开关拨回并提示）。
     */
    fun syncWithPrefs(context: Context): Boolean {
        return if (McpPrefs.isEnabled(context)) {
            if (McpPrefs.ensureKey(context).isEmpty()) {
                Timber.w("MCP key generation failed, not starting server")
                false
            } else {
                // 后台进程（键盘拉起等）启动前台服务可能被系统
                // 拒绝（Android 12+ 限制）：不崩溃，开关保持开，
                // 用户打开应用或重拨开关时再拉起。
                runCatching {
                    ContextCompat.startForegroundService(
                        context,
                        Intent(context, McpService::class.java),
                    )
                }.onFailure {
                    Timber.w(it, "MCP foreground service start rejected")
                }.isSuccess
            }
        } else {
            context.stopService(Intent(context, McpService::class.java))
            setRunning(false)
            true
        }
    }
}
