package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.SoundHapticsScreen

class SoundHapticsActivity : ImeActivity() {
    override val useEdgeToEdge = false

    @Composable
    override fun Content() {
        SoundHapticsScreen(
            onBack = { finish() },
        )
    }
}
