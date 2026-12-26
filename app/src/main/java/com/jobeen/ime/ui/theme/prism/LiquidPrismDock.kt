// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.ui.theme.prism

/*
 * 底栏：Kyant0/AndroidLiquidGlass 的 LiquidBottomTabs 移植 + 上游 prism_ui 的尺寸与配色。
 *
 * 源码依据（都已下载到 C:\dev\ref\liquid）：
 *   LiquidBottomTabs.kt / LiquidBottomTab.kt / DampedDragAnimation.kt
 *   InteractiveHighlight.kt / DragGestureInspector.kt
 * 尺寸依据（prism_ui）：
 *   navigation_dock.dart：_barHeight 62、_barPadding 4、lens 75×54、_lensMagnify 0.16
 *
 * ---- 四层结构，照 navigation_dock.dart 的 Stack 顺序 ----
 *
 *   第一层 玻璃底条   LiquidGlassStyle.pill
 *                     tint 0.48 / contrast -0.4 / haze 0.72@15.6dp /
 *                     saturation 1.925 / brightness 1.0 / rim 0.35 /
 *                     refraction 60 / bevel 20
 *   第二层 镜头       LiquidGlassStyle.lens（tint 透明，只做折射）
 *                     refraction -4.3 / bevel 5.5 / brightness 1.33 /
 *                     rim 0.3 / endShade 0.045 / dispersion 6.5 / hairline 0.42
 *   第三层 井         _Lens 的 platter：HCT(secondary 色相, 彩度, tone 4) @ 0.85
 *                     —— 这就是那个深海军蓝胶囊，不是玻璃 tint
 *   第四层 强调色内容  主题色图标/文字，clip 进胶囊形状，随胶囊一起移动
 *
 * 为什么井在镜头**之上**：镜头是 cover=0 的不透明输出（coverage = alpha = 1），
 * 若画在井上面会把井完全盖掉。实测 上游 胶囊中心 (10,19,41) 恰好等于
 * 「platter 0.85 叠在页面 (17,17,19) 上」，没有任何提亮，说明镜头在井之下，
 * 只在井那 15% 的透明里透出来一点玻璃光泽。
 *
 * 之前两处致命错误（用户反馈「液态玻璃没实现」「底栏发亮发灰」的根因）：
 *   1. 参数抄的是 `menu` 档（tint 0.63 / sat 1.75 / brightness 1.8 / rim 0），
 *      不是 `pill` 档 → 底栏比页面亮 28 级，且完全没有亮边；
 *   2. 底条还在 onDrawSurface 里又画了一遍 containerColor，等于 tint 叠两次
 *      （shader cover 0.63 + 表面 0.63 ≈ 0.86）→ 发灰、丢掉色相。
 */

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.jobeen.ime.ui.theme.DockLens
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * 跨 Activity 记住上一次选中的页签。
 *
 * 上游 是单页面 5 个 tab，滑块可以连续滑过去；我们这边是 4 个独立 Activity，
 * 切页等于换窗口，新窗口里的滑块如果从自己的下标起步就没有「滑过去」的过程。
 * 记住上一次的下标，让新窗口的滑块从旧位置弹到新位置，观感才连得上。
 */
internal object PrismDockMemory {
    /** 上一个停留的页签下标。 */
    var lastIndex: Int = -1

    /**
     * 上一次点底栏的移动方向：+1 往右（下标变大），-1 往左。
     *
     * 上游 的页面切换是横向滑动：旧页向左滑出、新页从右侧滑入。
     * 我们每个页签是独立 Activity，看不到旧页，但至少要让新页**从正确的方向**
     * 滑进来——否则往左往右都是同一个方向，看起来就是「淡入」而不是「切换」。
     */
    var lastDirection: Int = 1

    /**
     * 每次 Activity 走到 onResume 就自增。
     *
     * 这是「胶囊停在错误格子」的根治点：
     * 页签之间用 CLEAR_TOP+SINGLE_TOP 跳转，**Activity 实例是复用的**，
     * Compose 树不重建，`LaunchedEffect(selectedIndex)` 的 key 没变所以不会重跑。
     * 于是回到一个被复用的页面时，胶囊还停在上一次点击时动画过去的那个格子
     * （实测：在「设置」页上 value=3.000，胶囊画在「工具」）。
     * 后果就是点胶囊跳到别的页（乱跳转）、点本页页签反而没反应（点不动）。
     *
     * 用这个计数器当 LaunchedEffect 的 key，每次页面重新可见都强制对齐一次。
     * 必须是 Compose 的 State，否则自增不会触发重组。
     */
    var resumeTick by mutableIntStateOf(0)

    /** 试打/搜索覆盖层打开时为 true：底栏隐藏，不压键盘。 */
    var overlayOpen by androidx.compose.runtime.mutableStateOf(false)

    /**
     * 页面转场进度：0 = 刚进来（还没就位），1 = 就位。全局唯一。
     *
     * 只有 [enterFor] 指定的那个页签会读它，所以同一时刻只有目标页在播转场，
     * 被切走的旧页读到的永远是 1，不会跟着闪。
     *
     * 为什么不用页面自己的 Animatable：页签是 CLEAR_TOP 复用的，
     * 复用页的 Animatable 早就是 1 了，只能等 effect 跑起来才 snapTo(0)，
     * 中间必然闪一帧全亮。改成「点击那一刻就把它置 0」，
     * 目标页第一帧渲染出来就已经是 0，没有任何闪烁。
     */
    var enterProgress by androidx.compose.runtime.mutableFloatStateOf(1f)

    /** 本次转场的目标页签下标（-1 = 没有待播转场）。 */
    var enterFor: Int = -1

    /**
     * 当前真正停着的页签下标（-1 = 还没进过任何页签页）。
     *
     * 二级页（dockIndex = -1）不写它，所以它永远是「你最后待过的那个页签」。
     * 从二级页点底栏时，胶囊要从这个格子起步——否则就没有滑动过程。
     */
    var currentTab: Int = -1

    /**
     * 待播的胶囊滑动：从 [slideFrom] 滑到 [slideFor]，播完由底栏清零。
     *
     * 为什么必须是一次性标记，而不能拿 [lastIndex] 直接判断：
     * 每次 onResume 都会重跑对齐 effect（返回二级页也算一次），
     * 而 lastIndex 是「离开那一刻」写的、之后一直不变。实测日志
     * `resume tick=4 sel=1 last=0 startAt=0`——从键盘设置返回设置页时，
     * 胶囊把「主页→设置」那一段又滑了一遍，看起来就是切换动画时有时无。
     * 只有 onDockSelect 真正点了底栏才置位，播完即清，返回页面不再重播。
     */
    var slideFrom: Int = -1

    /** 待播滑动要落到哪一页；只有 selectedIndex 与它相等的那个底栏会消费。 */
    var slideFor: Int = -1
}

@Composable
fun LiquidPrismDock(
    items: List<PrismDockItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    glassBackdrop: Backdrop? = null,
    /** 上游 的 floatingNavigationBar：true 悬浮胶囊，false 通栏贴底。 */
    floating: Boolean = true,
) {
    // 玻璃档位＝无时背板不建（见 rememberLifecycleGatedLayer-
    // Backdrop 门控）：背板为 null 但 glassOff 时底栏照常画实色
    // 条，不能整条 return 消失；非 glassOff 又无背板（不可见
    // 期背板已释放）才不画。
    val glassOffEarly = PrismThemeSettings.liquidGlass == LiquidGlassMode.NONE
    val backdrop = glassBackdrop ?: LocalGlassBackdrop.current
    if (backdrop == null && !glassOffEarly) return
    val colors = prismColors
    val tabsCount = items.size.coerceAtLeast(1)
    val hasSelection = selectedIndex in items.indices

    // prism_ui navigation_dock.dart：_barHeight 62、_barPadding 4；
    // 滑块 54dp 高（62 - 2×4），比 cell 宽 6.6dp（5 tab 时 lens 75dp、cell 68.4dp）。
    val barHeight = if (floating) 62.dp else 76.dp
    val pillHeight = if (floating) 54.dp else 56.dp
    val pad = if (floating) 4.dp else 8.dp
    val dockShape: Shape =
        if (floating) Capsule() else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    val scheme = MaterialTheme.colorScheme
    // `LiquidGlassStyle.pill`：深色 = surfaceContainer.shiftTone(+7) @0.48。
    val containerColor = PrismGlassTokens.dockBarTint(scheme, colors.isDark)
    // `_Lens` 的井：HCT(secondary 色相, 彩度, tone 4) @0.85。
    val platterColor = PrismGlassTokens.dockLensPlatter(scheme, colors.isDark)
    val canShader = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // 编译一次、按帧只改 uniform。两个图层各一份，参数不同。
    val barShader = remember { if (canShader) newGlassShader() else null }
    val lensShader = remember { if (canShader) newGlassShader() else null }

    val scope = rememberCoroutineScope()

    // 跨 Activity 的「滑过去」：页面每次重新可见时，先把胶囊摆到**上一次停留的页签**，
    // 再弹到本次页签，才有 上游 那种滑行动画。
    //
    // 起点不再由 `startIndex` 猜（那个值只在首次 remember 时用一次，被复用的 Activity
    // 永远不会重算），改由 LaunchedEffect 在每次 resume 时显式 resetTo。
    //
    // 只允许**相邻一格**滑动：距离更远时胶囊会横穿整条底栏（从「关于」点「主页」
    // 会依次掠过工具、文件、设置），观感就是「乱跳转」。上游 也是用
    // `if ((index - current).abs() > 1)` 先把目标换成相邻页、不构建中间页。

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val padPx = with(density) { pad.toPx() }
        val tabWidth = (constraints.maxWidth.toFloat() - padPx * 2f) / tabsCount
        // prism_ui 的 lens 比 cell 宽：lens = (span + rest*(n-1))/n，
        // 每格多出 rest*(n-1)/n，5 tab 时 8.25*4/5 = 6.6dp。
        val pillExtra = with(density) { (8.25.dp * (tabsCount - 1) / tabsCount).toPx() }
        val pillWidth = tabWidth + pillExtra
        val pillWidthDp = with(density) { pillWidth.toDp() }
        val barWidthDp = with(density) { constraints.maxWidth.toDp() }

        // 拖动时整条栏会有 4dp 的跟手位移（官方 panelOffset）。
        //
        // 整栏回弹（O4）：跟手用 snapTo 瞬时（拖动必须零延迟），松手才弹回 0。
        // 回弹弹簧 spring(1f, 300f, 0.5f)：临界阻尼，约 231ms（4/(ζω) 估算）。
        // 阈值 0.5f 单位 px：回弹停稳判据，半个物理像素以下肉眼不可见。
        // 与胶囊弹簧不同族是刻意设计：整栏是大幅面复位，回弹比胶囊慢；
        // “跟手瞬时、回弹弹簧”本身就是该动效的定稿形态，不是漏统一。
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) { 4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
            }
        }

        val latestSelected = rememberUpdatedState(selectedIndex)
        // 累计拖动距离（px）。用一个稳定容器装，避免 remember 的 lambda 捕获到旧变量。
        val dragAcc = remember { FloatArray(1) }
        val tapSlop = with(density) { 8.dp.toPx() }
        val damped = remember(scope, tabsCount) {
            PrismDockDragAnimation(
                animationScope = scope,
                // 首帧就要画在「来源那一格」，不能画在目标格。
                // 之前固定写 selectedIndex：点底栏切页时，目标页第一帧的胶囊
                // 已经在目标格上（截图实测 cx=351），下一帧被 resetTo 的
                // snapTo(起点) 拽回去再滑过来——录屏里就是「先闪一下终点，再滑一遍」。
                // 待播滑动（slideFor == 本页）时把初值取成来源下标，首帧即起点，无闪。
                initialValue = if (hasSelection) {
                    val from = PrismDockMemory.slideFrom
                    val pending = PrismDockMemory.slideFor == selectedIndex &&
                        from in items.indices && from != selectedIndex
                    if (pending) from.toFloat() else selectedIndex.toFloat()
                } else {
                    0f
                },
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                // 官方 pressedScale = 78/56：按下时滑块横向放大 39%。
                pressedScale = 78f / 56f,
                onDragStarted = { dragAcc[0] = 0f },
                onDragStopped = {
                    // 只有**真的拖动过**才切页。
                    // 轻点胶囊（dragAcc≈0）必须什么都不做：
                    //   1. 胶囊就在当前页上，切页没有意义；
                    //   2. 入场动画期间 value 是中间值（比如 1.6），
                    //      按 round(value) 切页会跳到用户没点的页面（乱跳转）；
                    //   3. 调 animateToValue 会把入场动画打断，胶囊僵在半路。
                    if (dragAcc[0] > tapSlop) {
                        val target = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                        animateToValue(target.toFloat())
                        // G-RM：减弱动效时整栏直接回位，不弹。
                        if (PrismMotion.isReducedMotion()) {
                            scope.launch { offsetAnimation.snapTo(0f) }
                        } else {
                            scope.launch { offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f)) }
                        }
                        if (target != latestSelected.value) {
                            android.util.Log.d("prismDock", "lensDrag target=$target -> SELECT")
                            onSelect(target)
                        }
                    }
                },
                onDrag = { _, dragAmount ->
                    dragAcc[0] += abs(dragAmount.x)
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth)
                            .fastCoerceIn(0f, (tabsCount - 1).toFloat()),
                    )
                    scope.launch { offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x) }
                },
                // G-RM：减弱动效时胶囊直接落位（见 PrismDockDragAnimation）。
                reducedMotion = PrismMotion.isReducedMotion(),
            )
        }

        // 胶囊的左边缘（px）。只在 graphicsLayer / draw 的 lambda 里读，避免每帧重组。
        //
        // 这里对 value 再做一次夹取：_travelSpring 有 15% 的过冲（bounce 0.15），
        // 跨四格滑动时过冲量是 0.6 格 —— 从「关于」点回「主页」时，胶囊会先冲出
        // 第一格左边 113px（实测 x=[0,185]），半个身子跑到玻璃条外面，
        // 看起来像飞出去了。上游 的 lens 也有过冲，但它的 lens 本来就比格子宽、
        // 且贴着条边，看不出来；我们 5 格 206dp 的胶囊冲出去太明显。
        // 夹在 [0, tabs-1]：到边就「顶住」，回弹仍在内部发生，不会飞出玻璃条。
        fun pillX(): Float =
            padPx + damped.value.fastCoerceIn(0f, (tabsCount - 1).toFloat()) * tabWidth +
                (tabWidth - pillWidth) / 2f + panelOffset

        // 进入页面时，从上次的下标弹到本次的下标（跨 Activity 的“滑过去”）。
        // memory 在动画**之后**才更新，否则下一次进来读到的是已经到达的位置，又没有动画。
        // 每次页面重新可见（onResume 自增 resumeTick）都强制把胶囊对齐到本页下标。
        // 之前只在首次组合时跑一次，被 CLEAR_TOP 复用的页面永远不重跑，
        // 胶囊就停在上一格 —— 这是「点不动 / 乱跳转」的真正根因。
        //
        // 注意：这里**只读不写** PrismDockMemory.lastIndex。所有存活的页面都会收到
        // tick 变化并各自跑一遍，若在这里回写，后跑的旧页面会把来源下标覆盖掉。
        // 来源下标统一由 ImeActivity.onDockSelect 在「离开那一刻」写一次。
        val tick = PrismDockMemory.resumeTick
        LaunchedEffect(tick, selectedIndex) {
            if (!hasSelection) return@LaunchedEffect
            // 只有「刚点了底栏、落到本页」才播滑动；从二级页返回、从别的
            // 界面回来都不该重播。标记是一次性的，谁消费谁清零。
            val shouldSlide = PrismDockMemory.slideFor == selectedIndex
            val from = PrismDockMemory.slideFrom
            val startAt = if (shouldSlide && from in items.indices && from != selectedIndex) {
                from
            } else {
                selectedIndex
            }
            if (shouldSlide) PrismDockMemory.slideFor = -1
            damped.resetTo(startAt.toFloat(), selectedIndex.toFloat())
        }

        val interactiveHighlight = remember(scope) {
            PrismInteractiveHighlight(
                animationScope = scope,
                position = { size, _ -> Offset(pillX() + pillWidth / 2f, size.height / 2f) },
            )
        }

        // ---- 第一层：玻璃底条 + 中性页签 ---------------------------------
        // 液态玻璃档位 = 无 时整条底栏退回实色：prism_ui 的 LiquidGlassScope
        // 是 `enabled: glass != null`（lib/app.dart:148），关档时**所有**玻璃
        // 组件一起失效，底栏也不例外。原来这里无条件走 drawBackdrop，选「无」
        // 只让卡片变实、底栏照旧是玻璃，看起来像没生效。
        // 默认两档（标准/极致）走的还是原来那条链，参数一个没动。
        val glassOff = PrismThemeSettings.liquidGlass == LiquidGlassMode.NONE
        Row(
            Modifier
                .graphicsLayer { translationX = panelOffset }
                .then(
                    if (glassOff) {
                        // 没有模糊就不能留半透明：底下的行文字会直接透过底栏，
                        // 看起来像渲染坏了。按 GlassSurface 的 NONE 降级同一口径，
                        // 把 tint 合成到页面底色上，得到等效的实色面板。
                        Modifier.background(
                            containerColor.compositeOver(colors.page),
                            dockShape,
                        )
                    } else {
                        Modifier.drawBackdrop(
                    backdrop = backdrop!!,
                    shape = { dockShape },
                    effects = {
                        // 底栏 = `LiquidGlassStyle.pill`。
                        // 关键：tint 0.48、brightness 1.0、haze 0.72；rim 白边已归零。
                        // 这三项任一抄错（比如抄成 menu 的 0.63/1.8/0）都会让底栏发亮发灰。
                        if (barShader != null && canShader) {
                            drawFlGlass(
                                shader = barShader,
                                widthDp = barWidthDp.value,
                                heightDp = barHeight.value,
                                bevelDp = 20f,
                                frostReachPx = 0f,
                                refractionDp = 60f,
                                saturation = 1.925f,
                                brightness = 1f,
                                tint = containerColor,
                                rim = 0f,
                                rimWidthDp = 1.3f,
                                endShade = 0f,
                                hairline = 0f,
                                dispersionDp = 0f,
                                rimTail = 0f,
                                rimFocus = 0f,
                                rimAdded = 0f,
                                hairlineSide = 0f,
                                haze = 0.72f,
                                hazeBlurDp = 15.6f,
                                contrast = -0.4f,
                            )
                        } else {
                            vibrancy()
                            blur(12f.dp.toPx())
                            lens(24f.dp.toPx(), 24f.dp.toPx())
                        }
                    },
                    layerBlock = {
                        val progress = damped.pressProgress
                        val scale = lerp(1f, 1f + 16f.dp.toPx() / size.width, progress)
                        scaleX = scale
                        scaleY = scale
                    },
                    // shader 里 cover 已经叠过 tint，这里不能再画一遍
                    // （画了就变成 tint×2 ≈ 0.86，底栏发灰的元凶）。只有降级路径才补色。
                    onDrawSurface = {
                        if (barShader == null || !canShader) drawRect(containerColor)
                    },
                    // drawBackdrop 的 highlight / shadow **有默认值**，不传也会画；
                    // 底栏白边已归零（shader rim = 0），默认高光也须关掉。
                    highlight = { Highlight(alpha = 0f) },
                    shadow = { Shadow(alpha = 0f) },
                        )
                    }
                )
                .height(barHeight)
                .fillMaxWidth()
                .padding(pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockTabs(
                items = items,
                accent = false,
                onClick = { index ->
                    if (index != selectedIndex) {
                        // 只触发跳转，**不要**在这里 damped.animateToValue(index)：
                        // 本页马上被切走，而 CLEAR_TOP 会复用这个 Activity 实例，
                        // 动画结果会留在被复用的页面上，回来时胶囊就停在错误的格子。
                        // 滑动入场由目标页的 resetTo 负责；来源/方向由 onDockSelect 记录。
                        onSelect(index)
                    }
                },
            )
        }

        if (hasSelection) {
            // ---- 第二层：镜头（tint 透明，只做折射）------------------------
            Box(
                Modifier
                    .graphicsLayer {
                        translationX = pillX()
                        scaleX = damped.scaleX
                        scaleY = damped.scaleY
                    }
                    .then(interactiveHighlight.gestureModifier)
                    .then(damped.modifier)
                    // 档位=无：镜头这一层整块不画（下面那层「井」已经是实色胶囊，
                    // 留着只会剩一圈折射边，看着像没关干净）。
                    .then(
                        if (glassOff) {
                            Modifier
                        } else {
                            Modifier.drawBackdrop(
                        backdrop = backdrop!!,
                        shape = { Capsule() },
                        effects = {
                            // `LiquidGlassStyle.lens`：refraction -4.3（负值＝凸起镜头，
                            // 向外镜像）、bevel 5.5、brightness 1.33、rim 已归零、
                            // endShade 0.045、dispersion 6.5、hairline 0.42、tint 透明。
                            if (lensShader != null && canShader) {
                                drawFlGlass(
                                    shader = lensShader,
                                    widthDp = pillWidthDp.value,
                                    heightDp = pillHeight.value,
                                    bevelDp = 5.5f,
                                    frostReachPx = 0f,
                                    refractionDp = -4.3f,
                                    saturation = 1f,
                                    brightness = if (colors.isDark) 1.33f else 1f,
                                    tint = Color.Transparent,
                                    rim = 0f,
                                    rimWidthDp = 1.1f,
                                    endShade = 0.045f,
                                    hairline = 0.42f,
                                    dispersionDp = 6.5f,
                                    rimTail = 0f,
                                    rimFocus = 0f,
                                    rimAdded = 0f,
                                    hairlineSide = 0f,
                                )
                            } else {
                                lens(
                                    6f.dp.toPx() + 10f.dp.toPx() * damped.pressProgress,
                                    8f.dp.toPx() + 14f.dp.toPx() * damped.pressProgress,
                                    chromaticAberration = true,
                                )
                            }
                        },
                        // 镜头 rim 已归零，不要再叠默认高光。
                        highlight = { Highlight(alpha = 0f) },
                        // navigation_dock.dart `_lensShadows`：
                        // BoxShadow(shadow @ 0.055×3 = 0.165, blur 5, offset (0, 8))
                        shadow = {
                            Shadow(
                                radius = 5.dp,
                                offset = DpOffset(0.dp, 8.dp),
                                color = Color.Black,
                                alpha = 0.165f,
                            )
                        },
                        layerBlock = {
                            // 官方用速度做一点横向拉伸：滑得越快，胶囊越“长”。
                            // F4：速度平滑现为临界阻尼（DockMotionSpecs.velocity，约 127ms），
                            // 停手后拉伸直接回正、不摆；±0.2 夹取只是安全上限，
                            // 不再截断过冲摆动。
                            val velocity = damped.velocity / 10f
                            scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                        },
                            )
                        }
                    )
                    .height(pillHeight)
                    .width(pillWidthDp),
            )

            // ---- 第三层：井（深海军蓝 platter，按下时淡出成纯玻璃）----------
            Box(
                Modifier
                    .graphicsLayer {
                        translationX = pillX()
                        scaleX = damped.scaleX
                        scaleY = damped.scaleY
                        // O1：井的淡出不走弹簧，走 ease-out 补间的 pressAlpha，
                        // 与按压形变同一时间线（按下 127ms／松手 85ms）。
                        alpha = 1f - damped.pressAlpha
                    }
                    .height(pillHeight)
                    .width(pillWidthDp)
                    .background(platterColor, Capsule()),
            )

            // ---- 第四层：强调色内容（井之上，裁进胶囊形状）------------------
            // 不用「窗口 + 反向位移」那套：父级只有胶囊宽，width() 会被夹住，
            // requiredWidth() 又会让子节点溢出后靠不住，实测整排内容偏了两格。
            // 这里直接铺一整条 Row，再用 clipPath 把胶囊那一块裁出来——
            // 没有任何位移补偿，位置天然与底条同源。
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(pillHeight)
                    .padding(horizontal = pad)
                    .drawWithContent {
                        val cx = pillX() - padPx + pillWidth / 2f
                        val halfH = size.height / 2f * damped.scaleY
                        val halfW = pillWidth / 2f * damped.scaleX
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = cx - halfW,
                                    top = size.height / 2f - halfH,
                                    right = cx + halfW,
                                    bottom = size.height / 2f + halfH,
                                    cornerRadius = CornerRadius(halfH),
                                ),
                            )
                        }
                        clipPath(path) { this@drawWithContent.drawContent() }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockTabs(
                    items = items,
                    accent = true,
                    onClick = {},
                    lensPosition = { damped.value },
                )
            }
        }
    }
}

/**
 * 一排页签。官方 LiquidBottomTab：clip(Capsule) + clickable + fillMaxHeight + weight(1f)。
 *
 * [accent] = true 时画在井里：图标与文字都用主题色，并且不注册点击（点击交给底条那一层）。
 *
 * [lensPosition]：胶囊连续位置（只在 accent 层传）。选中项放大倍率由它驱动
 * （DockLens.selectionMagnify，F1），与胶囊滑动同一时间线；静止时选中 1.16、
 * 其余 1，与原来按 selectedIndex 的离散值一致。位置在 graphicsLayer 里读，
 * 不触发重组（与 pillX 同款做法）。
 */
@Composable
private fun RowScope.DockTabs(
    items: List<PrismDockItem>,
    accent: Boolean,
    onClick: (Int) -> Unit,
    lensPosition: (() -> Float)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // prism_ui：未选中 = onSurfaceVariant，镜头内 = primary。
    val tint = if (accent) {
        PrismGlassTokens.dockSelected(scheme)
    } else {
        PrismGlassTokens.dockIdle(scheme)
    }
    items.forEachIndexed { index, item ->
        Column(
            Modifier
                .clip(Capsule())
                .then(
                    if (accent) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                        ) { onClick(index) }
                    },
                )
                .fillMaxHeight()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // F1：放大倍率由胶囊连续位置驱动，不由离散下标瞬时切换。
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = tint,
                modifier = Modifier.size(28.dp).graphicsLayer {
                    val magnify = lensPosition?.let { DockLens.selectionMagnify(it(), index) } ?: 1f
                    scaleX = magnify
                    scaleY = magnify
                },
            )
            Text(
                text = item.label,
                style = prismType.caption2.copy(fontSize = 10.sp),
                color = tint,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer {
                    val magnify = lensPosition?.let { DockLens.selectionMagnify(it(), index) } ?: 1f
                    scaleX = magnify
                    scaleY = magnify
                },
            )
        }
    }
}
