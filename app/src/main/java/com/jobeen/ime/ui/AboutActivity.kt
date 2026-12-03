package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.AboutScreen

class AboutActivity : ImeActivity() {
    @Composable
    override fun Content() {
        AboutScreen(
            onBack = { finish() },
        )
    }
}
