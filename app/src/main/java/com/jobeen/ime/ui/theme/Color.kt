package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 设置页配色（对端配色定稿，深浅两档）：
 * 深：底 #000000（纯黑扁平）、卡 #19191C、强调 #2F83FF、主字 #F5F6FF、
 * 次字 #C1C6D7、描边 #8B90A0／#46464A；
 * 浅：底 #FCF8F9、卡 #F0EDEE、强调 #007AFF、主字 #181C23、次字 #414755。
 * 页底不再是纵向渐变：PageGradientTop／Bottom 深浅两档各取同一值，
 * 原有 verticalGradient 调用原样保留、渲染即扁平底（改动最小化）。
 * 强调色深色值不是写死数：深色 primary 取 _accent 算法（见 ThemeColor.kt）
 * 对默认种子 #007AFF 的输出（tone +3 夹 [50, 75]），与定稿 #2F83FF
 * 一致由单测钉住；primaryContainer 同算法推导。
 * 开关／胶囊／选中 tab 蓝即强调色（控件色，不是玻璃 tint）。
 * FAB 仍是定值 FabBlue #54A0B8（见 MainScreen.kt:752、913），不读 Primary。
 */
private val DefaultAccentDark = ThemeAccent.accent(ThemeAccent.DEFAULT_SEED_ARGB, true)
private val DefaultContainerLight =
    ThemeAccent.container(ThemeAccent.DEFAULT_SEED_ARGB, false)
private val DefaultContainerDark =
    ThemeAccent.container(ThemeAccent.DEFAULT_SEED_ARGB, true)

val PrimaryLight = Color(0xFF007AFF)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = DefaultContainerLight.first
val OnPrimaryContainerLight = DefaultContainerLight.second
val SecondaryLight = Color(0xFF414755)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFE2E4E7)
val OnSecondaryContainerLight = Color(0xFF181C23)
val TertiaryLight = Color(0xFF414755)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFE8EAED)
val OnTertiaryContainerLight = Color(0xFF181C23)
val ErrorLight = Color(0xFFBA1A1A)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)
/** 浅底（#FCF8F9）；同时是 colorScheme.background。 */
val BackgroundLight = Color(0xFFFCF8F9)
val OnBackgroundLight = Color(0xFF181C23)
val SurfaceLight = Color(0xFFF0EDEE)
val OnSurfaceLight = Color(0xFF181C23)
val SurfaceContainerLight = Color(0xFFF0EDEE)
val SurfaceVariantLight = Color(0xFFE2E4E7)
val OnSurfaceVariantLight = Color(0xFF414755)
val OutlineLight = Color(0xFFB9BFC7)
val OutlineVariantLight = Color(0xFFD2D4D7)
val PrimaryDark = DefaultAccentDark.primary
val OnPrimaryDark = DefaultAccentDark.onPrimary
val PrimaryContainerDark = DefaultContainerDark.first
val OnPrimaryContainerDark = DefaultContainerDark.second
val SecondaryDark = Color(0xFFC1C6D7)
val OnSecondaryDark = Color(0xFF17191D)
val SecondaryContainerDark = Color(0xFF3A3D42)
val OnSecondaryContainerDark = Color(0xFFF5F6FF)
val TertiaryDark = Color(0xFFC1C6D7)
val OnTertiaryDark = Color(0xFF17191D)
val TertiaryContainerDark = Color(0xFF34373C)
val OnTertiaryContainerDark = Color(0xFFF5F6FF)
val ErrorDark = Color(0xFFFFB4AB)
val OnErrorDark = Color(0xFF690005)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)
/** 深底（#000000 纯黑）；同时是 colorScheme.background。 */
val BackgroundDark = Color(0xFF000000)
val OnBackgroundDark = Color(0xFFF5F6FF)
val SurfaceDark = Color(0xFF19191C)
val OnSurfaceDark = Color(0xFFF5F6FF)
val SurfaceContainerDark = Color(0xFF19191C)
val SurfaceVariantDark = Color(0xFF34373C)
val OnSurfaceVariantDark = Color(0xFFC1C6D7)
val OutlineDark = Color(0xFF8B90A0)
val OutlineVariantDark = Color(0xFF46464A)

val SurfaceContainerLowestLight = Color(0xFFFCF8F9)
val SurfaceContainerLowLight = Color(0xFFF0EDEE)
val SurfaceContainerHighLight = Color(0xFFE2E4E7)
val SurfaceContainerHighestLight = Color(0xFFD2D4D7)
val SurfaceContainerLowestDark = Color(0xFF000000)
val SurfaceContainerLowDark = Color(0xFF19191C)
val SurfaceContainerHighDark = Color(0xFF2E3136)
val SurfaceContainerHighestDark = Color(0xFF34373C)

/** 页底（扁平：上下同值，深 #000000、浅 #FCF8F9）。 */
val PageGradientTopDark = Color(0xFF000000)
val PageGradientBottomDark = Color(0xFF000000)
val PageGradientTopLight = Color(0xFFFCF8F9)
val PageGradientBottomLight = Color(0xFFFCF8F9)

/**
 * 无色玻璃边框（v3 定，取自 build-v3.py 的 --cardbd）：
 * 边框 1px：深 rgba(255,255,255,.30)、浅 rgba(0,0,0,.25)。
 * 边框 alpha 由 .22/.14 提高：1dp 边框画在液态玻璃高光之下，
 * 高光是 Plus 混色的白光描边，会把边框冲淡——浅色下边框几乎看不见，
 * 真机上底栏与卡片边缘缺失；提高后边框在高光弱处仍可读，
 * 高光强处仍由高光本身勾边。
 * 顶部高光不再自定义颜色：highlight 用 drawBackdrop 默认（Highlight.Default）。
 */
val GlassBorderDark = Color(0x4DFFFFFF)
val GlassBorderLight = Color(0x40000000)

/** FAB 品牌色（已定）：蓝绿主钮＋米白星芒。 */
val FabBlue = Color(0xFF54A0B8)
val FabCream = Color(0xFFDBD9C5)
