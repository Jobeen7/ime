package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.SymbolBarSettingsScreen

class SymbolBarActivity : ImeActivity() {
    override val useEdgeToEdge = false

    @Composable
    override fun Content() {
        SymbolBarSettingsScreen(
            onBack = { finish() },
        )
    }
}
