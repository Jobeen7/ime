package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.CandidateSettingsScreen

class PredictionSettingsActivity : ImeActivity() {
    @Composable
    override fun Content() {
        // 焦点定位：目录行标题经 extra 传入，页内滚动定位到该行；
        // 无 extra 即普通打开（标题须与页内渲染行标题一致）。
        CandidateSettingsScreen(
            onBack = { finish() },
            focusTitle = intent?.getStringExtra(EXTRA_FOCUS_TITLE),
        )
    }

    companion object {
        const val EXTRA_FOCUS_TITLE = "candidate_focus_title"
    }
}
