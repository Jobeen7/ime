// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.SchemeDownload
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.theme.LocalMonetCardColor

/**
 * 方案管理页的下载子页（从 SchemaSettingsScreen 拆出，业务逻辑不动）：
 * 下载表单 / 下载列表 / 下载进行中 / 下载错误。
 * 下载错误与目录迁移失败共用 [SchemaErrorCard]（警示色例外，见下）。
 */

/** 下载阶段结果：成功即已落到临时 zip；失败带口径与 HTTP 状态码。 */
internal sealed interface DownloadOutcome {
    data object Success : DownloadOutcome
    data class Failed(
        val kind: SchemeDownload.DownloadErrorKind,
        val httpCode: Int,
    ) : DownloadOutcome
}

/** 下载错误页状态。 */
data class DownloadErrorState(
    val kind: SchemeDownload.DownloadErrorKind,
    val httpCode: Int,
)

/** 下载表单校验错误（界面据此映射文案，不直接拼字符串进状态）。 */
enum class DownloadFormError {
    EMPTY_NAME,
    BAD_URL,
    BAD_HEADER,
}

@Composable
internal fun downloadFormErrorText(error: DownloadFormError): String = when (error) {
    DownloadFormError.EMPTY_NAME -> stringResource(R.string.schema_download_error_empty_name)
    DownloadFormError.BAD_URL -> stringResource(R.string.schema_download_error_url)
    DownloadFormError.BAD_HEADER -> stringResource(R.string.schema_download_error_header)
}

@Composable
internal fun downloadErrorText(error: DownloadErrorState): String = when (error.kind) {
    SchemeDownload.DownloadErrorKind.NETWORK ->
        stringResource(R.string.schema_download_error_network)
    SchemeDownload.DownloadErrorKind.HTTP_STATUS ->
        stringResource(R.string.schema_download_error_http, error.httpCode)
    SchemeDownload.DownloadErrorKind.REDIRECT_DOWNGRADE ->
        stringResource(R.string.schema_download_error_redirect)
    // 体积上限与导入同口径、同一文案（zip ≤ 256MiB）。
    SchemeDownload.DownloadErrorKind.TOO_LARGE ->
        stringResource(R.string.schema_import_error_too_large)
    SchemeDownload.DownloadErrorKind.INCOMPLETE ->
        stringResource(R.string.schema_download_error_incomplete)
}

internal fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * 共享错误卡（警示色例外）：errorContainer 底＋错误色文字＋重试按钮，
 * 下载错误页与目录迁移失败卡共用同一卡＋同一重试按钮样式。
 */
@Composable
fun SchemaErrorCard(
    title: String?,
    message: String,
    onRetry: (() -> Unit)?,
    retryText: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (onRetry != null) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(retryText)
                }
            }
        }
    }
}

/** 下载表单：名 / 地址用 OutlinedTextField，错误贴到对应字段的 supportingText。 */
@Composable
fun DownloadFormContent(
    name: String,
    url: String,
    headers: List<Pair<String, String>>,
    error: DownloadFormError?,
    onNameChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onHeaderChange: (Int, Pair<String, String>) -> Unit,
    onAddHeader: () -> Unit,
    onRemoveHeader: (Int) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        GroupCard {
            OutlinedTextField(
                shape = MaterialTheme.shapes.medium,
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.schema_download_name)) },
                supportingText = if (error == DownloadFormError.EMPTY_NAME) {
                    { Text(downloadFormErrorText(DownloadFormError.EMPTY_NAME)) }
                } else {
                    null
                },
                isError = error == DownloadFormError.EMPTY_NAME,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                shape = MaterialTheme.shapes.medium,
                value = url,
                onValueChange = onUrlChange,
                label = { Text(stringResource(R.string.schema_download_url)) },
                supportingText = if (error == DownloadFormError.BAD_URL) {
                    { Text(downloadFormErrorText(DownloadFormError.BAD_URL)) }
                } else {
                    null
                },
                isError = error == DownloadFormError.BAD_URL,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GroupCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.schema_download_header),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onAddHeader) {
                        Text(stringResource(R.string.schema_download_add_header))
                    }
                }
                headers.forEachIndexed { index, header ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.medium,
                            value = header.first,
                            onValueChange = { value ->
                                onHeaderChange(index, value to header.second)
                            },
                            label = { Text(stringResource(R.string.schema_download_header_name)) },
                            supportingText = if (error == DownloadFormError.BAD_HEADER && index == 0) {
                                { Text(downloadFormErrorText(DownloadFormError.BAD_HEADER)) }
                            } else {
                                null
                            },
                            isError = error == DownloadFormError.BAD_HEADER,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        OutlinedTextField(
                            shape = MaterialTheme.shapes.medium,
                            value = header.second,
                            onValueChange = { value ->
                                onHeaderChange(index, header.first to value)
                            },
                            label = { Text(stringResource(R.string.schema_download_header_value)) },
                            isError = error == DownloadFormError.BAD_HEADER,
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.IconButton(
                            onClick = { onRemoveHeader(index) },
                            enabled = headers.size > 1,
                            modifier = Modifier.size(48.dp),
                        ) {
                            androidx.compose.material3.Icon(
                                Icons.Filled.Close,
                                contentDescription = stringResource(
                                    R.string.schema_download_header_remove,
                                ),
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        // 保存用默认 Button 颜色，不再用 inverseSurface/inverseOnSurface。
        Button(
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
        ) {
            Text(stringResource(R.string.schema_download_save))
        }
        TextButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.schema_download_cancel))
        }
    }
}

/** 下载列表：LazyColumn；行只留下载按钮一个入口（删行是独立的删除按钮）。 */
@Composable
fun DownloadListContent(
    entries: List<SchemeDownload.DownloadEntry>,
    onDownload: (SchemeDownload.DownloadEntry) -> Unit,
    onDelete: (SchemeDownload.DownloadEntry) -> Unit,
) {
    if (entries.isEmpty()) {
        Text(
            text = stringResource(R.string.schema_download_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        return
    }
    // 一张卡的视觉、逐行懒组合：首／尾行圆角、中间行直角。
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        itemsIndexed(entries) { index, entry ->
            val shape = when {
                entries.size == 1 -> MaterialTheme.shapes.large
                index == 0 -> RoundedCornerShape(
                    topStart = 16.dp, topEnd = 16.dp,
                )
                index == entries.lastIndex -> RoundedCornerShape(
                    bottomStart = 16.dp, bottomEnd = 16.dp,
                )
                else -> RoundedCornerShape(0.dp)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(LocalMonetCardColor.current, shape)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = entry.url,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                androidx.compose.material3.IconButton(
                    onClick = { onDownload(entry) },
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            MaterialTheme.colorScheme.primary,
                            CircleShape,
                        ),
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Download,
                        contentDescription = stringResource(
                            R.string.schema_download_row_download,
                        ),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
                androidx.compose.material3.IconButton(
                    onClick = { onDelete(entry) },
                    modifier = Modifier.size(48.dp),
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(
                            R.string.ui_schema_download_delete_desc,
                        ),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 下载进行中：进度条＋字节数＋取消按钮（取消无确认，尚未安装）。 */
@Composable
fun DownloadProgressContent(
    name: String,
    bytes: Long,
    total: Long,
    onCancel: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.schema_download_downloading),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (total > 0) {
            LinearProgressIndicator(
                progress = { (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = formatSize(bytes) + " / " + formatSize(total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(
                text = formatSize(bytes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onCancel,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.schema_download_cancel_download))
        }
    }
}

/** 下载错误页：与迁移失败卡共用的错误卡＋“重试下载”＋关闭。 */
@Composable
fun DownloadErrorContent(
    error: DownloadErrorState,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Spacer(Modifier.height(16.dp))
        SchemaErrorCard(
            title = null,
            message = downloadErrorText(error),
            onRetry = onRetry,
            retryText = stringResource(R.string.ui_schema_download_retry),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onClose,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.schema_banner_close))
        }
    }
}
