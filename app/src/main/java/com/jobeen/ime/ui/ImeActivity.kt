package com.jobeen.ime.ui

import androidx.compose.ui.graphics.graphicsLayer

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import com.kyant.backdrop.backdrops.layerBackdrop
import com.jobeen.ime.ui.theme.prism.rememberLifecycleGatedLayerBackdrop
import com.jobeen.ime.ui.theme.prism.PrismBackdrop
import com.jobeen.ime.ui.theme.AppAppearance
import com.jobeen.ime.ui.theme.AppAppearanceMode
import com.jobeen.ime.ui.theme.AppAppearanceState
import com.jobeen.ime.ui.theme.ImeTheme
import com.jobeen.ime.ui.theme.prism.LiquidPrismDock
import com.jobeen.ime.ui.theme.prism.LocalGlassBackdrop
import com.jobeen.ime.ui.theme.prism.PrismDockItem
import com.jobeen.ime.ui.theme.prism.PrismDockMemory
import com.jobeen.ime.ui.theme.prism.PrismMotion
import com.jobeen.ime.ui.theme.prism.LiquidGlassMode
import com.jobeen.ime.ui.theme.prism.PrismThemeSettings
import com.jobeen.ime.ui.theme.prism.TabAnimation
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Info
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Activity 基类（WO42 §3-1）：21 个 Activity 复制的同一段模板只留一份——
 * 创建时记下外观模式，onResume 比对、变了才重建（返回即刷新）。
 * 只搬运，零行为变化：
 * - 各子类原 onCreate 的其余工作（状态恢复、启动器、偏好读取等）在
 *   [onCreateBeforeContent] 里做（记外观模式、调 edge-to-edge 之后、
 *   setContent 之前，与旧顺序一致）；WordCreation 的事后工作
 *   （loadDictList）在子类 onCreate 里、super.onCreate 之后做。
 * - 旧代码不调 enableEdgeToEdge 的 5 页覆写 [useEdgeToEdge] 为 false。
 * - onResume 有额外工作的 3 页覆写 [onResumeExtra]（顺序与旧代码一致：
 *   额外工作先、刷新判定后）。
 * - 主题字号一律取 [AppAppearance.themeMode] 现值；旧代码里
 *   `remember { mutableIntStateOf(...) }` 只是只读捕获（从无写入方），
 *   与 onCreate 时读一次等价，重建时同样重读。
 */
abstract class ImeActivity : ComponentActivity() {

    // 返回即刷新：创建时记下的外观模式；onResume 比对，变了才重建。
    private var createdAppearanceMode: AppAppearanceMode? = null

    /** 是否调用 enableEdgeToEdge：缺省 true；旧代码不调的 5 页覆写为 false。 */
    protected open val useEdgeToEdge: Boolean = true

    /**
     * onResume 额外工作（缺省无）：SetupActivity（checkImeStatus）、
     * UserDictActivity（字典重载＋同步显示刷新）在此做；执行顺序与
     * 旧代码一致（额外工作先、刷新判定后）。
     */
    protected open fun onResumeExtra() {}

    /**
     * onCreate 预备工作（缺省无）：在基类记外观模式、调 edge-to-edge
     * 之后、setContent 之前执行；顺序与旧代码一致。BackupActivity
     * （待办恢复＋观察者）、MainActivity（主题迁移＋启动器）、
     * SetupActivity（checkImeStatus）、UserDictActivity（偏好＋调度）
     * 在此做。
     */
    protected open fun onCreateBeforeContent(savedInstanceState: Bundle?) {}

    @Composable
    protected abstract fun Content()

    /** 页签页（文件/工具/关于）按返回键回「主页」，不退出到引导页或桌面。 */
    protected open val backToHomeOnBack: Boolean get() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 窗口转场一次设死（照参照 v0.0.1.34）：API 34+ 的
        // overridePendingTransition 压不住窗口转场，五页签独立
        // Activity 切页叠一层系统转场与内容 300ms 滑动打架重影；
        // OPEN/CLOSE 双路置零覆盖底栏/直达/返回，<34 走各处
        // overridePendingTransition(0, 0) 兜底。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        createdAppearanceMode = AppAppearance.getMode(this)
        if (useEdgeToEdge) enableEdgeToEdge()
        onCreateBeforeContent(savedInstanceState)
        setContent {
            if (backToHomeOnBack) {
                BackHandler {
                    // CLEAR_TOP+SINGLE_TOP 回栈内主页并清掉主页之
                    // 上全部页面（含绕行底栏前留下的旧二级页）：
                    // 旧 REORDER_TO_FRONT 只提主页到栈顶，旧二级页
                    // 留在栈底，主页再按返回会露出它而非退出
                    // （2026-12-16 核查 A2）。主页不在栈内时新起
                    // 主页，再 finish 本页，栈里只剩主页。
                    startActivity(
                        Intent(this@ImeActivity, MainActivity::class.java)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                    )
                    finish()
                }
            }
            // Kyant0 Backdrop 的两份背板（录制子树里都不能包含采样它的面板）：
            // bgBackdrop   录「极光背景」，卡片、按钮、弹层采样它；
            // contentBackdrop 录「整页内容」，底栏（兄弟节点）采样它，
            //               于是滚动时行文字会真的从底栏玻璃内部穿过。
            // P2-6b: 背板图层只在可见时存在——onStop 时离组释放显存，
            // onStart 时重建（见 rememberLifecycleGatedLayerBackdrop）。
            // 玻璃档位＝无时不建背板：无人采样，全屏录制纯浪费
            // （底栏／卡片走实色，见 LiquidPrismDock glassOff）。
            val glassEnabled =
                PrismThemeSettings.liquidGlass != LiquidGlassMode.NONE
            val bgBackdrop = rememberLifecycleGatedLayerBackdrop(glassEnabled)
            val contentBackdrop = rememberLifecycleGatedLayerBackdrop(glassEnabled)
            // 订阅主题状态：切换主题只重组、不重建 Activity，交叉淡入才有画面。
            AppAppearanceState.observe()
            ImeTheme(themeMode = AppAppearance.themeMode(this), dynamicColor = AppAppearanceState.useDynamicColor(this)) {
                Box(Modifier.fillMaxSize()) {
                    // 内容层：录进 contentBackdrop 供底栏采样。
                    // **极光背景必须录进同一层**：之前 bgBackdrop 是 contentBackdrop 的
                    // 兄弟节点，底栏采到的只是「内容层」——而内容层在底栏那块区域是全透明
                    // 的（alpha≈0），shader 拿不到任何背景色可折射，底栏于是退化成一块
                    // 48% 的纯色 tint。这就是「液态玻璃没实现」的真正原因：
                    // 不是参数不对，是根本没有可折射的内容。
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(
                                if (contentBackdrop != null) {
                                    Modifier.layerBackdrop(contentBackdrop)
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        // 极光场再单独录一层 bgBackdrop，给内容里的玻璃卡采样
                        // （bgBackdrop 的子树里只有极光、没有卡片，不会递归）。
                        Box(
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (bgBackdrop != null) {
                                        Modifier.layerBackdrop(bgBackdrop)
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) { PrismBackdrop() }

                        // 页签切换：移植自上游的两档（lib/pages/home.dart:325-331），
                        // 2026-12-08 用户令“小位移+淡入”改过参数（偏离上游处见 PrismMotion）：
                        //   SLIDE → PageView.animateToPage，300ms，EaseOutCubic，
                        //            位移 0.12 屏宽（上游整屏宽）、透明度 0.6 → 1（上游不做透明度）
                        //   FADE  → _FadeTabPage 抵掉滑动、原地交叉淡入，300ms（上游 220ms），EaseOutCubic
                        // 注意 FADE 档在 上游 里**没有任何位移**（只有 Opacity 1-|delta|）。
                        //
                        // 进度放在 PrismDockMemory.enterProgress 而不是本页的 Animatable：
                        // 页签是 CLEAR_TOP 复用的，复用页的 Animatable 早就是 1，
                        // 只能等 effect 跑起来再 snapTo(0)，中间必然闪一帧全亮。
                        // 改成点击那一刻就置 0，目标页第一帧就已经是 0，没有闪烁。
                        // 只有 selectedIndex == enterFor 的那个页面才读它，旧页读到的是 1。
                        val slideIn =
                            PrismThemeSettings.tabAnimation ==
                                TabAnimation.SLIDE
                        val pageWidthDp =
                            LocalConfiguration.current.screenWidthDp
                        val myDockIndex = dockIndex
                        val isEnterTarget = myDockIndex >= 0 &&
                            myDockIndex == PrismDockMemory.enterFor
                        val progress = if (isEnterTarget) {
                            PrismDockMemory.enterProgress
                        } else {
                            1f
                        }
                        LaunchedEffect(
                            PrismDockMemory.resumeTick,
                            isEnterTarget,
                        ) {
                            val mem = PrismDockMemory
                            if (!isEnterTarget || mem.enterProgress >= 1f) return@LaunchedEffect
                            animate(
                                initialValue = mem.enterProgress,
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = (if (slideIn) {
                                        PrismMotion.TabSlideMs
                                    } else {
                                        PrismMotion.TabFadeMs
                                    }) * DIAG_SLOW,
                                    // 两档共用同一缓动（TabEasing = EaseOutCubic），
                                    // 与底栏胶囊同一条曲线、同一时长，页和胶囊像一个动作。
                                    easing = PrismMotion.TabEasing,
                                ),
                            ) { v, _ -> mem.enterProgress = v }
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                // 用 alpha()/offset() 而不是 graphicsLayer{}：graphicsLayer 会把内容节点
                                // 缓存成一个 render node，底栏背板采样到的是上一次的贴图，
                                // 滚动时胶囊内部亮度变化只有 0.2（实测），内容穿不过玻璃。
                                //
                                // SLIDE 档也淡入（0.6 → 1）：上游 的 SLIDE 是 PageView 纯平移、
                                // 不做透明度，但我们每个页签是独立 Activity、旧页瞬间消失，
                                // 纯平移读起来是「跳一下再滑」。0.6 起步让新页从极光背景里浮出来，
                                // 与小位移一起把切换接起来。
                                // 0.6 安全的理由：淡的只是 Content() 这一层，极光背景
                                // （PrismBackdrop）是同层先画的兄弟节点、底色 colors.page
                                // 全不透明（浅色 0xFFEDF3F2／深色 scheme.background／
                                // 纯黑 Color.Black），半透明时透出的是极光、不是下面窗口。
                                // 之前 0.45 + 0.55*progress 闪胶囊，是因为当时整页（含背景）
                                // 都在透明层里，窗口下面直接透出来；现在背景在透明层外，
                                // 同一机制不再成立。真机仍须看一眼 0.6 下胶囊是否闪（见差距）。
                                .alpha(if (slideIn) PrismMotion.tabSlideAlpha(progress) else progress)
                                .offset(
                                    // SLIDE：整页从移动方向的一侧滑进来。
                                    // 上游 是 PageView 整页滑动、旧页同时滑出；我们每个页签是
                                    // 独立 Activity，看不到旧页——位移取整屏宽会**空出一整帧**（实测），
                                    // 读起来是「闪白再出现」。位移只够指明方向就行：
                                    // 取 0.12 屏宽（原 1/3 屏宽 0.34，2026-12-08 用户令
                                    // “小位移+淡入”改小），页面背景本来就是同一层极光，
                                    // 留出的那条不会像空洞，位移仍然清楚。
                                    x = if (slideIn) {
                                        // G-RM：减弱动效时不滑，只淡入（位移 0，透明度仍 0.6 → 1）。
                                        PrismMotion.tabSlideOffsetX(
                                            progress,
                                            pageWidthDp.toFloat(),
                                            PrismDockMemory.lastDirection,
                                            PrismMotion.isReducedMotion(),
                                        ).dp
                                    } else {
                                        0.dp
                                    },
                                    y = 0.dp,
                                ),
                        ) {
                            CompositionLocalProvider(
                                LocalGlassBackdrop provides bgBackdrop,
                            ) { Content() }
                        }
                    }

                    // 全页底栏：悬浮玻璃胶囊，5 个页签；试打/搜索覆盖层
                    // 打开时隐藏，不压在键盘上方。
                    if (!PrismDockMemory.overlayOpen) LiquidPrismDock(
                        items = dockItems(),
                        selectedIndex = dockSelectedIndex(),
                        onSelect = { idx -> onDockSelect(idx) },
                        glassBackdrop = contentBackdrop,
                        floating = PrismThemeSettings.floatingBar,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .then(
                                // 悬浮：留 21dp 边距浮起来；停靠：通栏贴底。
                                if (PrismThemeSettings.floatingBar) {
                                    // 上游 navigation_dock：_edgeMargin = 21（左右**和底部**）、
                                    // _shadowRoom = 8（只有顶部留给投影）。
                                    // 之前底部也用了 8，整条栏比 上游 低 36px（实测
                                    // 上游 底栏离屏底 21.3dp，我们只有 8.5dp）。
                                    Modifier.padding(
                                        start = 21.dp,
                                        end = 21.dp,
                                        top = 8.dp,
                                        bottom = 21.dp,
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }

    /**
     * 返回即刷新：从外观页返回时，若应用外观模式已变则重建本页，
     * 主题立即生效；模式未变不重建；重建后新模式即记录值，不循环。
     */
    override fun onResume() {
        super.onResume()
        // 记下「最后真正待过的页签」。二级页（dockIndex = -1）不覆盖它，
        // 所以从二级页点底栏时，胶囊能从父页签那一格起步滑过来，
        // 而不是凭空出现在目标格（那就是「有时有动画、有时瞬移」的另一半原因）。
        if (dockIndex >= 0) {
            PrismDockMemory.currentTab = dockIndex
        }
        // 页面重新可见 → 底栏强制对齐到本页页签。
        // 页签之间用 CLEAR_TOP 复用 Activity 实例，Compose 树不重建，
        // 胶囊会停在上一次点击时被动画推过去的格子上（实测「设置」页上 value=3），
        // 于是点胶囊跳到别的页、点本页页签反而没反应。自增这个计数器让底栏重跑对齐。
        PrismDockMemory.resumeTick++
        onResumeExtra()
        val recordedAppearanceMode = createdAppearanceMode
        if (recordedAppearanceMode != null &&
            AppAppearance.appearanceModeChanged(recordedAppearanceMode, AppAppearance.getMode(this))
        ) {
            Log.d("jimeFade", "recreate onResume")
            recreate()
        }
    }
    /** 返回同样置零系统转场，避免新旧窗口平移重影（2026-12-16 真机视频）。 */
    override fun finish() {
        super.finish()
        // API 34+ 已在 onCreate 用 overrideActivityTransition 置零；
        // 旧系统才走已废弃的 overridePendingTransition 兜底。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /**
     * 直达跳转同样置零系统转场（2026-12-16 核查 E）：绕过
     * SettingsRoutes 的页内直达（符号栏／云端语音插件／用户词库／
     * 造词／日志等）此前仍走系统默认平移重影。统一在基类收口，
     * 各调用点不逐个补；外部选择器等同样置零，无副作用。
     */
    override fun startActivity(intent: Intent) {
        super.startActivity(intent)
        // API 34+ 已在 onCreate 用 overrideActivityTransition 置零；
        // 旧系统才走已废弃的 overridePendingTransition 兜底。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun startActivity(intent: Intent, options: Bundle?) {
        super.startActivity(intent, options)
        // API 34+ 已在 onCreate 用 overrideActivityTransition 置零；
        // 旧系统才走已废弃的 overridePendingTransition 兜底。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /**
     * 复用实例（CLEAR_TOP/SINGLE_TOP）收到新 Intent 时更新
     * 本页 Intent：分类/种类等 extra（键盘分类、符号栏种类、外观
     * 分组）靠 Content() 重组现读，旧 Intent 不更新则直达目标
     * 分类不生效（2026-12-16 核查 A3/A4 配套）。MainActivity
     * 覆写时已调 super 再 setIntent，重复 set 同一 Intent 无害。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    companion object {
        /** 诊断用：把页签转场放慢以便录屏取样，正式值必须是 1。 */
        const val DIAG_SLOW = 1
    }

    private fun dockItems() = dockTabs().map { PrismDockItem(it.icon, it.label) }

    /**
     * 底栏页签下标：只有 4 个页签页覆写，二级页一律 -1（不画选中胶囊）。
     *
     * 2026-12-06 修「乱跳转」：原来是拿 `javaClass.simpleName` 做子串匹配，
     * `ToolbarActivity`（工具栏设置，属于设置二级页）命中了 `startsWith("Tool")`
     * 被判成「工具」页，`FileBrowserActivity` 也被 `contains("File")` 判成
     * 「文件」页——一进二级页底栏就高亮到别的页签，看起来就是跳错了。
     * 改成显式声明，谁都不靠猜。
     */
    open val dockIndex: Int get() = -1

    private fun dockSelectedIndex(): Int = dockIndex

    private fun onDockSelect(index: Int) {
        // 关键：来源下标只在「离开那一刻」由本页写一次。
        // 之前是由各个存活页面在 LaunchedEffect 里回写，多个页面互相覆盖，
        // 后跑的旧页面会把来源改成自己的下标，胶囊于是从错误的格子起步。
        val mem = PrismDockMemory
        // 起点＝你真正停着的那个页签。二级页上 dockIndex = -1，但它的父页签
        // 还记在 currentTab 里——从二级页点底栏时胶囊要从父页签滑过来，
        // 而不是凭空出现在目标格（以前直接置 -1，于是「有时滑、有时不滑」）。
        val from = if (dockIndex >= 0) dockIndex else mem.currentTab
        mem.lastIndex = from
        mem.lastDirection = if (from >= 0 && index < from) -1 else 1
        // 一次性滑动标记：只有真正点了底栏才置位，播完由目标页的底栏清零。
        // 这样「返回二级页」不会再重播一遍滑动。
        mem.slideFrom = from
        mem.slideFor = index
        // 目标页转场：此刻就把进度打到 0，目标页第一帧渲染出来就是 0，不会闪一帧全亮。
        mem.enterFor = index
        mem.enterProgress = 0f
        val target: Class<out Activity> = dockTabs().getOrNull(index)?.target
            ?: AboutActivity::class.java
        // 每个页签都是独立页面：显式组件跳转 + 清理栈顶，避免「点了没反应」。
        val intent = Intent(this, target)
        // CLEAR_TOP+SINGLE_TOP：目标已在栈内时清掉其上页面并复用，
        // 绕行底栏前留下的旧二级页随之清掉，主页返回不再露出旧页
        // （2026-12-16 核查 A2；旧 REORDER_TO_FRONT 只提目标到栈顶、
        // 旧页留栈底）。目标不在栈内时新起一页压栈，其下旧二级页
        // 由页签返回／点主页时的 CLEAR_TOP 一并清掉，不残留。
        intent.addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
        )
        startActivity(intent)
        // 2026-12-06 重做页签转场：系统 slide_in_left/slide_out_right 会把**整个窗口**
        // 一起平移，底栏跟着滑走，玻璃背板断开再接上，录屏里看就是「玻璃没了」。
        // 现在窗口转场一律置零（瞬间换页、底栏留在原位），切换动效改由内容层
        // 自己做：FADE 走淡入＋轻微上移，SLIDE 走横向滑入，底栏始终不动。
        // API 34+ 已在 onCreate 用 overrideActivityTransition 置零；
        // 旧系统才走已废弃的 overridePendingTransition 兜底。
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }


}

/**
 * 底栏页签模型（纯数据，可单测）：顺序即底栏呈现顺序，下标与各
 * Activity 的 dockIndex 一致；图标、标签、目标三者同行，不另手写键表。
 * 四页签：主页／文件／工具／关于（设置迁主页、设置签已删）。
 */
internal data class DockTab(
    val icon: ImageVector,
    val label: String,
    val target: Class<out Activity>,
)

internal fun dockTabs(): List<DockTab> = listOf(
    DockTab(Icons.Filled.Home, "主页", MainActivity::class.java),
    DockTab(Icons.Filled.Folder, "文件", FilesActivity::class.java),
    DockTab(Icons.Filled.Build, "工具", ToolsActivity::class.java),
    DockTab(Icons.Filled.Info, "关于", AboutActivity::class.java),
)

