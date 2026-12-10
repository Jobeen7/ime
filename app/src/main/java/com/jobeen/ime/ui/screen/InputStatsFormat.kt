// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.input.stats.InputStats
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.ui.graphics.Color
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.input.keyboard.key.KeyDef

/**
 * 输入统计屏的纯展示格式化（无 Android 依赖，可单测）。
 *
 * 空态一律显示“—”：typingMs 为 0 不等于“0 分钟”（慢速输入的间隙
 * 若都超过 5 秒则不计入打字时长），速度／准确率无数据时为 null，
 * 误触率＝误触修正数 ÷ 按键总数，0 按键时为“—”。
 */

/** 分段标签：WEEK 沿用滚动 7 天聚合，仅标签按参考写作“本周”。 */
fun segmentLabel(period: InputStats.Period): String = when (period) {
    InputStats.Period.DAY -> "今日"
    InputStats.Period.WEEK -> "本周"
    InputStats.Period.MONTH -> "本月"
    InputStats.Period.YEAR -> "今年"
}

/** 速度：null → “—”，否则取整字／分钟。 */
fun formatSpeed(speed: Double?): String =
    speed?.let { "%.0f 字／分钟".format(it) } ?: "—"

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
 * 输入用时：0 → “—”；<1 分钟按秒，<1 小时按分钟（1 位小数，
 * 整数去尾零），否则按小时。打字时长只累计按键间隔≤5 秒的
 * 段，0 不等于“0 分钟”。
 */
fun formatTypingMinutes(typingMs: Long): String {
    if (typingMs <= 0L) return "—"
    if (typingMs < 60_000L) return "${typingMs / 1000} 秒"
    if (typingMs < 3_600_000L) return "${trimOneDecimal(typingMs / 60_000.0)} 分"
    return "${trimOneDecimal(typingMs / 3_600_000.0)} 小时"
}

/** 1 位小数去尾零（9.0 → “9”，1.5 → “1.5”）。 */
private fun trimOneDecimal(value: Double): String =
    "%.1f".format(value).trimEnd('0').trimEnd('.')

/** 比率：null → “—”，否则 1 位小数百分比。 */
fun formatPercent1(ratio: Double?): String =
    ratio?.let { "%.1f%%".format(it * 100) } ?: "—"

/** 小数：null → “—”，否则 2 位小数。 */
fun formatDecimal2(value: Double?): String =
    value?.let { "%.2f".format(it) } ?: "—"

/** 月日：“20261210”→“12/10”（日期键非 8 位时原样返回）。 */
fun formatMonthDay(dateKey: String): String =
    if (dateKey.length == 8) "${dateKey.substring(4, 6)}/${dateKey.substring(6, 8)}" else dateKey

/** 会话时间：当日显“今天 HH:mm”，否则“MM/dd HH:mm”。 */
fun formatSessionTime(startMs: Long, nowMs: Long): String {
    val start = Calendar.getInstance().apply { timeInMillis = startMs }
    val now = Calendar.getInstance().apply { timeInMillis = nowMs }
    val hm = "%02d:%02d".format(start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE))
    val sameDay = start.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
        start.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    return if (sameDay) {
        "今天 $hm"
    } else {
        "${SimpleDateFormat("MM/dd", Locale.US).format(Date(startMs))} $hm"
    }
}

/** 秒数：1 位小数秒；0 → “—”（会话条“10字·6.5秒”用）。 */
fun formatSeconds1(typingMs: Long): String =
    if (typingMs <= 0L) "—" else "%.1f秒".format(typingMs / 1000.0)

/** 热力格键面色（皮肤上色用）：按变体取皮肤的键面色／键字色，
 * 与键盘实取色链同口径（BaseKeyboard 预览弹窗：AltForeground
 * 同 Normal，None 面透明、字 keyText）。 */
fun heatKeyFaceColors(
    variant: KeyDef.Appearance.Variant,
    skin: KeyboardColors.ColorScheme,
): Pair<Color, Color> = when (variant) {
    KeyDef.Appearance.Variant.Normal,
    KeyDef.Appearance.Variant.AltForeground -> Color(skin.keyBackground) to Color(skin.keyText)
    KeyDef.Appearance.Variant.Alternative -> Color(skin.specialKeyBackground) to Color(skin.specialKeyText)
    KeyDef.Appearance.Variant.Accent -> Color(skin.accentKeyBackground) to Color(skin.accentKeyText)
    KeyDef.Appearance.Variant.None -> Color.Transparent to Color(skin.keyText)
}

/**
 * 热力格底色：未点击原样键面色；已点击按次数占最高键的比例把主题
 * 强调色叠在键面上（0.20＋0.40×比例，下限 0.20 保证低频与未点击
 * 在肉眼上可区分，另有色相不同）。source-over 手算（本版 Compose
 * 无 compositeOver）。
 */
fun heatCellColor(base: Color, fraction: Float, primary: Color): Color {
    if (fraction <= 0f) return base
    val fgA = 0.20f + 0.40f * fraction.coerceIn(0f, 1f)
    val bgA = base.alpha
    val outA = fgA + bgA * (1 - fgA)
    if (outA <= 0f) return Color.Transparent
    return Color(
        red = (primary.red * fgA + base.red * bgA * (1 - fgA)) / outA,
        green = (primary.green * fgA + base.green * bgA * (1 - fgA)) / outA,
        blue = (primary.blue * fgA + base.blue * bgA * (1 - fgA)) / outA,
        alpha = outA,
    )
}

/**
 * 段位内 EXP 条文案：当前段位已获字数 ／ 到下一段位差距；
 * 已满级（化神期顶）显“已满级”。分母取五阶阈值差距（新鲜用户
 * 炼气期为 0 / 2000），不是图示的 0 / 100——图示分母无 Jime
 * 对应物，交回等否决。
 */
fun stageExpText(rank: InputStats.Rank): String {
    val next = rank.nextThreshold ?: return "已满级"
    val cur = InputStats.stageFloor(rank.level)
    return "${rank.xp - cur} / ${next - cur} EXP"
}

/**
 * 迅速评级（全局最快速度驱动；与段位统一用段位名，2026-10-31 Jobeen 定）。
 * 阈值（字／分钟）：化神≥400、元婴≥300、金丹≥200、筑基≥120、其余炼气；
 * 无数据为炼气期。
 */
fun speedRating(speed: Double?): String = when {
    speed == null -> "炼气期"
    speed >= 400.0 -> "化神期"
    speed >= 300.0 -> "元婴期"
    speed >= 200.0 -> "金丹期"
    speed >= 120.0 -> "筑基期"
    else -> "炼气期"
}

/**
 * 精准评级（本年准确率推断值驱动；与段位统一用段位名，2026-10-31 Jobeen 定）。
 * 阈值（推断准确率）：化神≥99%、元婴≥97%、金丹≥95%、筑基≥90%、其余炼气；
 * 无数据为炼气期。
 */
fun accuracyRating(accuracy: Double?): String = when {
    accuracy == null -> "炼气期"
    accuracy >= 0.99 -> "化神期"
    accuracy >= 0.97 -> "元婴期"
    accuracy >= 0.95 -> "金丹期"
    accuracy >= 0.90 -> "筑基期"
    else -> "炼气期"
}

/**
 * 短版分享报告：核心数（段位／累计／本期提交／字数／按键／
 * 速度／准确率推断值／最快）。只含聚合数字，不含输入内容。
 */
fun shortStatsReport(
    rank: InputStats.Rank,
    stats: InputStats.PeriodStats,
    fastest: Double?,
): String {
    val t = stats.total
    return buildString {
        appendLine("Jime 输入统计")
        appendLine("段位：${rank.name} Lv.${rank.level + 1} · 累计 ${rank.xp} 字")
        appendLine("提交 ${t.commits} 次 · ${t.chars} 字 · 按键 ${t.keypresses} 次")
        appendLine("平均速度：" + (stats.avgSpeed?.let { "%.0f 字／分钟".format(it) } ?: "—"))
        appendLine("最快速度：" + (fastest?.let { "%.0f 字／分钟".format(it) } ?: "—"))
        append(
            "准确率（推断值）：" +
                (stats.accuracy?.let { "%.0f%%".format(it * 100) } ?: "—"),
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
        appendLine(shortStatsReport(rank, stats, fastest))
        appendLine("分段：$periodLabel")
        appendLine("词长分布：单字 ${pct(single)} · 双字词 ${pct(double)} · 多字词 ${pct(multi)}")
        appendLine("误触率：" + formatMistouchRate(t.corrections, t.keypresses))
        if (heatTotal > 0L) {
            append(
                "键盘热力：" + topHeat.joinToString(" · ") { (k, n) ->
                    "$k ${"%.0f%%".format(n * 100.0 / heatTotal)}"
                },
            )
        } else {
            append("键盘热力：暂无数据")
        }
    }
}

