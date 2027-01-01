// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.mcp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * AI 接口开机恢复：总开关开着时开机拉起 MCP 前台服务
 * （specialUse 类型不受 BOOT_COMPLETED 拉起限制）。
 * 开关关着时什么都不做，不监听任何端口。
 */
class McpBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!McpPrefs.isEnabled(context)) return
        McpServerManager.syncWithPrefs(context)
    }
}
