// SPDX-License-Identifier: Apache-2.0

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
 * 默认下标 0＝品牌色（深 #5FD3C4／浅 #00897B，即 Color.kt 的
 * PrimaryDark／PrimaryLight），等于不加任何覆盖；莫奈在 1 号位，
 * 经典蓝 #0A84FF 在 7 号位，松石绿 #5FC7B8 在末尾 9 号位。
 * 持久化按 key 存（palette_key）；旧版只存下标（palette_index，
 * 旧顺序莫奈 0／松石绿 1／…／品牌色 9），首次加载按同色映射到
 * 新下标并补写 key，已选颜色不串格；从未选过（无旧下标）走
 * 默认品牌色，不按旧默认莫奈迁移。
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
    PrismPalette(
        key = "brand",
        label = "品牌色",
        accent = Color(0xFF5FD3C4),
        accentLight = Color(0xFF00897B),
    ),
    PrismPalette("monet", "莫奈", Color(0xFF9C8CF5), dynamic = true),
    PrismPalette("iris", "鸢尾紫", Color(0xFFB49BF2)),
    PrismPalette("clay", "暖陶棕", Color(0xFFD8A47F)),
    PrismPalette("graphite", "石墨灰", Color(0xFF8E9698)),
    PrismPalette("seasalt", "海盐青", Color(0xFF7FD3D8)),
    PrismPalette("rose", "玫瑰粉", Color(0xFFF0A7BE)),
    PrismPalette("blue", "经典蓝", Color(0xFF0A84FF)),
    PrismPalette("midnight", "午夜靛", Color(0xFF6E7BD6)),
    PrismPalette("turquoise", "松石绿", Color(0xFF5FC7B8)),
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
    private const val KEY_INDEX = "palette_index"
    private const val KEY_KEY = "palette_key"

    var index by mutableIntStateOf(0)
        private set

    private var loaded = false

    /**
     * 旧下标→新下标（同色映射）：旧顺序莫奈 0／松石绿 1／鸢尾紫 2／
     * 暖陶棕 3／石墨灰 4／海盐青 5／玫瑰粉 6／经典蓝 7／午夜靛 8／
     * 品牌色 9，新顺序见 [PrismPalettes]。
     */
    internal fun migratedIndex(oldIndex: Int): Int =
        listOf(1, 9, 2, 3, 4, 5, 6, 7, 8, 0)
            .getOrElse(oldIndex.coerceIn(0, PrismPalettes.lastIndex)) { 0 }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val storedKey = prefs.getString(KEY_KEY, null)
        val byKey = PrismPalettes.indexOfFirst { it.key == storedKey }
        index = when {
            byKey >= 0 -> byKey
            prefs.contains(KEY_INDEX) -> migratedIndex(prefs.getInt(KEY_INDEX, 0))
                .also { persist(context, it) }
            else -> 0
        }
        loaded = true
    }

    fun select(context: Context, i: Int) {
        val clamped = i.coerceIn(0, PrismPalettes.lastIndex)
        index = clamped
        persist(context, clamped)
    }

    private fun persist(context: Context, i: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_INDEX, i)
            .putString(KEY_KEY, PrismPalettes[i].key)
            .apply()
    }

    fun reset(context: Context) = select(context, 0)

    fun current(): PrismPalette = PrismPalettes[index.coerceIn(0, PrismPalettes.lastIndex)]
}
