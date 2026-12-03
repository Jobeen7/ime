// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.input.stats.InputStats
import com.jobeen.ime.ui.screen.StatsText
import com.jobeen.ime.ui.screen.accuracyRating
import com.jobeen.ime.ui.screen.formatAccuracy
import com.jobeen.ime.ui.screen.formatMistouchRate
import com.jobeen.ime.ui.screen.formatSpeed
import com.jobeen.ime.ui.screen.longStatsReport
import com.jobeen.ime.ui.screen.shortStatsReport
import com.jobeen.ime.ui.screen.speedRating
import com.jobeen.ime.ui.screen.stageExpText
import com.jobeen.ime.ui.screen.segmentLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 输入统计屏展示格式化：分段标签、时长、速度、准确率、段位说明、类别分布。 */
class InputStatsFormatTest {

    // 与生产侧 statsText() 相同的文案值（见 InputStatsScreen.kt）。
    private val text = StatsText(
        periodDay = "今日",
        periodWeek = "本周",
        periodMonth = "本月",
        periodYear = "今年",
        speedFormat = "%.0f 字／分钟",
        stageNames = listOf("炼气期", "筑基期", "金丹期", "元婴期", "化神期"),
        stageMax = "已满级",
        stageExpFormat = "%1\$d / %2\$d EXP",
        reportTitle = "输入统计",
        reportRankFormat = "%1\$s Lv.%2\$d · 累计 %3\$d 字",
        reportTotalsFormat = "提交 %1\$d 次 · %2\$d 字 · 按键 %3\$d 次",
        reportAvgSpeedFormat = "平均速度：%1\$s",
        reportFastestFormat = "最快速度：%1\$s",
        reportAccuracyFormat = "准确率（推断值）：%1\$s",
        reportPeriodFormat = "分段：%1\$s",
        reportWordLenFormat = "词长分布：单字 %1\$s · 双字词 %2\$s · 多字词 %3\$s",
        reportMistouchFormat = "误触率：%1\$s",
        reportHeatFormat = "键盘热力：%1\$s",
        reportHeatEmpty = "键盘热力：暂无数据",
        noData = "暂无数据",
    )

    @Test
    fun segmentLabels_matchReferenceSegments() {
        assertEquals("今日", segmentLabel(InputStats.Period.DAY, text))
        assertEquals("本周", segmentLabel(InputStats.Period.WEEK, text))
        assertEquals("本月", segmentLabel(InputStats.Period.MONTH, text))
        assertEquals("今年", segmentLabel(InputStats.Period.YEAR, text))
    }


    @Test
    fun speedAndAccuracy_nullIsEmpty() {
        assertEquals("—", formatSpeed(null, text.speedFormat))
        assertEquals("123 字／分钟", formatSpeed(123.4, text.speedFormat))
        assertEquals("—", formatAccuracy(null))
        assertEquals("86%", formatAccuracy(0.856))
    }



    @Test
    fun stageExpText_fiveStagesAndFull() {
        // 炼气期：段内 1000 / 差距 2000（不是图示 0 / 100）。
        assertEquals(
            "1000 / 2000 EXP",
            stageExpText(InputStats.Rank("炼气期", 0, 0.5, 1000L, 2000L), text),
        )
        // 筑基期：段内＝终身 − 下限（3000 − 2000＝1000），差距 6000。
        assertEquals(
            "1000 / 6000 EXP",
            stageExpText(InputStats.Rank("筑基期", 1, 0.0, 3000L, 8000L), text),
        )
        assertEquals(
            "已满级",
            stageExpText(InputStats.Rank("化神期", 4, 1.0, 150000L, null), text),
        )
    }

    @Test
    fun ratings_thresholdsAndZeroStateDefaults() {
        // 2026-10-31 Jobeen 定：评级与段位统一用段位名，无数据为炼气期。
        assertEquals("炼气期", speedRating(null, text.stageNames))
        assertEquals("炼气期", accuracyRating(null, text.stageNames))
        assertEquals("化神期", speedRating(400.0, text.stageNames))
        assertEquals("元婴期", speedRating(300.0, text.stageNames))
        assertEquals("金丹期", speedRating(200.0, text.stageNames))
        assertEquals("筑基期", speedRating(120.0, text.stageNames))
        assertEquals("炼气期", speedRating(60.0, text.stageNames))
        assertEquals("炼气期", speedRating(59.9, text.stageNames))
        assertEquals("化神期", accuracyRating(0.99, text.stageNames))
        assertEquals("元婴期", accuracyRating(0.97, text.stageNames))
        assertEquals("金丹期", accuracyRating(0.95, text.stageNames))
        assertEquals("筑基期", accuracyRating(0.90, text.stageNames))
        assertEquals("炼气期", accuracyRating(0.80, text.stageNames))
        assertEquals("炼气期", accuracyRating(0.79, text.stageNames))
    }

    @Test
    fun shareReports_shortAndLongContainAggregatesOnly() {
        val rank = InputStats.Rank("炼气期", 0, 0.5, 1000L, 2000L)
        val total = InputStats.Counters(
            commits = 10, chars = 25, keypresses = 40, deletes = 5,
            typingMs = 60000, wordLen1 = 4, wordLen2 = 3, wordLen3 = 2,
            wordLen4plus = 1, corrections = 2,
        )
        val stats = InputStats.PeriodStats(
            total = total, schemes = emptyMap(), hours = List(24) { 0L },
            categories = emptyMap(), avgSpeed = 25.0, accuracy = 25.0 / 30.0,
            heat = mapOf("q" to 6L, "w" to 2L),
        )
        val short = shortStatsReport(rank, stats, 120.0, text)
        assertTrue(short.contains("炼气期 Lv.1"))
        assertTrue(short.contains("累计 1000 字"))
        assertTrue(short.contains("120 字／分钟"))
        val long = longStatsReport("今日", rank, stats, 120.0, text)
        assertTrue(long.contains("分段：今日"))
        // 多字词＝三字＋四字以上＝3／10＝30%。
        assertTrue(long.contains("多字词 30%"))
        assertTrue(long.contains("误触率：5.0%"))
        assertTrue(long.contains("键盘热力：q 75%"))
    }

    @Test
    fun mistouchRate_correctionsOverKeypressesAndZeroIsEmpty() {
        assertEquals("—", formatMistouchRate(0L, 0L))
        assertEquals("0.0%", formatMistouchRate(0L, 50L))
        assertEquals("1.0%", formatMistouchRate(1L, 100L))
        assertEquals("33.3%", formatMistouchRate(1L, 3L))
    }
}
