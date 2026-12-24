package com.jobeen.ime.ui.theme.prism

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 十套外观配色（唯一数据源）。
 *
 * 选中即改应用强调色并落盘，冷启动/切换页面后仍然生效。
 * 下标兼容：持久化只存下标（palette_index），0–8 号位不挪动——
 * 7 号位由旧金色换为经典蓝 #0A84FF（key 同步改 blue，key 不落盘）；
 * 品牌色（深 #5FD3C4／浅 #00897B，即 Color.kt 的 PrimaryDark／
 * PrimaryLight）追加在末尾 9 号位，与 1 号位松石绿 #5FC7B8 分开，
 * 已存下标不串格，默认（下标 0 莫奈）不变。
 */
data class PrismPalette(
    val key: String,
    val label: String,
    /** 深色下的强调色；[dynamic] 为 true 时只作兜底（系统不支持动态取色时用）。 */
    val accent: Color,
    /**
     * 浅色下的强调色：浅色底上必须压深，否则 primary 上的文字对比度
     * 不够；默认向黑 lerp 0.30，品牌色直接取 PrimaryLight #00897B。
     */
    val accentLight: Color = lerp(accent, Color.Black, 0.30f),
    /**
     * 莫奈（动态取色）：真正的强调色取系统壁纸主色，accent 不参与。
     * 2026-12-06：原来第一格是固定的「经典紫」#9C8CF5，和第三格「鸢尾紫」
     * #B49BF2 肉眼几乎分不出；改成莫奈后既补上了「跟随壁纸」这个缺的选项，
     * 也顺手消掉了重复。
     */
    val dynamic: Boolean = false,
)

val PrismPalettes: List<PrismPalette> = listOf(
    PrismPalette("monet", "莫奈", Color(0xFF9C8CF5), dynamic = true),
    PrismPalette("turquoise", "松石绿", Color(0xFF5FC7B8)),
    PrismPalette("iris", "鸢尾紫", Color(0xFFB49BF2)),
    PrismPalette("clay", "暖陶棕", Color(0xFFD8A47F)),
    PrismPalette("graphite", "石墨灰", Color(0xFF8E9698)),
    PrismPalette("seasalt", "海盐青", Color(0xFF7FD3D8)),
    PrismPalette("rose", "玫瑰粉", Color(0xFFF0A7BE)),
    PrismPalette("blue", "经典蓝", Color(0xFF0A84FF)),
    PrismPalette("midnight", "午夜靛", Color(0xFF6E7BD6)),
    PrismPalette(
        key = "brand",
        label = "品牌色",
        accent = Color(0xFF5FD3C4),
        accentLight = Color(0xFF00897B),
    ),
)

/**
 * 配色选择的内存态 + 磁盘持久化。
 *
 * 用 Compose 的 mutableStateOf 持有当前下标，ImeTheme 直接读它，
 * 点选后整个应用树重组、颜色立即变；同时写 SharedPreferences，
 * 进程被杀后冷启动仍读到上次选择。
 */
object PrismPaletteStore {
    private const val PREFS = "prism_appearance"
    private const val KEY = "palette_index"

    var index by mutableIntStateOf(0)
        private set

    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        index = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY, 0)
            .coerceIn(0, PrismPalettes.lastIndex)
        loaded = true
    }

    fun select(context: Context, i: Int) {
        val clamped = i.coerceIn(0, PrismPalettes.lastIndex)
        index = clamped
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY, clamped)
            .apply()
    }

    fun reset(context: Context) = select(context, 0)

    fun current(): PrismPalette = PrismPalettes[index.coerceIn(0, PrismPalettes.lastIndex)]
}
