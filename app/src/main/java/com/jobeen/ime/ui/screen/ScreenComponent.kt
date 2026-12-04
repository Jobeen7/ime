package com.jobeen.ime.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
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

object ScreenComponent {
    val barFontSize = 24.sp
    // 行标题 16sp / 行副标题 14sp
    // （androidx.preference 默认 ?attr/textAppearanceListItem 为 16sp，
    //  summary 为 14sp；此前 15/13 是自有取值）。
    val rowFontSize = 16.sp
    val rowSubFontSize = 14.sp
    const val SWITCH_SCALE = 1f

    @Composable
    fun ProgressButton(progress: Float, extracting: Boolean = false, width: Dp = 72.dp) {
        val fraction = progress.coerceIn(0f, 1f)
        val buttonWidth = if (width > 0.dp) width else 72.dp
        val containerColor = MaterialTheme.colorScheme.primary
        val progressColor = MaterialTheme.colorScheme.onPrimary
        Box(
            modifier = Modifier
                .width(buttonWidth)
                // 与去定高后的 Button 同高（自然高、字号再大也不裁）：
                // 最小 40dp（Material Button 自然高），内容更高时随内容长。
                .defaultMinSize(minHeight = 40.dp)
                .clip(MaterialTheme.shapes.large)
                .background(containerColor)
                // 进度条按比例绘制，不参与布局：此前内层 Box 用 fillMaxHeight，
                // 在 wrap-content 父容器里取到最大约束，把整行撑到满屏高。
                .drawBehind {
                    val w = size.width * fraction
                    if (w > 0f) {
                        drawRect(
                            color = progressColor.copy(alpha = 0.3f),
                            topLeft = Offset.Zero,
                            size = Size(w, size.height),
                        )
                    }
                },
        ) {
            Text(
                text = "${(fraction * 100).toInt()}%",
                color = progressColor,
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }

    /**
     * 分组：组标题＋卡片一体（统一装饰系统）。
     * 组标题 17sp/22sp SemiBold 次字色（对端 ListHeader：list.dart:97-100）；
     * 标题与卡间距 6dp；卡后留 20dp 组末间距。
     * 卡内横向留白由卡片提供，行自身不再加横向边距。
     *
     * S11 折叠：defaultExpanded＝false 的组默认收起，标题行可点
     * （整行 clickable＋展开／收起箭头，复用 KeyboardArrowRight
     * 的旋转态），内容用 AnimatedVisibility 收起；展开态用
     * rememberSaveable(key = title) 存，旋转不丢（同一页内同名组
     * 须 key 唯一）。defaultExpanded＝true 的组行为与以前完全一致
     * （标题不可点、无箭头、恒展开）。
     */
    @Composable
    fun SettingsGroup(
        title: String,
        icon: ImageVector? = null,
        titleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
        defaultExpanded: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        var expanded by rememberSaveable(key = title) {
            mutableStateOf(defaultExpanded)
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            // 分组标题
            // 17sp/22sp / SemiBold / onSurfaceVariant / minHeight 40dp / padding 16-12-16-8
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .then(
                        if (!defaultExpanded) {
                            Modifier.clickable(role = Role.Button) { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    )
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (!defaultExpanded) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(if (expanded) 90f else 0f),
                    )
                }
            }
            // 分类标题与首行之间 6dp
            // outRect.bottom = dp(6)。
            Spacer(Modifier.height(6.dp))
            AnimatedVisibility(visible = expanded) {
                GroupCard {
                    content()
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    /**
     * 分组卡片：一张卡片装多行，行之间有分隔线（见各行组件的 showDivider，
     * 对端 list_row_separator.dart）。卡片即“一页中的一组”；卡内横向 16dp、
     * 纵向 8dp 留白由卡片统一提供，行自身不再加横向边距。
     *
     * 卡面是实色（对端 SurfaceLevel.card：surface.dart:10-35、
     * card.dart:209-226——PressSurface 纯色填充，无玻璃、无面纱、无边框）：
     * 深 surfaceContainer #19191C、浅 surfaceContainer #F0EDEE，
     * 圆角 24dp，无边框、无阴影（elevation 0）。玻璃只活在浮动元素
     * （圆钮／对话框／sheet／底栏）上。
     */
    @Composable
    fun GroupCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = GlassCardShape,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                content()
            }
        }
    }

    /**
     * 导航行：图标（可选）＋标题＋副标题＋行尾 ›（20dp，onSurfaceVariant，
     * v3 G7 全仓统一）。须放在卡片内：横向留白由卡片提供，行自身只留纵向 14dp。
     * 标题 17sp/22sp、副标题 15sp/20sp（对端 listTitleStyle／listSubtitleStyle，
     * context.dart:58-69）。行底有分隔线（末行传 showDivider = false）：
     * 从标题 x 起（有图标 32dp＝20dp 图标＋12dp 间距，否则 0）、到行末，
     * 0.75dp、onSurface 14%（对端 list_row_separator.dart）；本行按压时不画。
     */
    @Composable
    fun NavRow(
        title: String,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
        subtitle: String? = null,
        verticalPadding: Dp = 14.dp,
        showDivider: Boolean = true,
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        onClick = onClick,
                    )
                    .padding(vertical = verticalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (showDivider && !pressed) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    thickness = 0.75.dp,
                    modifier = Modifier.padding(start = if (icon != null) 32.dp else 0.dp),
                )
            }
        }
    }

    /** 琥珀色警告卡（内容流中的 Inline Alert，非 Banner）：容器取 tertiaryContainer。 */
    @Composable
    fun WarningCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                content()
            }
        }
    }

    /**
     * 开关行：标题 17sp/22sp＋一行说明（15sp/20sp 灰色，有则显示）＋右侧 M3 Switch；
     * 须放在卡片内，横向留白由卡片提供。整行可点即切换（点 Switch 本身亦然，
     * 内层点按优先消费，不会双重切换）；enabled＝false 时整行置灰不可点。
     * 行底分隔线同 NavRow（末行传 showDivider = false，本行按压时不画）。
     */
    @Composable
    fun SwitchRow(
        title: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        enabled: Boolean = true,
        subtitle: String? = null,
        icon: ImageVector? = null,
        verticalPadding: Dp = 12.dp,
        showDivider: Boolean = true,
    ) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (enabled) {
                            Modifier.clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Switch,
                            ) { onCheckedChange(!checked) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(vertical = verticalPadding),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                    modifier = Modifier.scale(SWITCH_SCALE),
                )
            }
            if (showDivider && !pressed) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    thickness = 0.75.dp,
                    modifier = Modifier.padding(start = if (icon != null) 32.dp else 0.dp),
                )
            }
        }
    }

    /**
     * 操作行：标题 17sp/22sp、副标题 15sp/20sp，纵向 12dp；须放在卡片内。
     * 行底分隔线同 NavRow（末行传 showDivider = false）；本行自身不可点，
     * 分隔线恒画（对端“下行按压时不画”在 Compose 里无干净对应，见已知差距）。
     */
    @Composable
    fun ActionRow(
        title: String,
        subtitle: String? = null,
        trailing: @Composable () -> Unit,
        showDivider: Boolean = true,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Normal,
                    )
                    if (subtitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                trailing()
            }
            if (showDivider) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    thickness = 0.75.dp,
                )
            }
        }
    }

    /**
     * 滑块行（弹窗形态，2026-11-16 定）：行内只显示标题 17sp/22sp＋当前值 14sp 灰色＋›，
     * 点行弹 Dialog 调值（当前值大字＋一条滑块，三钮 默认值／取消／确定）。
     * 行底分隔线同 NavRow（末行传 showDivider = false，本行按压时不画）。
     * 拖动即写回 onValueChange（与旧行内滑块一致，行内值实时刷新）；
     * 取消把打开时的原值写回，确定才调 onValueChangeFinished 落盘
     * （如剪贴板上限：拖动只改本地显示，确定才按新上限裁剪历史）。
     * defaultValue＝null 时不显示「默认值」钮（默认值未核实的项不猜）。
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
        // 滑块调用都传了 stepSize（0.5 / 1 / 0.1），轨道上因此有一排刻度点。
        // Compose 里对应 steps = (max-min)/step - 1；steps = 0 时只有两端 stop 点、没有刻度点。
        steps: Int = 0,
        defaultValue: Float? = null,
        showDivider: Boolean = true,
    ) {
        var showDialog by remember { mutableStateOf(false) }
        var dialogDraft by remember { mutableStateOf(value) }
        var dialogOriginal by remember { mutableStateOf(value) }
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (enabled) {
                            Modifier.clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                            ) {
                                dialogDraft = value
                                dialogOriginal = value
                                showDialog = true
                            }
                        } else {
                            Modifier
                        },
                    )
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = valueLabel,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (showDivider && !pressed) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    thickness = 0.75.dp,
                )
            }
        }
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
                            fontSize = 28.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // 弹窗内的滑块不接 onValueChangeFinished：
                        // 松手落盘只在点「确定」时做一次，否则取消恢复不了已落盘的中间值。
                        Slider(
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

    /**
     * 重置应用设置二次确认（关于页与 RIME 页共用，同一动作、同一文案）：
     * step 1 = 首确认（范围说明 + 不可撤销），step 2 = 再次确认；
     * 两次都只有取消 / 继续，绝不加“不再询问”。
     */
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
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                    else Color.Transparent
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onSelect(index) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = MaterialTheme.colorScheme.primary,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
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
