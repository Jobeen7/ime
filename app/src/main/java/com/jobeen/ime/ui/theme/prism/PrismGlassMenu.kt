package com.jobeen.ime.ui.theme.prism

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp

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

/** 菜单形变进场时长（对端录屏逐帧：f045 首变→f051 长满、文字已清晰，
 * 6 帧≈200ms，取 250ms；400ms 是 .17 按错的值）。 */
internal const val MenuMorphEnterMs = 250

/** 菜单形变退场时长（对端录屏逐帧：f081 首变→f087 收净，约 200ms）。 */
internal const val MenuMorphExitMs = 200

/**
 * 顶栏菜单形变的起点偏移（相对板终位置，dp）：形变开始时 38dp 玻璃圆
 * 的中心要落在被点的 “···” 钮中心上。
 * 推导（顶栏几何）：钮中心 y＝状态栏＋32dp（顶栏 64dp 高，钮居中），
 * 板顶 y＝状态栏＋72dp，故圆顶＝钮中心－19dp＝状态栏＋13dp，
 * 相对板顶偏移 13－72＝-59dp；钮视觉圆右缘距屏边 21dp（16dp＋(48-38)/2），
 * 板右缘距屏边 16dp，故横向偏移 16－21＝-5dp。
 * 锚点菜单（AI 设置页行内菜单）不用此偏移——圆直接从板右上角（锚点处）长出。
 */
internal val TopBarMenuMorphStart = DpOffset((-5).dp, (-59).dp)

/** 形变面板尺寸：progress 0＝38dp 玻璃圆，1＝实测板尺寸。 */
internal fun morphPanelSize(progress: Float, from: Dp, to: Dp): Dp =
    lerp(from, to, progress.coerceIn(0f, 1f))

/** 形变面板偏移：progress 0＝起点偏移（圆心落在按钮上），1＝终位置（0）。 */
internal fun morphPanelOffset(progress: Float, start: DpOffset): DpOffset =
    DpOffset(
        lerp(start.x, 0.dp, progress.coerceIn(0f, 1f)),
        lerp(start.y, 0.dp, progress.coerceIn(0f, 1f)),
    )

/**
 * 形变期间菜单内容的补偿偏移（相对面板左上角，dp）。
 *
 * 根因修复：旧版内容直接装在尺寸动画中的面板里，Column/Text 每帧按
 * 当前板宽重新测量——文字被挤压重排，看着像淡入。修法是内容按终尺寸
 * 固定排版（requiredSize），再用本偏移把内容钉在终位置的屏幕坐标上：
 * 面板右缘贴齐、顶部随形变偏移，故内容左缘相对面板左上角为
 * 当前宽－终宽－形变横偏移，上缘为形变纵偏移的相反数。面板只做
 * 形变＋裁剪（clip），文字不移位、不重排、不淡入，板长到哪露到哪。
 */
internal fun morphContentOffset(
    progress: Float,
    start: DpOffset,
    currentWidth: Dp,
    targetWidth: Dp,
): DpOffset {
    val morphOff = morphPanelOffset(progress, start)
    // +0.dp 归一化负零：-0.dp 与 0.dp 的打包位不同，DpOffset 相等判定会判不等。
    return DpOffset(
        x = currentWidth - targetWidth - morphOff.x + 0.dp,
        y = -morphOff.y + 0.dp,
    )
}

/**
 * 形变面板圆角：blob 态是半宽圆角（穹顶，f047 顶呈半圆），长满后收成
 * 18dp 板圆角。progress 0 时宽 38dp、半宽 19dp＝真圆。
 */
internal fun morphCornerRadius(progress: Float, currentWidth: Dp, finalRadius: Dp = 18.dp): Dp =
    lerp(currentWidth / 2, finalRadius, progress.coerceIn(0f, 1f))

/** 遮罩透明度：跟形变进度，终值 0.28（与原来一致）。 */
internal fun morphScrimAlpha(progress: Float): Float = 0.28f * progress.coerceIn(0f, 1f)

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
    // 形变进场／退场（2026-12-10 施工单 13，对齐对端录屏逐帧）：
    // 点 “···” 圆钮 → 圆钮位置长出半透明磨砂玻璃圆 blob → blob 变形为
    // 圆角矩形玻璃菜单板。progress 0→1 用 250ms EaseOutCubic，退出反向
    // 200ms；visible 让退场播完才从组合里摘掉。
    // 文字不淡入：对端录屏逐帧，卡片长出时文字已在里面（f047 首项已见，
    // 模糊是玻璃采样＋压缩，透明度始终 1）；.17 的逐项淡入是错加的，已删。
    var visible by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    // 板的终尺寸：每次打开先以全尺寸不可见渲染一帧量出（onSizeChanged），
    // 再播尺寸插值动画；各页菜单项不同，故每次打开都重测，不缓存。
    var measuredSize by remember { mutableStateOf<IntSize?>(null) }
    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
            measuredSize = null
            progress.snapTo(0f)
            progress.animateTo(1f, tween(MenuMorphEnterMs, easing = PrismMotion.EaseOutCubic))
        } else if (visible) {
            progress.animateTo(0f, tween(MenuMorphExitMs, easing = PrismMotion.EaseOutCubic))
            visible = false
        }
    }
    if (!visible) return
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
        val p = progress.value
        val morphStart = if (anchor != null) DpOffset(0.dp, 0.dp) else TopBarMenuMorphStart
        val morphOff = morphPanelOffset(p, morphStart)
        androidx.compose.foundation.layout.Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = morphScrimAlpha(p)))
                .clickable(onClick = onDismiss),
        )
        // 面板落点（与原来同一口径）＋形变偏移：右缘始终贴 16dp，
        // 顶部从按钮中心滑到板顶。
        val placement = if (anchor != null) {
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
        }
        val measured = measuredSize
        if (measured == null) {
            // 量尺寸帧：全尺寸、不可见，只量不画（播动画前必须先知道终尺寸）。
            GlassSurface(
                modifier = placement
                    .widthIn(min = 112.dp, max = 280.dp)
                    .width(IntrinsicSize.Max)
                    .alpha(0f)
                    .onSizeChanged { measuredSize = it },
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
                MenuColumn(items, onDismiss, expanded)
            }
        } else {
            val targetW = with(density) { measured.width.toDp() }
            val targetH = with(density) { measured.height.toDp() }
            val currentW = morphPanelSize(p, 38.dp, targetW)
            val corner = morphCornerRadius(p, currentW)
            GlassSurface(
                modifier = placement
                    .offset(x = morphOff.x, y = morphOff.y)
                    .then(
                        // progress 到 1 后回到自然尺寸：万一打开期间菜单项变了，
                        // 动画终尺寸（旧实测）不会把新内容夹住。
                        if (p >= 1f) {
                            Modifier
                                .widthIn(min = 112.dp, max = 280.dp)
                                .width(IntrinsicSize.Max)
                        } else {
                            Modifier
                                .size(
                                    currentW,
                                    morphPanelSize(p, 38.dp, targetH),
                                )
                                // 裁剪到形变中的卡片形状：内容固定排版在
                                // 终位置，只被卡片窗口逐步露出。
                                .clip(RoundedCornerShape(corner))
                        },
                    ),
                // 圆角：blob 态半宽圆角（穹顶），长满收成 18dp 板圆角。
                cornerRadius = corner,
                // 弹层比卡片更透：让下面的页面内容真的透进来（上游 的 popup 观感）。
                style = GlassStyle.regular(prismColors.isDark).copy(
                    tint = if (prismColors.isDark) {
                        androidx.compose.ui.graphics.Color(0x731E2226)
                    } else {
                        androidx.compose.ui.graphics.Color(0x8CFFFFFF)
                    },
                ),
            ) {
                if (p >= 1f) {
                    MenuColumn(items, onDismiss, expanded)
                } else {
                    // 固定排版：内容恒按终尺寸测量（requiredSize 不受面板
                    // 当前尺寸约束），偏移补偿把文字钉在终位置；形变中
                    // 不接受点按，防点到被裁掉的不可见项。
                    val contentOff = morphContentOffset(p, morphStart, currentW, targetW)
                    androidx.compose.foundation.layout.Box(
                        Modifier
                            .offset(x = contentOff.x, y = contentOff.y)
                            .requiredSize(targetW, targetH),
                    ) {
                        MenuColumn(items, onDismiss, interactive = false)
                    }
                }
            }
        }
    }
}

/** 菜单项列（量尺寸帧与动画帧共用）：每项 46dp（13dp 上下内边距＋20dp 行高）。
 * 文字不淡入（见上）：透明度始终 1，板长到哪、文字露到哪。 */
@Composable
private fun MenuColumn(
    items: List<PrismGlassMenuItem>,
    onDismiss: () -> Unit,
    /** 退场 200ms 内为 false：菜单收起中不再接受点按，防动作重复触发。 */
    interactive: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        items.forEachIndexed { index, item ->
            Text(
                text = item.label,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = interactive && item.enabled) {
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
 * 注意不能照搬上游的 `anchor.right - width`（prism_ui/lib/popup.dart:1314）：
 * 顶栏 IconButton 是 48dp、右缘距窗口边只有 4dp，照搬就是贴屏幕边。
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
