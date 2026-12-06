package com.jobeen.ime.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.FileHubScreen

class FilesActivity : ImeActivity() {
    override val dockIndex: Int get() = 2

    override val backToHomeOnBack: Boolean get() = true
    @Composable
    override fun Content() {
        FileHubScreen(onOpen = { key -> openPage(key) })
    }

    private fun openPage(key: String) {
        SettingsRoutes.open(this, key)
    }
}
