// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jobeen.ime.base.util.ToastUtil
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.PrismRowDivider
import com.jobeen.ime.ui.theme.prism.prismColors
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 一个浏览根：外部数据目录与内部数据目录分开列，不合并同名条目。 */
private data class AppFilesRoot(val label: String, val dir: File)

/** [file] 是否在 [root] 之内（含根自身），按规范路径判，防符号链接逃逸。 */
internal fun isWithinAppFilesRoot(root: File, file: File): Boolean {
    val rootPath = runCatching { root.canonicalPath }.getOrNull() ?: return false
    val filePath = runCatching { file.canonicalPath }.getOrNull() ?: return false
    return filePath == rootPath || filePath.startsWith(rootPath + File.separator)
}

/**
 * 应用文件兜底页（本机无系统 DocumentsUI 时）：外部／内部两个数据
 * 目录分开成组、逐级浏览，文件点按用其他应用打开、行尾可删除
 * （确认后删，目录递归删）。条目全量列出，不截断、不按同名合并。
 */
@Composable
fun AppFilesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = prismColors
    val scope = rememberCoroutineScope()
    val roots = remember {
        listOfNotNull(
            context.getExternalFilesDir(null)?.let { AppFilesRoot("应用数据目录", it) },
            AppFilesRoot("内部数据目录", context.filesDir),
        )
    }
    var current by remember { mutableStateOf<Pair<AppFilesRoot, File>?>(null) }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var deleteTarget by remember { mutableStateOf<File?>(null) }

    fun goUp(): Boolean {
        val (root, dir) = current ?: return false
        current = if (dir == root.dir) null else root to (dir.parentFile ?: root.dir)
        return true
    }
    BackHandler(enabled = current != null) { goUp() }

    LaunchedEffect(current, refreshKey) {
        val dir = current?.second
        entries = if (dir == null) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                dir.listFiles()
                    ?.sortedWith(
                        compareBy<File> { !it.isDirectory }
                            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                    )
                    .orEmpty()
            }
        }
    }

    fun openFile(file: File) {
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            ToastUtil.showToast(context, "无法打开该文件")
            return
        }
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(intent) }
            .onFailure { ToastUtil.showToast(context, "没有可打开该文件的应用") }
    }

    @Composable
    fun fileRow(file: File, onClick: (() -> Unit)?, deletable: Boolean) {
        PrismRow(
            horizontalPadding = 0.dp,
            title = file.name,
            subtitle = if (file.isDirectory) "文件夹" else readableSize(file),
            leading = {
                Icon(
                    imageVector = if (file.isDirectory) {
                        Icons.Outlined.Folder
                    } else {
                        Icons.Outlined.Description
                    },
                    contentDescription = null,
                    tint = colors.secondaryLabel,
                    modifier = Modifier.size(22.dp),
                )
            },
            trailing = if (deletable) {
                {
                    IconButton(onClick = { deleteTarget = file }) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "删除 ${file.name}",
                            tint = colors.secondaryLabel,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                null
            },
            onClick = onClick,
        )
    }

    val currentPair = current
    SettingsPageScaffold(
        title = currentPair?.let { (root, dir) ->
            if (dir == root.dir) "应用文件" else dir.name
        } ?: "应用文件",
        onBack = { if (!goUp()) onBack() },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (currentPair == null) {
                roots.forEach { root ->
                    ScreenComponent.SettingsGroup(title = root.label) {
                        fileRow(root.dir, onClick = { current = root to root.dir }, deletable = false)
                    }
                }
            } else {
                val (root, dir) = currentPair
                val relative = dir.relativeToOrNull(root.dir)?.path.orEmpty()
                ScreenComponent.SettingsGroup(
                    title = if (relative.isEmpty()) root.label else "${root.label} / $relative",
                ) {
                    if (entries.isEmpty()) {
                        PrismRow(
                            horizontalPadding = 0.dp,
                            title = "目录为空",
                            subtitle = "此目录下没有文件",
                        )
                    } else {
                        entries.forEachIndexed { index, file ->
                            fileRow(
                                file,
                                onClick = {
                                    if (file.isDirectory) {
                                        if (isWithinAppFilesRoot(root.dir, file)) {
                                            current = root to file
                                        }
                                    } else {
                                        openFile(file)
                                    }
                                },
                                deletable = true,
                            )
                            if (index != entries.lastIndex) {
                                PrismRowDivider(startInset = 40.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        SettingsConfirmDialog(
            onDismissRequest = { deleteTarget = null },
            title = "删除文件",
            text = if (target.isDirectory) {
                "将删除文件夹「${target.name}」及其全部内容，此操作不可恢复。"
            } else {
                "将删除「${target.name}」，此操作不可恢复。"
            },
            confirmText = "删除",
            dismissText = "取消",
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        if (target.isDirectory) target.deleteRecursively() else target.delete()
                    }
                    if (!deleted) ToastUtil.showToast(context, "删除失败")
                    refreshKey++
                }
            },
        )
    }
}

private fun readableSize(file: File): String {
    val bytes = runCatching { file.length() }.getOrDefault(0L)
    return when {
        bytes >= 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024f / 1024f)
        bytes >= 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
