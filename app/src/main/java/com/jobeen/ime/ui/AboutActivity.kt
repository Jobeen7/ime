package com.jobeen.ime.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.AboutScreen

class AboutActivity : ImeActivity() {
    override val dockIndex: Int get() = 4

    override val backToHomeOnBack: Boolean get() = true
    @Composable
    override fun Content() {
        AboutScreen(
            onBack = { finish() },
            onOpenLogs = {
                startActivity(
                    Intent(this@AboutActivity, LogActivity::class.java)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP,
                        ),
                )
            },
        )
    }
}
