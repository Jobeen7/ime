// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.input.stats.InputStats

/**
 * 输入统计屏的纯展示格式化（无 Android 依赖，可单测）。
 *
 * 空态一律显示“—”：typingMs 为 0 不等于“0 分钟”（慢速输入的间隙
 * 若都超过 5 秒则不计入打字时长），速度／准确率无数据时为 null，
 * 误触率＝误触修正数 ÷ 按键总数，0 按键时为“—”。
 *
 * 文案一律由调用方从资源解析后传进来（[StatsText]）：本文件
 * 不含任何写死的中文文案、不调 stringResource／getString。
 * 周期标签只有这一份映射，屏幕与分享图共用。
 */

/**
 * 已解析的统计文案束：调用方（Compose 层用 stringResource、
 * 分享图层用 Context.getString）解析一次，传给本文件各纯函数。
 */
data class StatsText(
    /** 周期标签：日／周／月／年（屏幕分段与分享图表头共用）。 */
    val periodDay: String,
    val periodWeek: String,
    val periodMonth: String,
    val periodYear: String,
    /** 速度格式，如 "%.0f 字／分钟"。 */
    val speedFormat: String,
    /** 五段位名，按段位序（炼气／筑基／金丹／元婴／化神）。 */
    val stageNames: List<String>,
    /** 已满级文案。 */
    val stageMax: String,
    /** 段位 EXP 格式，如 "%1$d / %2$d EXP"。 */
    val stageExpFormat: String,
    /** 分享短版标题（如应用内标题）。 */
    val reportTitle: String,
    /** 分享短版段位行格式，如 "%1$s Lv.%2$d · 累计 %3$d 字"。 */
    val reportRankFormat: String,
    /** 分享短版合计行格式，如 "提交 %1$d 次 · %2$d 字 · 按键 %3$d 次"。 */
    val reportTotalsFormat: String,
    /** 分享短版均速行格式，如 "平均速度：%1$s"。 */
    val reportAvgSpeedFormat: String,
    /** 分享短版极速行格式，如 "最快速度：%1$s"。 */
    val reportFastestFormat: String,
    /** 分享短版准确率行格式，如 "准确率（推断值）：%1$s"。 */
    val reportAccuracyFormat: String,
    /** 分享长版分段行格式，如 "分段：%1$s"。 */
    val reportPeriodFormat: String,
    /** 分享长版词长行格式，如 "词长分布：单字 %1$s · 双字词 %2$s · 多字词 %3$s"。 */
    val reportWordLenFormat: String,
    /** 分享长版误触率行格式，如 "误触率：%1$s"。 */
    val reportMistouchFormat: String,
    /** 分享长版键盘热力行格式，如 "键盘热力：%1$s"。 */
    val reportHeatFormat: String,
    /** 分享长版键盘热力空态行。 */
    val reportHeatEmpty: String,
    /** 空态文案（如"暂无数据"）。 */
    val noData: String,
)

/** 分段标签：WEEK 沿用滚动 7 天聚合，仅标签按参考写作“本周”。 */
fun segmentLabel(period: InputStats.Period, text: StatsText): String = when (period) {
    InputStats.Period.DAY -> text.periodDay
    InputStats.Period.WEEK -> text.periodWeek
    InputStats.Period.MONTH -> text.periodMonth
    InputStats.Period.YEAR -> text.periodYear
}

/** 速度：null → “—”，否则按传入的格式取整字／分钟。 */
fun formatSpeed(speed: Double?, speedFormat: String): String =
    speed?.let { speedFormat.format(it) } ?: "—"

/** 准确率：null → “—”，否则取整百分比。 */
fun formatAccuracy(accuracy: Double?): String =
    accuracy?.let { "%.0f%%".format(it * 100) } ?: "—"

/**
 * 误触率：误触修正数 ÷ 按键总数，保留 1 位小数；0 按键 → “—”。
 * 不用 1−准确率或删字数／按键数冒充（删除不一定都是误触修正）。
 */
fun formatMistouchRate(corrections: Long, keypresses: Long): String {
    if (keypresses <= 0L) return "—"
    return "%.1f%%".format(corrections * 100.0 / keypresses)
}

/**
 * 段位内 EXP 条文案：当前段位已获字数 ／ 到下一段位差距；
 * 已满级（化神期顶）显满级文案。分母取五阶阈值差距（新鲜用户
 * 炼气期为 0 / 2000），不是图示的 0 / 100——图示分母无 Jime
 * 对应物，交回等否决。
 */
fun stageExpText(rank: InputStats.Rank, text: StatsText): String {
    val next = rank.nextThreshold ?: return text.stageMax
    val cur = InputStats.stageFloor(rank.level)
    return text.stageExpFormat.format(rank.xp - cur, next - cur)
}

/**
 * 迅速评级（全局最快速度驱动；与段位统一用段位名，2026-10-31 Jobeen 定）。
 * 阈值（字／分钟）：化神≥400、元婴≥300、金丹≥200、筑基≥120、其余炼气；
 * 无数据为炼气期。段位名按 [StatsText.stageNames] 的段位序取。
 */
fun speedRating(speed: Double?, stageNames: List<String>): String = when {
    speed == null -> stageNames[0]
    speed >= 400.0 -> stageNames[4]
    speed >= 300.0 -> stageNames[3]
    speed >= 200.0 -> stageNames[2]
    speed >= 120.0 -> stageNames[1]
    else -> stageNames[0]
}

/**
 * 精准评级（本年准确率推断值驱动；与段位统一用段位名，2026-10-31 Jobeen 定）。
 * 阈值（推断准确率）：化神≥99%、元婴≥97%、金丹≥95%、筑基≥90%、其余炼气；
 * 无数据为炼气期。段位名按 [StatsText.stageNames] 的段位序取。
 */
fun accuracyRating(accuracy: Double?, stageNames: List<String>): String = when {
    accuracy == null -> stageNames[0]
    accuracy >= 0.99 -> stageNames[4]
    accuracy >= 0.97 -> stageNames[3]
    accuracy >= 0.95 -> stageNames[2]
    accuracy >= 0.90 -> stageNames[1]
    else -> stageNames[0]
}

/**
 * 短版分享报告：核心数（段位／累计／本期提交／字数／按键／
 * 速度／准确率推断值／最快）。只含聚合数字，不含输入内容。
 */
fun shortStatsReport(
    rank: InputStats.Rank,
    stats: InputStats.PeriodStats,
    fastest: Double?,
    text: StatsText,
): String {
    val t = stats.total
    return buildString {
        appendLine(text.reportTitle)
        appendLine(text.reportRankFormat.format(rank.name, rank.level + 1, rank.xp))
        appendLine(text.reportTotalsFormat.format(t.commits, t.chars, t.keypresses))
        appendLine(text.reportAvgSpeedFormat.format(formatSpeed(stats.avgSpeed, text.speedFormat)))
        appendLine(text.reportFastestFormat.format(formatSpeed(fastest, text.speedFormat)))
        append(
            text.reportAccuracyFormat.format(formatAccuracy(stats.accuracy)),
        )
    }
}

/**
 * 长版分享报告：短版全部内容＋词长三档＋误触率＋键盘热力前 5 键。
 * 只含聚合数字，不含输入内容。
 */
fun longStatsReport(
    periodLabel: String,
    rank: InputStats.Rank,
    stats: InputStats.PeriodStats,
    fastest: Double?,
    text: StatsText,
): String {
    val t = stats.total
    val single = t.wordLen1
    val double = t.wordLen2
    val multi = t.wordLen3 + t.wordLen4plus
    val wlTotal = single + double + multi
    fun pct(n: Long): String =
        if (wlTotal > 0L) "%.0f%%".format(n * 100.0 / wlTotal) else "0%"
    val heatTotal = stats.heat.values.sum()
    val topHeat = stats.heat.entries.sortedByDescending { it.value }.take(5)
    return buildString {
        appendLine(shortStatsReport(rank, stats, fastest, text))
        appendLine(text.reportPeriodFormat.format(periodLabel))
        appendLine(text.reportWordLenFormat.format(pct(single), pct(double), pct(multi)))
        appendLine(text.reportMistouchFormat.format(formatMistouchRate(t.corrections, t.keypresses)))
        if (heatTotal > 0L) {
            append(
                text.reportHeatFormat.format(
                    topHeat.joinToString(" · ") { (k, n) ->
                        "$k ${"%.0f%%".format(n * 100.0 / heatTotal)}"
                    },
                ),
            )
        } else {
            append(text.reportHeatEmpty)
        }
    }
}

/** 类别分布：标签＋数量＋占比（总量为 0 时为空表；零项不列出）。 */
data class CategoryShare(
    val label: String,
    val count: Long,
    val percent: Double,
)
