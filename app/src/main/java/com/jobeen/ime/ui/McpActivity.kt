// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.McpSettingsScreen

/** AI 页宿主（工具页「AI」行，MCP 接口设置）。 */
class McpActivity : ImeActivity() {

    @Composable
    override fun Content() {
        McpSettingsScreen(onBack = { finish() })
    }
}
