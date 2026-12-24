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
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Style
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
import androidx.compose.ui.text.style.TextAlign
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
import com.jobeen.ime.skin.library.SkinMiniPreview
import com.jobeen.ime.skin.library.builtinPreviewRows
import com.jobeen.ime.skin.library.miniPreviewPalette
import com.jobeen.ime.skin.library.previewLayoutForName
import com.jobeen.ime.ui.theme.prism.GlassStyle
import com.jobeen.ime.ui.theme.prism.GlassSurface
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.PrismHairline
import com.jobeen.ime.ui.theme.prism.PrismMoreButton
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import java.util.Locale
import kotlin.math.roundToLong

/**
 * 主页仪表盘（全改批）：品牌顶栏＋方案卡／今日统计／我的键盘／皮肤区四段，
 * 段下八分类组同页合并（入口零增减）。
 * 数据全读真实值：目录名、今日统计、生效主题名、最近主布局；
 * 无试打／搜索入口（新增功能不加），顶栏右保留横三点菜单。
 */
@Composable
fun HomeDashboard(
    onOpen: (String) -> Unit,
    onMenu: () -> Unit,
    deployRunning: Boolean,
    syncRunning: Boolean,
    onDeploy: () -> Unit,
    onSync: () -> Unit,
    onContentTap: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = prismColors
    val stats = remember { InputStats.snapshot(InputStats.Period.DAY) }
    val streak = remember { InputStats.homeStreakDays() }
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
        // 品牌顶栏：左图标＋品牌名，右横三点（试打/搜索为新增功能，不加，
        // 残余：对端右端为试打＋搜索两钮，此处保留横三点菜单）。
        // padding 左 16 右 12 上 8 下 4、无固定高，图标 label 色。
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
            PrismMoreButton(contentDescription = "更多", onClick = onMenu)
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

        // 段2 今日统计卡：整卡进输入统计页。
        PrismCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpen("stats") }
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "输入统计 · 今日输入",
                        style = prismType.subheadline,
                        color = colors.secondaryLabel,
                        modifier = Modifier.weight(1f),
                    )
                    HomeBadge(
                        "有效 ${stats.total.typingMs / 1000} 秒 · 连续 $streak 天",
                    )
                    Spacer(Modifier.width(6.dp))
                    PrismChevron()
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${stats.total.chars}",
                        style = prismType.largeTitle,
                        fontWeight = FontWeight.Bold,
                        color = colors.label,
                    )
                    Text(
                        text = "字",
                        style = prismType.body,
                        color = colors.label,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    HomeBadge("共 ${stats.total.commits} 次上屏")
                }
                Spacer(Modifier.height(12.dp))
                PrismHairline()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                ) {
                    HomeMetric(
                        "均速",
                        stats.avgSpeed?.roundToLong()?.toString() ?: "—",
                        "字/分",
                        Modifier.weight(1f),
                    )
                    HomeMetric(
                        "击键",
                        if (stats.total.typingMs > 0) {
                            String.format(
                                Locale.US,
                                "%.1f",
                                stats.total.keypresses * 1000.0 / stats.total.typingMs,
                            )
                        } else {
                            "—"
                        },
                        "键/秒",
                        Modifier.weight(1f),
                    )
                    HomeMetric(
                        "码长",
                        if (stats.total.chars > 0) {
                            String.format(
                                Locale.US,
                                "%.1f",
                                stats.total.keypresses.toDouble() / stats.total.chars,
                            )
                        } else {
                            "—"
                        },
                        "键/字",
                        Modifier.weight(1f),
                    )
                    HomeMetric(
                        "键准",
                        stats.accuracy?.let { "${(it * 100).roundToLong()}%" } ?: "—",
                        "回改 ${stats.total.corrections}",
                        Modifier.weight(1f),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // 段3 我的键盘：真实配色与最近布局预览，当前使用读真值。
        PrismCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Text(
                    text = "我的键盘",
                    style = prismType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.label,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(PrismCorner.md))
                        .background(palette.background)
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
                                SkinLibraryPrefs.setColorMode(context, SkinColorMode.LIGHT)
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
                                SkinLibraryPrefs.setColorMode(context, SkinColorMode.DARK)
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
        Spacer(Modifier.height(16.dp))

        // 段4 皮肤区：当前皮肤真名＋浏览入口，两卡都进皮肤页。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onOpen("skin") }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "键盘皮肤",
                style = prismType.body,
                fontWeight = FontWeight.SemiBold,
                color = colors.label,
                modifier = Modifier.weight(1f),
            )
            PrismChevron()
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassSurface(
                modifier = Modifier.weight(1f),
                cornerRadius = PrismCorner.menu,
                style = GlassStyle.regular(colors.isDark),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen("skin") }
                        .padding(10.dp),
                ) {
                    SkinMiniPreview(palette = palette)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = themeName,
                        style = prismType.footnote,
                        fontWeight = FontWeight.Medium,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            GlassSurface(
                modifier = Modifier.weight(1f),
                cornerRadius = PrismCorner.menu,
                style = GlassStyle.regular(colors.isDark),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen("skin") }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Style,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "浏览皮肤、图标主题与主题样式",
                        style = prismType.footnote,
                        color = colors.secondaryLabel,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // 主页与设置合并：分类八组同页，分类名/顺序/含项整套按
        // 参照八任务分类；组标题卡内 headline 17 半粗（上 12 下 16），
        // 图标 22dp、分隔线距卡边 64dp、组间 12dp。无独立设置页。
        settingsPageSections().forEach { section ->
            Spacer(Modifier.height(12.dp))
            PrismCard {
                Text(
                    text = section.title,
                    style = prismType.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.label,
                    modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
                )
                section.rows.forEachIndexed { index, row ->
                    PrismRow(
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
                    if (index != section.rows.lastIndex) {
                        PrismHairline(modifier = Modifier.padding(start = 64.dp))
                    }
                }
            }
        }
        }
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
private fun HomeBadge(text: String) {
    val colors = prismColors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.fill)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = prismType.caption1,
            color = colors.secondaryLabel,
            maxLines = 1,
        )
    }
}

@Composable
private fun HomeMetric(title: String, value: String, unit: String, modifier: Modifier) {
    val colors = prismColors
    // 四指标居中列：题 footnote 13、值 title3 20 半粗、单位 caption1。
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = title, style = prismType.footnote, color = colors.secondaryLabel, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = prismType.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.label,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = unit,
            style = prismType.caption1,
            color = colors.secondaryLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
