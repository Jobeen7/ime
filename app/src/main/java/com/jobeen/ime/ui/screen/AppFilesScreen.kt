// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.PrismRowDivider
import com.jobeen.ime.ui.theme.prism.PrismSectionHeader
import com.jobeen.ime.ui.theme.prism.prismColors
import java.io.File

/** 列出应用私有目录下的文件与子目录（只读浏览）。 */
@Composable
fun AppFilesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = prismColors
    val entries = remember {
        listOfNotNull(context.getExternalFilesDir(null), context.filesDir)
            .flatMap { root -> root.listFiles()?.sortedBy { it.name } ?: emptyList<File>() }
            .distinctBy { it.name }
    }
    SettingsPageScaffold(title = "应用文件", onBack = onBack) {
        // 外层脚手架给的是无界高度：任何竖向滚动容器（LazyColumn /
        // verticalScroll）都会抛 “measured with infinity maximum height”，
        // 这里直接铺普通 Column，条目数上限 24。
        Column(modifier = Modifier.fillMaxWidth()) {
            // 2026-12-06 统一风格：原来每条目单独一张 PrismCard + 12dp 间隔，
            // 而其余所有页面（文件/设置/工具/关于/键盘布局…）都是「一组一张卡 +
            // 行间发丝线」。同一个应用里出现两种列表形态，看起来就是乱的。
            GroupCard {
                PrismSectionHeader(title = "应用数据目录")
                if (entries.isEmpty()) {
                    PrismRow(title = "目录为空", subtitle = "首次启动后会生成方案与词库")
                } else {
                    val shown = entries.take(24)
                    shown.forEachIndexed { index, file ->
                        PrismRow(
                            title = file.name,
                            subtitle = if (file.isDirectory) "文件夹" else readableSize(file),
                            leading = {
                                Icon(
                                    imageVector = if (file.isDirectory) Icons.Outlined.Folder
                                    else Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = colors.secondaryLabel,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                        )
                        if (index != shown.lastIndex) {
                            PrismRowDivider(startInset = 64.dp)
                        }
                    }
                }
            }
            // 底栏浮在内容之上：留出等高的空位，最后一条不会被压住。
            Spacer(Modifier.height(180.dp))
        }
    }
}

private fun readableSize(file: File): String {
    val bytes = runCatching { file.length() }.getOrDefault(0L)
    return when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / 1024f / 1024f)
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
