// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.ui.theme.prism

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * 上游 `lib/views/theme.dart` 里 ThemeView 的全部设置项，逐项移植到 jime。
 *
 * 对应关系（上游 → 这里）：
 * - `_ThemeModeItem`      主题模式      → 复用 AppAppearanceMode（已有）
 * - `_PureBlackItem`      深色模式 标准/纯黑 → [pureBlack]
 * - `_PrimaryColorItem`   主题色        → 复用 PrismPaletteStore（已有）+ 自定义色
 * - `_NavigationBarItem`  导航栏 悬浮/停靠 → [floatingBar]
 * - `_TabAnimationItem`   标签动画 滑动/淡入 → [tabAnimation]
 * - `_LiquidGlassItem`    液态玻璃 无/标准/极致 → [liquidGlass]
 * - `_FontFamilyItem`     字体          → 复用 GlobalFonts（已有）
 * - `_TextScaleFactorItem` 字号缩放     → [textScale]
 *
 * 全部落盘到 `appearance_settings`，与 `app.mode` 同一个偏好文件；
 * 用 Compose 的 mutableStateOf 持有，点选即重组，不重建 Activity。
 */
enum class LiquidGlassMode(val stored: String, val label: String) {
    /** 关：面板退回不透明着色面，不做背景采样（低端机 / 省电）。 */
    NONE("none", "无"),

    /** 标准：上游 regular 档参数。 */
    STANDARD("standard", "标准"),

    /** 极致：折射更深、饱和更高、边光更亮，代价是 GPU 采样更多。 */
    ULTRA("ultra", "极致");

    companion object {
        fun parse(raw: String?): LiquidGlassMode =
            entries.firstOrNull { it.stored == raw } ?: STANDARD
    }
}

enum class TabAnimation(val stored: String, val label: String) {
    SLIDE("slide", "滑动"),
    FADE("fade", "淡入");

    companion object {
        fun parse(raw: String?): TabAnimation =
            entries.firstOrNull { it.stored == raw } ?: SLIDE
    }
}

object PrismThemeSettings {
    private const val PREFS = "appearance_settings"
    private const val K_PURE_BLACK = "app.pureBlack"
    private const val K_FLOATING = "app.floatingBar"
    private const val K_TAB_ANIM = "app.tabAnimation"
    private const val K_GLASS = "app.liquidGlass"
    private const val K_TEXT_SCALE = "app.textScale"

    /** 深色模式是否走纯黑（OLED）。上游 的 pureBlack。 */
    var pureBlack by mutableStateOf(false)
        private set

    /** 底栏是否悬浮（false＝贴底停靠，通栏）。上游 的 floatingNavigationBar。 */
    var floatingBar by mutableStateOf(true)
        private set

    /** 切页动画。 */
    var tabAnimation by mutableStateOf(TabAnimation.SLIDE)
        private set

    /** 液态玻璃档位。 */
    var liquidGlass by mutableStateOf(LiquidGlassMode.STANDARD)
        private set

    /** 字号缩放（0.85–1.30）。 */
    var textScale by mutableFloatStateOf(1f)
        private set

    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        pureBlack = p.getBoolean(K_PURE_BLACK, false)
        floatingBar = p.getBoolean(K_FLOATING, true)
        tabAnimation = TabAnimation.parse(p.getString(K_TAB_ANIM, null))
        // P2-6a：液态玻璃默认值——从未显式设置过时，低内存设备默认关
        // （isLowRamDevice 或总内存 < 4GB），避免弱设备默认开玻璃卡顿；
        // 用户一旦显式选过档位，存的值原样采用，不再改动。
        liquidGlass = p.getString(K_GLASS, null)?.let { LiquidGlassMode.parse(it) }
            ?: if (isLowGlassDevice(context)) LiquidGlassMode.NONE else LiquidGlassMode.STANDARD
        textScale = p.getFloat(K_TEXT_SCALE, 1f).coerceIn(0.85f, 1.3f)
        loaded = true
    }

    /** 低内存设备判定：系统低内存标记，或总内存不足 4GB。 */
    private fun isLowGlassDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return false
        if (am.isLowRamDevice) return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem < 4L * 1024 * 1024 * 1024
    }

    fun setPureBlack(context: Context, value: Boolean) {
        pureBlack = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(K_PURE_BLACK, value)
        }
    }

    fun setFloatingBar(context: Context, value: Boolean) {
        floatingBar = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(K_FLOATING, value)
        }
    }

    fun setTabAnimation(context: Context, value: TabAnimation) {
        tabAnimation = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(K_TAB_ANIM, value.stored)
        }
    }

    fun setLiquidGlass(context: Context, value: LiquidGlassMode) {
        liquidGlass = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(K_GLASS, value.stored)
        }
    }

    fun setTextScale(context: Context, value: Float) {
        val clamped = value.coerceIn(0.85f, 1.3f)
        textScale = clamped
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putFloat(K_TEXT_SCALE, clamped)
        }
    }
}
