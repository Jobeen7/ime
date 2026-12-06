package com.jobeen.ime.ui.theme.prism

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * 玻璃弹层（对齐 上游 的 popup 观感，2026-12-06）。
 *
 * 为什么不直接给 `DropdownMenu` 套 GlassSurface：它在独立 Popup 窗口里绘制，
 * 采样不到主窗口刚录下的背板图层，等于又回到「半透明色块」。
 * 这里改成**同一个窗口内的浮层**：整屏一圈很淡的遮罩负责点击关闭，
 * 面板本身用 GlassSurface 采样背板（模糊/饱和/边光都真实走那条链路）。
 */
/**
 * 玻璃弹层的一项。enabled = false 时按 40% 透明显示且点击无效
 * （输入方案页的「导入/下载/切换目录」在部署或导入进行中要禁用）。
 */
data class PrismGlassMenuItem(
    val label: String,
    val enabled: Boolean = true,
    /** 破坏性动作（如「重置内置主题」）用错误色显示。 */
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun PrismGlassMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<PrismGlassMenuItem>,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopEnd,
    offset: DpOffset = DpOffset(16.dp, 64.dp),
    /**
     * 锚点（dp）：面板**右下角**要贴到的位置 —— x 是被点那一行的右缘，
     * y 是那一行的下沿。给「跟着某一行打开」的菜单用（AI 设置页每条指令
     * 的服务商选择）；传了就忽略 [alignment]/[offset]。
     */
    anchor: DpOffset? = null,
    /** 锚点那一行的**上沿** y（dp）：下面放不下时，菜单翻到这一行上方。 */
    anchorTopY: androidx.compose.ui.unit.Dp? = null,
) {
    if (!expanded) return
    // BoxWithConstraints 是为了拿容器宽高：
    //   - 宽：面板宽度是内容自适应的，调用方算不出左边缘，
    //     只有这里才知道「右缘要落在 anchor.x」需要左移多少；
    //   - 高：判断菜单在下方放不放得下、要不要翻到上方。
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        // 顶栏下沿 = 状态栏 + 64dp（CenterAlignedTopAppBar 高）+ 8dp（列表上内边距）
        // = 卡片上边框所在的那条线；菜单上沿压在这条线上，与右缘压右边框同一口径。
        val safeTop = with(density) {
            WindowInsets.statusBars.getTop(density).toDp()
        } + 72.dp
        // 底栏占位：21dp 外边距 + 62dp 栏高 + 8dp 投影 + 6dp 呼吸 ≈ 97dp。
        // 不夹住的话，最后一行（「回复」）的菜单会压到卡片底边外、被底栏玻璃盖住。
        val safeBottom = maxHeight - 97.dp
        // 面板高度估算：每项 46dp（13dp 上下内边距 + 20dp 行高）+ 12dp 上下留白。
        // 用它来判翻向，比等测量回调早一帧，不会闪。
        val estHeight = (items.size * 46).dp + 12.dp
        val anchorShiftX = if (anchor != null) -(maxWidth - anchor.x - 4.dp) else 0.dp
        val yPos: androidx.compose.ui.unit.Dp = if (anchor != null) {
            val below = anchor.y
            // 下方放不下 → 翻到被点那一行的上方（上游 的 `_yBelowPoint`：
            // 放不下就先试上方，上方也放不下才夹住）。
            val above = (anchorTopY ?: (anchor.y - 56.dp)) - estHeight - 4.dp
            val raw = if (below + estHeight <= safeBottom) below else above
            raw.coerceIn(safeTop, (safeBottom - estHeight).coerceAtLeast(safeTop))
        } else {
            offset.y.coerceIn(safeTop, (safeBottom - estHeight).coerceAtLeast(safeTop))
        }
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f))
                .clickable(onClick = onDismiss),
        )
        GlassSurface(
            modifier = (if (anchor != null) {
                Modifier
                    .align(Alignment.TopEnd)
                    // 先按 TopEnd 贴到「右缘 4dp」，再整体左移，
                    // 让右缘正好落在 anchor.x（= 被点那一行的右缘）。
                    .padding(end = 4.dp)
                    .offset(x = anchorShiftX, y = yPos)
            } else {
                Modifier
                    .align(alignment)
                    // 右缘留出 offset.x 的边距：原来写的是 padding(start = offset.x)，
                    // 而 alignment 是 TopEnd——左内边距推不动右边缘，面板右缘会
                    // 直接贴到屏幕边上（实测只剩约 2dp），看起来像被裁掉一截。
                    // 纵向改用 offset：padding 会吃掉可用高度。
                    .padding(end = offset.x)
                    .offset(y = yPos)
            })
                // 宽度按内容自适应（上游 的 PopupMenu 就是内容宽）。
                // 之前固定 196dp，短标签（「GLM」「DeepSeek」「浅色」）右边会空出
                // 140dp 左右的一大片，看着像面板没对齐。
                // min 112dp = Material 弹出菜单的既有下限（再窄就撑不住两字标签）；
                // max 280dp = prism_ui/lib/popup.dart:1864 的 `_menuMaxWidth`，
                // 防止长文案（「重置内置主题」）把面板拉得太宽。
                .widthIn(min = 112.dp, max = 280.dp)
                .width(IntrinsicSize.Max),
            cornerRadius = 18.dp,
            // 弹层比卡片更透：让下面的页面内容真的透进来（上游 的 popup 观感）。
            style = GlassStyle.regular(prismColors.isDark).copy(
                tint = if (prismColors.isDark) {
                    androidx.compose.ui.graphics.Color(0x731E2226)
                } else {
                    androidx.compose.ui.graphics.Color(0x8CFFFFFF)
                },
            ),
        ) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                items.forEach { item ->
                    Text(
                        text = item.label,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = item.enabled) {
                                onDismiss()
                                item.onClick()
                            }
                            .padding(horizontal = 18.dp, vertical = 13.dp),
                        style = prismType.body,
                        color = when {
                            !item.enabled -> prismColors.secondaryLabel
                            item.danger -> androidx.compose.material3.MaterialTheme.colorScheme.error
                            else -> prismColors.label
                        },
                    )
                }
            }
        }
    }
}

/**
 * 顶栏 ⋯ 菜单的标准落点。
 *
 * 横向基准 = **卡片右边框**（= 距屏幕右缘 16dp，即页面水平内边距）。
 * 面板右缘与卡片边框严格重合：不留缝，也不越界。
 *
 * 三次实测的取舍（2026-12-06）：
 * - 贴屏幕边（距边 4dp）→ 压住卡片边框、几乎顶到屏幕，用户判「超出了」；
 * - 收进卡片内容边（距屏幕 40dp）→ 用户判「收的太里」；
 * - 收在边框内侧 12dp → 用户红框圈出「面板右缘与卡片边框之间的缝」，判「没修好」。
 * 所以取「正好压在边框上」。
 *
 * 注意不能照抄 上游 的 `anchor.right - width`（prism_ui/lib/popup.dart:1314）：
 * 顶栏 IconButton 是 48dp、右缘距窗口边只有 4dp，照抄就是贴屏幕边。
 *
 * 纵向：状态栏 + 64dp（顶栏高）+ 8dp（列表上内边距）= +72dp，
 * 面板上沿正好压在卡片上边框上。
 * 原来写 +56dp（比卡片上边框高 8dp）、后来 +68dp（还高 4dp），菜单顶沿都会
 * 从卡片上方露出来（用户两次实测「上方还是超出底框」）。
 * 卡片上沿实测 y=299px、状态栏 97px，两者相差 202px = 71.8dp。
 */
@Composable
fun topBarMenuOffset(): DpOffset {
    val density = LocalDensity.current
    val statusBar = WindowInsets.statusBars.getTop(density)
    return with(density) {
        DpOffset(16.dp, statusBar.toDp() + 72.dp)
    }
}
