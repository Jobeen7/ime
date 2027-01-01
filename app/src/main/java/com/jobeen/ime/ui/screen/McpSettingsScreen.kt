// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.data.mcp.McpLanAddress
import com.jobeen.ime.data.mcp.McpPrefs
import com.jobeen.ime.data.mcp.McpServerManager
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupDivider
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * AI 页（工具页「AI」行）：MCP 接口的启用开关、接入地址、
 * 授权 Key、权限开关与访问统计。复用 SettingsPage 脚手架与
 * 共享行组件，形态与其它设置页一致。
 *
 * 安全口径与 McpPrefs 一致：默认关闭、权限默认全关、Key 随机
 * 生成可重置、只局域网接入。Key 在本页默认打码，点按才显示。
 */
@Composable
fun McpSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(McpPrefs.isEnabled(context)) }
    var permissions by remember { mutableStateOf(McpPrefs.permissions(context)) }
    var key by remember { mutableStateOf(McpPrefs.currentKey(context)) }
    var keyVisible by remember { mutableStateOf(false) }
    var stats by remember { mutableStateOf(McpPrefs.stats(context)) }
    var addresses by remember { mutableStateOf(McpLanAddress.addresses()) }
    var confirmResetKey by remember { mutableStateOf(false) }
    val running by McpServerManager.running.collectAsStateWithLifecycle()

    // 页内每 3 秒刷新统计与局域网地址（外部 Agent 调用后能直接看到变化）。
    LaunchedEffect(Unit) {
        while (true) {
            delay(3_000L)
            stats = McpPrefs.stats(context)
            addresses = McpLanAddress.addresses()
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        ToastUtil.showToast(context, "已复制")
    }

    SettingsPageScaffold(title = "AI", onBack = onBack) {
        ScreenComponent.SettingsGroup(title = "AI 接口") {
            SwitchRow(
                title = "启用",
                subtitle = when {
                    enabled && running -> "运行中，外部 Agent 可经局域网接入"
                    enabled -> "已启用，服务启动中或端口被占用"
                    else -> "关闭时不监听任何端口"
                },
                checked = enabled,
                onCheckedChange = { target ->
                    McpPrefs.setEnabled(context, target)
                    val ok = McpServerManager.syncWithPrefs(context)
                    if (target && !ok) {
                        // Key 生成失败（Keystore 不可用）：拨回开关，不假装启用。
                        McpPrefs.setEnabled(context, false)
                        ToastUtil.showToast(context, "授权 Key 生成失败，未启用")
                    }
                    enabled = McpPrefs.isEnabled(context)
                    key = McpPrefs.currentKey(context)
                },
            )
            GroupDivider()
            val endpoint = addresses.firstOrNull()
                ?.let { "http://$it:${McpPrefs.PORT}/mcp" }
            NavRow(
                title = "接入地址",
                subtitle = endpoint ?: "未检测到局域网地址（请连接 Wi-Fi）",
                value = if (endpoint != null) "复制" else null,
                onClick = {
                    if (endpoint != null) copyToClipboard("mcp-endpoint", endpoint)
                },
            )
        }

        ScreenComponent.SettingsGroup(title = "授权") {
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
                subtitle = "填入外部 Agent 的 Authorization: Bearer 头",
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
        }

        ScreenComponent.SettingsGroup(title = "权限") {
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
            GroupDivider()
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

        ScreenComponent.SettingsGroup(title = "访问统计") {
            ActionRow(
                title = "总请求",
                subtitle = "${stats.totalRequests} 次（工具调用 ${stats.toolCalls} 次）",
            )
            GroupDivider()
            ActionRow(
                title = "鉴权失败",
                subtitle = "${stats.authFailures} 次",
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
        Spacer(Modifier.height(12.dp))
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
}

/** 最近访问时刻格式化（非 composable，避免 lint NonObservableLocale）。 */
private fun formatAccessTime(timeMs: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timeMs))
