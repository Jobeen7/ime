package com.jobeen.ime.ui.screen

import android.content.Context
import android.graphics.BlurMaskFilter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.jobeen.ime.ui.theme.BackgroundDark
import com.jobeen.ime.ui.theme.BackgroundLight
import com.jobeen.ime.ui.theme.BottomBarMode
import com.jobeen.ime.ui.theme.DockLens
import com.jobeen.ime.ui.theme.FabBlue
import com.jobeen.ime.ui.theme.FabCream
import com.jobeen.ime.ui.theme.GlassBorderDark
import com.jobeen.ime.ui.theme.GlassBorderLight
import com.jobeen.ime.ui.theme.GlassChain
import com.jobeen.ime.ui.theme.GlassSurface
import com.jobeen.ime.ui.theme.LocalImeDarkTheme
import com.jobeen.ime.ui.theme.LocalLiquidGlassMode
import com.jobeen.ime.ui.theme.TabAnimationMode
import com.jobeen.ime.ui.theme.glassChainFor
import com.jobeen.ime.ui.theme.glassTintFor
import com.jobeen.ime.base.feedback.InputFeedbacks
import com.jobeen.ime.ui.theme.PageGradientBottomDark
import com.jobeen.ime.ui.theme.PageGradientBottomLight
import com.jobeen.ime.ui.theme.PageGradientTopDark
import com.jobeen.ime.ui.theme.PageGradientTopLight
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.AppReset
import com.jobeen.ime.ui.MainActivity
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.NavRow
import com.jobeen.ime.ui.screen.ScreenComponent.ResetConfirmDialogs
import androidx.compose.ui.text.style.TextAlign
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop

// FAB 实心色见 ui/theme/Color.kt 的 FabBlue／FabCream（2026-11-12 他定，主钮与动作钮两处共用）。

/**
 * 设置主页 v3（2026-12-04 重做）：底栏 4 tab（主页／文件／工具／关于），
 * tab 切换只换本屏内容，不重建 Activity；tab 顶栏只剩居中标题；
 * 搜索、分组子页、顶栏返回与测试输入面板已删（G3/N2）。
 * FAB 只放在主页 tab：辅助触控式玻璃圆钮，可拖动、松手贴边；
 * 展开时部署、同步两动作自钮位扇出（圆形玻璃钮＋onSurface 图标）。
 */
@Composable
fun MainScreen(
    /** 单页导航回调：入参为目录页键（见 catalogPages），分发由调用方接。 */
    onOpenPage: (String) -> Unit,
    isImeConfigured: Boolean = true,
    onOpenImePicker: () -> Unit = {},
    onDeploy: () -> Unit,
    onSync: () -> Unit,
    deployRunning: Boolean = false,
    syncRunning: Boolean = false,
    /** deep link 待导航页键（WO52 4.2）：MainActivity 置入，消费后清掉。 */
    deepLinkPageKey: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
    /** v3 deep link 待选 tab（N5）：MainActivity 置入，消费后清掉。 */
    initialTab: MainTab? = null,
    onInitialTabConsumed: () -> Unit = {},
    /** 底栏形态（外观页设置，默认悬浮＝现状）与 tab 切换过渡（默认滑动）。 */
    bottomBarMode: BottomBarMode = BottomBarMode.FLOATING,
    tabAnimation: TabAnimationMode = TabAnimationMode.SLIDE,
) {
    // 页内态用 rememberSaveable——旋转／recreate 不丢展开态与当前 tab。
    // v3 底栏 tab 态（N1）：枚举 MainTab 可进 Bundle（Serializable），
    // 无需自定义 Saver。
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var fabExpanded by rememberSaveable { mutableStateOf(false) }
    // 空白点按收起 FAB 的指示源（W14-1）：无指示、无涟漪。
    // 必须无条件 remember——不可放在条件分支里。
    val fabDismissInteraction = remember { MutableInteractionSource() }
    // 星芒旋转角度（U-L4）：必须在 FAB 覆盖层条件之外持有——覆盖层只在
    // 主页 tab 组合，角度放钮内会归零；旋转进度随页内态保存，
    // 点按后未转完就切 tab 再回来继续转完。
    var spinDegrees by rememberSaveable { mutableFloatStateOf(0f) }
    val homeScroll = rememberScrollState()
    val filesScroll = rememberScrollState()
    val toolsScroll = rememberScrollState()
    val aboutScroll = rememberScrollState()
    val fabAnyRunning = deployRunning || syncRunning

    // 辅助触控式悬浮钮（仅设置页内）：可拖动、松手左右贴边、
    // 闲置 3 秒变淡、扇出方向跟随钮的位置（上半屏向下展开）。
    val context = LocalContext.current
    // 主页顶栏 ⋮ 菜单的重置（v5 屏 1）：复用关于页同一动作
    // （AppReset.resetToInitialState＋ResetConfirmDialogs 二次确认，
    // 见 AboutScreen.kt 的 doReset／resetStep），不另写一套。
    val resetScope = rememberCoroutineScope()
    val msgResetFailed = stringResource(R.string.about_reset_failed)
    var menuExpanded by remember { mutableStateOf(false) }
    var resetStep by remember { mutableStateOf(0) }
    var resetting by remember { mutableStateOf(false) }

    /** 重置执行：与 AboutScreen.doReset 同口径（成功重进设置 home，失败 Toast）。 */
    fun doReset() {
        if (resetting) return
        resetting = true
        resetScope.launch {
            val result = AppReset.resetToInitialState(context)
            resetting = false
            result.onSuccess {
                val intent = android.content.Intent(context, MainActivity::class.java).apply {
                    flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                        android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                context.startActivity(intent)
                (context as? android.app.Activity)?.finish()
            }.onFailure {
                android.widget.Toast.makeText(
                    context,
                    msgResetFailed,
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val fabPrefs = remember { context.getSharedPreferences("jime_fab", Context.MODE_PRIVATE) }
    val density = LocalDensity.current
    val fabSizePx = with(density) { 60.dp.toPx() }
    val fabMarginPx = with(density) { 16.dp.toPx() }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    // 底栏实测高度（px）：底栏改浮在内容上之后，内容盒全高含底栏区；
    // FAB 活动区要扣掉底栏高，否则默认停在右下角的 FAB 会藏到底栏之后
    // （底栏在根 Box 里后画、盖住 FAB，且该区域点按被底栏截住）。
    // 初值 88dp＝各 tab 末尾“底栏避让”Spacer 的值（底栏占位高度，
    // 底栏实测约 80dp：图标 21dp＋标签 11sp＋上下内边距 8+7dp×2＋
    // 底边距 14dp，见 MainTabBar）；底栏 onSizeChanged 后纠为实测值。
    var tabBarHeightPx by remember {
        mutableStateOf(with(density) { 88.dp.toPx().roundToInt() })
    }
    // FAB 活动区＝内容盒扣掉底栏高（约等于改动前的可用高：此前 Scaffold
    // bottomBar 槽位已预留底栏高，内容盒不含底栏区；已存的 x/y_frac
    // 仍对应同一物理位置）。
    val fabBoundsSize = IntSize(
        containerSize.width,
        (containerSize.height - tabBarHeightPx).coerceAtLeast(0),
    )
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
    fun touch() {
        interactSeq++
        fabFaded = false
    }
    // 原汁原味（视频实测）：闲置 3 秒后整钮淡到 0.4（闲置中心
    // #707A7F 对墙纸 #23363E 解出约 0.40；拖动/展开时中心皆为
    // 纯白 #FFFFFF，即不透明）；触摸/拖动/展开/运行中恒为 1。
    // 拖动中途不淡：dragging 进 effect 键与条件，松手才重计
    // 3 秒（旧实现长拖超 3 秒会在拖动中途变淡）。
    LaunchedEffect(interactSeq, fabExpanded, fabAnyRunning, dragging) {
        if (fabExpanded || fabAnyRunning || dragging) {
            fabFaded = false
        } else {
            delay(3000)
            fabFaded = true
        }
    }
    // 运行开始自动收起：任一运行源起跑（fabAnyRunning 由 false
    // 变 true）时，若扇出正展开则收起；已收起时不写状态，无额外
    // 副作用；运行结束不自动再展开。fabExpanded 刻意不进键：触发
    // 点只应是运行状态变化，而非扇出自身的开关。运行指示与上
    // 述变淡 effect 均不动。
    LaunchedEffect(fabAnyRunning) {
        if (fabAnyRunning && fabExpanded) {
            fabExpanded = false
        }
    }
    val fabAlpha by animateFloatAsState(
        targetValue = if (fabFaded) 0.4f else 1f,
        label = "fabFade",
    )
    fun fracToPx(f: Offset, size: IntSize): Offset {
        if (size == IntSize.Zero) return Offset.Zero
        val w = (size.width - fabSizePx - 2 * fabMarginPx).coerceAtLeast(0f)
        val h = (size.height - fabSizePx - 2 * fabMarginPx).coerceAtLeast(0f)
        return Offset(f.x * w + fabMarginPx, f.y * h + fabMarginPx)
    }
    // 跟手时直接显示，松手后 X 向贴边值做弹簧动画。
    // 活动区用 fabBoundsSize（内容盒扣掉底栏高），不用 containerSize。
    val rawPos = fracToPx(fabFrac, fabBoundsSize) + dragOffset
    val boundedX = rawPos.x.coerceIn(
        fabMarginPx,
        (fabBoundsSize.width - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
    )
    val boundedY = rawPos.y.coerceIn(
        fabMarginPx,
        (fabBoundsSize.height - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
    )
    val snapX by animateFloatAsState(
        targetValue = boundedX,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fabSnapX",
    )
    val displayX = if (dragging || containerSize == IntSize.Zero) boundedX else snapX
    val displayY = boundedY
    var fanoutHeightPx by remember { mutableStateOf(0) }
    val expandDown = displayY < fabBoundsSize.height / 2f
    // 松手/取消统一落位：从实时状态重算当前位置（不用组合期捕获的
    // boundedX/Y，避免旧手势闭包读到首帧零尺寸），贴最近左右边、
    // 保持高度并持久化；取消不再弹回旧位。
    fun settleFab() {
        val curRaw = fracToPx(fabFrac, fabBoundsSize) + dragOffset
        val cur = Offset(
            curRaw.x.coerceIn(
                fabMarginPx,
                (fabBoundsSize.width - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
            ),
            curRaw.y.coerceIn(
                fabMarginPx,
                (fabBoundsSize.height - fabSizePx - fabMarginPx).coerceAtLeast(fabMarginPx),
            ),
        )
        dragOffset = Offset.Zero
        val h = (fabBoundsSize.height - fabSizePx - 2 * fabMarginPx).coerceAtLeast(1f)
        val snapped = Offset(
            x = if (cur.x < fabBoundsSize.width / 2f) 0f else 1f,
            y = ((cur.y - fabMarginPx) / h).coerceIn(0f, 1f),
        )
        fabFrac = snapped
        fabPrefs.edit()
            .putFloat("x_frac", snapped.x)
            .putFloat("y_frac", snapped.y)
            .apply()
    }

    // 目录行：标题＋副标题＋组＋点击动作；入口与目的地与改版前完全一致，
    // 只改呈现（主页组卡片＋子页行），不改偏好键、不改回调、不碰键盘服务。
    // 行表唯一来源＝目录表 catalogPages（键、标题、副标题、组与之一致）。
    // 点击表由目录派生（S1 单源化）：加页只改目录，此处不再手写第二份；
    // 键重复会使 associate 丢项，size 断言让它在开发期即暴露。
    val catalog = catalogPages()
    val rowClicks: Map<String, () -> Unit> = catalog.associate { page ->
        page.key to { onOpenPage(page.navKey) }
    }
    check(rowClicks.size == catalog.size) { "设置目录页键重复" }
    /** 目录内页键的点击：键均来自目录派生数据，取不到即开发期不一致。 */
    fun openCatalogPage(key: String) {
        // "about" 键不走 Activity（N5）：直接选中关于 tab。
        if (key == "about") {
            selectedTab = MainTab.ABOUT
            return
        }
        val click = rowClicks[key]
        check(click != null) { "设置目录缺点击回调：$key" }
        click()
    }
    // deep link 导航（WO52 4.2）：页键到即走 rowClicks 的同一回调，
    // 消费一次；未知键由路由层先拦，此处找不到即跳过。
    // "about" 键不走 Activity（N5）：直接选中关于 tab。
    LaunchedEffect(deepLinkPageKey) {
        val key = deepLinkPageKey ?: return@LaunchedEffect
        if (key == "about") selectedTab = MainTab.ABOUT else rowClicks[key]?.invoke()
        onDeepLinkConsumed()
    }
    // v3 deep link 待选 tab（N5）：MainActivity 置入，消费一次。
    LaunchedEffect(initialTab) {
        val tab = initialTab ?: return@LaunchedEffect
        selectedTab = tab
        onInitialTabConsumed()
    }
    // v3 底栏玻璃（G4）：每屏一个共享背景层，根部全屏渐变经
    // layerBackdrop 只录渐变，卡片从层外经 drawBackdrop 采样。
    // 记录层绝不能含任何玻璃消费者（2026-12-04 启动闪退：层录整列＋
    // 卡片采同一层＝层画自己，RenderNode prepareTree 无限递归，栈溢出）。
    val screenBackdrop = rememberLayerBackdrop()
    // 底栏内容层（第二层）：只录滚动列（卡片与行在列内），供底栏采样——
    // 教程 Glass Bottom Bar 步骤 2（backdrop 既有底色、也有内容）；
    // 背景是内容盒后的全屏兄弟层，层内透明处透出真底色，步骤 2 的
    // 意图由结构满足（背景盒不进内容层，否则含底栏成环）。
    // 层内卡片只消费渐变层、不消费内容层；底栏在列表外消费内容层，
    // 故不自引用（见 ScreenComponent.kt LocalGlassContentBackdrop 注释）。
    // 底栏链按档取（见 glassChainFor）：standard blur 8／lens 24/24，
    // 不照抄教程底吧的 blur 4／lens 16/32——那是单颗药丸条的值，
    // 我们是 4 tab 底栏。
    val listBackdrop = rememberLayerBackdrop()
    val tabTitleRes = when (selectedTab) {
        MainTab.HOME -> R.string.ui_tab_home
        MainTab.FILES -> R.string.ui_tab_files
        MainTab.TOOLS -> R.string.ui_tab_tools
        MainTab.ABOUT -> R.string.ui_tab_about
    }

    // 根部全屏底色（扁平，深 #000000、浅 #FCF8F9，PageGradient* 见
    // ui/theme/Color.kt，上下同值故 verticalGradient 即扁平），
    // 挂 .layerBackdrop 作记录层；Scaffold 透明，底色透出。
    // 深浅取应用模式 LocalImeDarkTheme，不用 isSystemInDarkTheme()——
    // 用户显式选亮／暗时系统值是错的（见 SettingsPage.kt:125）。
    // 层里只许有背景，绝不能有任何玻璃消费者（见下文 G4 注释）。
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(screenBackdrop)
                .background(
                    Brush.verticalGradient(
                        colors = if (LocalImeDarkTheme.current) {
                            listOf(PageGradientTopDark, PageGradientBottomDark)
                        } else {
                            listOf(PageGradientTopLight, PageGradientBottomLight)
                        },
                    ),
                ),
        )
        // 共享层包住整屏（含 topBar）：顶栏的玻璃 ⋮ 钮从 Local 里取层，
        // 不走 Local 会退化成透明底＋边框的 plain 圆钮。
        CompositionLocalProvider(LocalGlassBackdrop provides screenBackdrop) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
            topBar = {
                // tab 顶栏（N2）：居中标题；左 44dp 占位；右只在主页 tab
                // 放玻璃 ⋮ 钮（v5 屏 1），其余 tab 仍是 44dp 占位。
                // 吃状态栏内边距：标题／内容让开状态栏与前置摄像头。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(44.dp))
                    Text(
                        text = stringResource(tabTitleRes),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        // 标题裸 Text 默认落黑色，深色底上黑压黑；显式给 onSurface。
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = ScreenComponent.barFontSize,
                        lineHeight = 30.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (selectedTab == MainTab.HOME) {
                        // ⋮ 菜单（v5 屏 1）：只有“重置应用设置”一行（红），
                        // 点行进关于页同一套二次确认＋重置动作。
                        Box {
                            GlassCircleButton(onClick = { menuExpanded = true }) {
                                Icon(
                                    FeatherIcons.moreVertical,
                                    contentDescription = stringResource(R.string.more),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.about_reset),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        if (!resetting) resetStep = 1
                                    },
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.width(44.dp))
                    }
                }
            },
            containerColor = Color.Transparent,
            // 固定档：底栏回 Scaffold bottomBar 槽位（槽位预留底栏高，
            // 内容滑到槽位之上即止）；悬浮档仍走根 Box 末尾的覆盖层
            // （8935e3e7 的现状），槽位空着。
            bottomBar = {
                if (bottomBarMode == BottomBarMode.FIXED) {
                    MainTabBar(
                        selectedTab = selectedTab,
                        onSelect = { selectedTab = it },
                        backdrop = listBackdrop,
                        bottomBarMode = BottomBarMode.FIXED,
                        // 槽位里的实测高同样量给 FAB 活动区（与悬浮档同口径）。
                        modifier = Modifier.onSizeChanged { tabBarHeightPx = it.height },
                    )
                }
            },
        ) { padding ->
            // v3 玻璃接线（G4）：与 SettingsPageScaffold 同款——根部底色进
            // 共享层，卡片从 Local 里取层变玻璃；悬浮档底栏改浮在内容上
            // （见根 Box 末尾），采内容层 listBackdrop。层里只有底色，
            // 没有任何 drawBackdrop 消费者（见上文 G4 注释）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .onSizeChanged { containerSize = it },
            ) {
                // 点空白收起 FAB（W14-1）：收起探测挂在内容列本身。
                // 此前收起层放在内容列之下，Compose 点按不落到下面的
                // 兄弟层，该层自始至终收不到点按（已删）。列级点按只
                // 在无子项消费时触发：设置行点按仍导航，拖动仍滚动；
                // 仅主页 tab 展开时生效。
                // 内容层挂在滚动列上：录列内卡片与行，供底栏采样（见上文
                // listBackdrop 注释）。层在 verticalScroll 之外，录的是
                // 当前视口内容（滚动时重录）；卡片在列内但只消费渐变层，
                // 不消费内容层，故不自引用。
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(listBackdrop)
                        .verticalScroll(
                            when (selectedTab) {
                                MainTab.HOME -> homeScroll
                                MainTab.FILES -> filesScroll
                                MainTab.TOOLS -> toolsScroll
                                MainTab.ABOUT -> aboutScroll
                            },
                        )
                        .padding(horizontal = 16.dp)
                        .then(
                            if (fabExpanded && selectedTab == MainTab.HOME) {
                                Modifier.clickable(
                                    interactionSource = fabDismissInteraction,
                                    indication = null,
                                ) { fabExpanded = false }
                            } else {
                                Modifier
                            },
                        ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                Spacer(Modifier.height(4.dp))

                // tab 切换过渡（外观页设置，抄对端 home.dart，不许自定）：
                // 滑动＝纯平移（PageView + animateToPage，home.dart:325-340），
                // 两页完全不透明并排移动，新页绝不透出旧页——此前加的
                // fadeIn/fadeOut 让新页半透明、旧页字从卡里透出来，已删；
                // 淡入＝原地交叉淡（_FadeTabPage，home.dart:399-440），
                // 每页是含不透明页底的整页快照，淡入层自带页底色。
                // 时长与曲线照抄 prism_ui（见文件末尾 TAB_* 常量）。
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (tabAnimation == TabAnimationMode.FADE) {
                            fadeIn(
                                animationSpec = tween(
                                    durationMillis = TAB_FADE_DURATION_MS,
                                    easing = TabFadeEasing,
                                ),
                            ) togetherWith fadeOut(
                                animationSpec = tween(
                                    durationMillis = TAB_FADE_DURATION_MS,
                                    easing = TabFadeEasing,
                                ),
                            )
                        } else {
                            val forward = tabSlideDirection(initialState, targetState) > 0
                            slideInHorizontally(
                                animationSpec = tween(
                                    durationMillis = TAB_SLIDE_DURATION_MS,
                                    easing = TabSlideEasing,
                                ),
                            ) { if (forward) it else -it } togetherWith
                                slideOutHorizontally(
                                    animationSpec = tween(
                                        durationMillis = TAB_SLIDE_DURATION_MS,
                                        easing = TabSlideEasing,
                                    ),
                                ) { if (forward) -it else it }
                        }.using(SizeTransform(clip = false))
                    },
                    label = "mainTab",
                ) { tab ->
                    // 淡入层自带不透明页底色（对端整页快照的等价做法）：
                    // 淡入档交叉淡时新页底色盖住旧页；滑动档不用（纯平移，
                    // 新页全程不透明，旧页透不出来）。
                    Column(
                        modifier = if (tabAnimation == TabAnimationMode.FADE) {
                            Modifier.fillMaxWidth()
                                .background(fadePageBackgroundColor(LocalImeDarkTheme.current))
                        } else {
                            Modifier
                        },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                // 行标题／副标题：目录 subtitleRes 有现成的就复用（G10）；
                // mockup 文案与目录副标题不同的两行（输入方案“万象”、
                // 键盘皮肤“默认 · 莫奈色”）用新增 ui_ 字符串。
                val titles = catalog.associate { it.key to stringResource(it.titleRes) }
                val subtitles = catalog.associate {
                    it.key to it.subtitleRes?.let { res -> stringResource(res) }
                }

                when (tab) {
                    MainTab.HOME -> {
                        // 切换输入法红条：仅当 Jime 不是当前输入法时出现；
                        // 已是当前时整条不存在（不是隐藏占位）。
                        // 点按调出系统输入法选择器。
                        if (!isImeConfigured) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                ),
                                onClick = onOpenImePicker,
                            ) {
                                Text(
                                    text = stringResource(R.string.ime_not_current_switch),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        // 主页 tab（H，v5 屏 1）：一张玻璃大卡、6 行平铺、不分组。
                        // 行标题直接用 strings.xml 现成串（目录 keyboard／
                        // toolbar 的标题是“键盘布局”／“工具栏”，与 hub 文案
                        // 不同，不走 titles 映射）；除符号栏外无副标题。
                        // 输入行为行已删（2026-12-05 他令）：它与键盘设置
                        // 同开同一页、标题却是键盘设置；输入行为组仍在键
                        // 盘设置页末尾（符号自动成对），一字未动。
                        GroupCard {
                            NavRow(
                                title = stringResource(R.string.keyboard_settings_title),
                                icon = FeatherIcons.sliders,
                                onClick = { openCatalogPage("keyboard") },
                            )
                            NavRow(
                                title = stringResource(R.string.sound_haptics_title),
                                icon = FeatherIcons.volume,
                                onClick = { openCatalogPage("sound") },
                            )
                            NavRow(
                                title = stringResource(R.string.keyboard_font_title),
                                icon = FeatherIcons.type,
                                onClick = { openCatalogPage("font") },
                            )
                            NavRow(
                                title = stringResource(R.string.toolbar_settings_title),
                                icon = FeatherIcons.grid,
                                onClick = { openCatalogPage("toolbar") },
                            )
                            NavRow(
                                title = stringResource(R.string.keyboard_menu_title),
                                icon = FeatherIcons.menu,
                                onClick = { openCatalogPage("keyboardMenu") },
                                showDivider = false,
                            )
                        }
                        // 底部留白 96dp：悬浮 FAB 区（60dp 钮＋16dp 边距）上方
                        // 不遮挡末行，滚动到底时末行仍可完整点按。只留主页 tab。
                        Spacer(Modifier.height(96.dp))
                    }
                    MainTab.FILES -> {
                        // 文件 tab（F）：组头纯文字在卡外（灰字，不用蓝字
                        // SettingsGroup 标题），卡片玻璃（GroupCard）。
                        FilesSectionLabel(stringResource(R.string.ui_files_transfer))
                        GroupCard {
                            NavRow(
                                title = titles.getValue("files"),
                                subtitle = subtitles.getValue("files"),
                                onClick = { openCatalogPage("files") },
                                showDivider = false,
                            )
                        }
                        FilesSectionLabel(stringResource(R.string.ui_files_data))
                        GroupCard {
                            NavRow(
                                title = titles.getValue("userdict"),
                                subtitle = subtitles.getValue("userdict"),
                                onClick = { openCatalogPage("userdict") },
                            )
                            NavRow(
                                title = titles.getValue("backup"),
                                subtitle = subtitles.getValue("backup"),
                                onClick = { openCatalogPage("backup") },
                                showDivider = false,
                            )
                        }
                        // 底栏避让（悬浮档）：末行滚动到底时不被底栏遮挡；
                        // 固定档槽位已预留高度，不再留空。
                        if (bottomBarMode == BottomBarMode.FLOATING) {
                            Spacer(Modifier.height(88.dp))
                        }
                    }
                    MainTab.TOOLS -> {
                        // 工具 tab（T，v5 屏 11）：一张玻璃大卡、5 行平铺。
                        GroupCard {
                            NavRow(
                                title = titles.getValue("phrase"),
                                subtitle = subtitles.getValue("phrase"),
                                icon = FeatherIcons.message,
                                onClick = { openCatalogPage("phrase") },
                            )
                            NavRow(
                                title = titles.getValue("clipboard"),
                                subtitle = subtitles.getValue("clipboard"),
                                icon = FeatherIcons.clipboard,
                                onClick = { openCatalogPage("clipboard") },
                            )
                            // 脚本（v5 屏 11 第 3 行，新位置）：JS 语音插件
                            // 原来只在语音页，两处进同一页（CloudVoicePluginsActivity）。
                            NavRow(
                                title = titles.getValue("script"),
                                subtitle = subtitles.getValue("script"),
                                icon = FeatherIcons.code,
                                onClick = { openCatalogPage("script") },
                            )
                            NavRow(
                                title = titles.getValue("ai"),
                                subtitle = subtitles.getValue("ai"),
                                icon = FeatherIcons.terminal,
                                onClick = { openCatalogPage("ai") },
                            )
                            NavRow(
                                title = titles.getValue("stats"),
                                subtitle = subtitles.getValue("stats"),
                                icon = FeatherIcons.chart,
                                onClick = { openCatalogPage("stats") },
                                showDivider = false,
                            )
                        }
                        // 底栏避让（悬浮档）：末行滚动到底时不被底栏遮挡；
                        // 固定档槽位已预留高度，不再留空。
                        if (bottomBarMode == BottomBarMode.FLOATING) {
                            Spacer(Modifier.height(88.dp))
                        }
                    }
                    MainTab.ABOUT -> {
                        // 关于 tab（A）：关于内容本身，不跳子页。
                        AboutContent(onOpenAppearance = { openCatalogPage("appearance") })
                        // 底栏避让（悬浮档）：末行滚动到底时不被底栏遮挡；
                        // 固定档槽位已预留高度，不再留空。
                        if (bottomBarMode == BottomBarMode.FLOATING) {
                            Spacer(Modifier.height(88.dp))
                        }
                    }
                }
                    }
                }
                }

                // 悬浮钮覆盖层（内容之上）：扇出在钮的上方或下方，
                // 钮本身可拖动；收起层在内容之下，不影响钮的点按。
                if (selectedTab == MainTab.HOME && containerSize != IntSize.Zero) {
                    val fanoutX = displayX + (fabSizePx - with(density) { 52.dp.toPx() }) / 2
                    val fanoutY = if (expandDown) {
                        displayY + fabSizePx + with(density) { 12.dp.toPx() }
                    } else {
                        displayY - fanoutHeightPx - with(density) { 12.dp.toPx() }
                    }
                    AnimatedVisibility(
                        visible = fabExpanded,
                        enter = expandVertically(
                            expandFrom = if (expandDown) Alignment.Top else Alignment.Bottom,
                        ) + fadeIn(),
                        exit = shrinkVertically(
                            shrinkTowards = if (expandDown) Alignment.Top else Alignment.Bottom,
                        ) + fadeOut(),
                        modifier = Modifier.offset {
                            IntOffset(fanoutX.roundToInt(), fanoutY.roundToInt())
                        },
                    ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.onSizeChanged { fanoutHeightPx = it.height },
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    FabAction(
                                        label = stringResource(R.string.fab_deploy),
                                        glyph = FabGlyph.DEPLOY,
                                        running = deployRunning,
                                        enabled = !fabAnyRunning,
                                        onClick = {
                                            touch()
                                            fabExpanded = false
                                            onDeploy()
                                        },
                                    )
                                    FabAction(
                                        label = stringResource(R.string.fab_sync),
                                        glyph = FabGlyph.SYNC,
                                        running = syncRunning,
                                        enabled = !fabAnyRunning,
                                        onClick = {
                                            touch()
                                            fabExpanded = false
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
                            .pointerInput(fabBoundsSize) {
                                detectDragGestures(
                                    onDragStart = {
                                        touch()
                                        fabExpanded = false
                                        dragging = true
                                    },
                                    onDragEnd = {
                                        dragging = false
                                        settleFab()
                                    },
                                    onDragCancel = {
                                        dragging = false
                                        settleFab()
                                    },
                                    onDrag = { change, dragAmount ->
                                        dragOffset += dragAmount
                                        change.consume()
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // 主钮（2026-11-12 他定）：蓝绿圆钮＋米白八臂星芒。
                        // 不用 FloatingActionButton——它在钮面另画一层白色八角；
                        // 也不用玻璃／渐变——浅色页上看不见。实心圆钮，星芒是
                        // Canvas 画的 8 条臂（每条末端一个圆点），与他给的图一致。
                        // 星芒平时静止，点按后转一圈（360°）；旋转角度在页顶持有
                        //（U-L4），不在此处 remember，否则离页即归零。
                        val fabInteractionSource = remember { MutableInteractionSource() }
                        val asteriskRotation by animateFloatAsState(
                            targetValue = spinDegrees,
                            animationSpec = tween(durationMillis = FAB_SPIN_DURATION_MS, easing = FastOutSlowInEasing),
                            label = "fabAsteriskSpin",
                        )
                        val fabDesc = stringResource(R.string.ui_main_fab_desc)
                        val fabStateDesc = stringResource(
                            if (fabExpanded) R.string.ui_main_fab_expanded
                            else R.string.ui_main_fab_collapsed,
                        )
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(FabBlue, CircleShape)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = fabDesc
                                    stateDescription = fabStateDesc
                                    role = Role.Button
                                }
                                // 去涟漪：默认涟漪按 56dp 方形裁剪，点按会在圆圈外露一圈
                                // 方形阴影；点按反馈只留星芒转一圈。
                                .clickable(
                                    indication = null,
                                    interactionSource = fabInteractionSource,
                                ) {
                                    touch()
                                    val next = nextFabMainState(spinDegrees, fabExpanded, fabAnyRunning)
                                    spinDegrees = next.spinDegrees
                                    fabExpanded = next.expanded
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
                                    val cream = FabCream
                                    val c = androidx.compose.ui.geometry.Offset(
                                        size.width / 2f,
                                        size.height / 2f,
                                    )
                                    val dotR = 12.2.dp.toPx()
                                    val dotRadius = 2.3.dp.toPx()
                                    val armWidth = 2.5.dp.toPx()
                                    for (i in 0 until FAB_ASTERISK_ARM_COUNT) {
                                        val (dx, dy) = fabAsteriskArmEnd(i, dotR)
                                        val end = androidx.compose.ui.geometry.Offset(c.x + dx, c.y + dy)
                                        drawLine(
                                            color = cream,
                                            start = c,
                                            end = end,
                                            strokeWidth = armWidth,
                                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                        )
                                        drawCircle(
                                            color = cream,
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
        }
        // 底栏浮在内容上（悬浮档；教程 Glass Bottom Bar 结构：底吧是 MainNavHost
        // 的兄弟、盖在内容之上）：不再占 Scaffold bottomBar 槽位，内容盒
        // 全高，列表内容从底栏下划过；各 tab 末尾已有 88dp“底栏避让”
        // Spacer（约等于底栏占位），末行能滚到底栏之上。底栏采内容层
        // listBackdrop（见上文注释），不在内容层子树内。
        // 固定档走 Scaffold bottomBar 槽位（见上），此处不重复放。
        // onSizeChanged 量实测高，纠 FAB 活动区初值（88dp 占位值）。
        if (bottomBarMode == BottomBarMode.FLOATING) {
            MainTabBar(
                selectedTab = selectedTab,
                onSelect = { selectedTab = it },
                backdrop = listBackdrop,
                bottomBarMode = BottomBarMode.FLOATING,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { tabBarHeightPx = it.height },
            )
        }
        // 重置二次确认（v5 屏 1 ⋮ 菜单）：与关于页同一组对话框。
        ResetConfirmDialogs(
            step = resetStep,
            onStepChange = { resetStep = it },
            onConfirmed = { doReset() },
        )
    }

    // 返回键（N4）：FAB 展开时先收 FAB；非主页 tab 回主页 tab；
    // 主页 tab 不拦截，交给 Activity（退出）。
    BackHandler(enabled = fabExpanded || selectedTab != MainTab.HOME) {
        if (fabExpanded) fabExpanded = false
        else selectedTab = MainTab.HOME
    }
}

/**
 * tab 切换时长与缓动（抄对端／prism_ui，不许自定）：
 * 滑动 300ms + easeOut（kTabScrollDuration，prism_ui lib/tab_view.dart:6；
 * 曲线 Curves.easeOut，对端 lib/pages/home.dart:330）；
 * 淡入 220ms + easeInOut（fadeTabDuration／fadeTabCurve，
 * prism_ui lib/motion.dart:7-8）。
 * Flutter Cubic 控制点（flutter stable curves.dart:1630／1733）：
 * easeOut (0.0, 0.0, 0.58, 1.0)、easeInOut (0.42, 0.0, 0.58, 1.0)。
 */
internal const val TAB_SLIDE_DURATION_MS = 300
internal const val TAB_FADE_DURATION_MS = 220
internal val TabSlideEasing = CubicBezierEasing(0f, 0f, 0.58f, 1f)
internal val TabFadeEasing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * 淡入层的不透明页底色（对端 _FadeTabPage 整页快照的等价做法，
 * 对端 lib/pages/home.dart:399-440）：深 #000000／浅 #FCF8F9，
 * 与页底渐变同值（Background／PageGradientTop）。
 */
internal fun fadePageBackgroundColor(dark: Boolean): Color =
    if (dark) BackgroundDark else BackgroundLight

/** tab 滑动方向（纯函数，可 JVM 单测）：目标在后为 +1（向左滑入），在前为 -1。 */
internal fun tabSlideDirection(from: MainTab, to: MainTab): Int =
    (to.ordinal - from.ordinal).coerceIn(-1, 1)

/**
 * FAB 最终态的可测模型（S-L6）：主钮点按后的状态推导，与 MainScreen 内联
 * onClick 同口径——点按恒转一圈（spinDegrees += 360f），展开只在空闲时
 * 切换；运行态下旋转照常累加（Canvas 已被进度弧取代，转动等运行结束
 * 才兑现一次），展开态不动（不重复展开）。Compose 主机无截图手段，
 * 星芒坐标／600ms tween／点按转一圈由此处的纯函数钉住，星芒与旋转
 * 手感仍须真机验收。
 */
internal const val FAB_SPIN_STEP_DEGREES = 360f
internal const val FAB_SPIN_DURATION_MS = 600
internal const val FAB_ASTERISK_ARM_COUNT = 8

internal data class FabMainClickResult(val spinDegrees: Float, val expanded: Boolean)

internal fun nextFabMainState(
    spinDegrees: Float,
    expanded: Boolean,
    anyRunning: Boolean,
): FabMainClickResult = FabMainClickResult(
    spinDegrees = spinDegrees + FAB_SPIN_STEP_DEGREES,
    expanded = if (anyRunning) expanded else !expanded,
)

/** 星芒第 i 臂的角度（度）：首臂朝上（-90°），每臂 45°，共 8 臂。 */
internal fun fabAsteriskArmAngleDegrees(index: Int): Double = index * 45.0 - 90.0

/**
 * 星芒第 i 臂末端相对圆心的偏移（dotR 为末端圆点到圆心的距离，
 * 单位与调用方一致；定稿 dotR=12.2dp、圆点半径 2.3dp、臂宽 2.5dp、
 * 画布 32dp、米白 #DBD9C5）。
 */
internal fun fabAsteriskArmEnd(index: Int, dotR: Float): Pair<Float, Float> {
    val angle = Math.toRadians(fabAsteriskArmAngleDegrees(index))
    return (dotR * kotlin.math.cos(angle)).toFloat() to
        (dotR * kotlin.math.sin(angle)).toFloat()
}

/** FAB 栈展开后的单个动作：实心蓝绿圆钮（52dp）＋小字标签在下；
 * 图标 32dp，米白箭头。两动作字形为等尺寸圆箭头 PNG
 *（内容 120×120，128 框）：部署单向、同步双向。 */
private enum class FabGlyph { DEPLOY, SYNC }

@Composable
private fun FabAction(
    label: String,
    glyph: FabGlyph,
    running: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    // 动作钮（2026-11-12 他定）：与主钮同一套，52dp 实心蓝绿圆钮＋米白箭头，
    // 点按也不留涟漪，与主钮一致。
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
                // 运行态只留旋转弧：默认底圈会在钮上画成实心白块，置透明去掉。
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                    trackColor = Color.Transparent,
                )
            } else {
                val glyphColor = FabCream
                Image(
                    painter = painterResource(
                        if (glyph == FabGlyph.DEPLOY) R.drawable.ic_fab_deploy
                        else R.drawable.ic_fab_sync,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    colorFilter = ColorFilter.tint(glyphColor, BlendMode.SrcIn),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


/** v3 底栏 4 组（G1/N1）：tab 切换只换 MainScreen 内内容，不重建 Activity。 */
enum class MainTab(
    val titleRes: Int,
    val icon: ImageVector,
) {
    HOME(R.string.ui_tab_home, FeatherIcons.home),
    FILES(R.string.ui_tab_files, FeatherIcons.fileText),
    TOOLS(R.string.ui_tab_tools, FeatherIcons.grid),
    ABOUT(R.string.ui_tab_about, FeatherIcons.info),
}

/** 文件 tab 组头（F）：纯文字在卡外，与 SettingsGroup 分组标题口径一致（17sp/22sp SemiBold 次字色）。 */
@Composable
private fun FilesSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp),
    )
}

/**
 * v3 底栏（N1，mockup .tabbar）：悬浮玻璃圆角条，不用 M3 全宽 NavigationBar。
 * 选中＝仓库选中胶囊静止态面色（深白 0.1、浅黑 0.1）
 * ＋主题强调色图标（colorScheme.primary，跟随主题色彩选择）。
 * 链按档取（见 glassChainFor）：standard vibrancy()→blur(8dp)→lens(24,24)；
 * ultra blur 15.6（pill haze 折叠）＋饱和 1.925／2.1、对比深 0.6，
 * tint 取 pill 工厂值（两档相同，见 glassTint）；none 走实色面（surfaceContainer）。
 * 旧容器色 #FAFAFA 40%／#121212 40% 在纯黑底上算出 #FBF9F9／#070707——
 * 深色栏近黑隐形、浅色栏与底分不开，见交回报告实际值。
 * highlight／shadow 用默认。1px 中性边框沿用卡片同款。
 */
@Composable
private fun MainTabBar(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    backdrop: LayerBackdrop,
    bottomBarMode: BottomBarMode,
    // 调用方定位（如根 Box 里 align(Alignment.BottomCenter)＋onSizeChanged
    // 量高）；缺省为空，不占位。
    modifier: Modifier = Modifier,
) {
    // 底栏深浅取应用模式（与主页底色、子页同源；旧值读系统深浅，
    // 显式亮／暗模式下底栏与整屏分裂，见 SettingsPage.kt:125）。
    val isDark = LocalImeDarkTheme.current
    val mode = LocalLiquidGlassMode.current
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val chain = glassChainFor(mode, GlassSurface.TAB_BAR, isDark)
    val tint = glassTintFor(GlassSurface.TAB_BAR, scheme.surfaceContainer, isDark)
    // 底栏边框与卡片/圆钮共用同一套玻璃边框色（原内联 onSurface 12%，
    // 比卡片边框还淡，是底栏边缘缺失的一半原因）。
    val borderColor = if (isDark) GlassBorderDark else GlassBorderLight
    val floating = bottomBarMode == BottomBarMode.FLOATING
    // 透镜状态只悬浮档用；固定档的 swell/stretch 恒为 0，不膨起。
    val lensState = remember { DockLensState(selectedTab.ordinal) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
            .then(
                if (chain != null) {
                    val tabBlurPx = with(density) { chain.blurDp.dp.toPx() }
                    val tabLensHeightPx = with(density) { chain.lensHeightDp.dp.toPx() }
                    val tabLensAmountPx = with(density) { chain.lensAmountDp.dp.toPx() }
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        // 圆角 999dp 即 pill；lens 只支持 CornerBasedShape，
                        // RoundedCornerShape 是 CornerBasedShape，可用。
                        shape = { RoundedCornerShape(999.dp) },
                        effects = {
                            applyGlassChain(chain, tabBlurPx, tabLensHeightPx, tabLensAmountPx)
                        },
                        onDrawSurface = { drawRect(tint) },
                    )
                } else {
                    Modifier.background(scheme.surfaceContainer, RoundedCornerShape(999.dp))
                },
            )
            .border(
                1.dp,
                borderColor,
                RoundedCornerShape(999.dp),
            )
            .padding(horizontal = 6.dp, vertical = 8.dp)
            .then(
                if (floating) {
                    // 整条 dock 按压膨起（navigation_dock.dart:1660-1669 _PressTransform）：
                    // swell = 1+lift·min(0.25, 16/最长边），横向 pull 再拉伸
                    // ×(1+|pull|/宽·0.5)，平移 pull；绕中心缩放。
                    Modifier.graphicsLayer {
                        val growth = DockLens.pressGrowthOf(size.width)
                        val s = 1f + lensState.swell.value * growth
                        scaleX = s * (1f + abs(lensState.stretch.value) / size.width * DockLens.PULL_STRETCH)
                        scaleY = s
                        translationX = lensState.stretch.value
                    }
                } else Modifier
            ),
    ) {
        if (floating) {
            FloatingTabBarContent(
                selectedTab = selectedTab,
                onSelect = onSelect,
                backdrop = backdrop,
                chain = chain,
                isDark = isDark,
                scheme = scheme,
                state = lensState,
                modifier = Modifier.weight(1f),
            )
        } else {
            // 固定档：对端固定栏（navigation_bar.dart）没有滑动透镜，只有 64×32
            // 静态 pill 原地淡入＋scaleX；Jime 固定档保持原有静态选中底色，不加透镜。
            val selectedBg = if (isDark) Color.White.copy(0.1f) else Color.Black.copy(0.1f)
            val selectedBlue = scheme.primary
            MainTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .then(
                            if (selected) Modifier.background(selectedBg)
                            else Modifier,
                        )
                        .clickable { onSelect(tab) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) selectedBlue
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp),
                    )
                    Text(
                        text = stringResource(tab.titleRes),
                        // 对端底栏标签：悬浮 dock 10sp/12sp w500（navigation_dock.dart:1512-1517）、
                        // 固定 bar 12sp/16sp w600（navigation_bar.dart:123）。
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) selectedBlue
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 透镜动画状态：五个弹簧值＋手势过程量。span/boxHeight 是 State，尺寸变化时重算布局；
 * 其余过程量只在手势协程与逐帧回调里读写，不驱动重组。
 */
private class DockLensState(initialIndex: Int) {
    val lens = Animatable(initialIndex.toFloat())
    val lift = Animatable(0f)
    val jelly = Animatable(0f)
    val swell = Animatable(0f)
    val stretch = Animatable(0f)
    var pressedIndex: Int? = null
    var dragging: Boolean = false
    var dropping: Boolean = false
    var pointerDown: Boolean = false
    var pressX: Float = 0f
    var currentSpring: DockLens.Spring = DockLens.TRAVEL_SPRING
    var jellyJob: Job? = null
    var layout: DockLens.Layout? = null
    var selectedOrdinal: Int = initialIndex
    var spanPx by mutableFloatStateOf(0f)
    var boxHeightPx by mutableFloatStateOf(0f)
}

/**
 * 底栏松手是否取消：必须先读 changedToUp() 再 consume()。
 * Compose 1.11.4 的 changedToUp() 对已消费的 change 返回 false
 * （PointerEventKt.changedToUp 先查 isConsumed）；旧代码先 consume 再判断，
 * 每一次松手都被当成取消，透镜弹回原 tab、onSelect 永不触发
 * （视频 eba9279f…：点 文件/关于/工具，透镜一次没动；拖动也一样提交不了）。
 * 别人先消费过的松手仍判取消：changedToUp() 本来就是“没被别人消费的松手”。
 */
internal fun dockTapReleaseCanceled(change: PointerInputChange): Boolean {
    val canceled = !change.changedToUp()
    change.consume()
    return canceled
}

/**
 * 悬浮底栏内容：选中透镜照抄对端 FloatingNavigationBar（见 DockLens.kt 文件头抄单）。
 * 层叠顺序与对端 Stack 一致：透镜底盘 → 玻璃透镜 → 外侧行 → 内侧副本。
 */
@Composable
private fun FloatingTabBarContent(
    selectedTab: MainTab,
    onSelect: (MainTab) -> Unit,
    backdrop: LayerBackdrop,
    chain: GlassChain?,
    isDark: Boolean,
    scheme: ColorScheme,
    state: DockLensState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val labels = MainTab.entries.map { stringResource(it.titleRes) }
    val labelStyle = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium)
    val labelWidthsPx = remember(labels, textMeasurer) {
        labels.map { textMeasurer.measure(it, labelStyle).size.width.toFloat() }
    }
    // 弹簧 spec（参数与推导见 DockLens.kt）。
    val travelSpec = remember {
        spring<Float>(
            dampingRatio = DockLens.TRAVEL_SPRING.dampingRatio,
            stiffness = DockLens.TRAVEL_SPRING.stiffness,
            visibilityThreshold = 0.001f,
        )
    }
    val liftSpec = remember {
        spring<Float>(
            dampingRatio = DockLens.LIFT_SPRING.dampingRatio,
            stiffness = DockLens.LIFT_SPRING.stiffness,
            visibilityThreshold = 0.001f,
        )
    }
    val jellySpec = remember {
        spring<Float>(
            dampingRatio = DockLens.JELLY_SPRING.dampingRatio,
            stiffness = DockLens.JELLY_SPRING.stiffness,
            visibilityThreshold = DockLens.JELLY_REST,
        )
    }
    val followSpec = remember {
        spring<Float>(
            dampingRatio = DockLens.FOLLOW_SPRING.dampingRatio,
            stiffness = DockLens.FOLLOW_SPRING.stiffness,
            visibilityThreshold = 0.001f,
        )
    }
    val pressSpec = remember {
        spring<Float>(
            dampingRatio = DockLens.PRESS_SPRING.dampingRatio,
            stiffness = DockLens.PRESS_SPRING.stiffness,
            visibilityThreshold = 0.001f,
        )
    }
    val trackSpec = remember {
        spring<Float>(
            dampingRatio = DockLens.TRACK_SPRING.dampingRatio,
            stiffness = DockLens.TRACK_SPRING.stiffness,
            visibilityThreshold = 0.1f,
        )
    }

    val glass = chain != null
    val layout = remember(state.spanPx, labelWidthsPx) {
        if (state.spanPx > 0f) DockLens.dockLayout(state.spanPx, labelWidthsPx) else null
    }
    state.layout = layout
    state.selectedOrdinal = selectedTab.ordinal
    val labelScale = if (layout != null) DockLens.labelScale(labelWidthsPx, layout) else 1f

    // 外部切换：无按压时透镜滑向新选中（_travelSpring），不抬起
    // （navigation_dock.dart:1203-1211 didUpdateWidget）。
    LaunchedEffect(selectedTab) {
        if (state.pressedIndex == null &&
            state.lens.targetValue != selectedTab.ordinal.toFloat()
        ) {
            state.currentSpring = DockLens.TRAVEL_SPRING
            state.lens.animateTo(selectedTab.ordinal.toFloat(), travelSpec)
        }
    }
    // 果冻＋落下：透镜／抬起每帧推进时重算（_wobble :1234-1242 挂在 _lens 上；
    // _dropLift :1286-1298 挂在 _lens 与 _lift 上）。
    LaunchedEffect(Unit) {
        snapshotFlow { state.lens.value to state.lift.value }.collect {
            val velocity = state.lens.velocity
            val acceleration = DockLens.lensAcceleration(
                state.currentSpring, state.lens.targetValue, state.lens.value, velocity,
            )
            val target = DockLens.jellyTarget(velocity, acceleration)
            if (abs(target - state.jelly.targetValue) > DockLens.JELLY_REST) {
                state.jellyJob?.cancel()
                state.jellyJob = scope.launch { state.jelly.animateTo(target, jellySpec) }
            }
            if (state.dropping && !state.pointerDown &&
                state.lift.value >= DockLens.LIFT_SNAP &&
                abs(state.lens.targetValue - state.lens.value) <= DockLens.LIFT_RELEASE
            ) {
                state.dropping = false
                scope.launch { state.lift.animateTo(0f, liftSpec) }
            }
        }
    }

    val growthPx = with(density) { DockLens.LENS_GROWTH_DP.dp.toPx() }
    val lensRect = layout?.let {
        it.lensRect(
            position = state.lens.value,
            stretch = state.jelly.value,
            heightPx = state.boxHeightPx,
            lift = state.lift.value,
            growthPx = growthPx,
        )
    }
    val lifted = state.lift.value > 0f
    val lensed = glass && lifted
    val platterColor = DockLens.lensPlatterColor(
        secondary = scheme.secondary,
        dark = isDark,
        lift = state.lift.value,
        glass = glass,
        onSurface = scheme.onSurface,
        nextSurface = if (isDark) scheme.surfaceContainerHighest else scheme.surfaceContainer,
    )
    val shadowBlurPx = with(density) { DockLens.LENS_SHADOW_BLUR_DP.dp.toPx() }
    val shadowOffsetYPx = with(density) { DockLens.LENS_SHADOW_OFFSET_Y_DP.dp.toPx() }

    Box(
        modifier = modifier
            .onSizeChanged {
                state.spanPx = it.width.toFloat()
                state.boxHeightPx = it.height.toFloat()
            }
            .pointerInput(Unit) {
                // 对端用 Listener 而不用手势识别器：等 tap 识别会让透镜抬起迟到
                // （navigation_dock.dart:1540-1546 注释原话）。按下即动，不是松手才动。
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown()
                        down.consume()
                        val currentLayout = state.layout ?: continue
                        val index = DockLens.indexAt(
                            DockLens.positionAt(down.position.x, currentLayout), currentLayout,
                        )
                        state.pressedIndex = index
                        state.pressX = down.position.x
                        state.dragging = false
                        state.dropping = false
                        state.pointerDown = true
                        scope.launch { state.lift.animateTo(1f, liftSpec) }
                        state.currentSpring = DockLens.TRAVEL_SPRING
                        scope.launch { state.lens.animateTo(index.toFloat(), travelSpec) }
                        scope.launch { state.swell.animateTo(1f, pressSpec) }
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var canceled = false
                        var released = false
                        while (!released) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                            // 松手或取消：判据见 dockTapReleaseCanceled。
                            if (!change.pressed && change.previousPressed) {
                                canceled = dockTapReleaseCanceled(change)
                                released = true
                                break
                            }
                            if (!change.pressed) continue
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val pos = change.position
                            if (!state.dragging) {
                                if (abs(pos.x - state.pressX) < viewConfiguration.touchSlop) continue
                                state.dragging = true
                            }
                            change.consume()
                            val widthPx = size.width.toFloat()
                            val overshoot = pos.x - pos.x.coerceIn(0f, widthPx)
                            scope.launch {
                                state.stretch.animateTo(
                                    DockLens.rubberBand(
                                        overshoot,
                                        minOf(size.width, size.height).toFloat() * DockLens.PULL_LIMIT,
                                    ),
                                    trackSpec,
                                )
                            }
                            val position = DockLens.positionAt(pos.x, currentLayout)
                            state.currentSpring = DockLens.FOLLOW_SPRING
                            scope.launch { state.lens.animateTo(position, followSpec) }
                            val movedIndex = DockLens.indexAt(position, currentLayout)
                            if (movedIndex != state.pressedIndex) {
                                InputFeedbacks.hapticFeedback(view)
                                state.pressedIndex = movedIndex
                            }
                        }
                        // 松手（_fling :1470-1495＋_release :1497-1508）：拖动时按速度
                        // 投影 100ms，只许相对 pressed ±1 格；换格震动；stretch/swell 回落；
                        // 透镜滑向目标；commit 且 index 变化才 onSelect。
                        val wasDragging = state.dragging
                        var targetIndex = state.pressedIndex ?: state.selectedOrdinal
                        state.pressedIndex = null
                        state.dragging = false
                        state.dropping = true
                        state.pointerDown = false
                        if (wasDragging && !canceled) {
                            val flungIndex = DockLens.flingIndex(
                                state.lens.targetValue,
                                tracker.calculateVelocity().x,
                                currentLayout.pitchAt(state.lens.targetValue),
                                targetIndex,
                                currentLayout.lastIndex,
                            )
                            if (flungIndex != targetIndex) {
                                InputFeedbacks.hapticFeedback(view)
                                targetIndex = flungIndex
                            }
                        }
                        scope.launch { state.stretch.animateTo(0f, pressSpec) }
                        scope.launch { state.swell.animateTo(0f, pressSpec) }
                        state.currentSpring = DockLens.TRAVEL_SPRING
                        val target = if (canceled) {
                            state.selectedOrdinal.toFloat()
                        } else {
                            targetIndex.toFloat()
                        }
                        scope.launch { state.lens.animateTo(target, travelSpec) }
                        if (!canceled && targetIndex != state.selectedOrdinal) {
                            onSelect(MainTab.entries[targetIndex])
                        }
                    }
                }
            },
    ) {
        // 透镜底盘之下的一层（不参与布局尺寸）：底盘＋玻璃透镜。
        Box(Modifier.matchParentSize()) {
            if (lensRect != null) {
                Box(
                    Modifier
                        .offset { IntOffset(lensRect.left.roundToInt(), lensRect.top.roundToInt()) }
                        .size(
                            with(density) { lensRect.width.toDp() },
                            with(density) { lensRect.height.toDp() },
                        )
                        .background(platterColor, RoundedCornerShape(999.dp)),
                )
            }
            if (glass && lifted && lensRect != null) {
                Box(
                    Modifier
                        .offset { IntOffset(lensRect.left.roundToInt(), lensRect.top.roundToInt()) }
                        .size(
                            with(density) { lensRect.width.toDp() },
                            with(density) { lensRect.height.toDp() },
                        )
                        .drawBehind {
                            // 玻璃透镜阴影（_lensShadows :1780-1792）：alpha 0.055·strength·lift，
                            // blur 5，offset (0,8)。
                            val shadowAlpha = DockLens.lensShadowAlpha(isDark, state.lift.value)
                            if (shadowAlpha > 0f) {
                                val paint = android.graphics.Paint().apply {
                                    color = scheme.scrim.copy(alpha = shadowAlpha).toArgb()
                                    maskFilter = BlurMaskFilter(
                                        shadowBlurPx,
                                        BlurMaskFilter.Blur.NORMAL,
                                    )
                                }
                                val radius = size.height / 2f
                                drawContext.canvas.nativeCanvas.drawRoundRect(
                                    0f,
                                    shadowOffsetYPx,
                                    size.width,
                                    size.height + shadowOffsetYPx,
                                    radius,
                                    radius,
                                    paint,
                                )
                            }
                        }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(999.dp) },
                            effects = {
                                // 透镜玻璃（LiquidGlassStyle.lens，liquid_glass.dart:284-301）：
                                // refraction/bevel/rim 无 Backdrop 对应参数（见 DockLens.kt 空项 D），
                                // 只映射 blur 0、saturation 1、色散开、lens 12/24。
                                applyGlassChain(
                                    DockLens.LENS_GLASS_CHAIN,
                                    0f,
                                    with(density) { 12.dp.toPx() },
                                    with(density) { 24.dp.toPx() },
                                )
                            },
                            highlight = null,
                            shadow = null,
                        ),
                )
            }
        }
        // 外侧行：未抬起是整行；抬起时裁掉透镜区（_LensTint outside，:2319-2339）。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (lensed && lensRect != null) {
                        Modifier.drawWithContent {
                            val path = Path().apply {
                                addRect(Rect(0f, 0f, size.width, size.height))
                                addRoundRect(
                                    RoundRect(
                                        lensRect,
                                        CornerRadius(lensRect.height / 2f),
                                    ),
                                )
                                fillType = PathFillType.EvenOdd
                            }
                            clipPath(path) { this@drawWithContent.drawContent() }
                        }
                    } else Modifier
                ),
        ) {
            TabRowContent(
                selectedTab = selectedTab,
                scheme = scheme,
                labelScale = labelScale,
                magnify = 1f,
                insideCopy = false,
                onSelect = onSelect,
            )
        }
        // 内侧副本：抬起时透镜区内的内容，按自身中心放大、全染 primary
        // （_LensTint inside＋_paintTinted，:2340-2372）。
        // 布局用整行尺寸、裁剪只在绘制时做：对端 _LensTint 是 RenderObject，
        // 布局时是整行尺寸、绘制时按透镜形裁剪；7be02f4e 把内侧副本放在透镜
        // 尺寸的父级里，Compose 的 size 会被父级约束钳到透镜宽，整行就被压
        // 进透镜里（视频 d0bed3dd… 中途帧：4 个 tab 全挤在透镜里）。
        if (lensed && lensRect != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    lensRect,
                                    CornerRadius(lensRect.height / 2f),
                                ),
                            )
                        }
                        clipPath(path) { this@drawWithContent.drawContent() }
                    }
                    .clearAndSetSemantics {},
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            // 隔离：对端 _paintTinted 用 ColorFilterLayer 隔离滤镜
                            // （navigation_dock.dart:2365 pushColorFilter；回退分支
                            // :2376 saveLayer(lensBounds, Paint()..colorFilter)），
                            // 滤镜只作用于内侧副本自己的图层。
                            // 我方此前直接在共享画布上 drawRect(SrcIn)：SrcIn 以画布
                            // 已有内容为底，透镜玻璃已在透镜区画了不透明像素，
                            // 整块透镜就被染成实心 primary（视频 cb2ef52d… 按压态
                            // e_012、滑动态 e_035；静止态 e_048 是对的）。
                            // 此处 saveLayer 隔离：SrcIn 只染副本自己的像素。
                            // try-finally 保 restore 成对：drawContent/drawRect
                            // 万一抛异常，图层栈也不错乱。
                            val canvas = drawContext.canvas
                            canvas.saveLayer(Rect(Offset.Zero, size), Paint())
                            try {
                                drawContent()
                                drawRect(
                                    // 标准档提亮 ×1.33（:1933-1942）；ultra 档 pane 的同值
                                    // 提亮照抄到 tint 上（pane 本身见 DockLens.kt 空项 C）。
                                    color = DockLens.brightenForLensContent(scheme.primary, isDark),
                                    blendMode = BlendMode.SrcIn,
                                )
                            } finally {
                                canvas.restore()
                            }
                        },
                ) {
                    TabRowContent(
                        selectedTab = selectedTab,
                        scheme = scheme,
                        labelScale = labelScale,
                        magnify = DockLens.lensMagnify(state.lift.value),
                        insideCopy = true,
                        onSelect = {},
                    )
                }
            }
        }
    }
}

/**
 * 底栏一列的图标＋标签（无背景、无点击；点击由父级 pointerInput 接管）。
 * 悬浮 dock 标签 10sp/12sp w500（navigation_dock.dart:1512-1517）。
 */
@Composable
private fun TabRowContent(
    selectedTab: MainTab,
    scheme: ColorScheme,
    labelScale: Float,
    magnify: Float,
    insideCopy: Boolean,
    onSelect: (MainTab) -> Unit,
) {
    Row(Modifier.fillMaxWidth()) {
        MainTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (magnify != 1f) {
                            Modifier.graphicsLayer {
                                scaleX = magnify
                                scaleY = magnify
                            }
                        } else Modifier
                    )
                    .then(
                        if (insideCopy) Modifier
                        else Modifier.semantics {
                            role = Role.Tab
                            selected = isSelected
                            onClick { onSelect(tab); true }
                        }
                    )
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.size(21.dp),
                )
                Text(
                    text = stringResource(tab.titleRes),
                    fontSize = 10.sp * labelScale,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                )
            }
        }
    }
}
