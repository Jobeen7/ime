// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.engine.rime.data.DataManager
import com.jobeen.ime.ui.theme.LocalMonetCardColor
import java.io.File

/**
 * 方案目录浏览页（从 SchemaSettingsScreen 拆出，业务逻辑不动）：
 * 列表 = 根下各方案目录（名 + 方案数 + 当前标识），点行进详情；
 * 详情 = 面包屑 + 该目录方案表 + 底部栏（当前方案目录 + 使用此文件夹）。
 * 使用 = 整套切换并重新部署（调用方 switchDirectory，失败自动回滚）。
 * 列表与详情一律 LazyColumn＋items。
 */
@Composable
fun SchemeDirBrowserContent(
    currentDir: String,
    detailDir: String?,
    onOpenDetail: (String) -> Unit,
    onBackToList: (String) -> Unit,
    switching: Boolean,
    onUseDir: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val root = DataManager.schemeDirsRoot
    // 浏览器每次打开都是新组合；切换成功即关页，失败时列表不变，无需动态刷新。
    val dirs = remember { SchemeDirs.listDirs(root) }
    val navigable = stringResource(R.string.ui_schema_dir_navigable)
    Column(modifier = modifier) {
        if (detailDir == null) {
            if (dirs.isEmpty()) {
                Text(
                    stringResource(R.string.schema_dir_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    itemsIndexed(dirs) { index, dir ->
                        val name = dir.name
                        val count = SchemeDirs.schemesInDir(dir).size
                        val shape = when {
                            dirs.size == 1 -> MaterialTheme.shapes.large
                            index == 0 -> RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                            )
                            index == dirs.lastIndex -> RoundedCornerShape(
                                bottomStart = 16.dp, bottomEnd = 16.dp,
                            )
                            else -> RoundedCornerShape(0.dp)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalMonetCardColor.current, shape)
                                .semantics(mergeDescendants = true) {
                                    stateDescription = navigable
                                }
                                .clickable { onOpenDetail(name) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Icon(
                                Icons.Filled.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = dirDisplayName(name),
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.schema_dir_schemes, count),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (name == currentDir) {
                                Text(
                                    text = stringResource(R.string.schema_dir_current_badge),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            androidx.compose.material3.Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    .copy(alpha = 0.3f),
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                item {
                    Text(
                        text = stringResource(
                            R.string.schema_dir_breadcrumb,
                            dirDisplayName(detailDir),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                val schemes = SchemeDirs.schemesInDir(File(root, detailDir))
                if (schemes.isEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.schema_dir_empty_schemes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    itemsIndexed(schemes) { index, id ->
                        val shape = when {
                            schemes.size == 1 -> MaterialTheme.shapes.large
                            index == 0 -> RoundedCornerShape(
                                topStart = 16.dp, topEnd = 16.dp,
                            )
                            index == schemes.lastIndex -> RoundedCornerShape(
                                bottomStart = 16.dp, bottomEnd = 16.dp,
                            )
                            else -> RoundedCornerShape(0.dp)
                        }
                        Text(
                            text = id,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(LocalMonetCardColor.current, shape)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
        // 底部栏：当前方案目录 + 使用此文件夹；列表层
        // 无选中目标时按钮置灰，详情层选中非当前目录时可用。
        if (switching) {
            Text(
                stringResource(R.string.schema_dir_switching),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.schema_dir_current, dirDisplayName(currentDir)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val target = detailDir ?: return@Button
                    onUseDir(target)
                },
                enabled = detailDir != null && detailDir != currentDir && !switching,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.schema_dir_use))
            }
        }
    }
}

@Composable
private fun dirDisplayName(name: String): String =
    if (name == SchemeDirs.INITIAL_DIR) {
        stringResource(R.string.schema_dir_default_name)
    } else {
        name
    }
