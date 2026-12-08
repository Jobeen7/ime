package com.jobeen.ime.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.sp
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
 * 页签页骨架（对齐上游 2.2.0）：页标题居中、一张 26dp 玻璃卡装该页所有行，
 * 行间 0.5dp 发丝线，分组标题 13sp 次级灰。
 */
@Composable
fun PrismHubScreen(
    title: String,
    sections: List<HubSection>,
    onOpen: (String) -> Unit,
    headerAction: (@Composable () -> Unit)? = null,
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
            Spacer(Modifier.width(44.dp))
            Text(
                text = title,
                style = prismType.title2.copy(fontSize = 17.sp),
                fontWeight = FontWeight.SemiBold,
                color = colors.label,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.width(44.dp),
                contentAlignment = androidx.compose.ui.Alignment.CenterEnd,
            ) {
                if (headerAction != null) {
                    // 基准（iOS 上游录屏）右侧是一个「圆形描边按钮」包住三点，
                    // 不是裸图标；这里给槽位套 34dp 圆环，底色仍是玻璃透出。
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.label.copy(alpha = 0.18f), CircleShape),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) {
                        headerAction()
                    }
                }
            }
        }
        sections.forEach { section ->
            // 标题为空的 section 不画标题 Text：合卡后三页标题都是 ""，
            // 空 Text 上下各 8dp padding 会在卡片上方留白；标题非空时原样显示。
            if (section.title.isNotEmpty()) {
                Text(
                    text = section.title,
                    style = prismType.subheadline.copy(fontSize = 13.sp),
                    color = colors.secondaryLabel,
                    modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
                )
            }
            PrismCard {
                section.rows.forEachIndexed { index, row ->
                    PrismRow(
                        title = row.title,
                        subtitle = row.subtitle,
                        leading = {
                            Icon(
                                imageVector = row.icon,
                                contentDescription = null,
                                tint = colors.secondaryLabel,
                                modifier = Modifier.size(24.dp),
                            )
                        },
                        onClick = { onOpen(row.key) },
                    )
                    if (index != section.rows.lastIndex) {
                        com.jobeen.ime.ui.theme.prism.PrismHairline(
                            modifier = Modifier.padding(start = 48.dp),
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
