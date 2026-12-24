// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.SettingsHubScreen

/** 设置页（底栏第二签）：八分类组在此，组内行直达二级页。 */
class SettingsHubActivity : ImeActivity() {
    override val dockIndex: Int get() = 1

    override val backToHomeOnBack: Boolean get() = true

    @Composable
    override fun Content() {
        SettingsHubScreen(onOpen = { key -> SettingsRoutes.open(this, key) })
    }
}
