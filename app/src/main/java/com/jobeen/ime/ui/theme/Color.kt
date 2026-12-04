package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * v3 设置页配色（2026-12-04 定，深浅两档中性灰＋蓝）：
 * 底色取自 build-v3.py 的 CSS 变量（--bg1/--bg2、--ink、--sub、--val、
 * --accent、--cardbd、--cardhi）；旧青绿（Primary 0xFF00897B 系、
 * BackgroundLight 0xFFDCEAE7）整套换掉，不许一页一改。
 * 开关／胶囊／选中 tab 蓝：深 #5AADEB、浅 #2F7DE1（控件色，不是玻璃 tint）。
 */
val PrimaryLight = Color(0xFF2F7DE1)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFD6E9FF)
val OnPrimaryContainerLight = Color(0xFF001D35)
val SecondaryLight = Color(0xFF5B6169)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFE2E4E7)
val OnSecondaryContainerLight = Color(0xFF17191D)
val TertiaryLight = Color(0xFF6B7280)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFE8EAED)
val OnTertiaryContainerLight = Color(0xFF1F2126)
val ErrorLight = Color(0xFFBA1A1A)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFFFDAD6)
val OnErrorContainerLight = Color(0xFF410002)
/** 浅底纵向渐变上端（--bg1 #F2F3F5）；同时是 colorScheme.background。 */
val BackgroundLight = Color(0xFFF2F3F5)
val OnBackgroundLight = Color(0xFF17191D)
val SurfaceLight = Color(0xFFECEEF0)
val OnSurfaceLight = Color(0xFF17191D)
val SurfaceContainerLight = Color(0xFFECEEF0)
val SurfaceVariantLight = Color(0xFFE2E4E7)
val OnSurfaceVariantLight = Color(0xFF5B6169)
val OutlineLight = Color(0xFFB9BFC7)
val OutlineVariantLight = Color(0xFFD2D4D7)
val PrimaryDark = Color(0xFF5AADEB)
val OnPrimaryDark = Color(0xFF00315C)
val PrimaryContainerDark = Color(0xFF1B4A73)
val OnPrimaryContainerDark = Color(0xFFD6E9FF)
val SecondaryDark = Color(0xFFA9AEB6)
val OnSecondaryDark = Color(0xFF17191D)
val SecondaryContainerDark = Color(0xFF3A3D42)
val OnSecondaryContainerDark = Color(0xFFE8EAED)
val TertiaryDark = Color(0xFF9AA1AB)
val OnTertiaryDark = Color(0xFF17191D)
val TertiaryContainerDark = Color(0xFF34373C)
val OnTertiaryContainerDark = Color(0xFFE8EAED)
val ErrorDark = Color(0xFFFFB4AB)
val OnErrorDark = Color(0xFF690005)
val ErrorContainerDark = Color(0xFF93000A)
val OnErrorContainerDark = Color(0xFFFFDAD6)
/** 深底纵向渐变上端（--bg1 #34373C）；同时是 colorScheme.background。 */
val BackgroundDark = Color(0xFF34373C)
val OnBackgroundDark = Color(0xFFFFFFFF)
val SurfaceDark = Color(0xFF232529)
val OnSurfaceDark = Color(0xFFFFFFFF)
val SurfaceContainerDark = Color(0xFF232529)
val SurfaceVariantDark = Color(0xFF34373C)
val OnSurfaceVariantDark = Color(0xFFA9AEB6)
val OutlineDark = Color(0xFF6B7076)
val OutlineVariantDark = Color(0xFF34373C)

val SurfaceContainerLowestLight = Color(0xFFFFFFFF)
val SurfaceContainerLowLight = Color(0xFFF2F3F5)
val SurfaceContainerHighLight = Color(0xFFE2E4E7)
val SurfaceContainerHighestLight = Color(0xFFD2D4D7)
val SurfaceContainerLowestDark = Color(0xFF141518)
val SurfaceContainerLowDark = Color(0xFF1C1E21)
val SurfaceContainerHighDark = Color(0xFF2E3136)
val SurfaceContainerHighestDark = Color(0xFF34373C)

/** 页底纵向渐变（v3 定）：深 #34373C→#141518、浅 #F2F3F5→#D2D4D7。 */
val PageGradientTopDark = Color(0xFF34373C)
val PageGradientBottomDark = Color(0xFF141518)
val PageGradientTopLight = Color(0xFFF2F3F5)
val PageGradientBottomLight = Color(0xFFD2D4D7)

/**
 * 无色玻璃边框与顶部高光（v3 定，取自 build-v3.py 的 --cardbd/--cardhi）：
 * 边框 1px：深 rgba(255,255,255,.30)、浅 rgba(0,0,0,.25)；
 * 顶部高光：深 rgba(255,255,255,.25)、浅 rgba(255,255,255,.65)。
 * 玻璃本身不加任何填充 tint、不加 saturate。
 * 边框 alpha 由 .22/.14 提高：1dp 边框画在液态玻璃高光之下，
 * 高光是 Plus 混色的白光描边，会把边框冲淡——浅色下边框几乎看不见，
 * 真机上底栏与卡片边缘缺失；提高后边框在高光弱处仍可读，
 * 高光强处仍由高光本身勾边。
 */
val GlassBorderDark = Color(0x4DFFFFFF)
val GlassBorderLight = Color(0x40000000)
val GlassHighlightDark = Color(0x40FFFFFF)
val GlassHighlightLight = Color(0xA6FFFFFF)

/** FAB 品牌色（已定）：蓝绿主钮＋米白星芒。 */
val FabBlue = Color(0xFF54A0B8)
val FabCream = Color(0xFFDBD9C5)
