package com.jobeen.ime.ui.theme

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.jobeen.ime.data.manager.KeyboardManager.Theme.MODE_DARK
import com.jobeen.ime.ui.theme.prism.LocalPrismAmbient
import com.jobeen.ime.ui.theme.prism.PrismPaletteStore
import com.jobeen.ime.ui.theme.prism.PrismTheme
import com.jobeen.ime.ui.theme.prism.PrismType
import com.jobeen.ime.ui.theme.prism.defaultAmbient
import com.jobeen.ime.ui.theme.prism.prismColorsOf
import com.jobeen.ime.data.manager.KeyboardManager.Theme.MODE_LIGHT

object ExpressiveShapes {
    val extraSmall = RoundedCornerShape(4.dp)
    val small = RoundedCornerShape(8.dp)
    val medium = RoundedCornerShape(12.dp)
    val large = RoundedCornerShape(20.dp)
    val extraLarge = RoundedCornerShape(28.dp)
}

private val LightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,

    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,

    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,

    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,

    background = BackgroundLight,
    onBackground = OnBackgroundLight,

    surface = SurfaceLight,
    onSurface = OnSurfaceLight,

    surfaceContainer = SurfaceContainerLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,

    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,

    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,

    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,

    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,

    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,

    background = BackgroundDark,
    onBackground = OnBackgroundDark,

    surface = SurfaceDark,
    onSurface = OnSurfaceDark,

    surfaceContainer = SurfaceContainerDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,

    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,

    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
)

private val ExpressiveShapesScheme = Shapes(
    extraSmall = ExpressiveShapes.extraSmall,
    small = ExpressiveShapes.small,
    medium = ExpressiveShapes.medium,
    large = ExpressiveShapes.large,
    extraLarge = ExpressiveShapes.extraLarge,
)

/**
 * primary 上的文字色：黑白取对比度高者。WCAG 相对亮度下黑白交叉点
 * L = √0.0525 − 0.05 ≈ 0.1791，阈值取交叉点保证任一 primary
 * 对比度 ≥4.58；旧阈值 0.55 会让深色品牌色 #5FD3C4 误取白字。
 */
internal fun onPrimaryFor(primary: Color): Color =
    if (primary.luminance() > 0.1791f) Color.Black else Color.White

@SuppressLint("ContextCastToActivity")
@Composable
fun ImeTheme(
    themeMode: Int = 0,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        MODE_LIGHT -> false
        MODE_DARK -> true
        else -> isSystemInDarkTheme()
    }

    // 十套外观配色：选中项作为应用强调色，写盘持久化（PrismPaletteStore）。
    val context = LocalContext.current
    PrismPaletteStore.ensureLoaded(context)
    val palette = PrismPaletteStore.current()
    // 莫奈：壁纸取色，不管调用方传没传 dynamicColor 都走动态色
    // （动态来源有二：莫奈色点 palette.dynamic，或莫奈色模式 dynamicColor）。
    val useDynamic = (dynamicColor || palette.dynamic) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val baseScheme = when {
        useDynamic -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    // 莫奈时强调色本身就是壁纸主色，再覆盖等于把动态色改回固定色。
    // 品牌配色的 accent／accentLight 即 Color.kt 的 PrimaryDark／
    // PrimaryLight；onPrimary 按实际 primary（分深浅）的相对亮度取黑白。
    val primary = if (darkTheme) palette.accent else palette.accentLight
    val colorScheme = if (useDynamic) {
        baseScheme
    } else {
        baseScheme.copy(
            primary = primary,
            onPrimary = onPrimaryFor(primary),
        )
    }

    // 卡片面：分组卡＝colorScheme.surface，弹出卡＝surfaceContainerHigh；
    // 页面用 background，靠色阶分层，不跟随壁纸取色。
    // 表现层：在原有 M3 配色之上叠加 上游/prism_ui 的设计令牌
    // （四级表面、iOS 字阶、26dp 分组圆角、页面极光场），
    // 组件层（ScreenComponent / SettingsPage）只读这些令牌。
    // 上游 ThemeView 的两项设置直接进渲染：
    // 纯黑（pureBlack）把深色的页面底色压到 #000，极光同时关掉；
    // 字号（textScale）改 fontScale，不动 density，布局不变只放大文字。
    val themeSettings = com.jobeen.ime.ui.theme.prism.PrismThemeSettings
    val pureBlack = themeSettings.pureBlack && darkTheme
    // 纯黑：深色页面底色与卡片面压到 #000，极光场同时关掉（下方 ambient 全黑）。
    val pageScheme = if (pureBlack) {
        colorScheme.copy(background = Color.Black, surface = Color.Black)
    } else {
        colorScheme
    }
    val prismColors = prismColorsOf(pageScheme)
    val prismAmbient = remember(prismColors, pageScheme.primary, pureBlack) {
        if (pureBlack) {
            com.jobeen.ime.ui.theme.prism.PrismAmbient(
                base = Color.Black,
                topWash = Color.Black,
                blobs = emptyList(),
            )
        } else {
            defaultAmbient(prismColors, pageScheme.primary)
        }
    }
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(
        PrismTheme.LocalColors provides prismColors,
        PrismTheme.LocalType provides PrismType.Default,
        LocalPrismAmbient provides prismAmbient,
    ) {
        MaterialTheme(
            colorScheme = pageScheme,
            typography = Typography,
            shapes = ExpressiveShapesScheme,
            content = {
                // 主题切换：一帧切新色 + 旧帧快照淡出（上游 theme_cross_fade.dart 同构）。
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides
                        androidx.compose.ui.unit.Density(
                            baseDensity.density,
                            baseDensity.fontScale * themeSettings.textScale,
                        ),
                    // 默认文字色统一到 prismColors.label（= scheme.onSurface）。
                    //
                    // 为什么必须在这里给：PrismCard / GlassSurface 是自绘的 Box，
                    // 不是 Material3 的 Surface，**不会**设置 LocalContentColor，
                    // 于是任何没写 color 的 Text 都退化成框架默认的近黑色。
                    // 实测后果：常用语列表的条目标题「谢谢」在深色卡片上几乎是黑的，
                    // 而同一页上面的「常用语输入码」是白色 —— 同一个应用里两种字色。
                    // 在主题根节点给一次，所有没显式指定颜色的文字就都对齐了；
                    // Surface / Button 这类组件仍会用自己的 contentColorFor 覆盖，不受影响。
                    androidx.compose.material3.LocalContentColor provides prismColors.label,
                ) {
                    com.jobeen.ime.ui.theme.prism.PrismThemeCrossFade(
                        fadeKey = Triple(darkTheme, palette.key, pureBlack),
                        scrimColor = pageScheme.background,
                    ) { content() }
                }
            },
        )
    }

    val activity = context as? Activity
    SideEffect {
        activity?.window?.let { window ->
            val bgColor = pageScheme.background.toArgb()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.statusBarColor = bgColor
                @Suppress("DEPRECATION")
                window.navigationBarColor = bgColor
            }
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
                !darkTheme
        }
    }
}
