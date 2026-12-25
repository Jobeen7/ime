package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.ToolHubScreen

class ToolsActivity : ImeActivity() {
    override val dockIndex: Int get() = 2

    override val backToHomeOnBack: Boolean get() = true
    @Composable
    override fun Content() {
        ToolHubScreen(onOpen = { key -> SettingsRoutes.open(this, key) })
    }

}
