package com.jobeen.ime.ui.screen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.ui.theme.prism.GlassListCard
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.PrismPaletteStore
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * 主题预览：对齐 iOS 上游录屏（2026-12-05 基准）的「主题」页——
 * 九宫格配色卡（圆角 14、选中 2dp 描边、13sp 名称）＋ 一条即时预览
 * （玻璃行 + 开关 + 胶囊标签）。纯表现层：不改任何设置项，也不真换肤。
 *
 * 上游 对应物：`lib/theme_cross_fade.dart`（主题切换 kThemeAnimationDuration
 * ＝200ms 交叉淡入）＋ `lib/theme_data.dart` 的调色板；jime 没有多主题运行时，
 * 所以这里只做「选中即预览」，切换用 220ms easeInOut（`motion.dart:7-8`
 * `fadeTabDuration`）做颜色过渡。
 */
private data class PreviewTheme(val name: String, val top: Color, val bottom: Color)

private val previewThemes = listOf(
    PreviewTheme("经典", Color(0xFF9C8CF5), Color(0xFF6E5BD6)),
    PreviewTheme("松石绿", Color(0xFF5FC7B8), Color(0xFF2F8F84)),
    PreviewTheme("鸢尾紫", Color(0xFFB49BF2), Color(0xFF7B5FD1)),
    PreviewTheme("暖陶棕", Color(0xFFD8A47F), Color(0xFF9C6440)),
    PreviewTheme("石墨灰", Color(0xFF8E9698), Color(0xFF4E5A5C)),
    PreviewTheme("海盐青", Color(0xFF7FD3D8), Color(0xFF2E8C93)),
    PreviewTheme("玫瑰粉", Color(0xFFF0A7BE), Color(0xFFB9587A)),
    PreviewTheme("琥珀金", Color(0xFFE8C476), Color(0xFFA67A20)),
    PreviewTheme("午夜靛", Color(0xFF6E7BD6), Color(0xFF303A80)),
)

@Composable
fun ThemePreviewPanel(modifier: Modifier = Modifier) {
    val colors = prismColors
    // 真实配色源（2026-12-06）：点选即写盘并驱动应用强调色，
    // 不再只是让预览条变色。
    val ctx = androidx.compose.ui.platform.LocalContext.current
    PrismPaletteStore.ensureLoaded(ctx)
    val selected = PrismPaletteStore.index
    val theme = previewThemes[selected]
    // motion.dart:7-8 —— 220ms easeInOut 的颜色过渡。
    val shift by animateFloatAsState(
        targetValue = selected.toFloat(),
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 220,
            easing = PrismMotion.EaseInOutCubic,
        ),
        label = "preview-shift",
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "主题预览",
            style = prismType.subheadline.copy(fontSize = 13.sp),
            color = colors.secondaryLabel,
            modifier = Modifier.padding(start = 8.dp),
        )
        // 明确作用域（2026-12-06 Bin）：这里只换设置界面的配色，
        // 键盘皮肤在「键盘皮肤」页单独设置，两者互不影响。
        Text(
            text = "仅作用于设置界面，键盘皮肤不在这里设置",
            style = prismType.subheadline.copy(fontSize = 11.sp),
            color = colors.secondaryLabel,
            modifier = Modifier.padding(start = 8.dp, top = 2.dp, bottom = 8.dp),
        )
        GlassListCard(cornerRadius = PrismCorner.listGroup) {
            Column(Modifier.padding(14.dp)) {
                // 上游 原版是「圆点选择器」，不是九宫格。
                // 说明：cae9a435 的 prism_ui 里没有主题圆点组件（208 个文件，
                // 无 dot/swatch/ThemeMode 选择器 UI），所以圆点尺寸按组件库既有
                // 令牌取值：`lib/selection_mark.dart` SelectionBadge size=22、
                // AppShape.circle、tonal alpha 0.14。直径 26dp、间距 14dp，
                // 选中态＝外圈 2dp 描边（半径向外扩 3dp），不是放大；未选中
                // 不降透明度（上游 的角标未选中也不降 alpha）。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    previewThemes.forEachIndexed { index, item ->
                        val picked = index == selected
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(if (picked) 30.dp else 26.dp)
                                .then(
                                    if (picked) {
                                        Modifier.border(2.dp, colors.label, CircleShape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(if (picked) 5.dp else 0.dp)
                                .background(
                                    Brush.linearGradient(listOf(item.top, item.bottom)),
                                    CircleShape,
                                )
                                .clickable { PrismPaletteStore.select(ctx, index) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text(
                        text = theme.name,
                        style = prismType.caption2,
                        color = colors.secondaryLabel,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(theme.top.copy(alpha = 0.16f), theme.bottom.copy(alpha = 0.10f)),
                            ),
                            RoundedCornerShape(16.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        // 原本写「键盘设置／候选栏文字、键盘高度等调节」，会被读成
                        // 这里能改键盘（2026-12-06 Bin 要求改中性）。换成纯示例文案，
                        // 只演示玻璃行＋开关的样式。
                        Text("设置行示例", style = prismType.subheadline, color = colors.label)
                        Text(
                            "演示玻璃行与开关样式",
                            style = prismType.caption2,
                            color = colors.secondaryLabel,
                        )
                    }
                    Box(
                        Modifier
                            .size(width = 44.dp, height = 26.dp)
                            .background(theme.bottom, CircleShape),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            Modifier
                                .padding(end = 3.dp)
                                .size(20.dp)
                                .background(Color.White, CircleShape),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Text(
                        text = "预览配色 · ${theme.name}",
                        style = prismType.caption2,
                        color = theme.bottom,
                        modifier = Modifier
                            .background(theme.top.copy(alpha = 0.18f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
