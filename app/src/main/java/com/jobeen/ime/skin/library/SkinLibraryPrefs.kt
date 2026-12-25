package com.jobeen.ime.skin.library

import android.content.Context
import androidx.core.content.edit

/**
 * 颜色模式：SYSTEM（跟随系统）/ LIGHT（浅色）/ DARK（深色），
 * 持久化在偏好文件 `skin_library`（键 `color_mode`，值小写），
 * 与键盘侧 skin.runtime.SkinColorMode 同文件同键。生效范围：
 * 内置键盘主题（经 KeyboardColors.themeFor：LIGHT/DARK 强制取
 * 对应主题 id，SYSTEM 按系统深浅取槽位）。
 */
enum class SkinColorMode(val stored: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun parse(raw: String?): SkinColorMode =
            entries.firstOrNull { it.stored == raw } ?: SYSTEM
    }
}

object SkinLibraryPrefs {
    private const val PREFS_NAME = "skin_library"
    private const val KEY_COLOR_MODE = "color_mode"

    fun getColorMode(context: Context): SkinColorMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COLOR_MODE, null)
        return SkinColorMode.parse(raw)
    }

    fun setColorMode(
        context: Context,
        mode: SkinColorMode,
        syncAppAppearance: Boolean = true,
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_COLOR_MODE, mode.stored)
        }
        // 主页明暗双钮只切键盘皮肤深浅，不动整个应用主题色；
        // 皮肤页的深浅选择仍同步应用外观（既有口径）。
        if (syncAppAppearance) {
            com.jobeen.ime.ui.theme.AppAppearanceState.setModeFromSkin(context, mode)
        }
    }
}
