package com.jobeen.ime.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 开源许可查看页：读取构建时由 syncLicenses 从仓库根目录单源同步进
 * assets/licenses/ 的文件。首层是文件列表（索引 THIRD_PARTY_NOTICES.md
 * 在最前），点开看全文（纯文本原样展示，不做 Markdown 渲染）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenseScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<Pair<String, Long?>>>(emptyList()) }
    var filesLoaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var detailText by remember { mutableStateOf("") }
    var detailLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        files = withContext(Dispatchers.IO) {
            val names = context.assets.list("licenses")?.toList().orEmpty()
            // 索引排最前，其余按文件名排序
            names.sortedWith(compareBy({ it != INDEX_FILE }, { it }))
                .map { name ->
                    // 副标题用文件大小：标题已是文件名，不再重复写全名。
                    val size = runCatching {
                        context.assets.open("licenses/$name").use { it.available().toLong() }
                    }.getOrNull()
                    name to size
                }
        }
        filesLoaded = true
    }
    LaunchedEffect(selected) {
        val name = selected ?: return@LaunchedEffect
        // 切详情时保留旧文，只在上方放进度条，避免闪一下空白。
        detailLoading = true
        detailText = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
            }.getOrDefault("")
        }
        detailLoading = false
    }

    SettingsPageLazyScaffold(
        title = stringResource(R.string.open_source_licenses),
        onBack = { if (selected != null) selected = null else onBack() },
    ) {
        if (selected == null) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!filesLoaded) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                            Text(
                                text = stringResource(R.string.ui_license_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (files.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.ui_license_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                        )
                    }
                } else {
                    item {
                        GroupCard {
                            files.forEach { (name, size) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selected = name }
                                        .padding(vertical = 14.dp),
                                ) {
                                    Text(
                                        text = if (name == INDEX_FILE) {
                                            stringResource(R.string.licenses_index)
                                        } else {
                                            name.removeSuffix(".txt")
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    val subtitle = if (name == INDEX_FILE) {
                                        stringResource(R.string.ui_license_index_desc)
                                    } else {
                                        size?.let {
                                            android.text.format.Formatter.formatFileSize(
                                                context, it,
                                            )
                                        }
                                    }
                                    if (subtitle != null) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val name = selected
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (name == INDEX_FILE) {
                            stringResource(R.string.licenses_index)
                        } else {
                            name?.removeSuffix(".txt").orEmpty()
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    val copiedLabel = stringResource(R.string.copied)
                    val licensesLabel = stringResource(R.string.open_source_licenses)
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(
                                Context.CLIPBOARD_SERVICE,
                            ) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText(
                                    licensesLabel,
                                    detailText,
                                ),
                            )
                            Toast.makeText(context, copiedLabel, Toast.LENGTH_SHORT).show()
                        },
                        enabled = detailText.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.ui_license_copy))
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (detailLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = detailText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private const val INDEX_FILE = "THIRD_PARTY_NOTICES.md"
