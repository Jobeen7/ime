// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.edit
import com.jobeen.ime.data.manager.KeyboardManager

/**
 * 应用外观（设置页主题，2026-10-29 外观轮第 4 项）。
 *
 * 与库页皮肤颜色模式严格独立：本偏好只决定设置页的 Compose
 * 主题（亮／暗／动态取色），绝不影响键盘服务上下文，也绝不
 * 另设键盘昼夜开关（键盘深浅由皮肤颜色模式管）。
 * 偏好文件 `appearance_settings` 与全局字体共用，
 * 键名前缀区分（`app.*`／`font.*`）。
 */
enum class AppAppearanceMode(val stored: String) {
    /** 跟随系统：深浅随系统，不动态取色；存量值 "auto"（恢复其原意）。 */
    FOLLOW_SYSTEM("auto"),
    MONET("monet"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        /**
         * 解析存量值：未知／空 → 跟随系统（2026-11-01 新默认，
         * 取代 2026-10-31 的莫奈色默认）；"auto" → 跟随系统
         * （恢复其原意，不再是 2026-10-30 的 auto→莫奈色迁移）；
         * "monet" 仍为莫奈色——显式莫奈色用户不动。
         */
        fun parse(raw: String?): AppAppearanceMode =
            when (raw) {
                "auto" -> FOLLOW_SYSTEM
                "monet" -> MONET
                "light" -> LIGHT
                "dark" -> DARK
                else -> FOLLOW_SYSTEM
            }
    }
}

object AppAppearance {
    const val PREFS_NAME = "appearance_settings"
    private const val KEY_MODE = "app.mode"
    private const val KEY_LIQUID_GLASS = "app.liquid_glass"
    private const val KEY_BOTTOM_BAR = "app.bottom_bar"
    private const val KEY_TAB_ANIMATION = "app.tab_animation"
    private const val KEY_THEME_COLOR = "app.theme_color"
    private const val KEY_COLOR_STYLE = "app.color_style"

    /**
     * 读模式：直接按 [AppAppearanceMode.parse] 解析，不做写回迁移
     * （2026-11-01 起删掉 auto→monet 的迁移写回：存量 "auto" 即
     * 跟随系统；已存 "monet" 的用户原样读为莫奈色，不动）。
     */
    fun getMode(context: Context): AppAppearanceMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_MODE, null)
        return AppAppearanceMode.parse(raw)
    }

    fun setMode(context: Context, mode: AppAppearanceMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_MODE, mode.stored)
        }
    }

    /**
     * 映射到 ImeTheme 的 themeMode（纯函数，可 JVM 单测）：
     * 跟随系统与莫奈色＝跟随系统深浅（暗→暗、亮→亮）；区别只在
     * 动态取色：莫奈色另由 [useDynamicColorFor] 开关（低版本自动
     * 回落普通亮／暗），跟随系统一律不动态取色；亮／暗固定。
     */
    fun themeModeFor(mode: AppAppearanceMode, isSystemDark: Boolean): Int =
        when (mode) {
            AppAppearanceMode.LIGHT -> KeyboardManager.Theme.MODE_LIGHT
            AppAppearanceMode.DARK -> KeyboardManager.Theme.MODE_DARK
            AppAppearanceMode.MONET,
            AppAppearanceMode.FOLLOW_SYSTEM ->
                if (isSystemDark) KeyboardManager.Theme.MODE_DARK
                else KeyboardManager.Theme.MODE_LIGHT
        }

    /**
     * 是否启用动态取色（纯函数，可 JVM 单测）：仅莫奈色且
     * 系统版本支持动态取色时为真；低版本一律为假（回落普通亮／暗）。
     */
    fun useDynamicColorFor(mode: AppAppearanceMode, sdkInt: Int): Boolean =
        mode == AppAppearanceMode.MONET && sdkInt >= Build.VERSION_CODES.S

    /**
     * 返回即刷新判定（纯函数，可 JVM 单测）：记录的模式与当前
     * 模式不同即需重建；相同不重建。只比模式本身，不动
     * themeModeFor／useDynamicColorFor 的映射逻辑。
     */
    fun appearanceModeChanged(recorded: AppAppearanceMode, current: AppAppearanceMode): Boolean =
        recorded != current

    /** 当前主题模式（含系统深浅判定）。 */
    fun themeMode(context: Context): Int {
        val dark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return themeModeFor(getMode(context), dark)
    }

    /** 当前是否启用动态取色。 */
    fun useDynamicColor(context: Context): Boolean =
        useDynamicColorFor(getMode(context), Build.VERSION.SDK_INT)

    // ---- 主题页新增设置（与 AppAppearanceMode 同一偏好文件、同 app.* 前缀） ----

    fun getLiquidGlassMode(context: Context): LiquidGlassMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return LiquidGlassMode.parse(prefs.getString(KEY_LIQUID_GLASS, null))
    }

    fun setLiquidGlassMode(context: Context, mode: LiquidGlassMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_LIQUID_GLASS, mode.stored)
        }
    }

    fun getBottomBarMode(context: Context): BottomBarMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BottomBarMode.parse(prefs.getString(KEY_BOTTOM_BAR, null))
    }

    fun setBottomBarMode(context: Context, mode: BottomBarMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_BOTTOM_BAR, mode.stored)
        }
    }

    fun getTabAnimationMode(context: Context): TabAnimationMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return TabAnimationMode.parse(prefs.getString(KEY_TAB_ANIMATION, null))
    }

    fun setTabAnimationMode(context: Context, mode: TabAnimationMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_TAB_ANIMATION, mode.stored)
        }
    }

    /**
     * 主题色：null＝跟随系统（默认种子 #007AFF，深色按 _accent 上提）；
     * 否则存 ARGB Int（8 色点之一或自定义 hex）。缺键／非法值 → null。
     */
    fun getThemeColor(context: Context): Int? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_THEME_COLOR)) return null
        val value = prefs.getInt(KEY_THEME_COLOR, 0)
        return if (value == 0) null else value
    }

    fun setThemeColor(context: Context, argb: Int?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            if (argb == null) remove(KEY_THEME_COLOR) else putInt(KEY_THEME_COLOR, argb)
        }
    }

    fun getColorStyle(context: Context): ThemeColorStyle {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ThemeColorStyle.parse(prefs.getString(KEY_COLOR_STYLE, null))
    }

    fun setColorStyle(context: Context, style: ThemeColorStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_COLOR_STYLE, style.stored)
        }
    }

    /**
     * 全部主题设置快照：ImeActivity 返回即刷新时比对——任一主题设置变了
     * 都重建（与只比模式的旧逻辑相比，新增设置也即时生效）。
     */
    data class ThemeSettings(
        val mode: AppAppearanceMode,
        val liquidGlass: LiquidGlassMode,
        val bottomBar: BottomBarMode,
        val tabAnimation: TabAnimationMode,
        val themeColor: Int?,
        val colorStyle: ThemeColorStyle,
    )

    fun getThemeSettings(context: Context): ThemeSettings = ThemeSettings(
        mode = getMode(context),
        liquidGlass = getLiquidGlassMode(context),
        bottomBar = getBottomBarMode(context),
        tabAnimation = getTabAnimationMode(context),
        themeColor = getThemeColor(context),
        colorStyle = getColorStyle(context),
    )

    fun themeSettingsChanged(a: ThemeSettings, b: ThemeSettings): Boolean = a != b
}

/**
 * 液态玻璃三档（对端 LiquidGlassMode：none／standard／ultra）：
 * none＝玻璃关（卡与底栏走实色面），standard＝现有效果（默认），
 * ultra＝加强档（见 GlassStyle.kt 的映射表）。
 */
enum class LiquidGlassMode(val stored: String) {
    NONE("none"),
    STANDARD("standard"),
    ULTRA("ultra");

    companion object {
        fun parse(raw: String?): LiquidGlassMode = when (raw) {
            "none" -> NONE
            "ultra" -> ULTRA
            else -> STANDARD
        }
    }
}

/** 底栏：悬浮＝现状（浮在内容上），固定＝回 Scaffold bottomBar 槽位。 */
enum class BottomBarMode(val stored: String) {
    FLOATING("floating"),
    FIXED("fixed");

    companion object {
        fun parse(raw: String?): BottomBarMode = when (raw) {
            "fixed" -> FIXED
            else -> FLOATING
        }
    }
}

/**
 * 选项卡动画：滑动／淡入（过渡见 MainScreen.kt 的 transitionSpec）。
 * 二选一里没有“无动画”，默认取淡入
 * （对端默认值，config.dart:279 @Default(TabAnimation.fade)）。
 */
enum class TabAnimationMode(val stored: String) {
    SLIDE("slide"),
    FADE("fade");

    companion object {
        fun parse(raw: String?): TabAnimationMode = when (raw) {
            "slide" -> SLIDE
            else -> FADE
        }
    }
}
