// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.BuiltinThemeScreen

/** 键盘皮肤页：同样继承 ImeActivity，补上极光底与底栏。 */
class KeyboardThemeActivity : ImeActivity() {
    @Composable
    override fun Content() {
        BuiltinThemeScreen(
            onBack = { finish() },
            onColorModeChanged = { recreate() },
        )
    }
}
