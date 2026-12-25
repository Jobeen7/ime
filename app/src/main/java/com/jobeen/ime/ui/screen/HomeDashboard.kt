// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.data.keyboard.theme.KeyboardTheme
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.data.manager.SchemeDirs
import com.jobeen.ime.input.stats.InputStats
import com.jobeen.ime.skin.library.MiniKeyKind
import com.jobeen.ime.skin.library.SkinColorMode
import com.jobeen.ime.skin.library.SkinLibraryPrefs
import com.jobeen.ime.skin.library.builtinPreviewRows
import com.jobeen.ime.skin.library.miniPreviewPalette
import com.jobeen.ime.skin.library.previewLayoutForName
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 主页仪表盘：品牌顶栏＋方案卡／我的键盘两段，
 * 只放两段；八分类组在设置页（底栏设置签），不在主页堆行。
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
    val stats = remember { InputStats.snapshot(InputStats.Period.DAY) }
    val dirName = remember {
        SchemeDirs.currentDirName(context).let {
            if (it == SchemeDirs.INITIAL_DIR) "默认" else it
        }
    }
    var colorMode by remember { mutableStateOf(SkinLibraryPrefs.getColorMode(context)) }
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (colorMode) {
        SkinColorMode.LIGHT -> false
        SkinColorMode.DARK -> true
        SkinColorMode.SYSTEM -> systemDark
    }
    val palette = remember(colorMode) {
        miniPreviewPalette(KeyboardColors.resolve(context))
    }
    val themeName = remember(colorMode) {
        KeyboardTheme.byId(
            KeyboardColors.effectiveBuiltinThemeId(
                colorMode,
                KeyboardManager.Keyboard.getThemeId(context),
                KeyboardManager.Keyboard.getLightThemeId(context),
                KeyboardManager.Keyboard.getDarkThemeId(context),
                systemDark,
            ),
        ).name
    }
    val previewRows = remember(stats.lastLayout) {
        builtinPreviewRows(previewLayoutForName(stats.lastLayout)).orEmpty()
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
                            .background(Color(0xFF9CC7F5), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "→",
                            style = prismType.title3,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1B3A6B),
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

        // 段2 我的键盘：真实配色与最近布局预览，当前使用读真值。
        PrismCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "我的键盘",
                        style = prismType.body,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.label,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "完整体验",
                        style = prismType.subheadline,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onKeyboard,
                        ),
                    )
                    PrismChevron()
                }
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(PrismCorner.md))
                        .background(palette.background)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen("skin") }
                        .padding(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        listOf(
                            Icons.Outlined.ContentPaste,
                            Icons.Outlined.SentimentSatisfied,
                            Icons.Outlined.Mic,
                            Icons.Outlined.Translate,
                            Icons.Outlined.Settings,
                            Icons.Outlined.Keyboard,
                        ).forEach { icon ->
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = palette.candidateText,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    previewRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            row.forEach { key ->
                                val fill = when (key.kind) {
                                    MiniKeyKind.KEY -> palette.key
                                    MiniKeyKind.SPECIAL -> palette.special
                                    MiniKeyKind.ACCENT -> palette.accent
                                }
                                val textColor = when (key.kind) {
                                    MiniKeyKind.KEY -> palette.keyText
                                    MiniKeyKind.SPECIAL -> palette.specialText
                                    MiniKeyKind.ACCENT -> palette.accentText
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(key.weight.coerceAtLeast(0.01f))
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(fill),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = key.label,
                                        style = prismType.caption1,
                                        fontWeight = FontWeight.Medium,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "当前使用 · $themeName",
                        style = prismType.footnote,
                        color = colors.secondaryLabel,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(colors.fill)
                            .padding(4.dp),
                    ) {
                        ModeButton(
                            selected = !effectiveDark,
                            onClick = {
                                colorMode = SkinColorMode.LIGHT
                                SkinLibraryPrefs.setColorMode(
                                    context,
                                    SkinColorMode.LIGHT,
                                    syncAppAppearance = false,
                                )
                            },
                        ) {
                            Icon(
                                Icons.Outlined.LightMode,
                                contentDescription = "浅色",
                                tint = colors.label,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        ModeButton(
                            selected = effectiveDark,
                            onClick = {
                                colorMode = SkinColorMode.DARK
                                SkinLibraryPrefs.setColorMode(
                                    context,
                                    SkinColorMode.DARK,
                                    syncAppAppearance = false,
                                )
                            },
                        ) {
                            Icon(
                                Icons.Outlined.DarkMode,
                                contentDescription = "深色",
                                tint = colors.label,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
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



@Composable
private fun ModeButton(
    selected: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(
                if (selected) Color.White.copy(alpha = 0.18f) else Color.Transparent,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
