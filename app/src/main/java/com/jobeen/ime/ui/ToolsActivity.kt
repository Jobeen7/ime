package com.jobeen.ime.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.ToolHubScreen

class ToolsActivity : ImeActivity() {
    override val dockIndex: Int get() = 3

    override val backToHomeOnBack: Boolean get() = true
    @Composable
    override fun Content() {
        ToolHubScreen(onOpen = { key -> openPage(key) })
    }

    private fun openPage(key: String) {
        SettingsRoutes.open(this, key)
    }
}
