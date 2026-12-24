// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.edit
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.skin.library.SkinColorMode

/**
 * 应用外观（设置页主题，2026-10-29 外观轮第 4 项）。
 *
 * 与皮肤颜色模式整链同步：任一入口改模式，另一侧同值落盘，
 * App 界面与皮肤变体深浅一致。莫奈色是 App 专属取色，同步到
 * 皮肤侧按跟随系统；皮肤侧选跟随系统时保留既有莫奈色不覆盖。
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

    /** App 模式→皮肤颜色模式（纯函数）：莫奈/跟随系统→SYSTEM。 */
    fun skinModeFor(mode: AppAppearanceMode): SkinColorMode = when (mode) {
        AppAppearanceMode.LIGHT -> SkinColorMode.LIGHT
        AppAppearanceMode.DARK -> SkinColorMode.DARK
        AppAppearanceMode.MONET, AppAppearanceMode.FOLLOW_SYSTEM -> SkinColorMode.SYSTEM
    }

    /** 皮肤颜色模式→App 模式（纯函数）：SYSTEM 时保留莫奈色，其余跟随系统。 */
    fun appModeFor(skin: SkinColorMode, current: AppAppearanceMode): AppAppearanceMode =
        when (skin) {
            SkinColorMode.LIGHT -> AppAppearanceMode.LIGHT
            SkinColorMode.DARK -> AppAppearanceMode.DARK
            SkinColorMode.SYSTEM ->
                if (current == AppAppearanceMode.MONET) AppAppearanceMode.MONET
                else AppAppearanceMode.FOLLOW_SYSTEM
        }

    /** 当前主题模式（含系统深浅判定）。 */
    fun themeMode(context: Context): Int {
        val dark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        return themeModeFor(getMode(context), dark)
    }

    /** 当前是否启用动态取色。 */
    fun useDynamicColor(context: Context): Boolean =
        useDynamicColorFor(getMode(context), Build.VERSION.SDK_INT)
}
