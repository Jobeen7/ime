// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.jobeen.ime.R
import com.jobeen.ime.ui.theme.GlassSurface
import com.jobeen.ime.ui.theme.LocalImeDarkTheme
import com.jobeen.ime.ui.theme.LocalLiquidGlassMode
import com.jobeen.ime.ui.theme.glassChainFor
import com.jobeen.ime.ui.theme.glassVeilFor
import com.jobeen.ime.ui.theme.PageGradientBottomDark
import com.jobeen.ime.ui.theme.PageGradientBottomLight
import com.jobeen.ime.ui.theme.PageGradientTopDark
import com.jobeen.ime.ui.theme.PageGradientTopLight
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight

/**
 * v3 子页顶栏（mockup topbar_sub）：左 44dp 玻璃圆钮（‹ 返回）＋
 * 居中标题（22sp）＋右 44dp 槽位。左右各 44dp，标题严格居中。
 * 右槽位：actions 为空（默认）时是 44dp 占位；传入内容时请用
 * [GlassCircleButton] 包一层（如输入方案页的 ⋮ 菜单钮），右槽位
 * 即一个玻璃圆钮。
 */
@Composable
private fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    // 吃状态栏内边距：玻璃返回钮与标题让开状态栏时钟与前置摄像头。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassCircleButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
        }
        Text(
            text = title,
            // 标题裸 Text 默认落黑色，深色底上黑压黑；显式给 onSurface。
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = ScreenComponent.barFontSize,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Row(
            modifier = Modifier.size(44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            actions()
        }
    }
}

/**
 * 通用设置页脚手架：所有设置页共用同一结构，不再各写 Scaffold。
 * 顶栏＝玻璃圆钮返回＋居中标题＋可选操作；内容＝纵向滚动列，左右 16dp 页边距。
 *
 * v3 玻璃接线（见 ScreenComponent.kt 文件头）：每屏一个共享背景层，
 * 根部页底渐变挂 .glassBackdropSource 只录渐变，内容列在渐变之上、
 * 不在记录层子树里；LocalGlassBackdrop 包住整屏（含 topBar），
 * 卡片从 Local 里取层变玻璃。记录层绝不能含玻璃消费者
 * （2026-12-04 启动闪退：层录整列＋卡片采同一层＝层画自己，
 * RenderNode prepareTree 无限递归，栈溢出）。
 * MainScreen 同款接线。
 */
@Composable
fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberScrollState()
    val glassBackdrop = rememberGlassBackdrop()
    // 内容层（背景＋滚动列，供 sheet 采样）：挂在最外层 Box 上，层内是
    // 渐变盒＋内容列——教程 Glass Bottom Bar 步骤 2（backdrop 既有底色、
    // 也有内容）。层内卡片只消费渐变层、不消费内容层；内容层的消费者
    // 只有 sheet（在别的窗口），不在层内，故不自引用（见 ScreenComponent.kt
    // LocalGlassContentBackdrop 注释）。MainScreen 的底栏同机制另建一层。
    val contentBackdrop = rememberGlassBackdrop()
    // 深浅取应用自身主题（LocalImeDarkTheme：外观设置跟随系统／亮色／暗色），
    // 不用 isSystemInDarkTheme()——用户显式选亮／暗时系统值是错的；
    // 与 GroupCard／GlassCircleButton 同一判断（ScreenComponent.kt）。
    val dark = LocalImeDarkTheme.current
    CompositionLocalProvider(
        LocalGlassBackdrop provides glassBackdrop,
        LocalGlassContentBackdrop provides contentBackdrop,
    ) {
        Scaffold(
            topBar = {
                SettingsTopBar(title = title, onBack = onBack, actions = actions)
            },
            // 顶栏与页面都不另设底色：根部渐变透出，不断档。
            containerColor = Color.Transparent,
        ) { padding ->
            // 内容盒全屏：根部页底扁平（深 #000000、浅 #FCF8F9）
            // 挂 .glassBackdropSource 作记录层；
            // 替代整张照片壁纸——照片在深浅两档共用，深色白字压在浅色照片
            // 上看不清，卡片只 2dp 模糊、无 tint，照片原样透出读成白板。
            // 内容列自带 Scaffold 内边距，不顶到顶栏之下。
            // 内容层挂在内容盒上：录渐变＋滚动列，供 sheet 采样（见上）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(contentBackdrop),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    if (dark) PageGradientTopDark else PageGradientTopLight,
                                    if (dark) PageGradientBottomDark else PageGradientBottomLight,
                                ),
                            ),
                        )
                        .glassBackdropSource(glassBackdrop),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * 懒列设置页脚手架：与通用脚手架同一顶栏与页边距，但内容自身滚动
 * （LazyColumn 等懒列不能嵌进纵向滚动列）。搜索定位不适用此类页
 * （仅页级结果，无行级定位），故不提供注册表与定位逻辑。
 * 玻璃接线与 [SettingsPageScaffold] 同款（根部渐变只录渐变，
 * 内容在渐变之上、不在记录层子树里）。
 */
@Composable
fun SettingsPageLazyScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val glassBackdrop = rememberGlassBackdrop()
    // 内容层同通用脚手架：背景＋懒列，供 sheet 采样（见上）。
    val contentBackdrop = rememberGlassBackdrop()
    // 深浅判断同 [SettingsPageScaffold]：应用自身主题 LocalImeDarkTheme。
    val dark = LocalImeDarkTheme.current
    CompositionLocalProvider(
        LocalGlassBackdrop provides glassBackdrop,
        LocalGlassContentBackdrop provides contentBackdrop,
    ) {
        Scaffold(
            topBar = {
                SettingsTopBar(title = title, onBack = onBack, actions = actions)
            },
            containerColor = Color.Transparent,
        ) { padding ->
            // 内容盒全屏：根部页底竖向渐变（同通用脚手架）挂
            // .glassBackdropSource 作记录层；内容自带 Scaffold 内边距。
            // 内容层挂在内容盒上（同通用脚手架）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(contentBackdrop),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    if (dark) PageGradientTopDark else PageGradientTopLight,
                                    if (dark) PageGradientBottomDark else PageGradientBottomLight,
                                ),
                            ),
                        )
                        .glassBackdropSource(glassBackdrop),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 16.dp),
                    content = { content() },
                )
            }
        }
    }
}

/**
 * 对话框操作字：默认主题强调色；传 color 可覆盖（如错误色用于破坏性确认）。 */
data class SettingsDialogAction(
    val text: String,
    val onClick: () -> Unit,
    val color: Color? = null,
    val enabled: Boolean = true,
)

/**
 * 通用设置对话框：对话框＋子卡分段＋操作字（参考对话框结构，颜色用 Jime 主题）。
 * 对话框底＝玻璃（上游 DialogContent 原值）圆角 28dp；分段子卡＝ surface 圆角 20dp；
 * 操作字默认主题强调色；3 个及以上操作字左右铺开，2 个及以下靠右。
 * scrollable 为 false 时内容自身滚动（如单选列表自带滚动），默认整框滚动。
 *
 * 内边距分层（对齐 MaterialAlertDialogBuilder）：标题／说明 24dp；
 * 正文由 bodyPadding 决定——外观编辑器按
 * 内边距（左右 12dp，上 4dp，下 12dp）传 12dp，
 * 其余对话框保持 24dp；操作字外层 12dp，叠加 TextButton 自带 12dp 后文字对齐 24dp。
 * containerColor 缺省＝卡面公式面纱（深 #19191C、浅 #F0EDEE，见
 * ThemeColor.kt 的 cardVeil）；框内分区卡 surface，恢复色阶区分。
 * 调用方可显式覆盖（传值时作面纱色）。
 * 液态玻璃档：none 走实色面（surfaceContainerHigh）；standard／ultra
 * 按 [glassChainFor]（ultra＝alert：blur 16＋饱和 1.75／2.0、
 * 对比深 0.47，面纱取 menu tint）。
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
    // 玻璃链：Dialog 是独立窗口（androidx.compose.ui.window.Dialog，
    // compose-ui 1.11.4 字节码核实：DialogWrapper 只 setGravity(CENTER)，
    // 不 setLayout(MATCH_PARENT)——窗口是居中 wrap-content），跨窗口采活动页
    // 背景层会错位（localPositionOf 跨窗口抛错，positionInWindow 兜底混
    // 两个窗口的原点，采样区按对话框窗口在屏上的偏移平移数百 px），故不用
    // 活动层；改用 rememberCanvasBackdrop 按坐标无关方式重画页底
    // （API Backdrops 页：canvas backdrop 画自定义内容、不依赖坐标）。
    // 近似值（见 delivery-gate 已知差距）：画的是整段页底、不是对话框
    // 背后那片页面的精确切片；面纱会压住差异。
    // 链参数按档取（见 glassChainFor）：standard blur 16dp 浅／8dp 深 →
    // lens(24, 48, depthEffect = true)，高光 Highlight.Plain；面纱
    // 按卡面公式（深 #19191C、浅名义 #F0EDEE——浅色链 brightness +0.2
    // 把采样底先提到白，实际框面约 #F3F4F4，见交回报告）；
    // ultra blur 16＋饱和 1.75／2.0、对比深 0.47，面纱取 menu tint。
    // 形状沿用 extraLarge（28dp，lens 高度 24 ≤ 28，见 API 效果页），
    // 不用上游的 48dp——对话框几何是 Jime 既有的，不改。
    // 框内分区卡仍是 surface 实色（同上游：玻璃容器内是实色内容）。
    // none 档不画玻璃，实色面取 surfaceContainerHigh。
    val dark = LocalImeDarkTheme.current
    val mode = LocalLiquidGlassMode.current
    val density = LocalDensity.current
    val chain = glassChainFor(mode, GlassSurface.DIALOG, dark)
    val veil = containerColor ?: glassVeilFor(
        mode, GlassSurface.DIALOG,
        MaterialTheme.colorScheme.background,
        MaterialTheme.colorScheme.surfaceContainer, dark,
    )
    val dialogBackdrop = rememberCanvasBackdrop {
        drawRect(
            Brush.verticalGradient(
                listOf(
                    if (dark) PageGradientTopDark else PageGradientTopLight,
                    if (dark) PageGradientBottomDark else PageGradientBottomLight,
                ),
            ),
        )
    }
    val dialogShape = MaterialTheme.shapes.extraLarge
    Dialog(onDismissRequest = onDismissRequest) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (chain != null) {
                        val dialogBlurPx = with(density) { chain.blurDp.dp.toPx() }
                        val dialogLensHeightPx = with(density) { chain.lensHeightDp.dp.toPx() }
                        val dialogLensAmountPx = with(density) { chain.lensAmountDp.dp.toPx() }
                        Modifier.drawBackdrop(
                            backdrop = dialogBackdrop,
                            shape = { dialogShape },
                            effects = {
                                applyGlassChain(
                                    chain, dialogBlurPx, dialogLensHeightPx, dialogLensAmountPx,
                                )
                            },
                            highlight = { Highlight.Plain },
                            onDrawSurface = { drawRect(veil) },
                        )
                    } else {
                        Modifier.background(
                            containerColor ?: MaterialTheme.colorScheme.surfaceContainerHigh,
                            dialogShape,
                        )
                    },
                )
                .clip(dialogShape),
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
                    Card(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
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
                    actions.forEach { action ->
                        TextButton(onClick = action.onClick, enabled = action.enabled) {
                            Text(
                                text = action.text,
                                color = action.color
                                    ?: MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 二选确认对话框：标题＋说明文字＋取消／确认操作字（确认可传错误色）。 */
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
) {
    val actions = buildList {
        if (dismissText != null) {
            add(SettingsDialogAction(dismissText, onDismiss ?: onDismissRequest))
        }
        add(SettingsDialogAction(confirmText, onConfirm, confirmColor))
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
