// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jobeen.ime.base.notify.NotificationChannels
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.data.mcp.McpLanAddress
import com.jobeen.ime.data.mcp.McpPrefs
import com.jobeen.ime.data.mcp.McpServerManager
import com.jobeen.ime.data.mcp.McpSource
import com.jobeen.ime.data.mcp.McpStatsStore
import com.jobeen.ime.data.mcp.McpTailscale
import com.jobeen.ime.data.mcp.McpTailscaleStatus
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupDivider
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import com.jobeen.ime.ui.theme.prism.PrismTextField
import com.jobeen.ime.ui.theme.prism.prismColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * AI 页（工具页「AI」行）：MCP 接口，形态照参考录屏逐项对齐——
 * 主页 MCP 组（启用＋MCP 接入）／MCP 设置／MCP 访问统计三子页入口，
 * 权限分功能权限与敏感权限两组；接入页含局域网开关、授权 Key、
 * 可改端口、局域网 IP、Tailscale HTTPS 接入（节点/证书/地址）、
 * 客户端接入示例；设置页含配置变更通知、单次读取上限、配置脱敏；
 * 统计页含今日调用/成功率/时段图、常用指令 TOP 10、访问记录、清除。
 *
 * 皮肤与组件复用 Jime 现有 SettingsPage 脚手架与共享行，不另造一套。
 * 安全口径：默认关闭、权限默认全关、Key 随机生成可重置；
 * Tailscale 为内嵌 tsnet 节点，不占系统 VPN。
 */
private enum class McpPage { MAIN, ACCESS, SETTINGS, STATS, NODE }

@Composable
fun McpSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(McpPage.MAIN) }
    var enabled by remember { mutableStateOf(McpPrefs.isEnabled(context)) }
    var lanEnabled by remember { mutableStateOf(McpPrefs.isLanEnabled(context)) }
    var tailscaleEnabled by remember {
        mutableStateOf(McpPrefs.isTailscaleEnabled(context))
    }
    var permissions by remember { mutableStateOf(McpPrefs.permissions(context)) }
    var key by remember { mutableStateOf(McpPrefs.currentKey(context)) }
    var keyVisible by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf(McpPrefs.port(context)) }
    var addresses by remember { mutableStateOf(McpLanAddress.addresses()) }
    var tailscaleStatus by remember { mutableStateOf(McpTailscaleStatus()) }
    var stats by remember { mutableStateOf(McpPrefs.stats(context)) }
    var detail by remember {
        mutableStateOf(McpStatsStore.aggregate(McpStatsStore.load(context)))
    }
    var notifyChange by remember {
        mutableStateOf(McpPrefs.notifyConfigChange(context))
    }
    var readLimitMb by remember { mutableStateOf(McpPrefs.readLimitMb(context)) }
    var redact by remember { mutableStateOf(McpPrefs.redactConfig(context)) }
    var confirmResetKey by remember { mutableStateOf(false) }
    var confirmClearStats by remember { mutableStateOf(false) }
    var confirmResetNode by remember { mutableStateOf(false) }
    var editPort by remember { mutableStateOf(false) }
    var portDraft by remember { mutableStateOf("") }
    var exampleClient by remember { mutableStateOf<String?>(null) }
    var hostnameDraft by remember { mutableStateOf(McpPrefs.hostname(context)) }
    var authKeyDraft by remember { mutableStateOf("") }
    val running by McpServerManager.running.collectAsStateWithLifecycle()

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000L)
            stats = McpPrefs.stats(context)
            detail = McpStatsStore.aggregate(McpStatsStore.load(context))
            addresses = McpLanAddress.addresses()
            if (McpPrefs.isTailscaleEnabled(context)) {
                tailscaleStatus = McpTailscale.status()
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        ToastUtil.showToast(context, "已复制")
    }

    fun refreshConfig() {
        enabled = McpPrefs.isEnabled(context)
        lanEnabled = McpPrefs.isLanEnabled(context)
        tailscaleEnabled = McpPrefs.isTailscaleEnabled(context)
        port = McpPrefs.port(context)
        key = McpPrefs.currentKey(context)
    }

    fun restartIfEnabled() {
        if (McpPrefs.isEnabled(context)) McpServerManager.restart(context)
        refreshConfig()
    }

    val lanEndpoint = addresses.firstOrNull()?.let { "http://$it:$port/mcp" }
    val tailscaleEndpoint = tailscaleStatus.endpoint
    val preferredEndpoint = tailscaleEndpoint ?: lanEndpoint

    when (page) {
        McpPage.MAIN -> SettingsPageScaffold(title = "AI", onBack = onBack) {
            ScreenComponent.SettingsGroup(title = "MCP") {
                SwitchRow(
                    title = "启用",
                    subtitle = when {
                        enabled && running -> "运行中，外部 Agent 可接入"
                        enabled -> "已启用，服务启动中或端口被占用"
                        else -> "关闭时不监听任何端口"
                    },
                    checked = enabled,
                    onCheckedChange = { target ->
                        McpPrefs.setEnabled(context, target)
                        val ok = McpServerManager.syncWithPrefs(context)
                        if (target && !ok) {
                            McpPrefs.setEnabled(context, false)
                            ToastUtil.showToast(context, "授权 Key 生成失败，未启用")
                        }
                        if (target && Build.VERSION.SDK_INT >= 33 &&
                            !NotificationChannels.isPostNotificationsGranted(context)
                        ) {
                            notificationLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        }
                        refreshConfig()
                    },
                )
                GroupDivider()
                NavRow(
                    title = "MCP 接入",
                    subtitle = "局域网与 Tailscale HTTPS 接入",
                    onClick = { page = McpPage.ACCESS },
                )
            }
            ScreenComponent.SettingsGroup(title = "管理") {
                NavRow(
                    title = "MCP 设置",
                    onClick = { page = McpPage.SETTINGS },
                )
                GroupDivider()
                NavRow(
                    title = "MCP 访问统计",
                    subtitle = "总请求 ${stats.totalRequests} 次",
                    onClick = { page = McpPage.STATS },
                )
            }
            ScreenComponent.SettingsGroup(title = "功能权限") {
                SwitchRow(
                    title = "写操作",
                    subtitle = "允许切换皮肤、触发部署与用户词同步；只读查询不受此开关影响",
                    checked = permissions.write,
                    onCheckedChange = {
                        McpPrefs.setAllowWrite(context, it)
                        permissions = McpPrefs.permissions(context)
                    },
                )
                GroupDivider()
                SwitchRow(
                    title = "用户词读取",
                    subtitle = "允许列出用户词典并搜索其中的词",
                    checked = permissions.userWordRead,
                    onCheckedChange = {
                        McpPrefs.setAllowUserWordRead(context, it)
                        permissions = McpPrefs.permissions(context)
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "敏感权限") {
                SwitchRow(
                    title = "用户词添加",
                    subtitle = "允许向用户词典添加新词，立即生效",
                    checked = permissions.userWordWrite,
                    onCheckedChange = {
                        McpPrefs.setAllowUserWordWrite(context, it)
                        permissions = McpPrefs.permissions(context)
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        McpPage.ACCESS -> SettingsPageScaffold(
            title = "MCP 接入",
            onBack = { page = McpPage.MAIN },
        ) {
            ScreenComponent.SettingsGroup(title = "连接设置") {
                SwitchRow(
                    title = "允许局域网访问",
                    subtitle = "关闭时局域网连不上，只走 Tailscale 或本机",
                    checked = lanEnabled,
                    onCheckedChange = {
                        McpPrefs.setLanEnabled(context, it)
                        restartIfEnabled()
                    },
                )
                GroupDivider()
                NavRow(
                    title = "授权 Key",
                    subtitle = when {
                        key.isEmpty() -> "未生成（启用后自动生成）"
                        keyVisible -> key
                        else -> "••••••••${key.takeLast(4)}"
                    },
                    value = when {
                        key.isEmpty() -> null
                        keyVisible -> "隐藏"
                        else -> "显示"
                    },
                    onClick = { if (key.isNotEmpty()) keyVisible = !keyVisible },
                )
                GroupDivider()
                NavRow(
                    title = "复制 Key",
                    subtitle = "认证方式选择 Bearer Token，填入授权 Key",
                    onClick = {
                        if (key.isNotEmpty()) {
                            copyToClipboard("mcp-key", key)
                        } else {
                            ToastUtil.showToast(context, "尚未生成 Key")
                        }
                    },
                )
                GroupDivider()
                NavRow(
                    title = "重置 Key",
                    subtitle = "生成新 Key，旧 Key 立即失效",
                    onClick = { confirmResetKey = true },
                )
                GroupDivider()
                NavRow(
                    title = "端口",
                    value = port.toString(),
                    onClick = {
                        portDraft = port.toString()
                        editPort = true
                    },
                )
                GroupDivider()
                NavRow(
                    title = "局域网 IP",
                    subtitle = lanEndpoint ?: "未检测到局域网地址（请连接 Wi-Fi）",
                    value = if (lanEndpoint != null) "复制" else null,
                    onClick = {
                        if (lanEndpoint != null) {
                            copyToClipboard("mcp-endpoint", lanEndpoint)
                        }
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "Tailscale") {
                SwitchRow(
                    title = "HTTPS 接入",
                    subtitle = "内嵌节点接入 tailnet，不占系统 VPN；无需开启局域网访问",
                    checked = tailscaleEnabled,
                    onCheckedChange = {
                        McpPrefs.setTailscaleEnabled(context, it)
                        restartIfEnabled()
                    },
                )
                GroupDivider()
                NavRow(
                    title = "节点",
                    subtitle = tailscaleStatusText(tailscaleStatus, tailscaleEnabled),
                    value = McpPrefs.hostname(context),
                    onClick = {
                        hostnameDraft = McpPrefs.hostname(context)
                        page = McpPage.NODE
                    },
                )
                GroupDivider()
                ActionRow(
                    title = "证书状态",
                    subtitle = when {
                        !tailscaleEnabled -> "未启用"
                        tailscaleStatus.certReady -> "有效"
                        tailscaleStatus.needsLogin -> "待登录后签发"
                        else -> "签发中"
                    },
                )
                GroupDivider()
                NavRow(
                    title = "接入地址",
                    subtitle = tailscaleEndpoint
                        ?: "节点登录并签发证书后显示 https 地址",
                    value = if (tailscaleEndpoint != null) "复制" else null,
                    onClick = {
                        if (tailscaleEndpoint != null) {
                            copyToClipboard("mcp-tailscale-endpoint", tailscaleEndpoint)
                        }
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "客户端接入示例") {
                val clients = listOf(
                    "Claude Code", "Codex", "Antigravity", "Muse Code",
                )
                clients.forEachIndexed { index, client ->
                    if (index > 0) GroupDivider()
                    NavRow(
                        title = client,
                        onClick = { exampleClient = client },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        McpPage.NODE -> SettingsPageScaffold(
            title = "Tailscale 节点",
            onBack = { page = McpPage.ACCESS },
        ) {
            ScreenComponent.SettingsGroup(title = "节点") {
                ActionRow(
                    title = "状态",
                    subtitle = tailscaleStatusText(tailscaleStatus, tailscaleEnabled),
                )
                if (tailscaleStatus.ips.isNotEmpty()) {
                    GroupDivider()
                    ActionRow(
                        title = "Tailnet IP",
                        subtitle = tailscaleStatus.ips.joinToString("、"),
                    )
                }
                if (tailscaleStatus.dnsName.isNotEmpty()) {
                    GroupDivider()
                    ActionRow(
                        title = "MagicDNS",
                        subtitle = tailscaleStatus.dnsName,
                    )
                }
                if (tailscaleStatus.error.isNotEmpty()) {
                    GroupDivider()
                    ActionRow(title = "错误", subtitle = tailscaleStatus.error)
                }
                GroupDivider()
                Column(Modifier.padding(vertical = 8.dp)) {
                    PrismTextField(
                        value = hostnameDraft,
                        onValueChange = { hostnameDraft = it },
                        label = { Text("节点名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    NavRow(
                        title = "保存节点名",
                        subtitle = "小写字母、数字与连字符，保存后重启节点",
                        onClick = {
                            if (McpPrefs.setHostname(context, hostnameDraft)) {
                                ToastUtil.showToast(context, "已保存")
                                restartIfEnabled()
                            } else {
                                ToastUtil.showToast(context, "节点名不合法")
                            }
                        },
                    )
                }
            }
            ScreenComponent.SettingsGroup(title = "登录") {
                if (tailscaleStatus.authUrl.isNotEmpty()) {
                    NavRow(
                        title = "打开登录授权",
                        subtitle = "在浏览器登录 Tailscale 并批准此节点",
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse(tailscaleStatus.authUrl),
                                    ),
                                )
                            }.onFailure {
                                copyToClipboard(
                                    "tailscale-auth-url",
                                    tailscaleStatus.authUrl,
                                )
                            }
                        },
                    )
                    GroupDivider()
                    NavRow(
                        title = "复制登录链接",
                        onClick = {
                            copyToClipboard(
                                "tailscale-auth-url",
                                tailscaleStatus.authUrl,
                            )
                        },
                    )
                    GroupDivider()
                }
                Column(Modifier.padding(vertical = 8.dp)) {
                    PrismTextField(
                        value = authKeyDraft,
                        onValueChange = { authKeyDraft = it },
                        label = { Text("Auth Key（可选）") },
                        placeholder = { Text("tskey-auth-…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    NavRow(
                        title = "保存 Auth Key",
                        subtitle = if (McpPrefs.hasTailscaleAuthKey(context)) {
                            "已保存（加密落盘）；留空保存即清除"
                        } else {
                            "加密落盘，不进备份与日志；也可走浏览器登录"
                        },
                        onClick = {
                            if (McpPrefs.setTailscaleAuthKey(context, authKeyDraft)) {
                                authKeyDraft = ""
                                ToastUtil.showToast(context, "已保存")
                                restartIfEnabled()
                            } else {
                                ToastUtil.showToast(context, "保存失败")
                            }
                        },
                    )
                }
            }
            ScreenComponent.SettingsGroup(title = "危险区") {
                NavRow(
                    title = "退出节点并清除状态",
                    subtitle = "删除节点密钥，下次启用须重新登录",
                    onClick = { confirmResetNode = true },
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        McpPage.SETTINGS -> SettingsPageScaffold(
            title = "MCP 设置",
            onBack = { page = McpPage.MAIN },
        ) {
            ScreenComponent.SettingsGroup(title = "通知与传输") {
                SwitchRow(
                    title = "配置变更通知",
                    subtitle = "MCP 执行写操作时发送通知",
                    checked = notifyChange,
                    onCheckedChange = {
                        McpPrefs.setNotifyConfigChange(context, it)
                        notifyChange = it
                    },
                )
                GroupDivider()
                SliderRow(
                    title = "单次读取上限",
                    value = readLimitMb.toFloat(),
                    valueLabel = "$readLimitMb MB",
                    range = 1f..100f,
                    onValueChange = { readLimitMb = it.toInt().coerceIn(1, 100) },
                    onValueChangeFinished = {
                        McpPrefs.setReadLimitMb(context, readLimitMb)
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "隐私保护") {
                SwitchRow(
                    title = "配置脱敏",
                    subtitle = "开启后，AI 通过 MCP 读取时隐藏密钥类内容",
                    checked = redact,
                    onCheckedChange = {
                        McpPrefs.setRedactConfig(context, it)
                        redact = it
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "运行保障") {
                val batteryExempt = isBatteryExempt(context)
                NavRow(
                    title = "电池优化豁免",
                    subtitle = if (batteryExempt) {
                        "已豁免，后台常驻更稳"
                    } else {
                        "未豁免，息屏后可能被系统限制"
                    },
                    value = if (batteryExempt) null else "去设置",
                    onClick = {
                        if (!batteryExempt) requestBatteryExemption(context)
                    },
                )
                GroupDivider()
                val notifGranted =
                    NotificationChannels.isPostNotificationsGranted(context)
                NavRow(
                    title = "通知权限",
                    subtitle = if (notifGranted) {
                        "已授予"
                    } else {
                        "未授予，写操作通知发不出（服务照常运行）"
                    },
                    value = if (notifGranted) null else "去设置",
                    onClick = {
                        if (!notifGranted) {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS,
                                )
                            }
                        }
                    },
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        McpPage.STATS -> SettingsPageScaffold(
            title = "MCP 访问统计",
            onBack = { page = McpPage.MAIN },
        ) {
            ScreenComponent.SettingsGroup(title = "今天") {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "调用次数",
                            color = prismColors.secondaryLabel,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            detail.todayCalls.toString(),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "成功率",
                            color = prismColors.secondaryLabel,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            detail.todaySuccessRate?.let {
                                String.format(Locale.US, "%.1f%%", it * 100)
                            } ?: "—",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                HourlyChart(detail.hourly)
                Row(Modifier.fillMaxWidth()) {
                    listOf("00:00", "06:00", "12:00", "18:00", "24:00")
                        .forEach { label ->
                            Box(Modifier.weight(1f)) {
                                Text(
                                    label,
                                    color = prismColors.secondaryLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                }
                GroupDivider()
                ActionRow(
                    title = "总请求",
                    subtitle = "${stats.totalRequests} 次" +
                        "（工具调用 ${stats.toolCalls} 次，鉴权失败 ${stats.authFailures} 次）",
                )
                GroupDivider()
                ActionRow(
                    title = "最近访问",
                    subtitle = if (stats.lastAccessAtMs > 0L) {
                        formatAccessTime(stats.lastAccessAtMs) +
                            (stats.lastTool?.let { " · $it" } ?: "")
                    } else {
                        "尚无访问"
                    },
                )
            }
            ScreenComponent.SettingsGroup(title = "常用指令 TOP 10") {
                if (detail.topTools.isEmpty()) {
                    ActionRow(title = "尚无工具调用")
                } else {
                    detail.topTools.forEachIndexed { index, tool ->
                        if (index > 0) GroupDivider()
                        ActionRow(
                            title = "%02d  %s".format(index + 1, tool.name),
                            subtitle = if (tool.write) "Write" else "Read",
                            trailing = {
                                Text(
                                    tool.count.toString(),
                                    color = prismColors.secondaryLabel,
                                )
                            },
                        )
                    }
                }
            }
            ScreenComponent.SettingsGroup(title = "AI 访问记录") {
                if (detail.records.isEmpty()) {
                    ActionRow(title = "尚无访问记录")
                } else {
                    detail.records.forEachIndexed { index, record ->
                        if (index > 0) GroupDivider()
                        ActionRow(
                            title = record.remoteIp.ifEmpty { "未知来源" },
                            subtitle = "${sourceLabel(record.source)} · " +
                                "${formatAccessTime(record.firstAtMs)} – " +
                                formatAccessTime(record.lastAtMs),
                            trailing = {
                                Text(
                                    "${record.count} 次",
                                    color = prismColors.secondaryLabel,
                                )
                            },
                        )
                    }
                }
            }
            ScreenComponent.SettingsGroup(title = "管理") {
                NavRow(
                    title = "清除所有记录",
                    onClick = { confirmClearStats = true },
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (confirmResetKey) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmResetKey = false },
            title = "重置 Key？",
            text = "生成新 Key 后，旧 Key 立即失效，已接入的 Agent 需更新配置。",
            confirmText = "重置",
            dismissText = "取消",
            onConfirm = {
                val newKey = McpPrefs.rotateKey(context)
                if (newKey.isEmpty()) {
                    ToastUtil.showToast(context, "Key 生成失败")
                } else {
                    key = newKey
                    keyVisible = true
                    ToastUtil.showToast(context, "Key 已重置")
                }
                confirmResetKey = false
            },
        )
    }
    if (confirmClearStats) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmClearStats = false },
            title = "清除所有记录？",
            text = "访问统计与记录全部清除，不可恢复。",
            confirmText = "清除",
            dismissText = "取消",
            onConfirm = {
                McpPrefs.clearStats(context)
                stats = McpPrefs.stats(context)
                detail = McpStatsStore.aggregate(McpStatsStore.load(context))
                confirmClearStats = false
            },
        )
    }
    if (confirmResetNode) {
        SettingsConfirmDialog(
            onDismissRequest = { confirmResetNode = false },
            title = "退出节点？",
            text = "删除内嵌 Tailscale 节点状态与密钥，下次启用须重新登录。",
            confirmText = "退出",
            dismissText = "取消",
            onConfirm = {
                val wasEnabled = McpPrefs.isEnabled(context)
                if (wasEnabled) {
                    McpPrefs.setEnabled(context, false)
                    McpServerManager.syncWithPrefs(context)
                }
                Thread {
                    val ok = McpTailscale.resetState(context)
                    if (wasEnabled) {
                        McpPrefs.setEnabled(context, true)
                        McpServerManager.syncWithPrefs(context)
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        refreshConfig()
                        ToastUtil.showToast(
                            context,
                            if (ok) "已退出" else "清除失败",
                        )
                    }
                }.start()
                confirmResetNode = false
            },
        )
    }
    if (editPort) {
        SettingsDialog(
            onDismissRequest = { editPort = false },
            title = "端口",
            body = {
                Column {
                    Text(
                        "范围 ${McpPrefs.MIN_PORT}–${McpPrefs.MAX_PORT}，保存后重启监听。",
                        color = prismColors.secondaryLabel,
                    )
                    Spacer(Modifier.height(12.dp))
                    PrismTextField(
                        value = portDraft,
                        onValueChange = {
                            portDraft = it.filter { c -> c.isDigit() }
                        },
                        label = { Text("端口") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            actions = listOf(
                SettingsDialogAction("取消", onClick = { editPort = false }),
                SettingsDialogAction("保存", onClick = {
                    val newPort = portDraft.toIntOrNull()
                    if (newPort != null && McpPrefs.setPort(context, newPort)) {
                        ToastUtil.showToast(context, "已保存")
                        restartIfEnabled()
                    } else {
                        ToastUtil.showToast(context, "端口不合法")
                    }
                    editPort = false
                }),
            ),
        )
    }
    exampleClient?.let { client ->
        val example = clientExample(client, preferredEndpoint, key)
        SettingsConfirmDialog(
            onDismissRequest = { exampleClient = null },
            title = client,
            text = example,
            confirmText = "复制",
            dismissText = "关闭",
            onConfirm = {
                copyToClipboard("mcp-example-$client", example)
                exampleClient = null
            },
        )
    }
}

@Composable
private fun HourlyChart(hourly: List<Int>) {
    val max = hourly.maxOrNull()?.coerceAtLeast(1) ?: 1
    val barColor = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxWidth().height(72.dp).padding(vertical = 8.dp),
    ) {
        val slot = size.width / 24f
        val barWidth = slot * 0.55f
        hourly.forEachIndexed { hour, count ->
            if (count <= 0) return@forEachIndexed
            val barHeight = size.height * count / max
            drawRect(
                color = barColor,
                topLeft = Offset(hour * slot + (slot - barWidth) / 2, size.height - barHeight),
                size = Size(barWidth, barHeight),
            )
        }
    }
}

private fun tailscaleStatusText(
    status: McpTailscaleStatus,
    enabled: Boolean,
): String = when {
    !enabled -> "未启用"
    status.isRunning && status.certReady -> "已连接，HTTPS 就绪"
    status.isRunning -> "已连接，证书签发中"
    status.needsLogin -> "待登录授权"
    status.error.isNotEmpty() -> "出错：${status.error}"
    else -> "连接中（${status.state}）"
}

private fun sourceLabel(source: McpSource): String = when (source) {
    McpSource.LAN -> "局域网"
    McpSource.TAILSCALE -> "Tailscale"
    McpSource.LOOPBACK -> "本机"
}

private fun isBatteryExempt(context: Context): Boolean {
    val manager = context.getSystemService(Context.POWER_SERVICE)
        as? PowerManager ?: return false
    return manager.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestBatteryExemption(context: Context) {
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            ),
        )
    }.onFailure {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
        }
    }
}

/** 客户端接入示例（地址取当前可用接入地址，Key 未生成时占位）。 */
private fun clientExample(client: String, endpoint: String?, key: String): String {
    val url = endpoint ?: "http://<局域网IP>:8765/mcp"
    val token = key.ifEmpty { "<授权 Key>" }
    return when (client) {
        "Claude Code" ->
            "claude mcp add --transport http jime $url " +
                "--header \"Authorization: Bearer $token\""
        "Codex" -> """
            [mcp_servers.jime]
            url = "$url"
            http_headers = { Authorization = "Bearer $token" }
        """.trimIndent()
        "Antigravity" -> """
            {
              "mcpServers": {
                "jime": {
                  "serverUrl": "$url",
                  "headers": { "Authorization": "Bearer $token" }
                }
              }
            }
        """.trimIndent()
        else -> """
            {
              "mcpServers": {
                "jime": {
                  "type": "http",
                  "url": "$url",
                  "headers": { "Authorization": "Bearer $token" }
                }
              }
            }
        """.trimIndent()
    }
}

/** 最近访问时刻格式化（非 composable，避免 lint NonObservableLocale）。 */
private fun formatAccessTime(timeMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timeMs))
