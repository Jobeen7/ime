package com.jobeen.ime.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jobeen.ime.R
import com.jobeen.ime.data.manager.CandidateFillMode
import com.jobeen.ime.data.manager.CandidateManager
import com.jobeen.ime.ui.screen.ScreenComponent.ActionRow
import com.jobeen.ime.ui.screen.ScreenComponent.GroupCard
import com.jobeen.ime.ui.screen.ScreenComponent.SingleChoiceDialog
import com.jobeen.ime.ui.screen.ScreenComponent.SliderRow
import com.jobeen.ime.ui.screen.ScreenComponent.SwitchRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CandidateSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var predictionEnabled by remember {
        mutableStateOf(CandidateManager.isPredictionEnabled(context))
    }
    var rerankEnabled by remember {
        mutableStateOf(CandidateManager.isRerankEnabled(context))
    }
    var emailSuffixEnabled by remember {
        mutableStateOf(CandidateManager.isEmailSuffixEnabled(context))
    }
    var rareCharactersEnabled by remember {
        mutableStateOf(CandidateManager.isRareCharactersEnabled(context))
    }
    var showIndex by remember {
        mutableStateOf(CandidateManager.isShowIndex(context))
    }
    var showComment by remember {
        mutableStateOf(CandidateManager.isShowComment(context))
    }
    var inlineInputModeEnabled by remember {
        mutableStateOf(CandidateManager.isInlineInputModeEnabled(context))
    }
    var borderEnabled by remember {
        mutableStateOf(CandidateManager.isBorderEnabled(context))
    }
    var lineLimitEnabled by remember {
        mutableStateOf(CandidateManager.isLineLimitEnabled(context))
    }
    var maxLines by remember {
        mutableFloatStateOf(CandidateManager.getMaxLines(context).toFloat())
    }
    var spacing by remember {
        mutableFloatStateOf(
            CandidateManager.getCandidateSpacingDp(context)
                ?: CandidateManager.CANDIDATE_SPACING_DEFAULT_DP,
        )
    }
    var candidateScale by remember {
        mutableFloatStateOf(CandidateManager.getCandidateScale(context))
    }
    var autoShrinkEnabled by remember {
        mutableStateOf(CandidateManager.isAutoShrinkEnabled(context))
    }
    var fullDisplayEnabled by remember {
        mutableStateOf(CandidateManager.isFullDisplayEnabled(context))
    }
    var inlineSuggestionEnabled by remember {
        mutableStateOf(CandidateManager.isInlineSuggestionEnabled(context))
    }
    var swipePagingEnabled by remember {
        mutableStateOf(CandidateManager.isSwipePagingEnabled(context))
    }
    var manualPagingButtonEnabled by remember {
        mutableStateOf(CandidateManager.isManualPagingButtonEnabled(context))
    }
    var fillMode by remember {
        mutableStateOf(CandidateManager.getFillMode(context))
    }
    var showFillModeDialog by remember { mutableStateOf(false) }

    SettingsPageScaffold(
        title = stringResource(R.string.prediction_candidates),
        onBack = onBack,
    ) {

        // 候选页 v5（屏 21）：一页滚动 3 组——候选（8 开关）＋行数与间距
        // （开关＋3 滑杆）＋翻页与填充（6 行）。只重排分组与顺序，开关／
        // 滑杆／偏好键／行为一字不动。组标题用 strings.xml 现成串；组副标题
        // 按设计图一律不写（行副标题按 8110443e 已删 7 条、其余不动）。
        GroupHead(
            icon = FeatherIcons.message,
            title = stringResource(R.string.candidate_group),
        )
        GroupCard {
            SwitchRow(
                title = stringResource(R.string.model_prediction_enable),
                subtitle = stringResource(R.string.ui_candidate_prediction_desc),
                checked = predictionEnabled,
                onCheckedChange = {
                    predictionEnabled = it
                    CandidateManager.setPredictionEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.model_rerank_enable),
                subtitle = stringResource(R.string.ui_candidate_rerank_desc),
                checked = rerankEnabled,
                onCheckedChange = {
                    rerankEnabled = it
                    CandidateManager.setRerankEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.email_suffix_enable),
                checked = emailSuffixEnabled,
                onCheckedChange = {
                    emailSuffixEnabled = it
                    CandidateManager.setEmailSuffixEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.rare_characters_enable),
                checked = rareCharactersEnabled,
                onCheckedChange = {
                    rareCharactersEnabled = it
                    CandidateManager.setRareCharactersEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_show_index),
                subtitle = stringResource(R.string.ui_candidate_show_index_desc),
                checked = showIndex,
                onCheckedChange = {
                    showIndex = it
                    CandidateManager.setShowIndex(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_show_comment),
                subtitle = stringResource(R.string.ui_candidate_show_comment_desc),
                checked = showComment,
                onCheckedChange = {
                    showComment = it
                    CandidateManager.setShowComment(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_inline_input_mode),
                checked = inlineInputModeEnabled,
                onCheckedChange = {
                    inlineInputModeEnabled = it
                    CandidateManager.setInlineInputModeEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_border),
                subtitle = stringResource(R.string.ui_candidate_border_desc),
                checked = borderEnabled,
                onCheckedChange = {
                    borderEnabled = it
                    CandidateManager.setBorderEnabled(context, it)
                },
                showDivider = false,
            )
        }
        Spacer(Modifier.height(20.dp))

        GroupHead(
            icon = FeatherIcons.menu,
            title = stringResource(R.string.ui_candidate_group_lines),
        )
        GroupCard {
            SwitchRow(
                title = stringResource(R.string.candidate_line_limit),
                checked = lineLimitEnabled,
                onCheckedChange = {
                    lineLimitEnabled = it
                    CandidateManager.setLineLimitEnabled(context, it)
                },
            )
            SliderRow(
                title = stringResource(R.string.candidate_max_lines),
                value = maxLines,
                defaultValue = 5f,
                valueLabel = stringResource(R.string.candidate_max_lines_value, maxLines.toInt()),
                range = 1f..10f,
                enabled = lineLimitEnabled,
                onValueChange = {
                    maxLines = it
                    CandidateManager.setMaxLines(context, it.toInt())
                },
            )
            SliderRow(
                title = stringResource(R.string.candidate_spacing),
                value = spacing,
                defaultValue = 8f,
                valueLabel = "${spacing.toInt()} dp",
                range = CandidateManager.CANDIDATE_SPACING_MIN_DP..
                    CandidateManager.CANDIDATE_SPACING_MAX_DP,
                onValueChange = {
                    spacing = it
                    CandidateManager.setCandidateSpacingDp(context, it)
                },
                steps = 23,
            )
            SliderRow(
                title = stringResource(R.string.candidate_scale),
                value = candidateScale,
                defaultValue = 1.0f,
                valueLabel = "${(candidateScale * 100).toInt()}%",
                range = CandidateManager.CANDIDATE_SCALE_MIN..
                    CandidateManager.CANDIDATE_SCALE_MAX,
                onValueChange = {
                    candidateScale = it
                    CandidateManager.setCandidateScale(context, it)
                },
                steps = 13,
                showDivider = false,
            )
        }
        Spacer(Modifier.height(20.dp))

        GroupHead(
            icon = FeatherIcons.book,
            title = stringResource(R.string.ui_candidate_group_paging_fill),
        )
        GroupCard {
            SwitchRow(
                title = stringResource(R.string.candidate_swipe_paging),
                checked = swipePagingEnabled,
                onCheckedChange = {
                    swipePagingEnabled = it
                    CandidateManager.setSwipePagingEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_manual_paging_button),
                subtitle = stringResource(R.string.ui_candidate_manual_paging_desc),
                checked = manualPagingButtonEnabled,
                onCheckedChange = {
                    manualPagingButtonEnabled = it
                    CandidateManager.setManualPagingButtonEnabled(context, it)
                },
            )
            // S7：候选栏填充三档（横条药丸拉伸方式），整行点按弹三选。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showFillModeDialog = true },
            ) {
                ActionRow(
                    title = stringResource(R.string.candidate_fill_mode),
                    subtitle = stringResource(fillModeDescRes(fillMode)),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(fillModeLabelRes(fillMode)),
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
                    },
                )
            }
            SwitchRow(
                title = stringResource(R.string.candidate_auto_shrink),
                checked = autoShrinkEnabled,
                onCheckedChange = {
                    autoShrinkEnabled = it
                    CandidateManager.setAutoShrinkEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_full_display),
                checked = fullDisplayEnabled,
                onCheckedChange = {
                    fullDisplayEnabled = it
                    CandidateManager.setFullDisplayEnabled(context, it)
                },
            )
            SwitchRow(
                title = stringResource(R.string.candidate_inline_suggestion),
                subtitle = stringResource(R.string.candidate_inline_suggestion_note),
                checked = inlineSuggestionEnabled,
                onCheckedChange = {
                    inlineSuggestionEnabled = it
                    CandidateManager.setInlineSuggestionEnabled(context, it)
                },
                showDivider = false,
            )
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showFillModeDialog) {
        val fillModes = listOf(
            CandidateFillMode.NEVER,
            CandidateFillMode.AUTO,
            CandidateFillMode.ALWAYS,
        )
        SingleChoiceDialog(
            title = stringResource(R.string.candidate_fill_mode),
            options = fillModes.map {
                stringResource(fillModeLabelRes(it)) + "\n" +
                    stringResource(fillModeDescRes(it))
            },
            selectedIndex = fillModes.indexOf(fillMode),
            onSelect = { index ->
                fillMode = fillModes[index]
                CandidateManager.setFillMode(context, fillModes[index])
                showFillModeDialog = false
            },
            onDismiss = { showFillModeDialog = false },
        )
    }
}


private fun fillModeLabelRes(mode: CandidateFillMode): Int = when (mode) {
    CandidateFillMode.NEVER -> R.string.candidate_fill_never
    CandidateFillMode.AUTO -> R.string.candidate_fill_auto
    CandidateFillMode.ALWAYS -> R.string.candidate_fill_always
}

private fun fillModeDescRes(mode: CandidateFillMode): Int = when (mode) {
    CandidateFillMode.NEVER -> R.string.candidate_fill_never_desc
    CandidateFillMode.AUTO -> R.string.candidate_fill_auto_desc
    CandidateFillMode.ALWAYS -> R.string.candidate_fill_always_desc
}
