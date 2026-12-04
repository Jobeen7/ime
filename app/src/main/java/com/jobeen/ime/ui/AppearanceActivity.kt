// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jobeen.ime.ui.screen.AppearanceScreen
import com.jobeen.ime.ui.theme.AppAppearance
import com.jobeen.ime.ui.theme.ImeTheme

/**
 * 外观页 Activity：主题状态由本页持有；实机上只改 state 本页不重组
 * （录屏为证：选亮色后本页仍暗色），故模式改完重建 Activity
 * （照皮肤页 onColorModeChanged → 宿主 recreate() 的路子），保证
 * 点完立刻生效；其它设置页下次创建时读取新值，与现行各页“创建时读一次”一致。
 * 主题设置（液态玻璃／底栏／选项卡动画／主题色彩／配色风格）改完只更新
 * state 即时生效（值在组合里读），不重建；模式仍走重建旧路，不动。
 */
class AppearanceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var mode by remember {
                mutableStateOf(AppAppearance.getMode(this))
            }
            var themeSettings by remember {
                mutableStateOf(AppAppearance.getThemeSettings(this))
            }
            val systemDark = isSystemInDarkTheme()
            ImeTheme(
                themeMode = AppAppearance.themeModeFor(mode, systemDark),
                dynamicColor = AppAppearance.useDynamicColorFor(
                    mode,
                    android.os.Build.VERSION.SDK_INT,
                ),
                accentSeed = themeSettings.themeColor,
                colorStyle = themeSettings.colorStyle,
                liquidGlassMode = themeSettings.liquidGlass,
            ) {
                AppearanceScreen(
                    mode = mode,
                    onModeChange = { newMode ->
                        AppAppearance.setMode(this, newMode)
                        mode = newMode
                        // 只改 state 本页不重组（录屏为证），重建使新模式立刻生效。
                        recreate()
                    },
                    themeSettings = themeSettings,
                    onThemeSettingsChange = { newSettings ->
                        AppAppearance.setLiquidGlassMode(this, newSettings.liquidGlass)
                        AppAppearance.setBottomBarMode(this, newSettings.bottomBar)
                        AppAppearance.setTabAnimationMode(this, newSettings.tabAnimation)
                        AppAppearance.setThemeColor(this, newSettings.themeColor)
                        AppAppearance.setColorStyle(this, newSettings.colorStyle)
                        themeSettings = newSettings
                    },
                    onBack = { finish() },
                )
            }
        }
    }
}
