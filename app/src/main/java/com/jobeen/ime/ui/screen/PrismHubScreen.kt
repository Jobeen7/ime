package com.jobeen.ime.ui.screen

import androidx.compose.foundation.clickable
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
            .padding(horizontal = 16.dp),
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
        sections.forEach { section ->
            // 标题为空的 section 不画标题 Text：合卡后三页标题都是 ""，
            // 空 Text 上下各 8dp padding 会在卡片上方留白；标题非空时原样显示。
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
                                modifier = Modifier.size(22.dp),
                            )
                        },
                        onClick = { onOpen(row.key) },
                    )
                    if (index != section.rows.lastIndex) {
                        com.jobeen.ime.ui.theme.prism.PrismHairline(
                            modifier = Modifier.padding(start = 64.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        // 底栏 88dp + 安全区：两行副标题的末行不能被底栏压住。
        Spacer(Modifier.height(150.dp))
    }
}
