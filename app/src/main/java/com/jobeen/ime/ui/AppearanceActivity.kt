// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jobeen.ime.ui.screen.AppearanceScreen

/**
 * 外观页：继承 ImeActivity，才能拿到统一的极光底与底栏（原先继承 ComponentActivity，
 * 深色下窗口底色直接露白、也没有底栏）。
 */
class AppearanceActivity : ImeActivity() {
    @Composable
    override fun Content() {
        var mode by remember { mutableStateOf(com.jobeen.ime.ui.theme.AppAppearanceState.mode(this)) }
        // 2026-12-08：外观分类列表页已删；三处入口都带分类（设置二级页键盘字体
        // fonts、关于外观与主题与键盘调色板动作 app），缺失时默认应用外观。
        val initialCategory = when (intent?.getStringExtra("appearance_category")) {
            "fonts" -> com.jobeen.ime.ui.screen.AppearanceCategory.FONTS
            else -> com.jobeen.ime.ui.screen.AppearanceCategory.APP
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
