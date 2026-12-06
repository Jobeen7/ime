// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.GlassBorderDark
import com.jobeen.ime.ui.theme.GlassBorderLight
import com.jobeen.ime.ui.theme.GlassChain
import com.jobeen.ime.ui.theme.GlassSurface
import com.jobeen.ime.ui.theme.LiquidGlassMode
import com.jobeen.ime.ui.theme.LocalImeDarkTheme
import com.jobeen.ime.ui.theme.LocalLiquidGlassMode
import com.jobeen.ime.ui.theme.glassChainFor
import com.jobeen.ime.ui.theme.glassTintFor
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.jobeen.ime.ui.theme.prism.GlassStyle
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismChevron
import com.jobeen.ime.ui.theme.prism.PrismCorner
import com.jobeen.ime.ui.theme.prism.PrismMetrics
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.PrismSectionHeader
import com.jobeen.ime.ui.theme.prism.PrismSwitch
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/**
 * v3 真液态玻璃共享层（G4）：每屏一个 [LayerBackdrop]，全屏玻璃共用。
 *
 * 接线（三步，缺一不可——MainScreen 与各 SettingsPageScaffold 子页同款）：
 * 1. 屏顶 `val glassBackdrop = rememberGlassBackdrop()`；
 * 2. 根部背景挂 `.glassBackdropSource(glassBackdrop)`
 *    （MainScreen 用 `.layerBackdrop` 同款），背景进背景层；
 *    背景全屏，层尺寸才是视口；顶栏在 Scaffold 的 topBar 里，
 *    背景在其后，圆钮采到的就是身后的背景。
 * 3. `CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop)`
 *    包住整屏（含 topBar），[ScreenComponent.GroupCard] 与
 *    [GlassCircleButton] 从 Local 里取层，不再逐个传参。
 * （旧 FAB 同款做法：88d4b04b 的 MainScreen 在内容列挂 layerBackdrop，
 * 钮用 drawBackdrop 采样。）
 *
 * 铁律：记录层里只许有背景，绝不能有任何 drawBackdrop 消费者。
 * 2026-12-04 启动闪退就是犯了这条：v3 把 layerBackdrop 挂在内容列上，
 * 列内 GroupCard 又对同一层 drawBackdrop——层在画自己，RenderNode
 * prepareTree 无限递归，RenderThread 栈溢出（signal 11）。卡片与底栏
 * 必须在记录层子树之外（Scaffold 内容列、bottomBar/topBar 槽），
 * 才能采样该层。底栏 MainTabBar 在 bottomBar 槽里，本就在层外，是正确用法。
 *
 * 为什么 GroupCard 不传 drawBackdrop 的 exportedBackdrop：
 * exportedBackdrop 是“嵌套玻璃”机制——外层玻璃把自己渲染好的背景层
 * 导出，供内层玻璃子元素采样、避免重复模糊；它通过 recordLayer
 * 覆盖式写入目标层。把全屏共享层同时当 backdrop 与 exportedBackdrop
 * 传给卡片，卡片会在绘制时用自己的玻璃输出覆盖共享源，排在后面的
 * 兄弟卡片采到的就是上一张卡片而不是页面——v3 没有玻璃套玻璃的
 * 嵌套结构，故此处不用该参数；将来某张卡内再嵌玻璃子元素时，
 * 另建一个 LayerBackdrop 传给那张卡的 exportedBackdrop 即可。
 *
 * 已知局限：记录层是上一帧录好的内容（滚动时滞后一帧，模糊后不可见）；
 * 背景固定在视口内，不再随内容滚动；
 * 不支持 RenderEffect／RuntimeShader 的设备上 blur/lens 自动空操作，
 * 卡片只剩透明底＋边框＋高光（真玻璃不可用时不造假毛玻璃）。
 */
val LocalGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 内容层（背景＋滚动内容）：供浮在内容上的元素采样。
 * 与 LocalGlassBackdrop 的区别：渐变层只录背景（卡片采它，层里永远
 * 没有消费者，见上文接线）；内容层录背景＋滚动列（sheet／底栏采它）。
 * 挂在 SettingsPageScaffold／Lazy 变体最外层 Box 上（背景盒＋滚动列
 * 都在层内，见教程 Glass Bottom Bar 步骤 2：backdrop 既有底色、也有
 * 内容）；层内只含卡片／行——卡片只消费渐变层、不消费内容层，内容层
 * 的消费者（sheet 在别的窗口、底栏在列表外）都不在层内，故不构成
 * 自引用（闪退根因是层含自己的消费者，见上文铁律）。
 * MainScreen 的底栏不用这个 Local：它用自己的 listBackdrop 参数
 * （同机制，主页不在 SettingsPageScaffold 里）。
 */
val LocalGlassContentBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * sheet 内容玻璃盒（教程 Glass Bottom Sheet 最终代码原值）：
 * vibrancy() → blur(4dp) → lens(24, 48, depthEffect = true)，
 * 面纱按对端 banner tint（见 [glassTint]，两档相同）；
 * 教程是浅色页，无深色值，旧值白 0.5f 浅／#121212 40% 深在纯黑底上算出近黑、看不见）。
 * 形状不用教程的 44dp 全圆角：我们的 sheet 是贴底边的 M3 sheet，
 * 用 M3 sheet 默认形（extraLarge 上 28dp、下 0），lens 高度 24 ≤ 28。
 * 容器色须由调用方在 ModalBottomSheet 上传 Color.Transparent，
 * 否则 M3 实色容器盖住玻璃。scrim 不动（M3 默认遮罩仍在，sheet 内
 * 是未遮的页面——同 iOS 的亮 sheet 观感；M3 scrim alpha 无公开
 * 默认值可读，见 delivery-gate 已知差距）。
 * 采样：内容层 LocalGlassContentBackdrop（背景＋滚动列，见上）；
 * sheet 窗口是 MATCH_PARENT 全屏（material3 1.4.0 字节码核实：
 * ModalBottomSheetDialogWrapper 调 setLayout(-1, -1)），与活动窗
 * 同原点，positionInWindow 兜底偏移正确，故可跨窗口活采样。
 * 层为空（不在脚手架里）时不画玻璃，只留原内容。
 * 不用 exportedBackdrop：sheet 不在任何玻璃元素内，无玻璃嵌玻璃。
 * 液态玻璃档：none 走实色面（surfaceContainer）；standard／ultra
 * 按 [glassChainFor]（ultra＝banner：blur 15.6＋饱和 1.925／2.1）。
 */
@Composable
fun GlassSheetContent(
    content: @Composable () -> Unit,
) {
    val contentBackdrop = LocalGlassContentBackdrop.current
    val dark = LocalImeDarkTheme.current
    val mode = LocalLiquidGlassMode.current
    val density = LocalDensity.current
    val chain = glassChainFor(mode, GlassSurface.SHEET, dark)
    val tint = glassTintFor(GlassSurface.SHEET,
        MaterialTheme.colorScheme.surfaceContainer, dark)
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (contentBackdrop != null && chain != null) {
                    val sheetBlurPx = with(density) { chain.blurDp.dp.toPx() }
                    val sheetLensHeightPx = with(density) { chain.lensHeightDp.dp.toPx() }
                    val sheetLensAmountPx = with(density) { chain.lensAmountDp.dp.toPx() }
                    Modifier.drawBackdrop(
                        backdrop = contentBackdrop,
                        shape = { sheetShape },
                        effects = {
                            applyGlassChain(chain, sheetBlurPx, sheetLensHeightPx, sheetLensAmountPx)
                        },
                        onDrawSurface = { drawRect(tint) },
                    )
                } else {
                    Modifier.background(
                        if (mode == LiquidGlassMode.NONE) MaterialTheme.colorScheme.surfaceContainer
                        else Color.Transparent,
                        sheetShape,
                    )
                },
            )
            .clip(sheetShape),
    ) {
        content()
    }
}

/** 每屏一个共享玻璃背景层（rememberLayerBackdrop 的别名，见上文接线）。 */
@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/**
 * 把一层画成共享玻璃背景源：挂在根部背景上（见上文接线第 2 步）。
 * 只许挂在“只画背景”的元素上，不许挂在含卡片／含任何 drawBackdrop
 * 消费者的子树上（层画自己＝启动闪退，见上文铁律）。
 */
fun Modifier.glassBackdropSource(backdrop: LayerBackdrop): Modifier =
    layerBackdrop(backdrop)

/** v3 玻璃卡圆角（mockup .glass：24px）。 */
val GlassCardShape = RoundedCornerShape(24.dp)

/**
 * 把一条玻璃链挂进 drawBackdrop 的 effects 块（卡片／圆钮／sheet／
 * 底栏／对话框共用）：vibrancy 档调 vibrancy()（饱和 1.5 固定式），
 * 否则调 colorControls（ultra 的饱和／对比／亮度）；blur→lens 顺序不变。
 */
fun BackdropEffectScope.applyGlassChain(
    chain: GlassChain,
    blurPx: Float,
    lensHeightPx: Float,
    lensAmountPx: Float,
) {
    if (chain.useVibrancy) {
        vibrancy()
    } else {
        colorControls(
            brightness = chain.brightness,
            contrast = chain.contrast,
            saturation = chain.saturation,
        )
    }
    blur(blurPx)
    lens(
        lensHeightPx,
        lensAmountPx,
        depthEffect = chain.depthEffect,
        chromaticAberration = chain.chromaticAberration,
    )
}

/**
 * 当前档的 tint 色（组合函数）：圆钮→regular、对话框→menu、
 * sheet→banner、底栏→pill，两档相同（见 ThemeColor.kt 的 [glassTint]）；
 * 卡面不用此函数（实色）。
 */
@Composable
fun glassTint(surface: GlassSurface): Color {
    val dark = LocalImeDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    return glassTintFor(surface, scheme.surfaceContainer, dark)
}

/**
 * 玻璃圆钮（44dp，v3 topbar_sub 的 tbtn 同款）：顶栏返回钮、actions ⋮ 钮、
 * 以后各屏的圆钮共用。无共享层时退化成透明底＋边框的 plain 圆钮
 * （不是毛玻璃近似）。圆角用 RoundedCornerShape(50) 而不用
 * CircleShape——lens 只支持 CornerBasedShape，CircleShape 会抛异常
 * （旧 FAB 同款做法）。
 */
@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    val dark = LocalImeDarkTheme.current
    val mode = LocalLiquidGlassMode.current
    val density = LocalDensity.current
    val chain = if (backdrop == null) null else glassChainFor(mode, GlassSurface.BUTTON, dark)
    val tint = glassTint(GlassSurface.BUTTON)
    val borderColor = if (dark) GlassBorderDark else GlassBorderLight
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .size(44.dp)
            .then(
                if (backdrop != null && chain != null) {
                    val blurPx = with(density) { chain.blurDp.dp.toPx() }
                    val lensHeightPx = with(density) { chain.lensHeightDp.dp.toPx() }
                    val lensAmountPx = with(density) { chain.lensAmountDp.dp.toPx() }
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        // 链按档取（见 glassChainFor）：standard 照抄上游圆钮
                        // （LiquidButton）：vibrancy→blur(2dp)→lens(12,24)；
                        // ultra blur 2.5＋饱和／对比（regular 工厂）；
                        // tint 取 regular 工厂值（见 glassTint）；
                        // none 不画玻璃，退化成实色圆钮（见下）。
                        effects = {
                            applyGlassChain(chain, blurPx, lensHeightPx, lensAmountPx)
                        },
                        onDrawSurface = { drawRect(tint) },
                    )
                } else {
                    Modifier.background(
                        if (mode == LiquidGlassMode.NONE) MaterialTheme.colorScheme.surfaceContainer
                        else Color.Transparent,
                        shape,
                    )
                },
            )
            .border(1.dp, borderColor, shape)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 设置页统一组件层（表现层）。
 *
 * 2026-12 起整层改用 上游 / prism_ui 的视觉规格重写：
 * 组标题＝13/18 半粗次级色；分组＝26dp 圆角液态玻璃卡；行＝17pt 标题＋
 * 15pt 副标题、最小高 44dp；开关＝iOS 51×31 圆角开关；尾随箭头 18dp。
 *
 * 对外 API（SettingsGroup / GroupCard / NavRow / SwitchRow / ActionRow /
 * SliderRow / WarningCard / ProgressButton / 两个对话框）签名单一不变，
 * 因此 20 多个设置页无需改调用点即可整体换风格；行标题仍逐行登记
 * rowAnchor，搜索定位与折叠分组行为不变。
 */
object ScreenComponent {
    /** 顶栏标题字号（prism pageTitle 24/30 半粗）。 */
    val barFontSize = 22.sp

    /** 行标题字号（prism body 17/22）。 */
    val rowFontSize = 17.sp

    /** 行副标题字号（prism subheadline 15/20）。 */
    val rowSubFontSize = 15.sp

    const val SWITCH_SCALE = 1f

    /**
     * 行间分隔线（prism 的 list_row_separator）：0.5dp 发丝线。
     * 起点默认 16dp（行左侧无图标时）；组内行带行首图标时传 56dp，
     * 与截图里「分隔线从文字列起」一致（16 边距 + 24 图标槽 + 16 间距）。
     */
    @Composable
    fun GroupDivider(startInset: Dp = PrismMetrics.listRowHorizontalPadding) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = startInset)
                .height(0.5.dp)
                .background(prismColors.separator),
        )
    }

    @Composable
    fun ProgressButton(progress: Float, extracting: Boolean = false, width: Dp = 72.dp) {
        val fraction = progress.coerceIn(0f, 1f)
        val buttonWidth = if (width > 0.dp) width else 72.dp
        val colors = prismColors
        val accent = MaterialTheme.colorScheme.primary
        com.jobeen.ime.ui.theme.prism.GlassSurface(
            modifier = Modifier
                .width(buttonWidth)
                .defaultMinSize(minHeight = 34.dp),
            cornerRadius = 17.dp,
            style = GlassStyle.tinted(accent, colors.isDark),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 34.dp)
                    .drawBehind {
                        val w = size.width * fraction
                        if (w > 0f) {
                            drawRect(
                                color = accent.copy(alpha = 0.55f),
                                topLeft = Offset.Zero,
                                size = Size(w, size.height),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${(fraction * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    /**
     * 分组：组标题＋玻璃卡一体。
     * defaultExpanded＝false 的组默认收起，标题行可点（整行 clickable＋箭头旋转），
     * 展开态用 rememberSaveable 存；focusTitles 命中的组先自展开再定位。
     */
    @Composable
    fun SettingsGroup(
        title: String,
        icon: ImageVector? = null,
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
        defaultExpanded: Boolean = true,
        focusTitles: Set<String> = emptySet(),
        /**
         * 组标题右侧的动作（如「＋ 新建」）。
         * 有了它，新建入口就不必再单独占一行卡片行 —— 工具栏主页原来
         * 「新建自定义工具栏」「新建命名功能」各占一行，页面被撑得很长。
         */
        headerAction: (@Composable () -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        var expanded by rememberSaveable(key = title) {
            mutableStateOf(defaultExpanded)
        }
        val arrow by animateFloatAsState(
            targetValue = if (expanded) 90f else 0f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "prism-group-arrow",
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            PrismSectionHeader(
                title = title,
                icon = icon,
                modifier = Modifier
                    .rowAnchor(title)
                    .then(
                        if (!defaultExpanded) {
                            Modifier.clickable(role = Role.Button) { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    ),
                trailing = if (headerAction != null) {
                    headerAction
                } else if (!defaultExpanded) {
                    {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = prismColors.tertiaryLabel,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(arrow),
                        )
                    }
                } else {
                    null
                },
            )
            AnimatedVisibility(visible = expanded) {
                GroupCard {
                    content()
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    /**
     * 分组卡片：一张 26dp 圆角的液态玻璃面板装多行；行之间由调用方插
     * [GroupDivider] 发丝线；卡内横向 16dp 由卡片提供。
     */
    @Composable
    fun GroupCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        // 2026-12-06 统一风格：原来这里是「每行一张 26dp 卡 + 16dp 间隔」，
        // 而主页/文件/工具/关于四个页签页用的是「一组一张卡 + 行间发丝线」，
        // 同一个应用出现两种列表形态，看起来就乱。现在统一成一组一张卡，
        // 行内横向 24dp 由 PrismRow 的默认内边距提供。
        com.jobeen.ime.ui.theme.prism.PrismCard(modifier = modifier.fillMaxWidth()) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.jobeen.ime.ui.theme.prism.LocalPrismRowCard provides false,
            ) {
                content()
            }
        }
    }

    /** 导航行：字形＋标题＋副标题＋›，整行可点。 */
    @Composable
    fun NavRow(
        title: String,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
        subtitle: String? = null,
        verticalPadding: Dp? = null,
        showDivider: Boolean = false,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            titleColor = titleColor,
            onClick = onClick,
            verticalPadding = verticalPadding,
            showDivider = showDivider,
            modifier = Modifier.rowAnchor(title),
            leading = if (icon == null) {
                null
            } else {
                {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        )
    }

    /** 提示卡：琥珀色玻璃面板（内容流中的 Inline Alert，非 Banner）。 */
    @Composable
    fun WarningCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val dark = prismColors.isDark
        val container = MaterialTheme.colorScheme.tertiaryContainer
        com.jobeen.ime.ui.theme.prism.GlassSurface(
            modifier = modifier.fillMaxWidth(),
            cornerRadius = PrismCorner.listGroup,
            style = GlassStyle.tinted(container, dark).copy(
                tint = container.copy(alpha = if (dark) 0.55f else 0.72f),
                rim = if (dark) 0.16f else 0.24f,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                content = { content() },
            )
        }
    }

    /** 开关行：标题＋副标题＋iOS 开关；整行可点即切换。 */
    @Composable
    fun SwitchRow(
        title: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        enabled: Boolean = true,
        subtitle: String? = null,
        subtitleMaxLines: Int = 1,
        verticalPadding: Dp? = null,
        showDivider: Boolean = false,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            subtitleMaxLines = subtitleMaxLines,
            onClick = { onCheckedChange(!checked) },
            showChevron = false,
            enabled = enabled,
            verticalPadding = verticalPadding,
            showDivider = showDivider,
            modifier = Modifier.rowAnchor(title),
            trailing = {
                PrismSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                )
            },
        )
    }

    /** 操作行：标题／副标题＋尾随控件（按钮、状态字等），行本身不可点。 */
    @Composable
    fun ActionRow(
        title: String,
        subtitle: String? = null,
        trailing: @Composable () -> Unit,
        showDivider: Boolean = false,
    ) {
        PrismRow(
            title = title,
            subtitle = subtitle,
            showChevron = false,
            showDivider = showDivider,
            modifier = Modifier.rowAnchor(title),
            trailing = trailing,
        )
    }

    /**
     * 滑块行（点行开对话框调值）：行内只显示标题＋当前值＋›，
     * 对话框里大字当前值＋滑块＋三钮；拖动即写回，确定才落盘。
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun SliderRow(
        title: String,
        value: Float,
        valueLabel: String,
        range: ClosedFloatingPointRange<Float>,
        onValueChange: (Float) -> Unit,
        enabled: Boolean = true,
        onValueChangeFinished: (() -> Unit)? = null,
        steps: Int = 0,
        defaultValue: Float? = null,
        showDivider: Boolean = false,
    ) {
        var showDialog by remember { mutableStateOf(false) }
        var dialogDraft by remember { mutableStateOf(value) }
        var dialogOriginal by remember { mutableStateOf(value) }
        PrismRow(
            title = title,
            enabled = enabled,
            showDivider = showDivider,
            onClick = {
                dialogDraft = value
                dialogOriginal = value
                showDialog = true
            },
            modifier = Modifier.rowAnchor(title),
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = valueLabel,
                        style = prismType.body,
                        color = prismColors.secondaryLabel,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(6.dp))
                    PrismChevron()
                }
            },
        )
        if (showDialog) {
            SettingsDialog(
                onDismissRequest = {
                    showDialog = false
                    onValueChange(dialogOriginal)
                },
                title = title,
                body = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = valueLabel,
                            style = prismType.title1,
                            color = prismColors.label,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(8.dp))
                        com.jobeen.ime.ui.theme.prism.PrismSlider(
                            value = dialogDraft,
                            onValueChange = {
                                dialogDraft = it
                                onValueChange(it)
                            },
                            valueRange = range,
                            steps = steps,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                        )
                    }
                },
                actions = buildList {
                    if (defaultValue != null) {
                        add(
                            SettingsDialogAction(
                                text = stringResource(R.string.settings_slider_default),
                                onClick = {
                                    dialogDraft = defaultValue
                                    onValueChange(defaultValue)
                                },
                            ),
                        )
                    }
                    add(
                        SettingsDialogAction(
                            text = stringResource(R.string.cancel),
                            onClick = {
                                showDialog = false
                                onValueChange(dialogOriginal)
                            },
                        ),
                    )
                    add(
                        SettingsDialogAction(
                            text = stringResource(R.string.settings_slider_confirm),
                            onClick = {
                                showDialog = false
                                onValueChange(dialogDraft)
                                onValueChangeFinished?.invoke()
                            },
                        ),
                    )
                },
            )
        }
    }

    /** 重置应用设置二次确认（关于页与 RIME 页共用，同一动作、同一文案）。 */
    @Composable
    fun ResetConfirmDialogs(
        step: Int,
        onStepChange: (Int) -> Unit,
        onConfirmed: () -> Unit,
    ) {
        if (step == 1) {
            SettingsConfirmDialog(
                onDismissRequest = { onStepChange(0) },
                title = stringResource(R.string.about_reset),
                text = stringResource(R.string.about_reset_footnote) +
                    stringResource(R.string.about_reset_confirm1_msg),
                confirmText = stringResource(R.string.about_reset_continue),
                onConfirm = { onStepChange(2) },
                dismissText = stringResource(R.string.cancel),
            )
        }
        if (step == 2) {
            SettingsConfirmDialog(
                onDismissRequest = { onStepChange(0) },
                title = stringResource(R.string.about_reset_confirm2_title),
                text = stringResource(R.string.about_reset_confirm2_msg),
                confirmText = stringResource(R.string.about_reset_confirm),
                onConfirm = {
                    onStepChange(0)
                    onConfirmed()
                },
                dismissText = stringResource(R.string.cancel),
                confirmColor = MaterialTheme.colorScheme.error,
            )
        }
    }

    @Composable
    fun SingleChoiceDialog(
        title: String,
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
        onDismiss: () -> Unit,
    ) {
        SettingsDialog(
            onDismissRequest = onDismiss,
            title = title,
            scrollable = false,
            body = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    options.forEachIndexed { index, option ->
                        val isSelected = index == selectedIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onSelect(index) }
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    else Color.Transparent,
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                        ) {
                            com.jobeen.ime.ui.theme.prism.PrismRadio(
                                selected = isSelected,
                                onClick = { onSelect(index) },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option,
                                style = prismType.body,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else prismColors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = onDismiss,
                ),
            ),
        )
    }
}
