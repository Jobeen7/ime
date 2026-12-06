// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jobeen.ime.ui.screen.AppearanceScreen
import com.jobeen.ime.ui.theme.AppAppearance

/**
 * 外观页：继承 ImeActivity，才能拿到统一的极光底与底栏（原先继承 ComponentActivity，
 * 深色下窗口底色直接露白、也没有底栏）。
 */
class AppearanceActivity : ImeActivity() {
    @Composable
    override fun Content() {
        var mode by remember { mutableStateOf(com.jobeen.ime.ui.theme.AppAppearanceState.mode(this)) }
        val initialCategory = when (intent?.getStringExtra("appearance_category")) {
            "fonts" -> com.jobeen.ime.ui.screen.AppearanceCategory.FONTS
            "app" -> com.jobeen.ime.ui.screen.AppearanceCategory.APP
            else -> null
        }
        AppearanceScreen(
            mode = mode,
            onModeChange = { newMode ->
                // 不 recreate：走 Compose 状态，让 ImeTheme 的交叉淡入能看见。
                com.jobeen.ime.ui.theme.AppAppearanceState.setMode(this, newMode)
                mode = newMode
            },
            onBack = { finish() },
            initialCategory = initialCategory,
        )
    }
}
