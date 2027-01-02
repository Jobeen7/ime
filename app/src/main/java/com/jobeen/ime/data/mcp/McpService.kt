// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.jobeen.ime.BuildConfig
import com.jobeen.ime.R
import com.jobeen.ime.base.notify.CompletionNotifications
import com.jobeen.ime.base.notify.NotificationChannels
import com.jobeen.ime.ui.McpActivity
import java.security.SecureRandom
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber

/**
 * AI 接口前台服务：托管 MCP HTTP 服务器与内嵌 Tailscale 节点。
 *
 * 传输三路（照参考形态）：局域网开关控制局域网直连，
 * Tailscale 开关控制内嵌 tsnet 节点 HTTPS，两路独立；
 * 总开关关闭即停服务、关监听、停节点。
 *
 * 前台服务类型 specialUse（常驻服务器无每日时限；dataSync 在
 * Android 15+ 有 6 小时/日上限且全 app 共享预算，不能用）。
 * 进程被杀后 START_STICKY 重启按开关现值恢复；开机由
 * [McpBootReceiver] 拉起。配置变更（端口/局域网/Tailscale/
 * 节点名/auth key）经 [McpServerManager.restart] 重建监听。
 */
class McpService : Service() {

    /** 重建/停止串行锁：并发 rebuild 交错 stop/start 节点与抢绑
     * 端口是 Go 桥最脆弱路径（2027-01-02 崩溃核查）。 */
    private val rebuildLock = Any()
    private var server: McpHttpServer? = null
    private var configSignature: String = ""
    private var internalToken: String = ""
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 前台服务契约：凡经 startForegroundService 拉起，必须先
        // startForeground 再处理开关，否则开关竞态下系统以
        // ForegroundServiceDidNotStartInTimeException 杀进程。
        NotificationChannels.ensureChannels(this)
        if (!startForegroundCompat(runningNotification())) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!McpPrefs.isEnabled(this)) {
            // tsnet Stop 无超时阻塞：绝不在主线程停（ANR 被杀且无
            // Java 崩溃记录），先退前台、后台清理、再自停。
            stopForeground(STOP_FOREGROUND_REMOVE)
            Thread {
                synchronized(rebuildLock) { stopEverything() }
                stopSelf(startId)
            }.start()
            return START_NOT_STICKY
        }
        val signature = currentSignature()
        if (server?.isRunning != true || signature != configSignature) {
            // tsnet Stop/Start 会阻塞，主线程只派发、后台重建；
            // 重建串行化，防并发交错 stop/start。
            Thread {
                val ok = synchronized(rebuildLock) {
                    runCatching { rebuild(signature) }
                        .onFailure { Timber.w(it, "MCP rebuild failed") }
                        .getOrDefault(false)
                }
                if (!ok) stopSelf(startId)
            }.start()
        }
        return START_STICKY
    }

    private fun currentSignature(): String = listOf(
        McpPrefs.port(this).toString(),
        McpPrefs.isLanEnabled(this).toString(),
        McpPrefs.isTailscaleEnabled(this).toString(),
        McpPrefs.hostname(this),
        McpPrefs.hasTailscaleAuthKey(this).toString(),
    ).joinToString("|")

    /** 按现配置重建 HTTP 监听与 tsnet 节点。端口被占返回 false 不假装运行。 */
    private fun rebuild(signature: String): Boolean {
        server?.stop()
        server = null
        McpTailscale.stop()
        internalToken = McpPrefs.generateKey(SecureRandom())
        val executor = McpToolExecutor(applicationContext)
        val port = McpPrefs.port(this)
        val httpServer = McpHttpServer(
            port = port,
            allowLan = McpPrefs.isLanEnabled(this),
            internalToken = internalToken,
        ) { meta, headers, body ->
            handleRequest(executor, meta, headers, body)
        }
        try {
            httpServer.start()
        } catch (e: Exception) {
            Timber.w(e, "MCP server start failed")
            McpServerManager.setRunning(false)
            return false
        }
        server = httpServer
        configSignature = signature
        McpServerManager.setRunning(true)
        if (McpPrefs.isTailscaleEnabled(this)) {
            val started = McpTailscale.start(
                context = this,
                hostname = McpPrefs.hostname(this),
                authKey = McpPrefs.tailscaleAuthKey(this),
                upstreamPort = port,
                internalToken = internalToken,
            )
            if (!started) {
                Timber.w("tsnet node start failed")
            }
        }
        return true
    }

    private fun stopEverything() {
        server?.stop()
        server = null
        configSignature = ""
        McpTailscale.stop()
        McpServerManager.setRunning(false)
    }

    /**
     * 一条 HTTP 请求 → (状态码, 响应体)。鉴权先行；通过后交协议层，
     * 响应过脱敏与单次读取上限；统计记事件（工具/成败/来源/IP）。
     * 写工具成功且配置变更通知开时发完成通知。
     */
    private suspend fun handleRequest(
        executor: McpToolExecutor,
        meta: McpRequestMeta,
        headers: Map<String, String>,
        body: String,
    ): Pair<Int, String?> {
        val expectedKey = McpPrefs.currentKey(this)
        if (!McpAuth.isAuthorized(headers["authorization"], expectedKey)) {
            McpPrefs.recordAuthFailure(this)
            McpStatsStore.record(
                this,
                McpAccessEvent(
                    System.currentTimeMillis(), null, false, meta.source, meta.remoteIp,
                ),
            )
            // 鉴权失败固定延迟：拖慢 Key 猜测与端口扫描。
            kotlinx.coroutines.delay(200L)
            return 401 to """{"jsonrpc":"2.0","id":null,"error":{"code":-32001,"message":"Unauthorized"}}"""
        }
        val toolName = extractToolName(body)
        McpPrefs.recordRequest(this, toolName)
        // 请求处理期间短持唤醒锁，防息屏挂起把响应拖死；不常驻持锁。
        val lock = acquireWakeLock()
        val response = try {
            McpProtocol.handle(
                body = body,
                serverVersion = BuildConfig.VERSION_NAME,
                permissions = McpPrefs.permissions(this),
                execute = executor::execute,
            )
        } finally {
            lock?.let { runCatching { if (it.isHeld) it.release() } }
        }
        val success = response == null || !response.contains("\"isError\":true")
        McpStatsStore.record(
            this,
            McpAccessEvent(
                System.currentTimeMillis(), toolName, success, meta.source, meta.remoteIp,
            ),
        )
        if (success && toolName != null && isWriteTool(toolName) &&
            McpPrefs.notifyConfigChange(this)
        ) {
            CompletionNotifications.post(
                context = this,
                runKey = "mcp-write-$toolName-${System.currentTimeMillis()}",
                channelId = NotificationChannels.MCP_SERVER,
                notificationId = NotificationChannels.MCP_WRITE_NOTIFICATION_ID,
                title = "AI 接口已执行写操作",
                text = toolName,
            )
        }
        if (response == null) return 202 to null
        var finalResponse = response
        if (McpPrefs.redactConfig(this)) {
            finalResponse = McpRedact.apply(finalResponse)
        }
        val limitBytes = McpPrefs.readLimitMb(this).toLong() * 1024 * 1024
        if (finalResponse.toByteArray(Charsets.UTF_8).size > limitBytes) {
            return 200 to """{"jsonrpc":"2.0","id":null,"error":{"code":-32002,"message":"Response exceeds read limit"}}"""
        }
        return 200 to finalResponse
    }

    private fun isWriteTool(name: String): Boolean =
        MCP_TOOLS.firstOrNull { it.name == name }
            ?.permission?.let { it != McpPermission.READ } ?: false

    private fun acquireWakeLock(): PowerManager.WakeLock? {
        val manager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return null
        val lock = wakeLock ?: manager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Jime:McpRequest",
        ).apply { setReferenceCounted(false) }.also { wakeLock = it }
        runCatching { lock.acquire(30_000L) }
        return lock
    }

    /** 从请求体摘 tools/call 的工具名（统计用；解析失败返回 null）。 */
    private fun extractToolName(body: String): String? {
        val root = runCatching { Json.parseToJsonElement(body) }.getOrNull()
            as? JsonObject ?: return null
        if ((root["method"] as? JsonPrimitive)?.contentOrNull != "tools/call") return null
        val params = root["params"] as? JsonObject ?: return null
        return (params["name"] as? JsonPrimitive)?.contentOrNull
    }

    private fun startForegroundCompat(notification: Notification): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NotificationChannels.MCP_SERVER_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(
                    NotificationChannels.MCP_SERVER_NOTIFICATION_ID,
                    notification,
                )
            }
        }.onFailure {
            Timber.w(it, "MCP startForeground failed")
        }.isSuccess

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

    /** 系统超时兜底：及时自停，绝不让 RemoteServiceException 崩进程。 */
    override fun onTimeout(startId: Int) {
        // 同 onStartCommand 关开关路径：退前台立即做，阻塞清理丢后台。
        stopForeground(STOP_FOREGROUND_REMOVE)
        Thread {
            synchronized(rebuildLock) { stopEverything() }
            stopSelf(startId)
        }.start()
    }

    override fun onDestroy() {
        // tsnet Stop 阻塞等清理，丢后台线程不卡主线程。
        val oldServer = server
        server = null
        configSignature = ""
        McpServerManager.setRunning(false)
        Thread {
            synchronized(rebuildLock) {
                oldServer?.stop()
                McpTailscale.stop()
            }
        }.start()
        super.onDestroy()
    }
}

/**
 * AI 接口启停单源：AI 页开关、应用启动恢复、开机恢复都走这里，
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
                // 后台进程启动前台服务可能被系统拒绝（Android 12+）：
                // 不崩溃，开关保持开，用户打开应用或重拨开关时再拉起。
                // 电池优化已豁免时后台拉起在官方豁免清单内。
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

    /** 配置变更后重建监听（端口/局域网/Tailscale/节点名/auth key）。 */
    fun restart(context: Context): Boolean = syncWithPrefs(context)
}
