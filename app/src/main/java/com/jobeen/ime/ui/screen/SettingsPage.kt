// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.prism.GlassStyle
import com.jobeen.ime.ui.theme.prism.GlassSurface
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.PrismBackButton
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
 * 标题重复时后登记的覆盖先登记的；标题不在本页时定位静默放弃。
 */
class RowAnchorRegistry {
    val offsets = mutableStateMapOf<String, Float>()
    var columnY by mutableStateOf(0f)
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
            registry.offsets[title] = coords.positionInRoot().y
        }
    }
}

/**
 * 通用设置页脚手架：所有设置页共用同一结构，不再各写 Scaffold。
 * 顶栏＝返回＋标题＋可选操作；内容＝纵向滚动列，左右 16dp 页边距；
 * focusTitle 命中时滚动定位到该标题行。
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
    showBack: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // 底部留白 150dp，与 PrismHubScreen、SettingsPageLazyScaffold 一致：
    // 末行滚到底栏之上完整露出。
    val dockClearance = 150.dp
    val scrollState = rememberScrollState()
    val registry = remember { RowAnchorRegistry() }
    // m7：PendingFocus 已随目录搜索系统删除（生产代码从不写入）——
    // 定位只剩 focusTitle 参数（剪贴板深链在用，仍保留）。
    val targetTitle = focusTitle
    Scaffold(
        // 页面底色由 Activity 根的极光场提供，脚手架透明才能透出玻璃背景。
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    // iOS 上游录屏（2026-12-05）顶栏是「居中小标题」：17sp 半粗，
                    // 不是安卓常见的大标题；照基准把 pageTitle 收成 subheadline 尺寸。
                    Text(
                        text = title,
                        style = prismType.pageTitle.copy(fontSize = prismType.headline.fontSize),
                        fontWeight = FontWeight.SemiBold,
                        color = prismColors.label,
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
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.padding(end = 12.dp),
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
            LocalRowAnchors provides registry,
            LocalFocusTitle provides targetTitle,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .onGloballyPositioned { coords: LayoutCoordinates ->
                        registry.columnY = coords.positionInRoot().y
                    },
            ) {
                content()
                // 末尾留出底栏高度：内容自己滚动时，最后一行（用户词库页的
                // 「同步路径」输入框就是这个位置）也能滚到底栏之上完整露出。
                Spacer(Modifier.height(dockClearance))
            }
        }
        LaunchedEffect(targetTitle) {
            val wanted = targetTitle ?: return@LaunchedEffect
            val absoluteY = withTimeoutOrNull(3000) {
                snapshotFlow { registry.offsets[wanted] }.filterNotNull().first()
            } ?: return@LaunchedEffect
            val top = (absoluteY - registry.columnY).toInt().coerceAtLeast(0)
            scrollState.animateScrollTo(top)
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
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    Scaffold(
        // 页面底色由 Activity 根的极光场提供，脚手架透明才能透出玻璃背景。
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = title,
                        style = prismType.pageTitle.copy(fontSize = prismType.headline.fontSize),
                        fontWeight = FontWeight.SemiBold,
                        color = prismColors.label,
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
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.padding(end = 12.dp),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = horizontalPadding),
            content = {
                content()
                // 内容滚动到底栏下方（底栏玻璃要采样到真实的行），
                // 这里补出等高的手指可达区，避免末行被底栏挡住。
                Spacer(Modifier.height(150.dp))
            },
        )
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
 * 通用设置对话框：对话框＋子卡分段＋操作字（参考对话框结构，颜色用 Jime 主题）。
 * 对话框底＝莫奈卡片色 圆角 28dp；分段子卡＝ surface 圆角 20dp；
 * 操作字默认主题强调色；3 个及以上操作字左右铺开，2 个及以下靠右。
 * scrollable 为 false 时内容自身滚动（如单选列表自带滚动），默认整框滚动。
 *
 * 内边距分层（对齐 MaterialAlertDialogBuilder）：标题／说明 24dp；
 * 正文由 bodyPadding 决定——外观编辑器按
 * 内边距（左右 12dp，上 4dp，下 12dp）传 12dp，
 * 其余对话框保持 24dp；操作字外层 12dp，叠加 TextButton 自带 12dp 后文字对齐 24dp。
 * containerColor 缺省＝surfaceContainerHigh；框内分区卡 surface，恢复色阶区分。
 * 调用方可显式覆盖。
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
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
      // 同一窗口里重画一份极光并录成 LayerBackdrop：玻璃面板与录制子树是
      // 兄弟节点，能真的 drawBackdrop 采样（跨窗口的 Dialog 采不到主窗口背板，
      // 所以必须在弹窗窗口内重建一份）。
      // P2-6b: 弹窗背板同样只在可见时存在
      // （见 rememberLifecycleGatedLayerBackdrop）。
      val dialogBackdrop = com.jobeen.ime.ui.theme.prism.rememberLifecycleGatedLayerBackdrop()
      Box(
          modifier = androidx.compose.ui.Modifier
              .fillMaxSize()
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
          com.jobeen.ime.ui.theme.prism.PrismBackdrop()
          // 遮罩压到 0.18：太厚会把极光压成一块灰，弹窗里的玻璃就只剩
          // 一层平色（上游 的 alert 背后是全彩壁纸，靠玻璃自己去压）。
          Box(
              modifier = androidx.compose.ui.Modifier
                  .matchParentSize()
                  .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.18f)),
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
            style = GlassStyle.menu(prismColors.isDark).let { base ->
                containerColor?.let { base.copy(tint = it.copy(alpha = 0.94f)) } ?: base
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
                    style = prismType.title2,
                    color = prismColors.label,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                if (description != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
                if (sections.isNotEmpty() || body != null) {
                    Spacer(Modifier.height(16.dp))
                }
                sections.forEach { (sectionTitle, sectionContent) ->
                    // 弹窗内分组也用玻璃卡，避免一块不透明 surface 压在糊底下。
                    com.jobeen.ime.ui.theme.prism.GlassListCard(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        cornerRadius = com.jobeen.ime.ui.theme.prism.PrismCorner.listGroup,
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
                            Spacer(Modifier.width(12.dp))
                        }
                        com.jobeen.ime.ui.theme.prism.PrismTextButton(
                            text = action.text,
                            onClick = {
                                if (action.dismisses) requestDismissThen(action.onClick)
                                else action.onClick()
                            },
                            enabled = action.enabled,
                            contentColor = action.color
                                ?: MaterialTheme.colorScheme.primary,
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        actions = actions,
    )
}
