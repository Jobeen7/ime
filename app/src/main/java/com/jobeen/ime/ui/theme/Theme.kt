package com.jobeen.ime.ui.theme

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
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
 * 莫奈色卡片面（2026-10-30 莫奈色轮）：v3 起 GroupCard 已改真液态玻璃，
 * 不再用此色；此处保留只因皮肤页（BuiltinThemeScreen）与其余遗留卡面
 * 仍在用——那些地方改玻璃之前不许删此定义与下方的 provides。
 * （G5：用完确认零引用再删；截至 v3 本批，剩余引用见报告。）
 * 未被 ImeTheme 包裹时默认浅色静态色（安全值，永不透明）。
 * 弹出卡片（SettingsDialog）不用此色，改用 surfaceContainerHigh，
 * 与框内分区卡（surface）分两层色阶。
 */
val LocalMonetCardColor = compositionLocalOf { SurfaceContainerLight }

/** 当前设置页深浅档：ImeTheme 按 themeMode（跟随系统／深／浅）算出后下发；供玻璃边框／高光／页底渐变取档。 */
val LocalImeDarkTheme = compositionLocalOf { false }

/** 当前液态玻璃档：ImeTheme 下发；卡片／圆钮／底栏／对话框／sheet 共用。 */
val LocalLiquidGlassMode = compositionLocalOf { LiquidGlassMode.STANDARD }

/**
 * 莫奈色卡片面取值（纯函数，可 JVM 单测）：动态容器色优先，
 * 无动态色时按深浅回落静态容器色。
 */
fun monetCardContainerColor(dynamicContainer: Color?, dark: Boolean): Color =
    dynamicContainer ?: if (dark) SurfaceContainerDark else SurfaceContainerLight

/**
 * 主题色与配色风格覆盖（纯函数，可 JVM 单测）：seed 为 null 即默认种子
 * #007AFF；只改强调色一系（primary／onPrimary／primaryContainer／
 * onPrimaryContainer）与 surface 系（风格变换，见 styledSurface），
 * 底色／文字／描边不动。surfaceTint 同步跟强调色走，否则 M3 海拔
 * 染色会漏出旧强调色（仓内现无 tonalElevation 使用，仍不留死角）。
 * 动态取色（莫奈色）时不调用——动态方案优先。
 */
fun themedColorScheme(
    base: ColorScheme,
    dark: Boolean,
    seed: Int?,
    style: ThemeColorStyle,
): ColorScheme {
    val seedArgb = seed ?: ThemeAccent.DEFAULT_SEED_ARGB
    val accent = ThemeAccent.accent(seedArgb, dark)
    val container = ThemeAccent.container(seedArgb, dark)
    fun surface(color: Color): Color = styledSurface(color, style, seedArgb)
    return base.copy(
        primary = accent.primary,
        onPrimary = accent.onPrimary,
        primaryContainer = container.first,
        onPrimaryContainer = container.second,
        surfaceTint = accent.primary,
        surface = surface(base.surface),
        surfaceContainer = surface(base.surfaceContainer),
        surfaceContainerLowest = surface(base.surfaceContainerLowest),
        surfaceContainerLow = surface(base.surfaceContainerLow),
        surfaceContainerHigh = surface(base.surfaceContainerHigh),
        surfaceContainerHighest = surface(base.surfaceContainerHighest),
        surfaceVariant = surface(base.surfaceVariant),
    )
}

@SuppressLint("ContextCastToActivity")
@Composable
fun ImeTheme(
    themeMode: Int = 0,
    dynamicColor: Boolean = false,
    accentSeed: Int? = null,
    colorStyle: ThemeColorStyle = ThemeColorStyle.VIVID,
    liquidGlassMode: LiquidGlassMode = LiquidGlassMode.STANDARD,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        MODE_LIGHT -> false
        MODE_DARK -> true
        else -> isSystemInDarkTheme()
    }

    // 九套外观配色：选中项作为应用强调色，写盘持久化（PrismPaletteStore）。
    val paletteCtx = LocalContext.current
    PrismPaletteStore.ensureLoaded(paletteCtx)
    val palette = PrismPaletteStore.current()

    val baseScheme = when {
        // 莫奈配色本身就是「跟随壁纸」，不管调用方传没传 dynamicColor 都取动态色。
        (dynamicColor || palette.dynamic) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val colorScheme = if (palette.dynamic) {
        // 莫奈：强调色已经是壁纸主色，不再覆盖，否则等于把动态色改回固定色。
        baseScheme
    } else {
        baseScheme.copy(        // 浅色下主色偏亮：分段控选中态是 primary 底 + onPrimary 字（实测 2.84:1），
            // accent 文字（预览配色 4.28:1）也不够；浅色统一压深 22%。
            primary = if (darkTheme) palette.accent else androidx.compose.ui.graphics.lerp(palette.accent, androidx.compose.ui.graphics.Color.Black, 0.22f),
            onPrimary = if (palette.accent.luminance() > 0.55f) Color.Black else Color.White,
        )
    }

    // 卡片面与页面动态开关解耦：只要系统支持动态取色就取动态容器色。
    val context = LocalContext.current
    val monetCardColor = remember(darkTheme) {
        val dynamicContainer =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    if (darkTheme) dynamicDarkColorScheme(context).surfaceContainer
                    else dynamicLightColorScheme(context).surfaceContainer
                }.getOrNull()
            } else {
                null
            }
        monetCardContainerColor(dynamicContainer, darkTheme)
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
    val baseColors = prismColorsOf(colorScheme)
    val prismColors = if (pureBlack) baseColors.copy(page = Color.Black) else baseColors
    val prismAmbient = remember(prismColors, colorScheme.primary, pureBlack) {
        if (pureBlack) {
            com.jobeen.ime.ui.theme.prism.PrismAmbient(
                base = Color.Black,
                topWash = Color.Black,
                blobs = emptyList(),
            )
        } else {
            defaultAmbient(prismColors, colorScheme.primary)
        }
    }
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(
        // 卡面色改为半透明：配合 ImeActivity 的 PrismRefractionHost/PrismBackdrop，
        // 所有使用 LocalMonetCardColor 的卡片都会透出背后的极光与内容。
        LocalMonetCardColor provides colorScheme.surface.copy(
            alpha = if (prismColors.isDark) 0.62f else 0.76f,
        ),
        PrismTheme.LocalColors provides prismColors,
        PrismTheme.LocalType provides PrismType.Default,
        LocalPrismAmbient provides prismAmbient,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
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
                        fadeKey = darkTheme to palette.key,
                        scrimColor = colorScheme.background,
                    ) { content() }
                }
            },
        )
    }

    val activity = LocalContext.current as? Activity
    SideEffect {
        activity?.window?.let { window ->
            val bgColor = colorScheme.background.toArgb()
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
