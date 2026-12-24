package com.jobeen.ime.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 全局字体阶梯——与 AppTextStyle 阶梯同构（见 `prism/PrismTokens.kt`
 * 的 PrismType.Default，数值逐项对过：display 40/44 Bold、largeTitle 34/41
 * Bold、title1 28/34 Bold、pageTitle 24/30 SemiBold、title2 22/28 Bold、
 * title3 20/25 Normal、headline 17/22 SemiBold、body 17/22 Normal、
 * subheadline 15/20、footnote 13/18 Normal、caption2 11/13 Bold）。
 *
 * M3 默认阶梯（bodyLarge 16/24、bodyMedium 14/20、bodySmall 12/16、
 * letterSpacing 0.25~0.5sp）小一号、字距也松一档，故整表按
 * PrismType 重排，15 槽全给，不留 M3 默认槽。字距统一 0sp：
 * prism 令牌全部 letterSpacing = 0，中英混排也不额外撑开。
 *
 * 映射关系（M3 槽位 → PrismType 阶梯）：
 * - displayLarge  32/40 → display     40/44 Bold
 * - displayMedium 28/36 → largeTitle  34/41 Bold
 * - displaySmall       → title1       28/34 Bold
 * - headlineLarge 24/32 → pageTitle   24/30 SemiBold
 * - headlineMedium 20/28 → title2     22/28 Bold
 * - headlineSmall       → title3      20/25 Normal
 * - titleLarge    18/24 → title2      22/28 Bold
 * - titleMedium   16/22 → headline    17/22 SemiBold
 * - titleSmall    14/20 → subheadline 15/20 SemiBold
 * - bodyLarge     16/24 → body        17/22 Normal
 * - bodyMedium    14/20 → subheadline 15/20 Normal
 * - bodySmall     12/16 → footnote    13/18 Normal
 * - labelLarge    14/20 → subheadline 15/20 SemiBold
 * - labelMedium   12/16 → footnote    13/18 Medium
 * - labelSmall    10/14 → caption2    11/13 Bold
 */
private fun t(size: Int, leading: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = leading.sp,
    letterSpacing = 0.sp,
)

val Typography = Typography(
    displayLarge = t(40, 44, FontWeight.Bold),
    displayMedium = t(34, 41, FontWeight.Bold),
    displaySmall = t(28, 34, FontWeight.Bold),

    headlineLarge = t(24, 30, FontWeight.SemiBold),
    headlineMedium = t(22, 28, FontWeight.Bold),
    headlineSmall = t(20, 25, FontWeight.Normal),

    titleLarge = t(22, 28, FontWeight.Bold),
    titleMedium = t(17, 22, FontWeight.SemiBold),
    titleSmall = t(15, 20, FontWeight.SemiBold),

    bodyLarge = t(17, 22, FontWeight.Normal),
    bodyMedium = t(15, 20, FontWeight.Normal),
    bodySmall = t(13, 18, FontWeight.Normal),

    labelLarge = t(15, 20, FontWeight.SemiBold),
    labelMedium = t(13, 18, FontWeight.Medium),
    labelSmall = t(11, 13, FontWeight.Bold),
)
