package com.jobeen.ime.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jobeen.ime.ui.theme.prism.PrismCard
import com.jobeen.ime.ui.theme.prism.PrismRow
import com.jobeen.ime.ui.theme.prism.prismColors
import com.jobeen.ime.ui.theme.prism.prismType

/** 一个页签页里的一行：标题、副标题、线性图标、目标页键。 */
data class HubRow(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

/** 一个页签页里的一组：组标题 + 行。 */
data class HubSection(val title: String, val rows: List<HubRow>)

/**
 * 页签页骨架（对齐上游 2.2.0）：页标题居中、玻璃卡（圆角 22dp）装该页所有行，
 * 行间 0.5dp 发丝线，分组标题 13sp 次级灰。
 */
@Composable
fun PrismHubScreen(
    title: String,
    sections: List<HubSection>,
    onOpen: (String) -> Unit,
    headerAction: (@Composable () -> Unit)? = null,
    /** 非 null 时顶栏左侧画返回钮（二级页用）；页签页不传、保持占位。 */
    onBack: (() -> Unit)? = null,
    /**
     * 点内容区空白时的回调（非 null 才挂点按）。设置页用它收起 FAB 扇出：
     * 上游 MainScreen 是给内容 Column 挂无涟漪 clickable（W14-1），这里同一手法。
     * 只挂在无子项消费的位置，设置行点按、列表拖动滚动都不受影响。
     */
    onContentTap: (() -> Unit)? = null,
    /** 行首图标尺寸：一级页 24dp，设置二级页 22dp。 */
    iconSize: Dp = 24.dp,
    /**
     * 分隔线距卡片左缘：一级页 72dp，设置二级页 64dp。
     * 参照版 GroupCard 先给卡内 24dp 横向留白，线 inset 再叠 48dp（一级）
     * 或 40dp（设置二级），实物位置即 24+48=72 / 24+40=64；
     * 本页卡片不给横向留白、行自带 24dp，故直接取实物位置。
     */
    dividerInset: Dp = 72.dp,
    /**
     * 无标题卡间 Spacer：设置两卡 12dp（另加列 spacedBy 4dp）。
     * 带标题组卡不用它：组外 top 16dp 即组上距（首卡亦然），
     * 卡内尾 Spacer 8dp，组间合计 spacedBy 4＋16。
     */
    sectionGap: Dp = 16.dp,
) {
    val colors = prismColors
    val contentTapSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .then(
                if (onContentTap != null) {
                    Modifier.clickable(
                        interactionSource = contentTapSource,
                        indication = null,
                        onClick = onContentTap,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 16.dp)
            // 底部 reserve 104dp：滚到底末行露在底栏之上。
            .padding(bottom = 104.dp),
    ) {
        // 顶栏与 CenterAlignedTopAppBar 对齐（关于页是参照）：
        // 上方吃 statusBars inset，标题行高 64dp（与顶栏内容区同高），
        // 标题／⋯ 中心落在 inset + 32dp。之前这里是固定 Spacer(12dp)、
        // 行高随内容（58dp），不吃 inset，标题／⋯ 比关于页高约 15dp。
        Spacer(
            Modifier.height(
                WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
            ),
        )
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().height(64.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            // iOS 上游录屏（2026-12-05 基准）页签页顶栏是「居中小标题 17sp 半粗
            // + 右侧圆形 ⋯」，不是安卓式左对齐大标题；左右等宽占位保证标题真正居中。
            // 占位 48dp＝顶栏钮可点区（PrismIconButton 外 48dp），标题才真正居中。
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.width(48.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                if (onBack != null) {
                    com.jobeen.ime.ui.theme.prism.PrismBackButton(
                        contentDescription = "返回",
                        onClick = onBack,
                    )
                }
            }
            Text(
                text = title,
                style = prismType.title2.copy(fontSize = prismType.headline.fontSize),
                fontWeight = FontWeight.SemiBold,
                color = colors.label,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.width(48.dp),
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                // 2026-12-10 顶栏统一：PrismIconButton 本身已是 38dp 玻璃真圆，
                // 不再另套 34dp 圆环——圆环比钮小、藏在钮后，且 34dp 盒把按钮
                // max 压到 34 才量出真圆，正是主页与子页大小不一的根子。
                headerAction?.invoke()
            }
        }
        // 内容列：spacedBy 4dp＋顶 Spacer 4dp（顶栏下合计 8dp）；
        // spacedBy 只挂内容列，不推顶栏（与关于页顶栏中心对齐）。
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Spacer(Modifier.height(4.dp))
        sections.forEachIndexed { sectionIndex, section ->
            // 带标题组卡照 SettingsGroup 形态：组外 top 16dp（含首卡组
            // 上距）、标题行卡内 top 12 bottom 16、行后尾 Spacer 8dp。
            // 标题为空的 section 不画标题 Text、不加组上距与尾距。
            val titled = section.title.isNotEmpty()
            Column(
                modifier = if (titled) Modifier.padding(top = 16.dp) else Modifier,
            ) {
            PrismCard {
                // 组标题在卡内顶部（17sp 半粗），与行标题左对齐（24dp）。
                if (section.title.isNotEmpty()) {
                    Text(
                        text = section.title,
                        style = prismType.headline,
                        color = colors.label,
                        modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
                    )
                }
                section.rows.forEachIndexed { index, row ->
                    PrismRow(
                        title = row.title,
                        subtitle = row.subtitle,
                        leading = {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = null,
                                tint = colors.secondaryLabel,
                                modifier = Modifier.size(iconSize),
                            )
                        },
                        onClick = { onOpen(row.key) },
                    )
                    if (index != section.rows.lastIndex) {
                        com.jobeen.ime.ui.theme.prism.PrismHairline(
                            modifier = Modifier.padding(start = dividerInset),
                        )
                    }
                }
                if (titled) {
                    Spacer(Modifier.height(8.dp))
                }
            }
            }
            // 下一组带标题时其组外 top 16dp 已是组间距，不再叠 Spacer。
            if (sectionIndex != sections.lastIndex &&
                sections[sectionIndex + 1].title.isEmpty()
            ) {
                Spacer(Modifier.height(sectionGap))
            }
        }
        }
    }
}
