// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.prism.GlassStyle
import com.jobeen.ime.ui.theme.prism.GlassSurface
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.LocalGlassBackdrop
import com.jobeen.ime.ui.theme.prism.PrismBackButton
import com.jobeen.ime.ui.theme.prism.PrismBackdrop
import com.jobeen.ime.ui.theme.prism.PrismMetrics
import com.jobeen.ime.ui.theme.prism.LiquidGlassMode
import com.jobeen.ime.ui.theme.prism.PrismThemeSettings
import com.jobeen.ime.ui.theme.prism.rememberLifecycleGatedLayerBackdrop
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 行定位注册表：通用渲染器的搜索定位用。
 * 行组件在布局时把标题→根坐标 Y 登记进来；页脚手架按标题滚动到该行。
 * 标题重复时取最靠上的一行（最小 Y，即同页第一行）：每行布局变化
 * （如滚动）都会重登记，只比大小、不比先后，滚动时仍跟住第一行；
 * 标题不在本页时定位静默放弃。
 */
class RowAnchorRegistry {
    val offsets = mutableStateMapOf<String, Float>()
    var columnY by mutableStateOf(0f)

    /** 登记一行：同标题只留最小 Y（第一行），后登记的重名行不覆盖。 */
    fun record(title: String, y: Float) {
        val prev = offsets[title]
        if (prev == null || y < prev) offsets[title] = y
    }
}

val LocalRowAnchors = compositionLocalOf<RowAnchorRegistry?> { null }

/**
 * 搜索定位目标标题：脚手架下发，折叠分组据此自展开（S11）；
 * 无定位请求时为 null。见 [SettingsPageScaffold]。
 */
val LocalFocusTitle = compositionLocalOf<String?> { null }

/** 行定位锚点：无脚手架提供注册表时为空操作，可安全用在任何行上。 */
fun Modifier.rowAnchor(title: String): Modifier = composed {
    val registry = LocalRowAnchors.current
    if (registry == null) {
        this
    } else {
        onGloballyPositioned { coords: LayoutCoordinates ->
            registry.record(title, coords.positionInRoot().y)
        }
    }
}

/**
 * 跨页定位请求：搜索页设置后打开目标页，目标页脚手架首次组合时消费一次。
 * 尽力而为：进程重建、标题不在本页时静默放弃。隐藏项的键也要消费掉，
 * 否则下次进页会误滚。
 */
object PendingFocus {
    var title: String? = null

    /** 目标行所在分段标题：目标行不显示时退而定位到分段；与 title 一起消费。 */
    var sectionTitle: String? = null

    /** 目标页键：定位请求只属于这一页，导航到别的页即作废。 */
    var targetKey: String? = null

    private var requestedAtMs: Long = 0L

    /** 发起定位请求（搜索点结果时调用，带目标页键）。 */
    fun request(
        title: String,
        sectionTitle: String?,
        targetKey: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        this.title = title
        this.sectionTitle = sectionTitle
        this.targetKey = targetKey
        requestedAtMs = nowMs
    }

    /**
     * 导航到 [pageKey] 前调用：目标不是这一页的残留请求直接清掉。
     * 目标页不用脚手架（懒列页／外部文件浏览）或复用已组合实例时
     * 请求无人消费，不清就会被下一页脚手架误消费、滚错位置。
     */
    fun clearIfNotTarget(pageKey: String) {
        if (targetKey != null && targetKey != pageKey) clear()
    }

    fun clear() {
        title = null
        sectionTitle = null
        targetKey = null
        requestedAtMs = 0L
    }

    /**
     * 一次取走标题与分段（两者一起清掉，不残留）。超过
     * [MAX_AGE_MS] 的请求视为残留、直接丢弃（目标页迟迟没组合
     * 脚手架时，不许在很久以后某页突然滚动）。
     */
    fun consume(nowMs: Long = System.currentTimeMillis()): Pair<String?, String?> {
        val fresh = title != null && nowMs - requestedAtMs in 0..MAX_AGE_MS
        val result = if (fresh) title to sectionTitle else null to null
        clear()
        return result
    }

    private const val MAX_AGE_MS = 10_000L
}

/**
 * 底栏占位高度：悬浮 21 + 62 + 21＝104，内容列表按它留底部安全区，
 * 滚到底时最后一行能露在浮动底栏之上。底栏高度若改，两处须同步。
 */
private val ScaffoldDockReserve = 104.dp

/**
 * 页面玻璃根：极光背景 + 背板录制 + 向下提供 [LocalGlassBackdrop]。
 * 录制子树只含极光（与内容同层兄弟节点）：录到玻璃面板会自引用崩溃。
 * 已在外层玻璃根里就复用外层背板；结构恒定、只条件性多一个极光
 * 兄弟节点，避免条件翻转时整棵页面子树销毁重建（滚动/页签归零）。
 */
@Composable
fun GlassPageRoot(content: @Composable () -> Unit) {
    val outer = LocalGlassBackdrop.current
    val own = if (outer == null) {
        rememberLifecycleGatedLayerBackdrop(
            PrismThemeSettings.liquidGlass != LiquidGlassMode.NONE,
        )
    } else {
        null
    }
    val effective = outer ?: own
    Box(Modifier.fillMaxSize()) {
        if (own != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(own),
            ) {
                PrismBackdrop()
            }
        }
        CompositionLocalProvider(LocalGlassBackdrop provides effective) {
            content()
        }
    }
}

/**
 * 通用设置页脚手架：所有设置页共用同一结构，不再各写 Scaffold。
 * 顶栏＝居中 17sp 半粗标题＋返回＋可选操作；内容＝纵向滚动列，
 * 左右 16dp 页边距、顶距 12dp、底 reserve 104dp；
 * focusTitle（或 PendingFocus）命中时滚动定位到该标题行，目标行
 * 不显示时退而定位到 focusSectionTitle 所在分段；折叠分组据
 * LocalFocusTitle 自展开。
 *
 * @param showBack 是否画左上角返回。底栏四个页签页（主页/文件/工具/关于）
 *   本身就是根页，返回无处可回，只有二级页才需要箭头——关于页因此传 false，
 *   与另外三个页签页的顶栏一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    focusTitle: String? = null,
    focusSectionTitle: String? = null,
    showBack: Boolean = true,
    /** 页根浮层（玻璃菜单铺满整页）：挂页面根 Box、Scaffold 之上。 */
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    var scrollPageTitle by rememberSaveable { mutableStateOf(title) }
    LaunchedEffect(title) {
        if (scrollPageTitle != title) {
            scrollState.scrollTo(0)
            scrollPageTitle = title
        }
    }
    val registry = remember { RowAnchorRegistry() }
    val (pendingTitle, pendingSection) = remember { PendingFocus.consume() }
    val targetTitle = focusTitle ?: pendingTitle
    val targetSection = focusSectionTitle ?: pendingSection
    GlassPageRoot {
      Box(Modifier.fillMaxSize()) {
        Scaffold(
        // 页面底色由 Activity 根的极光场提供，脚手架透明才能透出玻璃背景。
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    // 居中小标题 17sp 半粗，不是安卓式大标题。
                    Text(
                        text = title,
                        fontSize = ScreenComponent.barFontSize,
                        fontWeight = FontWeight.SemiBold,
                        color = prismColors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (showBack) {
                        // 12dp + TopAppBar 自带的 4dp = 16dp，与卡片左边框对齐
                        // （原来 8dp → 实际 12dp，与右侧 16dp 不对称）。
                        Box(Modifier.padding(start = 12.dp)) {
                            // 返回是自绘居中细箭头「‹」（PrismBackButton），不是
                            // Material 的完整回退箭头（KeyboardArrowLeft 字形重心
                            // 偏左、ArrowBackIos 天生左偏，见 PrismComponents）。
                            // m8：读屏标签——此前返回钮是无名控件。
                            PrismBackButton(
                                contentDescription = stringResource(R.string.back),
                                onClick = onBack,
                            )
                        }
                    }
                },
                actions = {
                    // 与 SettingsPageLazyScaffold 同理：补到 16dp，
                    // 让 ⋯ 按钮右缘、卡片右边框、玻璃菜单右缘三者同线。
                    Row(
                        modifier = Modifier.padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { actions() }
                },
                // 顶栏不设背景，透出窗口底色；
                // TopAppBar 默认用 surface，比列表底色更亮，会把顶栏和内容切成两块。
                // 顶栏透明：标题直接压在极光场上，滚动内容从它下面穿过。
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
            )
        },
    ) { padding ->
        // 透明 Scaffold 推导不出内容色，钉 label，免深色底上裸 Text 全黑。
        CompositionLocalProvider(
            LocalRowAnchors provides registry,
            LocalFocusTitle provides targetTitle,
            LocalContentColor provides prismColors.label,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = PrismMetrics.listMarginCompact)
                    // 顶距 12、底 reserve 104（底栏浮在内容之上）。
                    .padding(top = PrismMetrics.appBarContentGap, bottom = ScaffoldDockReserve)
                    .onGloballyPositioned { coords: LayoutCoordinates ->
                        registry.columnY = coords.positionInRoot().y
                    },
                content = content,
            )
        }
        LaunchedEffect(targetTitle) {
            val wanted = targetTitle ?: return@LaunchedEffect
            val absoluteY = withTimeoutOrNull(2000) {
                snapshotFlow { registry.offsets[wanted] }.filterNotNull().first()
            } ?: run {
                // 目标行不显示（被条件隐藏）：退而定位到所在分段。
                val section = targetSection?.takeIf { it != wanted }
                    ?: return@LaunchedEffect
                withTimeoutOrNull(1000) {
                    snapshotFlow { registry.offsets[section] }.filterNotNull().first()
                }
            } ?: return@LaunchedEffect
            val top = (absoluteY - registry.columnY).toInt().coerceAtLeast(0)
            scrollState.animateScrollTo(top)
        }
        }
        overlay()
      }
    }
}

/**
 * 懒列设置页脚手架：与通用脚手架同一顶栏与页边距，但内容自身滚动
 * （LazyColumn 等懒列不能嵌进纵向滚动列）。搜索定位不适用此类页
 * （仅页级结果，无行级定位），故不提供注册表与定位逻辑。
 *
 * 2026-12-06 统一：顶栏与 [SettingsPageScaffold] 逐项对齐——居中小标题
 * 17sp 半粗、细箭头「‹」返回、透明底。之前这里用的是
 * `prismType.pageTitle`（19sp）+ Material 的完整回退箭头，
 * 和别的子页并排看是两种顶栏（输入统计、许可、运行日志、云端语音插件、
 * 输入方案都挂在这个脚手架上）。
 *
 * [horizontalPadding] 供正文自己已经带 16dp 页边距的页面传 0dp，
 * 避免叠加成 32dp；[showBack]/[backEnabled] 供二级流程页（导入进行中、
 * 详情态）控制返回箭头。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPageLazyScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    showBack: Boolean = true,
    backEnabled: Boolean = true,
    /** 页根浮层（玻璃菜单铺满整页，见 [SettingsPageScaffold]）。 */
    overlay: @Composable BoxScope.() -> Unit = {},
    horizontalPadding: Dp = PrismMetrics.listMarginCompact,
    content: @Composable () -> Unit,
) {
    GlassPageRoot {
      Box(Modifier.fillMaxSize()) {
        Scaffold(
        // 页面底色由 Activity 根的极光场提供，脚手架透明才能透出玻璃背景。
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = title,
                        fontSize = ScreenComponent.barFontSize,
                        fontWeight = FontWeight.SemiBold,
                        color = prismColors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (showBack) {
                        // 12dp + TopAppBar 自带的 4dp = 16dp，与卡片左边框对齐
                        // （原来 8dp → 实际 12dp，与右侧 16dp 不对称）。
                        Box(Modifier.padding(start = 12.dp)) {
                            PrismBackButton(
                                contentDescription = stringResource(R.string.back),
                                onClick = onBack,
                                enabled = backEnabled,
                            )
                        }
                    }
                },
                actions = {
                    // 右侧内边距补到 16dp：TopAppBar 自己给 actions 留 4dp，
                    // 再加 12dp = 16dp，与卡片右边框、页面水平内边距同一条线。
                    // 原来这里是裸的 actions（右缘只到 4dp）：于是 ⋯ 按钮在 4dp、
                    // 卡片边框在 16dp、玻璃菜单右缘对齐卡片边框 —— 三者差 12dp，
                    // 用户看就是「菜单没挂在按钮上」（2026-12-06）。
                    Row(
                        modifier = Modifier.padding(end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) { actions() }
                },
                // 顶栏不设背景，透出窗口底色；
                // TopAppBar 默认用 surface，比列表底色更亮，会把顶栏和内容切成两块。
                // 顶栏透明：标题直接压在极光场上，滚动内容从它下面穿过。
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
            )
        },
    ) { padding ->
        CompositionLocalProvider(
            LocalContentColor provides prismColors.label,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .padding(horizontal = horizontalPadding)
                    // 顶距 12、底 reserve 104（与通用脚手架同口径）。
                    .padding(top = PrismMetrics.appBarContentGap, bottom = ScaffoldDockReserve),
                content = { content() },
            )
        }
        }
        overlay()
      }
    }
}

/**
 * 父页分类列表：合并后的父页共用的一层列表——一组 GroupCard 内
 * NavRow，点行开子页；子页自带脚手架，返回即回列表。
 */
data class ParentSectionRow(
    val title: String,
    val subtitle: String? = null,
    val onClick: () -> Unit,
)

@Composable
fun ParentSectionList(
    title: String,
    onBack: () -> Unit,
    rows: List<ParentSectionRow>,
) {
    SettingsPageScaffold(
        title = title,
        onBack = onBack,
    ) {
        ScreenComponent.GroupCard {
            rows.forEachIndexed { index, row ->
                ScreenComponent.NavRow(
                    title = row.title,
                    subtitle = row.subtitle,
                    onClick = row.onClick,
                )
                if (index < rows.lastIndex) ScreenComponent.GroupDivider(startInset = 0.dp)
            }
        }
    }
}

/**
 * 对话框操作字：默认主题强调色；传 color 可覆盖（如错误色用于破坏性确认）。
 * dismisses：点按后是否关闭对话框。默认 true——点按先播 150ms 退出再调
 * onClick；为 false 的操作字立即调 onClick、不播退出，用于点按不关闭的
 * 情形（分享／复制、恢复默认、或校验失败时留框内报错的保存），否则回调
 * 不关闭会把对话框以透明状态挂在界面上。
 */
data class SettingsDialogAction(
    val text: String,
    val onClick: () -> Unit,
    val color: Color? = null,
    val enabled: Boolean = true,
    val dismisses: Boolean = true,
)

/**
 * 对话框进场缩放：起步 0.98（progress 0→1 对应 0.98→1）。对话框最宽 360dp
 * 属大面，better-motion 要求大面从 0.98／0.99 进场。
 * 偏离上游：dialog.dart:35 原值 0.92，0.92→1 的缩放全屏可见、像“弹出来”，
 * 故改 0.98；时长 404ms（DialogMs）与 EaseOutCubic 不动。
 */
internal fun dialogEnterScale(progress: Float): Float = 0.98f + 0.02f * progress

/**
 * 对话框退出缩放：progress 1＝完全可见、0＝已退出，对应 1→0.99。
 * 退出只微缩到 0.99，比进场起步的 0.98 更小。
 */
internal fun dialogExitScale(progress: Float): Float = 0.99f + 0.01f * progress

/**
 * 对话框综合缩放（G-RM）：减弱动效时不缩放，只留透明度淡入淡出
 * （better-motion：位移／缩放只在无偏好时出现；对话框的进出缩放
 * 不是按压反馈，不保留）。不减弱时与原来一致：进场缩放 × 退出缩放。
 */
internal fun dialogGrowScale(
    enterProgress: Float,
    exitProgress: Float,
    reducedMotion: Boolean,
): Float =
    if (reducedMotion) 1f else dialogEnterScale(enterProgress) * dialogExitScale(exitProgress)

/** 对话框退出时长：150ms，短于进场 404ms（DialogMs）。 */
internal const val DialogExitMs = 150

/**
 * 对话框退出后回调未关闭的宽限：500ms 后仍在组合内，则把退出播回可见、
 * 恢复可点按（兜底，见 requestDismissThen）。触发情形只有两类：漏标
 * dismisses 的不关闭操作字，或异步关闭尚未完成；本地快速操作远短于此时长。
 */
internal const val DialogExitRestoreGraceMs = 500L

/**
 * 通用设置对话框：玻璃对话框＋玻璃子卡分段＋操作字。
 * 对话框面＝menu 档玻璃、圆角 34dp（PrismCorner.alert），宽＝屏宽-48dp、
 * 上限 360dp；分段子卡圆角 22dp（PrismCorner.listGroup）；
 * 操作字末位强调色、其余次级色（显式 color 优先）；
 * 3 个及以上操作字左右铺开，2 个及以下靠右。黑遮罩 0.18。
 * scrollable 为 false 时内容自身滚动（如单选列表自带滚动），默认整框滚动。
 *
 * 内边距分层：内纵 20dp；标题／说明横 24dp；标题后体距 16dp；
 * 正文由 bodyPadding 决定（外观编辑器传 12dp，其余 24dp）；
 * 操作行横 12dp、字间 16dp。containerColor 缺省＝menu 档玻璃；
 * 显式传色时以该色相做 tinted 玻璃。
 */
@Composable
fun SettingsDialog(
    onDismissRequest: () -> Unit,
    title: String,
    description: String? = null,
    sections: List<Pair<String, @Composable () -> Unit>> = emptyList(),
    body: (@Composable () -> Unit)? = null,
    actions: List<SettingsDialogAction>,
    scrollable: Boolean = true,
    bodyPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
    containerColor: Color? = null,
) {
    // P4：退出状态机——Dialog 移除即消失，关闭须先播 150ms 退出（淡出＋微缩
    // 到 0.99）再回调。返回键／点框外与操作字点按共用同一状态机：操作字在
    // 对话框内部渲染，点按先播退出、播完再调各自 onClick，调用方随即撤掉
    // 对话框；dismisses=false 的操作字立即调回调、不播退出。
    var dismissing by remember { mutableStateOf(false) }
    val exit = androidx.compose.runtime.remember {
        androidx.compose.animation.core.Animatable(1f)
    }
    val dismissScope = rememberCoroutineScope()
    fun requestDismissThen(afterExit: () -> Unit) {
        if (dismissing) return
        dismissing = true
        dismissScope.launch {
            try {
                exit.animateTo(
                    0f,
                    androidx.compose.animation.core.tween(
                        durationMillis = DialogExitMs,
                        easing = com.jobeen.ime.ui.theme.prism.PrismMotion.EaseOutCubic,
                    ),
                )
            } finally {
                // 点按已发生，回调不能因退出中途被外部卸载而丢失。
                kotlinx.coroutines.withContext(
                    kotlinx.coroutines.NonCancellable,
                ) { afterExit() }
            }
            // 兜底：回调未撤掉对话框（漏标 dismisses 的不关闭操作字、或异步
            // 关闭尚未完成）时，播回可见、恢复可点按，避免隐形框卡死界面。
            kotlinx.coroutines.delay(DialogExitRestoreGraceMs)
            if (isActive) {
                exit.animateTo(
                    1f,
                    androidx.compose.animation.core.tween(
                        durationMillis = DialogExitMs,
                        easing = com.jobeen.ime.ui.theme.prism.PrismMotion.EaseOutCubic,
                    ),
                )
                dismissing = false
            }
        }
    }
    fun requestDismiss() = requestDismissThen(onDismissRequest)
    Dialog(
        onDismissRequest = { requestDismiss() },
        // 弹窗自绘整屏，才能在弹窗窗口里自己铺一层「可采样的背板」。
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            // 弹窗窗口铺满状态栏区域，极光在状态栏底不留接缝。
            decorFitsSystemWindows = false,
        ),
    ) {
      // 同一窗口里重画一份极光并录成 LayerBackdrop：玻璃面板与录制子树是
      // 兄弟节点，能真的 drawBackdrop 采样（跨窗口的 Dialog 采不到主窗口背板，
      // 所以必须在弹窗窗口内重建一份）。
      // P2-6b: 弹窗背板同样只在可见时存在
      // （见 rememberLifecycleGatedLayerBackdrop）。
      val dialogBackdrop = com.jobeen.ime.ui.theme.prism.rememberLifecycleGatedLayerBackdrop(
          PrismThemeSettings.liquidGlass != LiquidGlassMode.NONE,
      )
      Box(
          modifier = androidx.compose.ui.Modifier
              .fillMaxSize()
              .imePadding()
              // 点框外空白区关闭（2026-12-10 施工单 18 第 3 项）：内容根
              // Box 铺满整个 Dialog 窗口，Dialog 自带的点框外检测永远
              // 触发不了，须自己在外层接点按；与返回键共用同一
              // requestDismiss()（150ms 退出状态机）。
              .clickable(
                  interactionSource = remember { MutableInteractionSource() },
                  indication = null,
                  // 无障碍：全屏空白区是可点按的关闭动作，给读屏一个标签。
                  onClickLabel = stringResource(R.string.close),
              ) { requestDismiss() },
          contentAlignment = androidx.compose.ui.Alignment.Center,
      ) {
        Box(
            modifier = androidx.compose.ui.Modifier
                .matchParentSize()
                .then(
                    if (dialogBackdrop != null) {
                        Modifier.layerBackdrop(dialogBackdrop)
                    } else {
                        Modifier
                    },
                ),
        ) {
          PrismBackdrop()
          // 遮罩压到 0.18：太厚会把极光压成一块灰，弹窗里的玻璃
          // 就只剩平色。
          Box(
              modifier = Modifier
                  .matchParentSize()
                  .background(Color.Black.copy(alpha = 0.18f)),
          )
        }
        androidx.compose.runtime.CompositionLocalProvider(
            com.jobeen.ime.ui.theme.prism.LocalGlassBackdrop provides dialogBackdrop,
        ) {
        // 上游 dialog.dart:35 alert 进场 404ms：淡入＋由 0.98 放大到 1
        // （原上游值 0.92，见 dialogEnterScale 注释的偏离说明）。
        val enter = androidx.compose.runtime.remember {
            androidx.compose.animation.core.Animatable(0f)
        }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            enter.animateTo(
                1f,
                androidx.compose.animation.core.tween(
                    durationMillis = com.jobeen.ime.ui.theme.prism.PrismMotion.DialogMs,
                    easing = com.jobeen.ime.ui.theme.prism.PrismMotion.EaseOutCubic,
                ),
            )
        }
        // 对话框＝prism 的 alert：34dp 圆角液态玻璃，模糊更厚、底色更实，
        // 保证文字压在任意背景上都可读；调用方显式传色时以它的色相为准。
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp)
                // 卡内点按只消费、不关闭（不冒泡到外层 Box 的关闭点按；
                // 卡内按钮／输入框仍由各自的点按处理先行消费）。
                .pointerInput(Unit) { detectTapGestures { } }
                .graphicsLayer {
                    alpha = enter.value * exit.value
                    // G-RM：减弱动效时不缩放，只留透明度淡入淡出。
                    val grow = dialogGrowScale(
                        enter.value,
                        exit.value,
                        PrismMotion.isReducedMotion(),
                    )
                    scaleX = grow
                    scaleY = grow
                },
            cornerRadius = PrismCorner.alert,
            style = if (containerColor != null) {
                GlassStyle.tinted(containerColor, prismColors.isDark)
            } else {
                GlassStyle.menu(prismColors.isDark)
            },
        ) {
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
                    .padding(vertical = 20.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = prismColors.label,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                if (description != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = prismColors.secondaryLabel,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                if (sections.isNotEmpty() || body != null) {
                    Spacer(Modifier.height(16.dp))
                }
                sections.forEach { (sectionTitle, sectionContent) ->
                    // 弹窗内分组也用玻璃卡，避免一块不透明 surface 压在糊底下。
                    // 直用 GlassSurface regular 档：GlassListCard 自带卡内纵
                    // 6dp，与内层纵 12dp 叠成 18dp；此处纵距只算内层 12dp。
                    GlassSurface(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        cornerRadius = PrismCorner.listGroup,
                        style = GlassStyle.regular(prismColors.isDark),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = prismColors.label,
                            )
                            Spacer(Modifier.height(8.dp))
                            sectionContent()
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                if (body != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bodyPadding),
                    ) {
                        body()
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement =
                        if (actions.size >= 3) Arrangement.SpaceBetween
                        else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) {
                            // 自绘文字按钮没有 Material TextButton 自带的 12dp
                            // 横向内边距，相邻两个按钮之间必须自己给间距，
                            // 否则会粘成「取消保存」。
                            Spacer(Modifier.width(16.dp))
                        }
                        com.jobeen.ime.ui.theme.prism.PrismTextButton(
                            text = action.text,
                            onClick = {
                                if (action.dismisses) requestDismissThen(action.onClick)
                                else action.onClick()
                            },
                            enabled = action.enabled,
                            contentColor = action.color ?: if (index == actions.lastIndex) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                prismColors.secondaryLabel
                            },
                        )
                    }
                }
            }
        }
        }
      }
    }
}

/** 二选确认对话框：标题＋说明文字＋取消／确认操作字（确认可传错误色）。
 * confirmDismisses：确认字点按后是否关闭对话框，默认 true；为 false 时
 * 立即调 onConfirm、不播退出（用于确认后不关闭、只推进到下一步的情形）。 */
@Composable
fun SettingsConfirmDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    onDismiss: (() -> Unit)? = null,
    confirmColor: Color? = null,
    confirmDismisses: Boolean = true,
) {
    val actions = buildList {
        if (dismissText != null) {
            add(SettingsDialogAction(dismissText, onDismiss ?: onDismissRequest))
        }
        add(
            SettingsDialogAction(
                confirmText,
                onConfirm,
                confirmColor,
                dismisses = confirmDismisses,
            ),
        )
    }
    SettingsDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        body = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = prismColors.secondaryLabel,
            )
        },
        actions = actions,
    )
}
