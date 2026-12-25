// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import com.jobeen.ime.ui.theme.prism.PrismFixedColors
import kotlinx.coroutines.delay
import timber.log.Timber
import kotlin.math.roundToInt

/**
 * 设置页 FAB 栈（部署 / 同步）。
 *
 * 来源：上游仓库 Jobeen7/ime 的 `ui/screen/MainScreen.kt`（2026-11-12 定稿）
 * 里那段「辅助触控式悬浮钮」，原样移植到玻璃版设置页。**几何、手感、常量
 * 全部按上游移植，不重新设计**：
 * - 主钮 56dp 实心蓝绿 [FabBlue]，米白 [FabCream] 八臂星芒
 *   （32dp 画布、dotR 12.2dp、圆点半径 2.3dp、臂宽 2.5dp、每臂 45°）；
 * - 星芒平时静止，点按转一圈（[FAB_SPIN_STEP_DEGREES] / [FAB_SPIN_DURATION_MS]）；
 * - 拖动跟手、松手按左右贴边落位，位置存 `jime_fab` 的 `x_frac`/`y_frac`；
 * - 闲置 3 秒整钮淡到 0.4（原视频实测值），触摸/拖动/展开/运行中恒为 1；
 * - 展开时「部署 / 同步」自钮位扇出（52dp 同色圆钮＋11sp 标签），
 *   钮在上半屏则向下扇出、下半屏向上扇出；
 * - 任一运行中主钮换成白色转圈、动作钮禁用并各自转圈。
 *
 * 与上游唯一的差异是**可用区域**：上游挂在 Scaffold 内容区里，天然躲开
 * 顶栏；玻璃版设置页是整屏自绘（edge-to-edge、无 Scaffold），所以这里
 * 自己留上下两道让位——顶部 [FabTopInset] 躲状态栏，底部 [FabBottomInset]
 * 躲底栏玻璃（21dp 外边距＋62dp 栏高＋8dp 顶部投影 = 91dp，取 100dp 留余量）。
 * 拖动范围就是这两道让位之间，钮不会钻到状态栏或底栏玻璃底下。
 */
private val FabBlue = PrismFixedColors.fabBlue
private val FabCream = PrismFixedColors.fabCream

/** 顶部让位：躲开状态栏（本机状态栏 24dp，留 4dp 余量）。 */
private val FabTopInset = 28.dp

/** 底部让位：躲开悬浮底栏玻璃（21+62+8=91dp，取 100dp）。 */
private val FabBottomInset = 100.dp

/** 展开后单个动作的图形：两枚等尺寸圆箭头 PNG（部署单向、同步双向）。 */
private enum class FabGlyph { DEPLOY, SYNC }

/**
 * 诊断用：星芒旋转的放慢倍数。600ms 一圈在 8fps 的 screenrecord 里只有
 * 5 帧，量不出角度；放慢到 8 倍才能逐帧测出「确实在转、转满一圈」。
 * 正式值必须是 1。
 */
private const val DIAG_SPIN_SLOW = 1

/** 闲置淡出到的透明度（已定值，不动）。 */
internal const val FAB_FADED_ALPHA = 0.4f

/** 闲置淡出时长：透明度走 tween＋ease-out，不用弹簧（better-motion：透明度永不用弹簧）。 */
internal const val FAB_FADE_DURATION_MS = 300

/** 闲置淡出规格：300ms tween＋项目 ease-out（[PrismMotion.EaseOutCubic]）。 */
internal val FabFadeSpec: TweenSpec<Float> =
    tween(durationMillis = FAB_FADE_DURATION_MS, easing = PrismMotion.EaseOutCubic)

/** 扇出展开时长：进场钉死规格，不走框架默认（弹出手感与收起成体系）。 */
internal const val FAB_FANOUT_ENTER_DURATION_MS = 300

/** 扇出展开规格（尺寸路）：300ms tween＋ease-out。 */
internal val FabFanoutEnterSizeSpec: TweenSpec<IntSize> =
    tween(durationMillis = FAB_FANOUT_ENTER_DURATION_MS, easing = PrismMotion.EaseOutCubic)

/** 扇出展开规格（透明度路）：300ms tween＋ease-out。 */
internal val FabFanoutEnterAlphaSpec: TweenSpec<Float> =
    tween(durationMillis = FAB_FANOUT_ENTER_DURATION_MS, easing = PrismMotion.EaseOutCubic)

/** 扇出收起时长：短于展开（better-motion：退出比进入短小）。 */
internal const val FAB_FANOUT_EXIT_DURATION_MS = 150

/** 扇出收起规格（尺寸路）：150ms tween＋ease-out。 */
internal val FabFanoutExitSizeSpec: TweenSpec<IntSize> =
    tween(durationMillis = FAB_FANOUT_EXIT_DURATION_MS, easing = PrismMotion.EaseOutCubic)

/** 扇出收起规格（透明度路）：150ms tween＋ease-out。 */
internal val FabFanoutExitAlphaSpec: TweenSpec<Float> =
    tween(durationMillis = FAB_FANOUT_EXIT_DURATION_MS, easing = PrismMotion.EaseOutCubic)

/**
 * 星芒旋转规格：时长保持 600ms（一圈，已定值，不动），缓动改
 * ease-out（起步不再拖沓）。
 */
internal val FabSpinSpec: TweenSpec<Float> =
    tween(
        durationMillis = FAB_SPIN_DURATION_MS * DIAG_SPIN_SLOW,
        easing = PrismMotion.EaseOutCubic,
    )

/**
 * 悬浮 FAB 覆盖层：铺满宿主区域，钮在其内自由拖动。
 *
 * @param expanded 扇出是否展开（宿主持有，供内容区点空白收起）
 * @param onExpandedChange 展开态变化回调
 * @param deployRunning 部署运行中（订阅 EngineDeployState.running）
 * @param syncRunning 同步运行中（订阅 FabSyncState.running）
 * @param onDeploy 点「部署」
 * @param onSync 点「同步」
 */
@Composable
fun PrismFabOverlay(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    deployRunning: Boolean,
    syncRunning: Boolean,
    onDeploy: () -> Unit,
    onSync: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fabPrefs = remember {
        context.getSharedPreferences("jime_fab", Context.MODE_PRIVATE)
    }
    val fabSizePx = with(density) { 60.dp.toPx() }
    val fabMarginPx = with(density) { 16.dp.toPx() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var fabFrac by remember {
        mutableStateOf(
            Offset(
                fabPrefs.getFloat("x_frac", 1f),
                fabPrefs.getFloat("y_frac", 1f),
            ),
        )
    }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var fabFaded by remember { mutableStateOf(false) }
    var interactSeq by remember { mutableStateOf(0) }
    var spinDegrees by remember { mutableFloatStateOf(0f) }
    var settling by remember { mutableStateOf(false) }
    var dragDistancePx by remember { mutableFloatStateOf(0f) }
    var lastDragEndMs by remember { mutableStateOf(0L) }
    val fabAnyRunning = deployRunning || syncRunning

    fun touch() {
        interactSeq++
        fabFaded = false
    }

    // 闲置 3 秒淡到 0.4；拖动中途不淡（旧实现长拖超 3 秒会在拖动中途变淡）。
    LaunchedEffect(interactSeq, expanded, fabAnyRunning, dragging) {
        if (expanded || fabAnyRunning || dragging) {
            fabFaded = false
        } else {
            delay(3000)
            fabFaded = true
        }
    }

    // 运行开始自动收起扇出；运行结束不自动再展开。expanded 刻意不进键：
    // 触发点只应是运行状态变化，而非扇出自身的开关。
    LaunchedEffect(fabAnyRunning) {
        if (fabAnyRunning && expanded) {
            Timber.tag("Fab").i("collapse: running started")
            onExpandedChange(false)
        }
    }

    // G-RM：减弱动效时只淡入淡出，不展开／收缩、不贴边滑、不转星芒
    // （位移／缩放／旋转只在无偏好时出现；闲置淡出本就是透明度，不动）。
    val reducedMotion = PrismMotion.isReducedMotion()

    val fabAlpha by animateFloatAsState(
        targetValue = if (fabFaded) FAB_FADED_ALPHA else 1f,
        animationSpec = FabFadeSpec,
        label = "fabFade",
    )

    fun fracToPx(f: Offset, size: IntSize): Offset {
        if (size == IntSize.Zero) return Offset.Zero
        val w = (size.width - fabSizePx - 2 * fabMarginPx).coerceAtLeast(0f)
        val h = (size.height - fabSizePx - 2 * fabMarginPx).coerceAtLeast(0f)
        return Offset(f.x * w + fabMarginPx, f.y * h + fabMarginPx)
    }

    // 跟手时直接显示，松手后 X 向贴边值做弹簧动画。
    val rawPos = fracToPx(fabFrac, containerSize) + dragOffset
    val boundedX = rawPos.x.coerceIn(
        fabMarginPx,
        (containerSize.width - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
    )
    val boundedY = rawPos.y.coerceIn(
        fabMarginPx,
        (containerSize.height - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
    )
    // 弹簧只在松手贴边阶段启用：首帧量到尺寸/旋转重建直接落位，
    // 不从左边缘滑入；拖动中 snap 跟随，松手不回跳。
    val snapX by animateFloatAsState(
        targetValue = boundedX,
        animationSpec = if (reducedMotion || dragging || !settling) {
            snap()
        } else {
            spring(stiffness = Spring.StiffnessMediumLow)
        },
        label = "fabSnapX",
        finishedListener = { settling = false },
    )
    val displayX = if (dragging || containerSize == IntSize.Zero) boundedX else snapX
    val displayY = boundedY
    val expandDown = displayY < containerSize.height / 2f

    // 松手/取消统一落位：从实时状态重算当前位置（不用组合期捕获的
    // boundedX/Y，避免旧手势闭包读到首帧零尺寸），贴最近左右边、
    // 保持高度并持久化；取消不弹回旧位。
    fun settleFab() {
        val curRaw = fracToPx(fabFrac, containerSize) + dragOffset
        val cur = Offset(
            curRaw.x.coerceIn(
                fabMarginPx,
                (containerSize.width - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
            ),
            curRaw.y.coerceIn(
                fabMarginPx,
                (containerSize.height - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
            ),
        )
        dragOffset = Offset.Zero
        val h = (containerSize.height - fabSizePx - 2 * fabMarginPx).coerceAtLeast(1f)
        val snapped = Offset(
            x = if (cur.x < containerSize.width / 2f) 0f else 1f,
            y = ((cur.y - fabMarginPx) / h).coerceIn(0f, 1f),
        )
        fabFrac = snapped
        fabPrefs.edit()
            .putFloat("x_frac", snapped.x)
            .putFloat("y_frac", snapped.y)
            .apply()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = FabTopInset, bottom = FabBottomInset),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { containerSize = it },
        ) {
            if (containerSize == IntSize.Zero) return@Box
            val fanoutX = displayX + (fabSizePx - with(density) { 52.dp.toPx() }) / 2
            val fanoutGapPx = with(density) { 12.dp.toPx() }
            AnimatedVisibility(
                visible = expanded,
                // 只淡入＋短位移，不改高度：expandVertically 改高会让
                // layout 按新高重定位，向上扇出逐帧跳位闪烁。
                enter = if (reducedMotion) fadeIn(animationSpec = FabFanoutEnterAlphaSpec) else fadeIn(animationSpec = FabFanoutEnterAlphaSpec) +
                    slideInVertically(
                        animationSpec = tween(
                            durationMillis = FAB_FANOUT_ENTER_DURATION_MS,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                        initialOffsetY = { if (expandDown) -it / 4 else it / 4 },
                    ),
                exit = if (reducedMotion) fadeOut(animationSpec = FabFanoutExitAlphaSpec) else fadeOut(animationSpec = FabFanoutExitAlphaSpec) +
                    slideOutVertically(
                        animationSpec = tween(
                            durationMillis = FAB_FANOUT_EXIT_DURATION_MS,
                            easing = PrismMotion.EaseOutCubic,
                        ),
                        targetOffsetY = { if (expandDown) -it / 4 else it / 4 },
                    ),
                // layout 阶段按实测高度定位：向上扇出首帧即终位，
                // 不靠 onSizeChanged 回填高度再跳位。
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        val y = if (expandDown) {
                            displayY + fabSizePx + fanoutGapPx
                        } else {
                            displayY - fanoutGapPx - placeable.height
                        }
                        placeable.placeRelative(
                            fanoutX.roundToInt(),
                            y.roundToInt(),
                        )
                    }
                },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FabAction(
                            label = stringResource(R.string.fab_deploy),
                            glyph = FabGlyph.DEPLOY,
                            running = deployRunning,
                            enabled = expanded && !fabAnyRunning,
                            onClick = {
                                touch()
                                Timber.tag("Fab").i("action deploy, collapse")
                                onExpandedChange(false)
                                onDeploy()
                            },
                        )
                        FabAction(
                            label = stringResource(R.string.fab_sync),
                            glyph = FabGlyph.SYNC,
                            running = syncRunning,
                            enabled = expanded && !fabAnyRunning,
                            onClick = {
                                touch()
                                Timber.tag("Fab").i("action sync, collapse")
                                onExpandedChange(false)
                                onSync()
                            },
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(displayX.roundToInt(), displayY.roundToInt()) }
                    .size(60.dp)
                    .alpha(fabAlpha)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                touch()
                                Timber.tag("Fab").i("drag start, collapse")
                                onExpandedChange(false)
                                dragging = true
                                settling = false
                                dragDistancePx = 0f
                            },
                            onDragEnd = {
                                dragging = false
                                lastDragEndMs = System.currentTimeMillis()
                                settleFab()
                                settling = true
                                Timber.tag("Fab").i("drag end, settle")
                            },
                            onDragCancel = {
                                dragging = false
                                lastDragEndMs = System.currentTimeMillis()
                                settleFab()
                                settling = true
                            },
                            onDrag = { change, dragAmount ->
                                dragOffset += dragAmount
                                dragDistancePx += dragAmount.getDistance()
                                change.consume()
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                // 主钮：蓝绿圆钮＋米白八臂星芒。不用 FloatingActionButton
                // （它在钮面另画一层白色八角）；也不用玻璃／渐变——浅色页上看不见。
                val fabInteractionSource = remember { MutableInteractionSource() }
                val asteriskRotation by animateFloatAsState(
                    targetValue = spinDegrees,
                    // G-RM：减弱动效时星芒不转（转满一圈终态与起点视觉一致，直接到位）。
                    animationSpec = if (reducedMotion) snap() else FabSpinSpec,
                    label = "fabAsteriskSpin",
                )
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(FabBlue, CircleShape)
                        // 去涟漪：默认涟漪按 56dp 方形裁剪，点按会在圆圈外露
                        // 一圈方形阴影；点按反馈只留星芒转一圈。
                        .clickable(
                            indication = null,
                            interactionSource = fabInteractionSource,
                        ) {
                            // 拖动与点按同手势双触发：dragging 时点按直接
                            // 让路（只查 lastDragEndMs 时 clickable 先于
                            // onDragEnd 跑，守卫查了个寂寞，展开翻两次闪烁）。
                            if (dragging) return@clickable
                            // 刚拖完的松手不算点按：小拖动松手不误触弹出。
                            if (System.currentTimeMillis() - lastDragEndMs < 300 &&
                                dragDistancePx > 0f
                            ) {
                                return@clickable
                            }
                            touch()
                            val next = nextFabMainState(
                                spinDegrees,
                                expanded,
                                fabAnyRunning,
                            )
                            spinDegrees = next.spinDegrees
                            Timber.tag("Fab").i(
                                "main click expanded %s -> %s running=%s",
                                expanded, next.expanded, fabAnyRunning,
                            )
                            onExpandedChange(next.expanded)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (fabAnyRunning) {
                        // 运行态只留旋转弧：默认底圈会在钮上画成实心白块，置透明去掉。
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                            trackColor = Color.Transparent,
                        )
                    } else {
                        Canvas(
                            modifier = Modifier
                                .size(32.dp)
                                .rotate(asteriskRotation),
                        ) {
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val dotR = 12.2.dp.toPx()
                            val dotRadius = 2.3.dp.toPx()
                            val armWidth = 2.5.dp.toPx()
                            for (i in 0 until FAB_ASTERISK_ARM_COUNT) {
                                val (dx, dy) = fabAsteriskArmEnd(i, dotR)
                                val end = Offset(c.x + dx, c.y + dy)
                                drawLine(
                                    color = FabCream,
                                    start = c,
                                    end = end,
                                    strokeWidth = armWidth,
                                    cap = StrokeCap.Round,
                                )
                                drawCircle(
                                    color = FabCream,
                                    radius = dotRadius,
                                    center = end,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 扇出后的单个动作：52dp 实心蓝绿圆钮＋下方 11sp 标签。
 * 图标 32dp、米白（`BlendMode.SrcIn` 着色，保留 PNG 的 alpha 形状）。
 */
@Composable
private fun FabAction(
    label: String,
    glyph: FabGlyph,
    running: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val actionInteractionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = actionInteractionSource,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(FabBlue, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (running) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                    trackColor = Color.Transparent,
                )
            } else {
                Image(
                    painter = painterResource(
                        if (glyph == FabGlyph.DEPLOY) {
                            R.drawable.ic_fab_deploy
                        } else {
                            R.drawable.ic_fab_sync
                        },
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    colorFilter = ColorFilter.tint(FabCream, BlendMode.SrcIn),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = prismType.caption2.fontSize,
            color = prismColors.secondaryLabel,
        )
    }
}
