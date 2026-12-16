// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.SettingsHubScreen

/** 设置二级页：主页「设置」一行点进，七项入口在此。 */
class SettingsHubActivity : ImeActivity() {
    override val useEdgeToEdge = false

    @Composable
    override fun Content() {
        SettingsHubScreen(
            onOpen = { key -> SettingsRoutes.open(this, key) },
            onBack = { finish() },
        )
    }
}
