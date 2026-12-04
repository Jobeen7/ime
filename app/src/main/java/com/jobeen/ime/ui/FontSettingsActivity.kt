// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.FontSettingsScreen

/** 键盘字体页 Activity：薄壳，托管 FontSettingsScreen（导航键 "font" 的分发与 manifest 由 hub 侧接）。 */
class FontSettingsActivity : ImeActivity() {
    override val useEdgeToEdge = false

    @Composable
    override fun Content() {
        FontSettingsScreen(
            onBack = { finish() },
        )
    }
}
