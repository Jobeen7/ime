package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.AboutContent

class AboutActivity : ImeActivity() {
    override val dockIndex: Int get() = 4

    override val backToHomeOnBack: Boolean get() = true
    @Composable
    override fun Content() {
        AboutContent(onOpenAppearance = { SettingsRoutes.open(this, "appearance") })
    }
}
