// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import androidx.compose.runtime.Composable
import com.jobeen.ime.ui.screen.AppFilesScreen

/** 应用数据目录浏览器：本机没有系统 DocumentsUI 时的兜底页。 */
class FileBrowserActivity : ImeActivity() {
    // P2-5：本页是“文件”页签的下级兜底页，不是页签页——返回键应
    // finish 回到打开它的父页（文件列表／设置），不是回主页。
    // 故不覆写 backToHomeOnBack（缺省 false，无 BackHandler）。

    @Composable
    override fun Content() {
        AppFilesScreen(onBack = { finish() })
    }
}
