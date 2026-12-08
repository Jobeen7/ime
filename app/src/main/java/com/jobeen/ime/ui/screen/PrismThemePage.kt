// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jobeen.ime.ui.theme.AppAppearanceMode
import com.jobeen.ime.ui.theme.prism.LiquidGlassMode
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismMetrics
import com.jobeen.ime.ui.theme.prism.PrismPalette
import com.jobeen.ime.ui.theme.prism.PrismPaletteStore
import com.jobeen.ime.ui.theme.prism.PrismPalettes
import com.jobeen.ime.ui.theme.prism.PrismThemeSettings
import com.jobeen.ime.ui.theme.prism.TabAnimation
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 上游 `lib/views/theme.dart` 的 ThemeView，逐项移植到 jime 的外观页。
 *
 * 版式也按上游移植：每一项是一张「小屏预览 + 名称 + 选中勾」的行
 * （上游 的 `PreviewChoiceGroup` + `MiniScreenThumb`），
 * 顶部先给一张当前主题的实时预览卡（`ThemeLivePreview`）。
 */
@Composable
fun PrismThemePage(
    mode: AppAppearanceMode,
    onModeChange: (AppAppearanceMode) -> Unit,
) {
    val context = LocalContext.current
    val colors = prismColors
    val accent = MaterialTheme.colorScheme.primary
    PrismThemeSettings.ensureLoaded(context)
    var showEnlargedPreview by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        // ---- ThemeLivePreview ----
        // 点一下开放大预览对话框（2026-12-08 用户定）。
        PrismCard(
            modifier = Modifier.clickable(onClick = { showEnlargedPreview = true }),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThemeLivePreviewThumb(modifier = Modifier.height(64.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("主题预览", style = prismType.headline, color = colors.label)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = listOf(
                            if (colors.isDark) "深色" else "浅色",
                            if (PrismThemeSettings.pureBlack) "纯黑" else "标准",
                            PrismThemeSettings.liquidGlass.label + "玻璃",
                            if (PrismThemeSettings.floatingBar) "悬浮底栏" else "停靠底栏",
                        ).joinToString(" · "),
                        style = prismType.footnote,
                        color = colors.secondaryLabel,
                    )
                }
            }
        }
        Spacer(Modifier.height(PrismMetrics.listSectionGap))

        // ---- _ThemeModeItem ----
        ChoiceGroup("主题模式") {
            ChoiceRow(
                label = "跟随系统",
                selected = mode == AppAppearanceMode.FOLLOW_SYSTEM,
                onClick = { onModeChange(AppAppearanceMode.FOLLOW_SYSTEM) },
                thumb = {
                    MiniScreenThumb(
                        dark = colors.isDark, accent = accent, split = true,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
            ChoiceRow(
                label = "浅色",
                selected = mode == AppAppearanceMode.LIGHT,
                onClick = { onModeChange(AppAppearanceMode.LIGHT) },
                thumb = {
                    MiniScreenThumb(
                        dark = false, accent = accent,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
            ChoiceRow(
                label = "深色",
                selected = mode == AppAppearanceMode.DARK,
                onClick = { onModeChange(AppAppearanceMode.DARK) },
                thumb = {
                    MiniScreenThumb(
                        dark = true, accent = accent,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
        }

        // ---- _PureBlackItem ----
        ChoiceGroup("深色模式") {
            ChoiceRow(
                label = "标准",
                selected = !PrismThemeSettings.pureBlack,
                onClick = { PrismThemeSettings.setPureBlack(context, false) },
                thumb = {
                    MiniScreenThumb(
                        dark = true, accent = accent,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
            ChoiceRow(
                label = "纯黑",
                selected = PrismThemeSettings.pureBlack,
                onClick = { PrismThemeSettings.setPureBlack(context, true) },
                thumb = {
                    MiniScreenThumb(
                        dark = true, accent = accent, pureBlack = true,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
        }

        // ---- _PrimaryColorItem ----
        ChoiceGroup("主题色") {
            PaletteRow()
        }

        // ---- _NavigationBarItem ----
        ChoiceGroup("导航栏") {
            ChoiceRow(
                label = "悬浮",
                selected = PrismThemeSettings.floatingBar,
                onClick = { PrismThemeSettings.setFloatingBar(context, true) },
                thumb = {
                    MiniScreenThumb(
                        dark = colors.isDark, accent = accent, floatingBar = true,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
            ChoiceRow(
                label = "停靠",
                selected = !PrismThemeSettings.floatingBar,
                onClick = { PrismThemeSettings.setFloatingBar(context, false) },
                thumb = {
                    MiniScreenThumb(
                        dark = colors.isDark, accent = accent, floatingBar = false,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
        }

        // ---- _TabAnimationItem ----
        ChoiceGroup("标签动画") {
            ChoiceRow(
                label = "滑动",
                selected = PrismThemeSettings.tabAnimation == TabAnimation.SLIDE,
                onClick = { PrismThemeSettings.setTabAnimation(context, TabAnimation.SLIDE) },
                thumb = {
                    MiniScreenThumb(
                        dark = colors.isDark, accent = accent,
                        tabAnimation = TabAnimation.SLIDE,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
            ChoiceRow(
                label = "淡入",
                selected = PrismThemeSettings.tabAnimation == TabAnimation.FADE,
                onClick = { PrismThemeSettings.setTabAnimation(context, TabAnimation.FADE) },
                thumb = {
                    MiniScreenThumb(
                        dark = colors.isDark, accent = accent,
                        tabAnimation = TabAnimation.FADE,
                        selectedIndex = 1, modifier = Modifier.height(30.dp),
                    )
                },
            )
        }

        // ---- _LiquidGlassItem ----
        ChoiceGroup("液态玻璃") {
            LiquidGlassMode.entries.forEach { item ->
                ChoiceRow(
                    label = item.label,
                    selected = PrismThemeSettings.liquidGlass == item,
                    onClick = { PrismThemeSettings.setLiquidGlass(context, item) },
                    thumb = {
                        MiniScreenThumb(
                            dark = colors.isDark, accent = accent,
                            glass = item != LiquidGlassMode.NONE,
                            ultra = item == LiquidGlassMode.ULTRA,
                            selectedIndex = 1, modifier = Modifier.height(30.dp),
                        )
                    },
                )
            }
        }

        // ---- _FontFamilyItem ---- 已删（2026-12-08）：字体段与主页键盘字体
        // 同到一页（字体分组），属重复入口；字体页本身未删，仍从主页／
        // 分类列表进。
        // ---- _TextScaleFactorItem ----
        ChoiceGroup("字号") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${(PrismThemeSettings.textScale * 100).toInt()}%",
                    style = prismType.body,
                    color = colors.label,
                    modifier = Modifier.width(56.dp),
                )
                com.jobeen.ime.ui.theme.prism.PrismSlider(
                    value = PrismThemeSettings.textScale,
                    onValueChange = { PrismThemeSettings.setTextScale(context, it) },
                    valueRange = 0.85f..1.3f,
                    steps = 8,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(PrismMetrics.listSectionGap))
    }

    // ---- 主题预览放大：只放放大后的同一份预览，不加主题切换、
    // 不加皮肤库入口、不加别的按钮；点空白处／返回键关（纯 Dialog
    // 口径，与皮肤库页的图片对话框一致）。
    if (showEnlargedPreview) {
        Dialog(
            onDismissRequest = { showEnlargedPreview = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            ThemeLivePreviewThumb(modifier = Modifier.height(360.dp))
        }
    }
}

/**
 * 当前主题的实时小屏预览：卡片与放大对话框共用同一处渲染、同一份
 * 主题数据，放大只是换个尺寸，不另写一套预览。
 */
@Composable
private fun ThemeLivePreviewThumb(modifier: Modifier = Modifier) {
    MiniScreenThumb(
        dark = prismColors.isDark,
        accent = MaterialTheme.colorScheme.primary,
        pureBlack = PrismThemeSettings.pureBlack,
        floatingBar = PrismThemeSettings.floatingBar,
        glass = PrismThemeSettings.liquidGlass != LiquidGlassMode.NONE,
        selectedIndex = 1,
        modifier = modifier,
    )
}

/** 分组标题 + 一张玻璃卡，对应 上游 的 `InfoHeader` + `generateGroup`。 */
@Composable
private fun ChoiceGroup(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        style = prismType.footnote,
        color = prismColors.secondaryLabel,
        modifier = Modifier.padding(
            start = PrismMetrics.listRowHorizontalPadding,
            bottom = PrismMetrics.listHeaderGap,
        ),
    )
    PrismCard { content() }
    Spacer(Modifier.height(PrismMetrics.listSectionGap))
}

/** 一行选择项：小屏预览 + 名称 + 选中勾。 */
@Composable
private fun ChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    thumb: @Composable () -> Unit,
) {
    val colors = prismColors
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = PrismMetrics.listRowHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(56.dp)) { thumb() }
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = prismType.body,
            color = colors.label,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 九套配色（上游 的 primaryColors 色板）。 */
@Composable
private fun PaletteRow() {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrismPalettes.forEachIndexed { index, palette ->
            PaletteDot(
                palette = palette,
                selected = PrismPaletteStore.index == index,
                onClick = { PrismPaletteStore.select(context, index) },
            )
        }
    }
}

@Composable
private fun PaletteDot(palette: PrismPalette, selected: Boolean, onClick: () -> Unit) {
    // 莫奈格要显示壁纸真实主色，而不是 accent 兜底色，否则九格里它看不出
    // 和固定色的区别（点下去却整屏变色，反差很奇怪）。
    val dotColor = if (palette.dynamic) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val dark = prismColors.isDark
        androidx.compose.runtime.remember(dark) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                runCatching {
                    if (dark) {
                        androidx.compose.material3.dynamicDarkColorScheme(context).primary
                    } else {
                        androidx.compose.material3.dynamicLightColorScheme(context).primary
                    }
                }.getOrDefault(palette.accent)
            } else {
                palette.accent
            }
        }
    } else {
        palette.accent
    }
    Box(
        Modifier
            .size(if (selected) 32.dp else 26.dp)
            .clip(RoundedCornerShape(50))
            .background(dotColor)
            .then(
                // 选中用外描边而不是「大一圈的同色底」：莫奈格的点本身就是
                // primary，套同色环等于没提示；描边取文字色，两套主题都清楚。
                if (selected) {
                    Modifier.border(2.dp, prismColors.label, RoundedCornerShape(50))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick),
    )
}

/**
 * 小屏预览：上游 的 `MiniScreen`。
 *
 * 96×128 的逻辑画面按目标高度等比缩放，画三行列表 + 一条底栏；
 * 底栏的悬浮/停靠、玻璃/纯色、滑动/淡入都直接影响这一小块画面，
 * 于是「这一项选下去长什么样」不用点进去就能看到。
 */
@Composable
fun MiniScreenThumb(
    dark: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    pureBlack: Boolean = false,
    floatingBar: Boolean = true,
    glass: Boolean = true,
    ultra: Boolean = false,
    split: Boolean = false,
    tabAnimation: TabAnimation = TabAnimation.SLIDE,
    selectedIndex: Int = 1,
) {
    Box(modifier.aspectRatio(3f / 4f).clip(RoundedCornerShape(7.dp))) {
        Canvas(Modifier.fillMaxSize()) {
            drawMiniScreen(
                dark = dark, accent = accent, pureBlack = pureBlack,
                floatingBar = floatingBar, glass = glass, ultra = ultra,
                split = split, tabAnimation = tabAnimation, selectedIndex = selectedIndex,
            )
        }
    }
}

private fun DrawScope.drawMiniScreen(
    dark: Boolean,
    accent: Color,
    pureBlack: Boolean,
    floatingBar: Boolean,
    glass: Boolean,
    ultra: Boolean,
    split: Boolean,
    tabAnimation: TabAnimation,
    selectedIndex: Int,
) {
    val w = size.width
    val h = size.height
    val radius = w * 0.10f
    val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(radius))) }
    clipPath(clip) {
        if (split) {
            drawScreenBody(0f, w / 2f, h, false, accent, false, glass, ultra, tabAnimation, selectedIndex, floatingBar)
            drawScreenBody(w / 2f, w / 2f, h, true, accent, pureBlack, glass, ultra, tabAnimation, selectedIndex, floatingBar)
        } else {
            drawScreenBody(0f, w, h, dark, accent, pureBlack, glass, ultra, tabAnimation, selectedIndex, floatingBar)
        }
    }
    drawRoundRect(
        color = if (dark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f),
        cornerRadius = CornerRadius(radius),
        style = Stroke(width = 1f),
    )
    // 玻璃档位多一道内侧边光，纯色档位没有——这正是两者的差别
    if (glass) {
        drawRoundRect(
            color = Color.White.copy(alpha = if (dark) 0.24f else 0.60f),
            topLeft = Offset(0.6f, 0.6f),
            size = Size(w - 1.2f, h - 1.2f),
            cornerRadius = CornerRadius(radius),
            style = Stroke(width = 1.2f),
        )
    }
}

private fun DrawScope.drawScreenBody(
    x: Float,
    width: Float,
    h: Float,
    dark: Boolean,
    accent: Color,
    pureBlack: Boolean,
    glass: Boolean,
    ultra: Boolean,
    tabAnimation: TabAnimation,
    selectedIndex: Int,
    floatingBar: Boolean,
) {
    val baseTop = when {
        dark && pureBlack -> Color(0xFF000000)
        dark -> lerp(Color(0xFF0D1319), accent, if (ultra) 0.26f else 0.16f)
        else -> lerp(Color(0xFFFFFFFF), accent, if (ultra) 0.20f else 0.12f)
    }
    val baseBottom = when {
        dark && pureBlack -> Color(0xFF000000)
        dark -> lerp(Color(0xFF141B22), accent, 0.06f)
        else -> lerp(Color(0xFFE7EEF6), accent, if (ultra) 0.30f else 0.20f)
    }
    drawRect(
        brush = Brush.verticalGradient(listOf(baseTop, baseBottom)),
        topLeft = Offset(x, 0f),
        size = Size(width, h),
    )
    val rowColor = when {
        dark -> Color.White.copy(alpha = if (glass) 0.13f else 0.09f)
        else -> Color.White.copy(alpha = if (glass) 0.78f else 0.95f)
    }
    val padX = width * 0.10f
    val rowH = h * 0.085f
    var y = h * 0.16f
    repeat(3) {
        drawRoundRect(
            color = rowColor,
            topLeft = Offset(x + padX, y),
            size = Size(width - padX * 2f, rowH),
            cornerRadius = CornerRadius(rowH * 0.35f),
        )
        y += rowH + h * 0.055f
    }
    val barH = h * 0.115f
    val barY = h - barH - (if (floatingBar) h * 0.045f else 0f)
    val barX = if (floatingBar) x + padX else x
    val barW = if (floatingBar) width - padX * 2f else width
    val barColor = when {
        dark -> Color.White.copy(alpha = if (glass) 0.16f else 0.10f)
        else -> Color.White.copy(alpha = if (glass) 0.85f else 1f)
    }
    val barRadius = if (floatingBar) barH / 2f else 0f
    drawRoundRect(
        color = barColor,
        topLeft = Offset(barX, barY),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barRadius),
    )
    if (glass) {
        drawRoundRect(
            color = Color.White.copy(alpha = if (dark) 0.30f else 0.85f),
            topLeft = Offset(barX + 0.5f, barY + 0.5f),
            size = Size(barW - 1f, barH - 1f),
            cornerRadius = CornerRadius(barRadius),
            style = Stroke(width = 1f),
        )
    }
    // 选中页签：滑动＝整块胶囊；淡入＝收窄的色块（表示没有位移动画）
    val slot = barW / 5f
    val pillW = if (tabAnimation == TabAnimation.SLIDE) slot * 0.92f else slot * 0.70f
    val pillX = barX + slot * selectedIndex + (slot - pillW) / 2f
    drawRoundRect(
        color = accent.copy(alpha = if (dark) 0.45f else 0.30f),
        topLeft = Offset(pillX, barY + barH * 0.14f),
        size = Size(pillW, barH * 0.72f),
        cornerRadius = CornerRadius(barH * 0.36f),
    )
}
