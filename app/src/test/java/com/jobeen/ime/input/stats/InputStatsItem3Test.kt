// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.stats

import com.jobeen.ime.input.keyboard.key.KeyDef
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 输入统计第 3 项（2026-12-10 施工单 16 第 3 项，对齐对端录屏）：
 * 近 30 天／累计双卡、个人巅峰纪录、活跃日历（52 周）、历史速度趋势
 * （近 50 次）、速度区间分布、底部会话条——全部是已存逐日数据的
 * 纯函数聚合，外加最小向前采集（爆发峰值、最近会话、逐日布局按键数）。
 * 无数据源的项界面显“—”，这里不测（见 InputStatsScreen）。
 *
 * 口径（见施工单 16 第 3 项）：
 * - 30 天窗＝today-29..today（含两端）；总计＝全部逐日记录。
 * - 速度样本：chars≥50 且 typingMs>0 的日；速度＝chars×60000/typingMs。
 * - 活跃日历：52 周×7 天，末周含 today；5 档按窗口内日最大字数的四分位。
 * - 爆发窗口 (now-15s, now]／(now-60s, now]，左开右闭。
 * - 会话边界：按键间隔 >30s；会话只在 chars>0 时落盘。
 * - 主布局：当期布局按键数多者胜，平票用 lastLayout，皆无则 null。
 */
class InputStatsItem3Test {

    private fun wallMs(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, day, hour, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private var wall = 0L
    private var clock = 0L

    private fun setup(nowWall: Long, nowClock: Long) {
        InputStats.resetForTest()
        wall = nowWall
        clock = nowClock
        InputStats.wallMs = { wall }
        InputStats.clockMs = { clock }
    }

    /** 手算夹具：11-01（窗外）500 字、11-09（窗外）400 字、12-01 100 字、12-02 200 字、12-08 50 字、12-10 150 字。 */
    private fun daysFixture(): Map<String, InputStats.DayRecord> = mapOf(
        "20261101" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 50, chars = 500, keypresses = 1500, deletes = 10, typingMs = 300_000, corrections = 2),
        ),
        "20261109" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 40, chars = 400, keypresses = 1200, deletes = 0, typingMs = 240_000, corrections = 0),
        ),
        "20261201" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 10, chars = 100, keypresses = 300, deletes = 5, typingMs = 60_000, corrections = 3),
        ),
        "20261202" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 20, chars = 200, keypresses = 600, deletes = 0, typingMs = 240_000, corrections = 0),
        ),
        "20261208" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 5, chars = 50, keypresses = 150, deletes = 5, typingMs = 120_000, corrections = 1),
        ),
        "20261210" to InputStats.DayRecord(
            total = InputStats.Counters(commits = 15, chars = 150, keypresses = 450, deletes = 0, typingMs = 180_000, corrections = 0),
        ),
    )

    @Test
    fun summaryLast30Days_windowIsTodayMinus29() {
        val s = InputStats.summaryLast30Days(daysFixture(), "20261210")
        // 窗内 12-01＋12-02＋12-08＋12-10：500 字／4 天／日均 125／600000ms／
        // 键准 500/(500+10)／纠错 4；窗外 11-01、11-09 不计。
        assertEquals(500L, s.chars)
        assertEquals(4, s.activeDays)
        assertEquals(125.0, s.avgCharsPerDay, 0.001)
        assertEquals(600_000L, s.typingMs)
        assertEquals(0.9804, s.accuracy!!, 0.0001)
        assertEquals(4L, s.corrections)
    }

    @Test
    fun summaryTotal_coversAllDaysAndLongestStreak() {
        val s = InputStats.summaryTotal(daysFixture())
        assertEquals(1400L, s.chars)
        assertEquals(6, s.totalDays)
        assertEquals(233.333, s.avgCharsPerDay, 0.001)
        assertEquals(1_140_000L, s.typingMs)
        // 连续日：12-01＋12-02 两天最长；其余皆孤日。
        assertEquals(2, s.longestStreakDays)
    }

    @Test
    fun peakDayChars_isMaxDay() {
        assertEquals("20261101" to 500L, InputStats.peakDayChars(daysFixture()))
    }

    @Test
    fun activityCalendar_52WeeksEndingTodayWithQuartileLevels() {
        val weeks = InputStats.activityCalendar(daysFixture(), "20261210")
        assertEquals(52, weeks.size)
        assertTrue(weeks.all { it.size == 7 })
        assertEquals("20251215", weeks.first().first().dateKey)
        assertEquals("20261213", weeks.last().last().dateKey)
        // 窗口内日最大 500 字：L1 (0,125]、L2 (125,250]、L3 (250,375]、L4 (375,500]。
        val byKey = weeks.flatten().associateBy { it.dateKey }
        assertEquals(150L, byKey["20261210"]!!.chars)
        assertEquals(2, byKey["20261210"]!!.level)
        assertEquals(4, byKey["20261101"]!!.level)
        assertEquals(1, byKey["20261208"]!!.level)
        assertEquals(0L, byKey["20261203"]!!.chars)
        assertEquals(0, byKey["20261203"]!!.level)
    }

    @Test
    fun speedSamples_onlyDaysWithEnoughCharsAndTypingTime() {
        val samples = InputStats.speedSamples(daysFixture())
        assertEquals(
            listOf(
                InputStats.SpeedSample("20261101", 100.0),
                InputStats.SpeedSample("20261109", 100.0),
                InputStats.SpeedSample("20261201", 100.0),
                InputStats.SpeedSample("20261202", 50.0),
                InputStats.SpeedSample("20261208", 25.0),
                InputStats.SpeedSample("20261210", 50.0),
            ),
            samples,
        )
    }

    @Test
    fun speedTrendAverages_last10AndLast50() {
        val (avg10, avg50) = InputStats.speedTrendAverages(InputStats.speedSamples(daysFixture()))
        // 6 个样本 (100+100+100+50+25+50)/6＝70.833。
        assertEquals(70.833, avg10!!, 0.001)
        assertEquals(70.833, avg50!!, 0.001)
        assertEquals(null to null, InputStats.speedTrendAverages(emptyList()))
    }

    @Test
    fun speedDistribution_nineBuckets() {
        // <50:1（25）、50:2、100:3，其余 0。
        assertEquals(listOf(1, 2, 0, 0, 0, 0, 3, 0, 0), InputStats.speedDistribution(InputStats.speedSamples(daysFixture())))
    }

    @Test
    fun burstWindowSums_leftOpenRightClosed() {
        val events = listOf(1000L to 5L, 5000L to 3L, 14000L to 4L, 20000L to 10L)
        val (w15, w60) = InputStats.burstWindowSums(events, 20000L)
        // 15s 窗 (5000, 20000]：5000 整点事件不计，4+10＝14；60s 窗全计 22。
        assertEquals(14L, w15)
        assertEquals(22L, w60)
    }

    @Test
    fun dominantLayout_majorityWinsTiebreakLastLayout() {
        assertEquals("T9", InputStats.dominantLayout(mapOf("T9" to 10, "Qwerty" to 3), "Qwerty"))
        assertEquals("Qwerty", InputStats.dominantLayout(mapOf("T9" to 2, "Qwerty" to 5), "T9"))
        assertEquals("T9", InputStats.dominantLayout(mapOf("T9" to 3, "Qwerty" to 3), "T9"))
        assertEquals("Qwerty", InputStats.dominantLayout(mapOf("T9" to 3, "Qwerty" to 3), "Qwerty"))
        assertEquals("Qwerty", InputStats.dominantLayout(emptyMap(), "Qwerty"))
        assertNull(InputStats.dominantLayout(emptyMap(), null))
    }

    @Test
    fun heatKeyVariant_t9KeysFollowSkinVariants() {
        val normal = KeyDef.Appearance.Variant.Normal
        val alt = KeyDef.Appearance.Variant.Alternative
        val accent = KeyDef.Appearance.Variant.Accent
        // 九宫格：字母组与分词是 Normal（分词 AltText 默认 Normal，KeyPreset segmentKey 无 variant 参数）；
        // 退格／换行／123／。／空格／中英是 Alternative；回车跟 returnVariant。
        assertEquals(normal, InputStats.heatKeyVariant("ABC", "T9", normal))
        assertEquals(normal, InputStats.heatKeyVariant("分词", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("退格", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("换行", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("123", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("。", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("空格", "T9", normal))
        assertEquals(alt, InputStats.heatKeyVariant("中/英", "T9", normal))
        assertEquals(normal, InputStats.heatKeyVariant("回车", "T9", normal))
        assertEquals(accent, InputStats.heatKeyVariant("回车", "T9", accent))
    }

    @Test
    fun heatKeyVariant_qwertyKeysFollowSkinVariants() {
        val normal = KeyDef.Appearance.Variant.Normal
        val alt = KeyDef.Appearance.Variant.Alternative
        val accent = KeyDef.Appearance.Variant.Accent
        // 26 键：字母是 Normal；shift（capsLockKey）、退格、中文（schemaSwitchKey）、
        // 符号、空格是 Alternative；行内标点“，”跟行内标点键（Alternative，peroidKey 同行），
        // “/”是字母键 alt 标点（Normal）；回车跟 returnVariant；布局未知按 26 键。
        assertEquals(normal, InputStats.heatKeyVariant("q", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("shift", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("退格", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("中文", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("符号", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("，", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant(".", "Qwerty", normal))
        assertEquals(normal, InputStats.heatKeyVariant("/", "Qwerty", normal))
        assertEquals(alt, InputStats.heatKeyVariant("空格", "Qwerty", normal))
        assertEquals(accent, InputStats.heatKeyVariant("回车", "Qwerty", accent))
        assertEquals(normal, InputStats.heatKeyVariant("q", null, normal))
        assertEquals(accent, InputStats.heatKeyVariant("回车", "Number", accent))
    }

    @Test
    fun sessionClosesOn30sGapAndBurstPeaksFromCommits() {
        setup(wallMs(2026, 12, 10, 12), 1000L)
        InputStats.setScheme("wanxiang_lite")
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), "T9") // clock 1000
        clock = 2000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("3"), "T9")
        wall = wallMs(2026, 12, 10, 12) + 2000L
        InputStats.noteCommit("你好")
        clock = 3000L
        InputStats.noteKeyPress(KeyboardAction.SpaceAction, "T9")
        // 虚关闭：静止 31s 未按键，最近会话已可读（不写盘）。
        clock = 34000L
        val virtual = InputStats.lastSession()!!
        assertEquals(2L, virtual.chars)
        assertEquals(3L, virtual.keypresses)
        // 下次按键真关闭，落盘同一份值。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("4"), "T9")
        val s = InputStats.lastSession()!!
        assertEquals(wallMs(2026, 12, 10, 12), s.startMs)
        assertEquals("wanxiang_lite", s.scheme)
        assertEquals(2L, s.chars)
        assertEquals(1L, s.commits)
        assertEquals(3L, s.keypresses)
        assertEquals(2000L, s.typingMs)
        assertEquals(0L, s.deletes)
        assertEquals(0L, s.corrections)
        assertEquals(60.0, s.speed()!!, 0.001)
        assertEquals(3.0, s.keypressesPerCommit()!!, 0.001)
        assertEquals(1.5, s.codeLength()!!, 0.001)
        assertEquals(1.0, s.accuracy()!!, 0.001)
        // 爆发峰值：一次 2 字提交，15s／60s 窗都是 2 字。
        assertEquals(2L, InputStats.burstPeak15Chars())
        assertEquals("20261210", InputStats.burstPeak15Date())
        assertEquals(2L, InputStats.burstPeak60Chars())
        assertEquals("20261210", InputStats.burstPeak60Date())
        // 当日布局按键：T9 四次（含隔断后那次）。
        assertEquals(mapOf("T9" to 4L), InputStats.snapshot(InputStats.Period.DAY).layoutPresses)
    }

    @Test
    fun globalStats_matchesPureFunctionsOnSameDays() {
        setup(wallMs(2026, 12, 10, 12), 1000L)
        InputStats.setScheme("wanxiang_lite")
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), "T9")
        InputStats.noteCommit("你好")
        val g = InputStats.globalStats()
        assertEquals(2L, g.summary30d.chars)
        assertEquals(1, g.summary30d.activeDays)
        assertEquals(2L, g.summaryTotal.chars)
        assertEquals("20261210" to 2L, g.peakDay)
        assertEquals(2L, g.burstPeak15Chars)
        assertEquals("20261210", g.burstPeak15Date)
        assertEquals(2L, g.burstPeak60Chars)
        // 当日 2 字＜50，不进速度样本；会话未静止 30s，未落盘。
        assertEquals(emptyList<InputStats.SpeedSample>(), g.speedSamples)
        assertNull(g.lastSession)
        // 日历当日 2 字＝窗口内最大（2 字），档位 4。
        val cell = g.calendar.flatten().first { it.dateKey == "20261210" }
        assertEquals(2L, cell.chars)
        assertEquals(4, cell.level)
    }

    @Test
    fun oldJsonWithoutNewFieldsLoadsWithEmptyPeaksAndSession() {
        setup(wallMs(2026, 10, 29), 1000L)
        val hours = (0 until 24).joinToString(",") { "\"$it\":0" }
        val oldDay = """{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000,"schemes":{"":{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000}},"hours":{$hours},"categories":{}}"""
        val oldJson = """{"version":1,"lifetimeChars":2,"days":{"20261029":$oldDay}}"""
        assertTrue(InputStats.importJson(oldJson))
        assertEquals(emptyMap<String, Long>(), InputStats.snapshot(InputStats.Period.DAY).layoutPresses)
        assertNull(InputStats.lastSession())
        assertEquals(0L, InputStats.burstPeak15Chars())
        assertEquals(0L, InputStats.burstPeak60Chars())
        // 新数据导出再导入，新字段保留。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"), "T9")
        val json = InputStats.exportJson()
        assertTrue(InputStats.importJson(json))
        assertEquals(mapOf("T9" to 1L), InputStats.snapshot(InputStats.Period.DAY).layoutPresses)
    }

    @Test
    fun clearPeriodsClearsPeaksAndSessionButKeepsLastLayout() {
        setup(wallMs(2026, 12, 10, 12), 1000L)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), "T9")
        InputStats.noteCommit("你好")
        clock = 34000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("3"), "T9")
        assertEquals("T9", InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        assertTrue(InputStats.lastSession() != null)
        InputStats.clearPeriods()
        assertNull(InputStats.lastSession())
        assertEquals(0L, InputStats.burstPeak15Chars())
        assertEquals(0L, InputStats.burstPeak60Chars())
        assertEquals("T9", InputStats.snapshot(InputStats.Period.DAY).lastLayout)
    }

    @Test
    fun codeLenDistribution_bucketsByEffectiveKeysBeforeCommit() {
        setup(wallMs(2026, 12, 13, 12), 1000L)
        InputStats.setScheme("wanxiang_lite")
        // 2 键上屏 -> 二码档；候选点选算 1 有效键。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), "T9")
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("3"), "T9")
        InputStats.noteCommit("你好")
        // 1 键 + 点选 -> 二码档再加一。
        clock = 2000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("4"), "T9")
        InputStats.noteCandidateSelect(true)
        InputStats.noteCommit("他")
        // 无按键提交（粘贴）不入档。
        InputStats.noteCommit("粘贴文本")
        val code = InputStats.globalStats().cumulativeTotal.codeLen
        assertEquals(2L, code[1])
        assertEquals(2L, code.sum())
        // 累计诊断：方案名与总量同窗。
        val g = InputStats.globalStats()
        assertEquals("wanxiang_lite", g.cumulativeScheme)
        assertEquals(7L, g.cumulativeTotal.chars)
        assertTrue(InputStats.verifyIntegrity())
    }

    @Test
    fun sessionHistory_keepsMultipleNewestFirstWithTotalCount() {
        setup(wallMs(2026, 12, 13, 12), 1000L)
        InputStats.setScheme("wanxiang_lite")
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), "T9")
        InputStats.noteCommit("你好")
        clock = 40000L
        wall = wallMs(2026, 12, 13, 13)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("3"), "T9")
        InputStats.noteCommit("他")
        clock = 80000L
        wall = wallMs(2026, 12, 13, 14)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("4"), "T9")
        val g = InputStats.globalStats()
        assertEquals(2, g.sessions.size)
        assertEquals(2L, g.sessionTotalCount)
        assertEquals(1L, g.sessions[0].chars)
        assertEquals(2L, g.sessions[1].chars)
        // 导出导入后历史保留。
        assertTrue(InputStats.importJson(InputStats.exportJson()))
        assertEquals(2, InputStats.globalStats().sessions.size)
    }

    @Test
    fun speedRollingAverages_windowMeans() {
        val samples = (1..12).map {
            InputStats.SpeedSample("202612%02d".format(it), it * 10.0)
        }
        val line10 = InputStats.speedRollingAverages(samples, 10)
        assertEquals(10.0, line10[0], 0.001)
        assertEquals(55.0, line10[9], 0.001)
        assertEquals(75.0, line10[11], 0.001)
    }

    @Test
    fun oldJsonWithoutCodeLenAndSessions_migratesLastSession() {
        setup(wallMs(2026, 12, 13, 12), 1000L)
        val hours = (0 until 24).joinToString(",") { "\"$it\":0" }
        val day = """{"commits":1,"chars":2,"keypresses":3,"deletes":0,"typingMs":1000,"schemes":{},"hours":{$hours},"categories":{}}"""
        val json = """{"version":1,"lifetimeChars":2,"lastSession":{"startMs":1000,"scheme":"wanxiang_lite","chars":2,"typingMs":1000,"keypresses":3,"commits":1,"deletes":0,"corrections":0},"days":{"20261213":$day}}"""
        assertTrue(InputStats.importJson(json))
        val g = InputStats.globalStats()
        assertEquals(1, g.sessions.size)
        assertEquals(1L, g.sessionTotalCount)
        assertEquals(0L, g.cumulativeTotal.codeLen.sum())
    }
}
