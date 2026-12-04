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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.jobeen.ime.data.manager.KeyboardManager.Theme.MODE_DARK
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

    val dynamicScheme = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseScheme = when {
        dynamicScheme -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    // 动态取色时整套动态方案优先，seed／风格不覆盖；否则按 seed／风格改
    // 强调色一系与 surface 系（seed 为 null 且风格为鲜明时与静态值一致）。
    val colorScheme = if (dynamicScheme) baseScheme else themedColorScheme(
        baseScheme, darkTheme, accentSeed, colorStyle,
    )

    // 卡片面：分组卡已改玻璃，不再取此色；皮肤页等遗留卡面仍取
    // colorScheme.surface，弹出卡＝surfaceContainerHigh；
    // 页面用 background（＝页底渐变上端色），靠色阶分层，不跟随壁纸取色。
    CompositionLocalProvider(
        LocalMonetCardColor provides colorScheme.surface,
        LocalImeDarkTheme provides darkTheme,
        LocalLiquidGlassMode provides liquidGlassMode,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ExpressiveShapesScheme,
            content = content,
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
