package com.jobeen.ime.ui.screen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.jobeen.ime.R
import com.jobeen.ime.input.stats.InputStats
import java.io.File
import java.io.FileOutputStream

/**
 * 输入统计分享图（2026-10-29 item-1 C）：Canvas 手绘摘要位图，
 * 经 FileProvider 分享；图上只有聚合数字（段位、提交、字数、
 * 速度、准确率、词长／码长分布计数、键盘热力、类别热力、
 * 按方案分），绝无输入内容。
 *
 * S10 一图分享（2026-11-30）：固定整图改为多选模块拼图——
 * 图片由表头（标题＋周期）＋选中模块＋隐私脚注拼成，总高由
 * 选中模块累加（见 [imageHeight]，与 Canvas 绘制分离，可单测）；
 * 绘制顺序固定为 [StatModule] 的枚举顺序，与集合传入顺序无关。
 * 图片独有的「类别热力」「按方案分」先漏列，后按 Jobeen 决定
 * 补回为可选项（默认勾选，屏幕上找不到对应卡）。
 */
object InputStatsImage {

    private const val WIDTH = 1080

    /** 表头高：标题基线 120，周期基线 200，内容自 310 起。 */
    internal const val HEADER_HEIGHT = 310f

    /** 脚注高：隐私行基线在总高 −80 处。 */
    internal const val FOOTER_HEIGHT = 110f

    /** 相邻模块之间的间距。 */
    internal const val MODULE_GAP = 60f

    /** 与屏幕 LazyColumn 的卡一一对应的可分享模块。 */
    enum class StatModule {
        /** Hero 卡：段位／EXP 条／准确率。 */
        HERO,

        /** 分段四项卡：上屏／字数／击键／误触率。 */
        TOTALS,

        /** 类别热力：图片独有，各类别计数＋占比条（只画非零类别）。 */
        CATEGORY_HEAT,

        /** 速度卡：极速／均速。 */
        SPEED,

        /** 词长分布卡：单字／双字词／多字词计数＋占比（只画计数，不画词例）。 */
        WORD_LEN,

        /** 码长分布卡：一至四码／五码以上占比（向前采集，无数据显空态）。 */
        CODE_LEN,

        /** 键盘热力卡：QWERTY 网格每键占比。 */
        KEYBOARD_HEAT,

        /** 按方案分：图片独有，每方案上屏数＋字数。 */
        BY_SCHEME,
    }

    private const val HERO_HEIGHT = 250f
    private const val TOTALS_HEIGHT = 280f
    private const val SPEED_HEIGHT = 140f
    private const val WORD_LEN_HEIGHT = 380f
    private const val CODE_LEN_HEIGHT = 150f

    /** 键盘热力高：标题 80 ＋ 每行 70 ＋ 底边 10（行数跟热力网格走；
     *  各主布局网格均为 4 行，高不变，见 heatGridForLayout）。 */
    internal val KEYBOARD_HEAT_HEIGHT: Float
        get() = 80f + 70f * InputStats.HEAT_GRID.size + 10f

    /** 类别热力高：标题 80 ＋ 每类 100 ＋ 底边 10（只计非零类别）。 */
    internal fun categoryHeatHeight(stats: InputStats.PeriodStats): Float {
        val count = InputStats.Category.entries.count { (stats.categories[it.name] ?: 0L) > 0L }
        return 80f + 100f * count + 10f
    }

    /** 按方案分高：标题 80 ＋ 每方案 70 ＋ 底边 10。 */
    internal fun bySchemeHeight(stats: InputStats.PeriodStats): Float =
        80f + 70f * stats.schemes.size + 10f

    private const val LEFT = 80f

    /** 单个模块的绘制高度（纯函数，不碰 Canvas；两栏高度跟数据走）。 */
    fun moduleHeight(module: StatModule, stats: InputStats.PeriodStats): Float = when (module) {
        StatModule.HERO -> HERO_HEIGHT
        StatModule.TOTALS -> TOTALS_HEIGHT
        StatModule.CATEGORY_HEAT -> categoryHeatHeight(stats)
        StatModule.SPEED -> SPEED_HEIGHT
        StatModule.WORD_LEN -> WORD_LEN_HEIGHT
        StatModule.CODE_LEN -> CODE_LEN_HEIGHT
        StatModule.KEYBOARD_HEAT -> KEYBOARD_HEAT_HEIGHT
        StatModule.BY_SCHEME -> bySchemeHeight(stats)
    }

    /**
     * 拼图总高（纯函数）：表头＋脚注＋各选中模块高之和＋模块间间距。
     * 空集只剩表头＋脚注，不绘任何模块。
     */
    fun imageHeight(modules: Set<StatModule>, stats: InputStats.PeriodStats): Float {
        if (modules.isEmpty()) return HEADER_HEIGHT + FOOTER_HEIGHT
        var sum = 0f
        for (module in modules) sum += moduleHeight(module, stats)
        return HEADER_HEIGHT + FOOTER_HEIGHT + sum + MODULE_GAP * (modules.size - 1)
    }

    private class Paints(
        val title: Paint,
        val text: Paint,
        val small: Paint,
        val barBg: Paint,
        val bar: Paint,
    )

    fun renderToFile(
        context: Context,
        period: InputStats.Period,
        stats: InputStats.PeriodStats,
        rank: InputStats.Rank,
        fastest: Double?,
        modules: Set<StatModule>,
    ): File? = runCatching {
        val height = imageHeight(modules, stats).toInt()
        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paints = Paints(
            title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 64f
                isFakeBoldText = true
            },
            text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 44f
            },
            small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.GRAY
                textSize = 34f
            },
            barBg = Paint().apply { color = Color.LTGRAY },
            bar = Paint().apply { color = Color.rgb(46, 125, 50) },
        )
        // 表头：标题＋周期（恒绘）。
        var y = 120f
        canvas.drawText(context.getString(R.string.input_stats_title), LEFT, y, paints.title)
        y += 80f
        val periodLabel = when (period) {
            InputStats.Period.DAY -> context.getString(R.string.stats_img_period_day)
            InputStats.Period.WEEK -> context.getString(R.string.stats_img_period_week)
            InputStats.Period.MONTH -> context.getString(R.string.stats_img_period_month)
            InputStats.Period.YEAR -> context.getString(R.string.stats_img_period_year)
        }
        canvas.drawText(periodLabel, LEFT, y, paints.text)
        y = HEADER_HEIGHT
        // 模块：按枚举顺序拼，集合顺序不影响排版。
        var first = true
        for (module in StatModule.entries) {
            if (module !in modules) continue
            if (!first) y += MODULE_GAP
            first = false
            y = when (module) {
                StatModule.HERO -> drawHero(canvas, y, context, paints, stats, rank)
                StatModule.TOTALS -> drawTotals(canvas, y, context, paints, stats)
                StatModule.CATEGORY_HEAT -> drawCategoryHeat(canvas, y, context, paints, stats)
                StatModule.SPEED -> drawSpeed(canvas, y, context, paints, stats, fastest)
                StatModule.WORD_LEN -> drawWordLen(canvas, y, context, paints, stats)
                StatModule.CODE_LEN -> drawCodeLen(canvas, y, context, paints, stats)
                StatModule.KEYBOARD_HEAT -> drawKeyboardHeat(canvas, y, context, paints, stats)
                StatModule.BY_SCHEME -> drawByScheme(canvas, y, context, paints, stats)
            }
        }
        // 脚注：隐私行（恒绘）。
        canvas.drawText(
            context.getString(R.string.stats_img_privacy),
            LEFT, height - 80f, paints.small,
        )
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "input-stats.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        file
    }.getOrNull()

    /** Hero：段位行基线 y+70，EXP 条 y+140..y+164，准确率行基线 y+234。 */
    private fun drawHero(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
        rank: InputStats.Rank,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_img_rank, rank.name, rank.xp), LEFT, y + 70f, paints.text)
        canvas.drawRect(RectF(LEFT, y + 140f, WIDTH - LEFT, y + 164f), paints.barBg)
        canvas.drawRect(
            RectF(LEFT, y + 140f, LEFT + (WIDTH - 160f) * rank.progress.toFloat(), y + 164f),
            paints.bar,
        )
        canvas.drawText(
            context.getString(R.string.stats_img_accuracy, stats.accuracy?.let { "%.1f%%".format(it * 100) } ?: "—"),
            LEFT, y + 234f, paints.text,
        )
        return y + HERO_HEIGHT
    }

    /** 分段四项：上屏／字数／击键／误触率，各一行（基线 y+60 起，行距 70）。 */
    private fun drawTotals(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        val t = stats.total
        val lines = listOf(
            context.getString(R.string.stats_commits) to if (t.commits == 0L) "—" else "${t.commits}",
            context.getString(R.string.stats_chars) to if (t.chars == 0L) "—" else "${t.chars}",
            context.getString(R.string.stats_keypresses) to if (t.keypresses == 0L) "—" else "${t.keypresses}",
            context.getString(R.string.stats_mistouch_rate) to formatMistouchRate(t.corrections, t.keypresses),
        )
        for ((index, line) in lines.withIndex()) {
            canvas.drawText("${line.first}：${line.second}", LEFT, y + 60f + 70f * index, paints.text)
        }
        return y + TOTALS_HEIGHT
    }

    /** 速度：极速／均速，各一行（基线 y+60 起，行距 70）。 */
    private fun drawSpeed(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
        fastest: Double?,
    ): Float {
        canvas.drawText(
            "${context.getString(R.string.stats_fastest)}：${formatSpeed(fastest)}",
            LEFT, y + 60f, paints.text,
        )
        canvas.drawText(
            "${context.getString(R.string.stats_avg_speed)}：${formatSpeed(stats.avgSpeed)}",
            LEFT, y + 130f, paints.text,
        )
        return y + SPEED_HEIGHT
    }

    /**
     * 词长分布：标题基线 y+64，三档各一行（行顶 y+80 起，行距 100；
     * 标签基线行顶 +44，占比条行顶 +64..+92）。只画计数与占比，不画词例。
     */
    private fun drawWordLen(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_word_len_dist), LEFT, y + 64f, paints.title)
        val t = stats.total
        val single = t.wordLen1
        val double = t.wordLen2
        val multi = t.wordLen3 + t.wordLen4plus
        val total = single + double + multi
        val rows = listOf(
            Triple(context.getString(R.string.stats_word_len_1), single, total),
            Triple(context.getString(R.string.stats_word_len_2), double, total),
            Triple(context.getString(R.string.stats_word_len_multi), multi, total),
        )
        for ((index, row) in rows.withIndex()) {
            val (label, count, all) = row
            val rowTop = y + 80f + 100f * index
            val pct = if (all > 0L) "%.0f%%".format(count * 100.0 / all) else "0%"
            canvas.drawText("$label $count · $pct", LEFT, rowTop + 44f, paints.text)
            canvas.drawRect(RectF(LEFT, rowTop + 64f, WIDTH - LEFT, rowTop + 92f), paints.barBg)
            if (all > 0L && count > 0L) {
                canvas.drawRect(
                    RectF(LEFT, rowTop + 64f, LEFT + (WIDTH - 160f) * count.toFloat() / all.toFloat(), rowTop + 92f),
                    paints.bar,
                )
            }
        }
        return y + WORD_LEN_HEIGHT
    }

    /**
     * 码长分布五档计数（一至四码／五码以上，与屏上诊断卡收起态
     * 同口径；纯函数可单测）。入参为十档原始计数，缺档按 0。
     */
    internal fun codeLenSegments(codeLen: List<Long>): List<Long> = listOf(
        codeLen.getOrNull(0) ?: 0L,
        codeLen.getOrNull(1) ?: 0L,
        codeLen.getOrNull(2) ?: 0L,
        codeLen.getOrNull(3) ?: 0L,
        codeLen.drop(4).sum(),
    )

    /**
     * 码长分布：标题基线 y+64，五档占比一行（基线 y+134）；
     * 向前采集无数据时同位置显空态。
     */
    private fun drawCodeLen(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_code_len_dist), LEFT, y + 64f, paints.title)
        val segments = codeLenSegments(stats.total.codeLen)
        val total = segments.sum()
        val line = if (total <= 0L) {
            context.getString(R.string.stats_no_data)
        } else {
            val labels = listOf(
                R.string.stats_code_len_1,
                R.string.stats_code_len_2,
                R.string.stats_code_len_3,
                R.string.stats_code_len_4,
                R.string.stats_code_len_5plus,
            )
            labels.indices.joinToString(" · ") { i ->
                "${context.getString(labels[i])} " +
                    "%.0f%%".format(segments[i] * 100.0 / total)
            }
        }
        canvas.drawText(line, LEFT, y + 134f, paints.text)
        return y + CODE_LEN_HEIGHT
    }

    /** 键盘热力：标题基线 y+64，网格每行一行（行顶 y+80 起，行距 70）。 */
    private fun drawKeyboardHeat(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_keyboard_heat), LEFT, y + 64f, paints.title)
        val heatTotal = stats.heat.values.sum()
        // 网格跟当期多数布局（与屏上热力卡同一口径，见 dominantLayout）。
        for ((rowIndex, rowKeys) in InputStats.heatGridForLayout(
            InputStats.dominantLayout(stats.layoutPresses, stats.lastLayout),
        ).withIndex()) {
            val rowText = rowKeys.joinToString(" · ") { key ->
                val n = stats.heat[key] ?: 0L
                val pct = if (heatTotal > 0L) "%.0f%%".format(n * 100.0 / heatTotal) else "0%"
                "${InputStats.heatDisplayLabel(key)} $pct"
            }
            canvas.drawText(rowText, LEFT, y + 80f + 70f * rowIndex + 44f, paints.text)
        }
        return y + KEYBOARD_HEAT_HEIGHT
    }

    /**
     * 类别热力：标题基线 y+64；每类一行（行顶 y+80 起，行距 100；
     * 标签基线行顶 +44，占比条行顶 +64..+92）。只画非零类别。
     */
    private fun drawCategoryHeat(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_img_category_heat), LEFT, y + 64f, paints.title)
        val max = stats.categories.values.maxOrNull() ?: 0L
        var index = 0
        if (max > 0L) {
            for (cat in InputStats.Category.entries) {
                val n = stats.categories[cat.name] ?: 0L
                if (n <= 0L) continue
                val rowTop = y + 80f + 100f * index
                canvas.drawText("${cat.label} $n", LEFT, rowTop + 44f, paints.text)
                canvas.drawRect(RectF(LEFT, rowTop + 64f, WIDTH - LEFT, rowTop + 92f), paints.barBg)
                canvas.drawRect(
                    RectF(LEFT, rowTop + 64f, LEFT + (WIDTH - 160f) * n.toFloat() / max.toFloat(), rowTop + 92f),
                    paints.bar,
                )
                index++
            }
        }
        return y + categoryHeatHeight(stats)
    }

    /**
     * 按方案分：标题基线 y+64；每方案一行（行顶 y+80 起，行距 70；
     * 文本基线行顶 +44）。方案 id 为空时显示“未知方案”。
     */
    private fun drawByScheme(
        canvas: Canvas,
        y: Float,
        context: Context,
        paints: Paints,
        stats: InputStats.PeriodStats,
    ): Float {
        canvas.drawText(context.getString(R.string.stats_img_by_scheme), LEFT, y + 64f, paints.title)
        for ((index, entry) in stats.schemes.entries.withIndex()) {
            val (id, c) = entry
            canvas.drawText(
                context.getString(
                    R.string.stats_img_scheme_line,
                    id.ifBlank { context.getString(R.string.stats_unknown_scheme) },
                    c.commits,
                    c.chars,
                ),
                LEFT, y + 80f + 70f * index + 44f, paints.text,
            )
        }
        return y + bySchemeHeight(stats)
    }
}
