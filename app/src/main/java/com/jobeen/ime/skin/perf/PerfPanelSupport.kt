// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin.perf

import android.annotation.SuppressLint
import com.google.android.material.color.utilities.Hct
import kotlin.math.roundToInt

/**
 * 性能面板纯函数支撑（JVM 可单测，不碰 Android 框架）：
 *
 * - 玻璃 tint 与无背板回落：公式与仓库既有实现逐项对齐
 *   （[ThemeColor.glassTint]、Compose [GlassSurface] 无背板分支），
 *   不另发明数值。
 * - 报告相对路径、/proc/self/maps 的 RIME 映射统计、视图数排除面板。
 *
 * 真采样说明（诚实项）：Backdrop 是 Compose 专属
 * （com.kyant.backdrop），本面板是 View 体系 ComponentView，
 * IME 窗口本身画实色底（KeyboardWindowView.setBackgroundColor），
 * 面板身后没有可采的实时内容；View 侧没有 blur-behind 通路
 * （仓库无 blurBehindRadius／RenderEffect 用法），所以面板玻璃
 * 只落 tint 回落＋顶线＋圆角，blur 16／饱和／lens 在此面板上
 * 没有采样源、不生效——不自绘渐变冒充。
 */

/** /proc/self/maps 里 RIME 数据文件的映射统计。 */
data class RimeMappedStats(
    /** 不同映射文件数。 */
    val count: Int,
    /** 各文件映射区间（end−start）合计（字节）。 */
    val bytes: Long,
    /** 映射到的 LevelDB 目录名（*.userdb），已去重排序。 */
    val leveldbNames: List<String>,
)

/**
 * DIALOG/MENU 面 tint（与 `ThemeColor.glassTint(MENU, card, dark)` 同式，
 * 只是不经 Compose Color，走 ARGB int）：
 * 深色＝卡色 Hct tone+7 @ alpha 0.63；浅色＝卡色本身 @ alpha 0.55。
 * Hct 调用压制理由同 ThemeColor（material 1.14.0 已钉死）。
 */
@SuppressLint("RestrictedApi")
fun menuTintArgb(cardArgb: Int, dark: Boolean): Int {
    if (!dark) {
        return (cardArgb and 0x00FFFFFF) or ((0.55f * 255).roundToInt() shl 24)
    }
    val cardHct = Hct.fromInt(cardArgb)
    val tint = Hct.from(cardHct.hue, cardHct.chroma, cardHct.tone + 7.0).toInt()
    return (tint and 0x00FFFFFF) or ((0.63f * 255).roundToInt() shl 24)
}

/**
 * 无背板时的玻璃回落（与 Compose `GlassSurface` 无背板分支同式）：
 * solid＝lerp(page, tint, tint.alpha)，再把 solid 盖到页色上，
 * 预合成不透明色（面板底是不透明的，不靠身后透）。
 */
fun glassFallbackArgb(pageArgb: Int, tintArgb: Int): Int {
    val t = ((tintArgb ushr 24) and 0xFF) / 255f
    fun lerp(a: Int, b: Int): Int = (a + (b - a) * t).roundToInt()
    val solidR = lerp((pageArgb shr 16) and 0xFF, (tintArgb shr 16) and 0xFF)
    val solidG = lerp((pageArgb shr 8) and 0xFF, (tintArgb shr 8) and 0xFF)
    val solidB = lerp(pageArgb and 0xFF, tintArgb and 0xFF)
    val solidA = lerp(255, (tintArgb ushr 24) and 0xFF)
    val sa = solidA / 255f
    fun over(solid: Int, page: Int): Int = (solid * sa + page * (1f - sa)).roundToInt()
    val r = over(solidR, (pageArgb shr 16) and 0xFF)
    val g = over(solidG, (pageArgb shr 8) and 0xFF)
    val b = over(solidB, pageArgb and 0xFF)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

/** 报告路径改相对路径显示（相对应用数据目录，如 files/Logs/performance/…）；不在该目录下原样返回。 */
fun relativeReportPath(appDataDirPath: String, absolutePath: String): String {
    val prefix = appDataDirPath.trimEnd('/') + "/"
    return if (absolutePath.startsWith(prefix)) absolutePath.substring(prefix.length) else absolutePath
}

/**
 * /proc/self/maps 口径的 RIME 映射统计（纯函数，maps 文本由调用方传入）：
 * 只计路径落在 [roots] 下的映射（根边界按目录算，同名前缀目录不计）；
 * 同一文件多段映射按路径去重、区间求和；已删除映射不计；
 * LevelDB 名取映射路径父目录中以 .userdb 结尾者。
 */
fun parseRimeMappedFiles(mapsText: String, roots: List<String>): RimeMappedStats {
    val rangesByPath = LinkedHashMap<String, Long>()
    val leveldbNames = sortedSetOf<String>()
    for (rawLine in mapsText.lineSequence()) {
        val line = rawLine.trimEnd()
        if (line.isEmpty()) continue
        val parts = line.split(' ').filter { it.isNotEmpty() }
        if (parts.size < 6) continue
        val range = parts[0].split('-')
        if (range.size != 2) continue
        val start = range[0].toLongOrNull(16) ?: continue
        val end = range[1].toLongOrNull(16) ?: continue
        if (end <= start) continue
        val path = parts.subList(5, parts.size).joinToString(" ")
        if (path.endsWith(" (deleted)")) continue
        if (roots.none { root -> path == root || path.startsWith(root.trimEnd('/') + "/") }) continue
        rangesByPath[path] = (rangesByPath[path] ?: 0L) + (end - start)
        val parent = path.substringBeforeLast('/', "")
        val dirName = parent.substringAfterLast('/', "")
        if (dirName.endsWith(".userdb")) leveldbNames += dirName
    }
    return RimeMappedStats(rangesByPath.size, rangesByPath.values.sum(), leveldbNames.toList())
}

/** 视图数排除面板自身：窗口根视图总数减面板子树， floor 到 0。 */
fun excludePanelViews(totalViews: Int, panelViews: Int): Int = maxOf(0, totalViews - panelViews)
