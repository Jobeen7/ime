// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.ui.theme.prism.PrismFixedColors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 主页仪表盘：品牌顶栏＋方案卡／设置卡两段（我的键盘已删、设置页迁主页，
 * 2026-12-25 他令）；设置签已删，底栏四签。
 * 数据全读真实值：目录名、今日统计、生效主题名、最近主布局；
 * 顶栏右两圆钮照实拍：键盘钮进启用引导、搜索钮进设置页分类。
 */
@Composable
fun HomeDashboard(
    onOpen: (String) -> Unit,
    onKeyboard: () -> Unit,
    onSearch: () -> Unit,
    deployRunning: Boolean,
    syncRunning: Boolean,
    onDeploy: () -> Unit,
    onSync: () -> Unit,
    onContentTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = prismColors
    val dirName = remember {
        SchemeDirs.currentDirName(context).let {
            if (it == SchemeDirs.INITIAL_DIR) "默认" else it
        }
    }
    val tapSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .then(
                if (onContentTap != null) {
                    Modifier.clickable(
                        interactionSource = tapSource,
                        indication = null,
                        onClick = onContentTap,
                    )
                } else {
                    Modifier
                },
            )
            // 底部 reserve 104dp。横向 16dp 只给内容列：品牌顶栏自带
            // 左 16 右 12（对端顶栏在内容列外），叠加会把左缘推到 32。
            .padding(bottom = 104.dp),
    ) {
        Spacer(
            Modifier.height(
                WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            ),
        )
        // 品牌顶栏照实拍：左星芒＋品牌名，右键盘/搜索两白色圆钮。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = colors.label,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Jime 输入法",
                style = prismType.title3,
                fontWeight = FontWeight.SemiBold,
                color = colors.label,
                modifier = Modifier.weight(1f),
            )
            HomeRoundButton(Icons.Outlined.Keyboard, "试打", onKeyboard)
            Spacer(Modifier.width(12.dp))
            HomeRoundButton(Icons.Outlined.Search, "搜索设置", onSearch)
        }

        // 内容列横向 16dp、无 spacedBy 叠加：段间距即 Spacer 本身
        // 12dp（皮肤区前 16dp），顶 Spacer 4dp。
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(4.dp))

        // 段1 方案卡：目录名＋部署/同步胶囊（与 FAB 同回调，重复入口）。
        PrismCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen("schema") },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            // 固定浅蓝块＋深蓝箭头，不随配色走（对端同值）。
                            .background(PrismFixedColors.heroChipBg, RoundedCornerShape(PrismCorner.corner14)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "→",
                            style = prismType.title3,
                            fontWeight = FontWeight.Bold,
                            color = PrismFixedColors.heroChipText,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = dirName,
                            style = prismType.body,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "当前方案目录 ›",
                            style = prismType.subheadline,
                            color = colors.secondaryLabel,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                HomePill(
                    text = if (deployRunning) "正在部署…" else "部署",
                    enabled = !deployRunning && !syncRunning,
                    onClick = onDeploy,
                )
                Spacer(Modifier.width(8.dp))
                HomePill(
                    text = if (syncRunning) "正在同步…" else "同步",
                    enabled = !deployRunning && !syncRunning,
                    onClick = onSync,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // 段2 设置卡：原设置页内容迁主页（2026-12-25 他令），
        // 行与设置根页同一数据同一行组件。
        PrismCard {
            val rows = settingsRootSections().flatMap { it.rows }
            rows.forEachIndexed { index, row ->
                com.jobeen.ime.ui.theme.prism.PrismRow(
                    title = row.title,
                    subtitle = row.subtitle,
                    leading = {
                        Icon(
                            imageVector = row.icon,
                            contentDescription = null,
                            tint = colors.secondaryLabel,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = { onOpen(row.key) },
                )
                if (index != rows.lastIndex) {
                    com.jobeen.ime.ui.theme.prism.PrismHairline(
                        modifier = Modifier.padding(start = 64.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun HomeRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val colors = prismColors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(if (colors.isDark) colors.fill else Color.White.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = colors.label, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun HomePill(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = prismColors
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(PrismCorner.lg))
                .background(colors.fill)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = text,
                style = prismType.subheadline,
                fontWeight = FontWeight.Medium,
                color = colors.label,
                maxLines = 1,
            )
        }
    }
}



