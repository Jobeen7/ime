package com.jobeen.ime.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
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
import com.jobeen.ime.ui.theme.GlassHighlightDark
import com.jobeen.ime.ui.theme.GlassHighlightLight
import com.jobeen.ime.ui.theme.LocalImeDarkTheme
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle

/**
 * v3 真液态玻璃共享层（G4）：每屏一个 [LayerBackdrop]，全屏玻璃共用。
 *
 * 接线（三步，缺一不可——MainScreen 与各 SettingsPageScaffold 子页同款）：
 * 1. 屏顶 `val glassBackdrop = rememberGlassBackdrop()`；
 * 2. 背景盒（内容列的兄弟，只画页底渐变）依次加
 *    `.glassBackdropSource(glassBackdrop)` 再 `.background(页底渐变)`——
 *    顺序不能反：背景必须画在记录层子树里，渐变才会进背景层；
 *    背景盒与内容列同尺寸（视口），层尺寸才是视口；
 *    顶栏在 Scaffold 的 topBar 里，不在记录层子树内，故顶栏圆钮
 *    采到的只是渐变上端纯色——与 mockup 一致（顶栏区本就是纯色）。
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
 * 必须在记录层子树之外（背景盒的兄弟、Scaffold 的 bottomBar/topBar 槽），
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
 * 背景渐变固定在视口内，不再随内容滚动（背景盒与视口同尺寸）；
 * 不支持 RenderEffect／RuntimeShader 的设备上 blur/lens 自动空操作，
 * 卡片只剩透明底＋边框＋高光（真玻璃不可用时不造假毛玻璃）。
 */
val LocalGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/** 每屏一个共享玻璃背景层（rememberLayerBackdrop 的别名，见上文接线）。 */
@Composable
fun rememberGlassBackdrop(): LayerBackdrop = rememberLayerBackdrop()

/**
 * 把一层画成共享玻璃背景源：挂在只画背景的背景盒上（见上文接线第 2 步）。
 * 只许挂在“只画背景”的元素上，不许挂在含卡片／含任何 drawBackdrop
 * 消费者的子树上（层画自己＝启动闪退，见上文铁律）。
 */
fun Modifier.glassBackdropSource(backdrop: LayerBackdrop): Modifier =
    layerBackdrop(backdrop)

/**
 * 记录层背景柔和色块：3 个低饱和蓝灰色块，只加明暗层次，给透镜东西折射。
 * 上游记录层是整张照片；他没发壁纸之前先用色块顶上。画在记录层背景盒内
 * （纯 Canvas 绘制，不是 drawBackdrop 消费者，不会触发层循环）。
 * 不加 vibrancy（他不加饱和的令）：链首缺 vibrancy，玻璃效果弱于上游。
 */
@Composable
fun PageBackgroundBlobs(modifier: Modifier = Modifier) {
    val dark = LocalImeDarkTheme.current
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val center = if (dark) Color(0xFF5B6673) else Color(0xFF9DB0BE)
        val blobs = listOf(
            Triple(0.16f * w, 0.10f * h, 0.44f * w),
            Triple(0.88f * w, 0.42f * h, 0.38f * w),
            Triple(0.28f * w, 0.88f * h, 0.46f * w),
        )
        for ((cx, cy, r) in blobs) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(center.copy(alpha = 0.32f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                center = Offset(cx, cy),
                radius = r,
            )
        }
    }
}

/** v3 玻璃卡圆角（mockup .glass：24px）。 */
val GlassCardShape = RoundedCornerShape(24.dp)

/** 玻璃 blur：上游卡片值 2dp（原 mockup 24px 过大，玻璃几不可见；4dp 是上游底部 sheet 的值，不是卡片的）。 */
const val GlassBlurRadiusDp = 2f

/** v3 玻璃 lens（旧 FAB 实测值 12/24 直接复用；上游卡片同值，真机效果待验）。 */
const val GlassLensHeightDp = 12f
const val GlassLensAmountDp = 24f

/** 底栏玻璃 blur／lens：上游底部 tab 值 8dp／24／24（卡片值 2dp／12／24 不适用底栏）。 */
const val GlassTabBarBlurDp = 8f
const val GlassTabBarLensHeightDp = 24f
const val GlassTabBarLensAmountDp = 24f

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
    val density = LocalDensity.current
    val blurPx = with(density) { GlassBlurRadiusDp.dp.toPx() }
    val lensHeightPx = with(density) { GlassLensHeightDp.dp.toPx() }
    val lensAmountPx = with(density) { GlassLensAmountDp.dp.toPx() }
    val borderColor = if (dark) GlassBorderDark else GlassBorderLight
    val highlightColor = if (dark) GlassHighlightDark else GlassHighlightLight
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .size(44.dp)
            .then(
                if (backdrop != null) {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            blur(blurPx)
                            lens(lensHeightPx, lensAmountPx)
                        },
                        highlight = {
                            Highlight(style = HighlightStyle.Default(color = highlightColor))
                        },
                        shadow = null,
                    )
                } else {
                    Modifier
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
    val barFontSize = 22.sp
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
     * 组标题 13sp Bold 主色；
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
            // 13sp / Bold / colorPrimary / minHeight 40dp / padding 16-12-16-8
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
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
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
     * 分组卡片（v3 G4：真液态玻璃）：一张卡片装多行，行之间无分隔线、
     * 靠行内纵向留白区分。卡片即“一页中的一组”；卡内横向 16dp、纵向 8dp
     * 留白由卡片统一提供，行自身不再加横向边距。
     *
     * 玻璃做法：底透明、无 tint、无 saturate；1px 中性边框＋顶部高光；
     * blur(24.dp)＋lens；圆角 24dp。背景层取屏共享的
     * [LocalGlassBackdrop]（屏按文件头接线提供，每屏一个），签名不变——
     * 全仓调用点自动变玻璃。无共享层时（如预览／单测／未接线的屏）
     * 退化成 surfaceContainer 纯色卡——是 plain 卡，不是毛玻璃近似。
     * 无 drop shadow（mockup .glass 只有 inset 顶部高光）。
     */
    @Composable
    fun GroupCard(
        modifier: Modifier = Modifier,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        val backdrop = LocalGlassBackdrop.current
        val dark = LocalImeDarkTheme.current
        val density = LocalDensity.current
        val blurPx = with(density) { GlassBlurRadiusDp.dp.toPx() }
        val lensHeightPx = with(density) { GlassLensHeightDp.dp.toPx() }
        val lensAmountPx = with(density) { GlassLensAmountDp.dp.toPx() }
        val borderColor = if (dark) GlassBorderDark else GlassBorderLight
        val highlightColor = if (dark) GlassHighlightDark else GlassHighlightLight
        if (backdrop == null) {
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
            return
        }
        Box(
            modifier = modifier
                .fillMaxWidth()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { GlassCardShape },
                    effects = {
                        blur(blurPx)
                        lens(lensHeightPx, lensAmountPx)
                    },
                    highlight = {
                        Highlight(style = HighlightStyle.Default(color = highlightColor))
                    },
                    shadow = null,
                )
                .border(1.dp, borderColor, GlassCardShape),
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
     * 图标只用于主页组行；组页与详情页行不传图标（标题＋副标题）。
     */
    @Composable
    fun NavRow(
        title: String,
        onClick: () -> Unit,
        icon: ImageVector? = null,
        titleColor: Color = MaterialTheme.colorScheme.onSurface,
        subtitle: String? = null,
        verticalPadding: Dp = 14.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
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
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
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
     * 开关行：标题 16sp＋一行说明（14sp 灰色，有则显示）＋右侧 M3 Switch；
     * 须放在卡片内，横向留白由卡片提供。整行可点即切换（点 Switch 本身亦然，
     * 内层点按优先消费，不会双重切换）；enabled＝false 时整行置灰不可点。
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
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (enabled) {
                        Modifier.clickable(role = Role.Switch) { onCheckedChange(!checked) }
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
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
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
    }

    /**
     * 操作行：标题 16sp、副标题 14sp，纵向 12dp；须放在卡片内。
     */
    @Composable
    fun ActionRow(
        title: String,
        subtitle: String? = null,
        trailing: @Composable () -> Unit,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }

    /**
     * 滑块行（弹窗形态，2026-11-16 定）：行内只显示标题 16sp＋当前值 14sp 灰色＋›，
     * 点行弹 Dialog 调值（当前值大字＋一条滑块，三钮 默认值／取消／确定）。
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
    ) {
        var showDialog by remember { mutableStateOf(false) }
        var dialogDraft by remember { mutableStateOf(value) }
        var dialogOriginal by remember { mutableStateOf(value) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (enabled) {
                        Modifier.clickable {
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
                fontSize = 16.sp,
                lineHeight = 21.sp,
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
