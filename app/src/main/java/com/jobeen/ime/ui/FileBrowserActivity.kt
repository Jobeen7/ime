// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.AppFilesScreen

/** 应用数据目录浏览器：本机没有系统 DocumentsUI 时的兜底页。 */
class FileBrowserActivity : ImeActivity() {
    override val backToHomeOnBack: Boolean get() = true

    @Composable
    override fun Content() {
        AppFilesScreen(onBack = { finish() })
    }
}
