package com.jobeen.ime.input.stats

import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.ui.screen.InputStatsImage
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 输入统计（2026-10-29 item-1 C）：计数、周期、段位、导入导出。 */
class InputStatsTest {

    private fun wallMs(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, day, hour, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    private fun setup(nowWall: Long, nowClock: Long) {
        InputStats.resetForTest()
        var wall = nowWall
        var clock = nowClock
        InputStats.wallMs = { wall }
        InputStats.clockMs = { clock }
    }

    @Test
    fun countsCommitsCharsKeypressesAndSchemeBucket() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.setScheme("wanxiang")
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        InputStats.noteCommit("你好")
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, stats.total.commits)
        assertEquals(2L, stats.total.chars)
        assertEquals(1L, stats.total.keypresses)
        assertEquals(1L, stats.categories["SPACE"])
        assertEquals(2L, stats.schemes["wanxiang"]!!.chars)
        assertEquals(listOf("wanxiang"), InputStats.schemeIds(InputStats.Period.DAY))
    }

    @Test
    fun deletesCountAndAccuracyIsInferred() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteCommit("你好世界")
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, stats.total.deletes)
        // 推断准确率 = 4 / (4 + 1) = 0.8
        assertEquals(0.8, stats.accuracy!!, 0.001)
    }

    @Test
    fun voiceDragProbesNotCounted() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteKeyPress(KeyboardAction.VoiceDragPosition(1, 0f, 0f))
        InputStats.noteKeyPress(KeyboardAction.VoiceDragUp)
        assertEquals(0L, InputStats.snapshot(InputStats.Period.DAY).total.keypresses)
    }

    @Test
    fun typingSpeedFromCappedGaps() {
        InputStats.resetForTest()
        var clock = 1000L
        InputStats.clockMs = { clock }
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        clock = 2000L // 间隔 1000ms，计入打字时长
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
        clock = 2000L + 30_000L // 间隔 30s，超 5s 上限，不计
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("c"))
        InputStats.noteCommit("一二三四五六七八九十") // 10 字
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1000L, stats.total.typingMs)
        // 10 字 / 1000ms = 600 字／分钟
        assertEquals(600.0, stats.avgSpeed!!, 0.001)
    }

    @Test
    fun monthAggregatesAcrossDaysButDayDoesNot() {
        InputStats.resetForTest()
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        InputStats.clockMs = { 1000L }
        InputStats.noteCommit("甲")
        InputStats.wallMs = { wallMs(2026, 10, 15) }
        InputStats.noteCommit("乙丙")
        val month = InputStats.snapshot(InputStats.Period.MONTH)
        assertEquals(3L, month.total.chars)
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        val day = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(1L, day.total.chars) // 当日（29 日）只有“甲”
    }

    @Test
    fun rankFromLifetimeAndClearKeepsRank() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteCommit("x".repeat(600))
        val rank = InputStats.rank()
        // 五阶（2026-10-29 Lee 决定）：600 字仍在炼气期（0–1999）。
        assertEquals("炼气期", rank.name)
        assertEquals(600L, rank.xp)
        InputStats.clearPeriods()
        assertEquals(0L, InputStats.snapshot(InputStats.Period.DAY).total.chars)
        // 清统计只清周期数据，终身字数与段位保留
        assertEquals("炼气期", InputStats.rank().name)
        assertEquals(600L, InputStats.rank().xp)
    }

    @Test
    fun rankFiveStageBoundaries() {
        setup(wallMs(2026, 10, 29), 1000L)
        assertEquals("炼气期", InputStats.rank().name)
        assertEquals(1, InputStats.rank().level + 1)
        InputStats.noteCommit("x".repeat(1000))
        val mid = InputStats.rank()
        assertEquals("炼气期", mid.name)
        assertEquals(0.5, mid.progress, 0.001)
        InputStats.noteCommit("x".repeat(1000))
        assertEquals("筑基期", InputStats.rank().name)
        InputStats.noteCommit("x".repeat(6000))
        assertEquals("金丹期", InputStats.rank().name)
        InputStats.noteCommit("x".repeat(12000))
        assertEquals("元婴期", InputStats.rank().name)
        InputStats.noteCommit("x".repeat(130000))
        val top = InputStats.rank()
        assertEquals("化神期", top.name)
        assertEquals(1.0, top.progress, 0.001)
        assertNull(top.nextThreshold)
    }

    @Test
    fun heatKeysMappedOnlyWithinGrid() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("q"))
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("Q"))
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        InputStats.noteKeyPress(KeyboardAction.CapsAction)
        InputStats.noteKeyPress(KeyboardAction.LangSwitchAction)
        // 非网格键不记热力（但仍记按键数与类别）。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("1"))
        InputStats.noteKeyPress(KeyboardAction.LayoutSwitchAction("symbol"))
        val heat = InputStats.snapshot(InputStats.Period.DAY).heat
        assertEquals(2L, heat["q"])
        assertEquals(1L, heat["空格"])
        assertEquals(1L, heat["退格"])
        assertEquals(1L, heat["shift"])
        assertEquals(1L, heat["中文"])
        assertNull(heat["1"])
        assertNull(heat["符号"])
        assertEquals(8L, InputStats.snapshot(InputStats.Period.DAY).total.keypresses)
    }

    @Test
    fun clearFastestOnlyAdvancesBaseline() {
        InputStats.resetForTest()
        var clock = 1000L
        InputStats.clockMs = { clock }
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        clock = 2000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
        InputStats.noteCommit("x".repeat(60))
        assertEquals(3600.0, InputStats.fastestDaySpeed()!!, 0.001)
        // 清除极速：当日被基线排除，最快为空；但周期字数不动。
        InputStats.clearFastest()
        assertNull(InputStats.fastestDaySpeed())
        assertEquals(60L, InputStats.snapshot(InputStats.Period.MONTH).total.chars)
        // 次日新单日重新参评（首按间隔超窗，不把前日间隙计入当日时长）。
        InputStats.wallMs = { wallMs(2026, 10, 30) }
        clock = 32000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        clock = 33000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
        InputStats.noteCommit("x".repeat(50))
        assertEquals(3000.0, InputStats.fastestDaySpeed()!!, 0.001)
        // 基线随导出／导入保留。
        val json = InputStats.exportJson()
        InputStats.resetForTest()
        assertTrue(InputStats.importJson(json))
        assertEquals(3000.0, InputStats.fastestDaySpeed()!!, 0.001)
    }

    @Test
    fun exportImportRoundTripAndInvalidRejected() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteCommit("你好")
        val json = InputStats.exportJson()
        InputStats.resetForTest()
        assertEquals(0L, InputStats.snapshot(InputStats.Period.DAY).total.chars)
        assertTrue(InputStats.importJson(json))
        assertEquals(2L, InputStats.snapshot(InputStats.Period.DAY).total.chars)
        assertFalse(InputStats.importJson("{broken"))
        assertFalse(InputStats.importJson("""{"version":2,"lifetimeChars":0,"days":{}}"""))
        // 非法导入不改动现有数据
        assertEquals(2L, InputStats.snapshot(InputStats.Period.DAY).total.chars)
    }

    @Test
    fun fastestDaySpeedNeedsMinChars() {
        InputStats.resetForTest()
        var clock = 1000L
        InputStats.clockMs = { clock }
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        // 1 字／1000ms = 60 字／分钟，但字数 < 50，不参与最快
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        clock = 2000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
        InputStats.noteCommit("一")
        assertNull(InputStats.fastestDaySpeed())
    }

    @Test
    fun commitBucketsByTextLength() {
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.setScheme("wanxiang")
        InputStats.noteCommit("a") // 1字
        InputStats.noteCommit("你好") // 2字
        InputStats.noteCommit("你好啊") // 3字
        InputStats.noteCommit("你好啊呀") // 4字
        InputStats.noteCommit("你好啊呀哈") // 5字→4字以上
        InputStats.noteCommit("") // 空串不记
        val total = InputStats.snapshot(InputStats.Period.DAY).total
        assertEquals(1L, total.wordLen1)
        assertEquals(1L, total.wordLen2)
        assertEquals(1L, total.wordLen3)
        assertEquals(2L, total.wordLen4plus)
        assertEquals(5L, total.commits)
        // 方案桶同步分档
        val scheme = InputStats.snapshot(InputStats.Period.DAY).schemes["wanxiang"]!!
        assertEquals(1L, scheme.wordLen1)
        assertEquals(2L, scheme.wordLen4plus)
    }

    @Test
    fun correctionCountedOncePerDeleteThenInputAndExpires() {
        InputStats.resetForTest()
        var clock = 1000L
        InputStats.clockMs = { clock }
        InputStats.wallMs = { wallMs(2026, 10, 29) }
        fun total() = InputStats.snapshot(InputStats.Period.DAY).total
        // 删除→1000ms内输入，记1次；同窗内再输入不重复记
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction) // t=1000 删除
        clock = 2000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        assertEquals(1L, total().corrections)
        clock = 3000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
        assertEquals(1L, total().corrections)
        // 删除→回车不消耗→窗内输入，记第2次
        clock = 4000L
        InputStats.noteKeyPress(KeyboardAction.DeleteForwardAction)
        clock = 4500L
        InputStats.noteKeyPress(KeyboardAction.ReturnAction())
        assertEquals(1L, total().corrections)
        clock = 5000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("c"))
        assertEquals(2L, total().corrections)
        // 删除→超窗输入，不记；过期后空格也不记
        clock = 6000L
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        clock = 12000L
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("d"))
        assertEquals(2L, total().corrections)
        clock = 13000L
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        assertEquals(2L, total().corrections)
        // 删除→窗内空格记第3次；删除→窗内选词记第4次
        clock = 14000L
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        clock = 14500L
        InputStats.noteKeyPress(KeyboardAction.SpaceAction)
        assertEquals(3L, total().corrections)
        clock = 15000L
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        clock = 15500L
        InputStats.noteKeyPress(
            KeyboardAction.SelectCandidatePinYin(
                com.jobeen.ime.engine.data.CandidatePinYin("ni", "ni", 0),
            ),
        )
        assertEquals(4L, total().corrections)
        assertEquals(13L, total().keypresses)
    }

    @Test
    fun oldJsonWithoutNewFieldsLoadsAsZeroAndRoundTrips() {
        setup(wallMs(2026, 10, 29), 1000L)
        val hours = (0 until 24).joinToString(",") { "\"$it\":0" }
        val oldDay = """{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000,"schemes":{"":{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000}},"hours":{$hours},"categories":{}}"""
        val oldJson = """{"version":1,"lifetimeChars":2,"days":{"20261029":$oldDay}}"""
        assertTrue(InputStats.importJson(oldJson))
        val total = InputStats.snapshot(InputStats.Period.DAY).total
        assertEquals(2L, total.chars)
        // 旧文件无新字段，按 0 读入
        assertEquals(0L, total.wordLen1)
        assertEquals(0L, total.wordLen2)
        assertEquals(0L, total.wordLen3)
        assertEquals(0L, total.wordLen4plus)
        assertEquals(0L, total.corrections)
        // 新数据导出再导入，新字段保留
        InputStats.noteCommit("你好")
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
        val json = InputStats.exportJson()
        InputStats.resetForTest()
        assertTrue(InputStats.importJson(json))
        val reloaded = InputStats.snapshot(InputStats.Period.DAY).total
        assertEquals(1L, reloaded.wordLen2)
        assertEquals(1L, reloaded.corrections)
    }

    // ---- E2：总开关与损坏文件自动重置 ----

    @Test
    fun masterSwitchOffRecordsNothingOnRecordsNormally() {
        setup(wallMs(2026, 10, 29), 1000L)
        try {
            InputStats.setStatsEnabled(false)
            InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"))
            InputStats.noteCommit("你好")
            val off = InputStats.snapshot(InputStats.Period.DAY).total
            assertEquals(0L, off.keypresses)
            assertEquals(0L, off.commits)
            assertEquals(0L, off.chars)
            assertEquals(0L, InputStats.rank().xp)
            InputStats.setStatsEnabled(true)
            InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("b"))
            InputStats.noteCommit("你好")
            val on = InputStats.snapshot(InputStats.Period.DAY).total
            assertEquals(1L, on.keypresses)
            assertEquals(1L, on.commits)
            assertEquals(2L, on.chars)
        } finally {
            InputStats.setStatsEnabled(true)
        }
    }

    @Test
    fun corruptFileLoadQuarantinesAndResetsToEmpty() {
        InputStats.resetForTest()
        InputStats.wallMs = { wallMs(2026, 10, 29, 12) }
        InputStats.clockMs = { 1000L }
        val root = Files.createTempDirectory("input-stats").toFile()
        try {
            val dir = File(root, "input_stats").apply { mkdirs() }
            File(dir, InputStats.STATS_FILE).writeText("{broken json")
            InputStats.configure(root)
            // 内存重置为空
            val total = InputStats.snapshot(InputStats.Period.DAY).total
            assertEquals(0L, total.commits)
            assertEquals(0L, total.chars)
            assertEquals(0L, InputStats.rank().xp)
            // 损坏文件已隔离改名（保留证据），原文件不在了
            assertFalse(File(dir, InputStats.STATS_FILE).exists())
            val quarantined = dir.listFiles { f ->
                f.name.startsWith(InputStats.STATS_FILE + ".corrupt-")
            }!!
            assertEquals(1, quarantined.size)
            assertEquals("stats.json.corrupt-20261029-120000", quarantined.single().name)
            assertEquals("{broken json", quarantined.single().readText())
        } finally {
            InputStats.resetForTest()
            root.deleteRecursively()
        }
    }

    @Test
    fun validFileStillLoadsAndIsNotQuarantined() {
        // 先攒一份合法导出，再当作磁盘文件加载：回归防护，隔离逻辑不得误伤好文件。
        setup(wallMs(2026, 10, 29), 1000L)
        InputStats.noteCommit("你好")
        val json = InputStats.exportJson()
        InputStats.resetForTest()
        InputStats.wallMs = { wallMs(2026, 10, 29, 12) }
        InputStats.clockMs = { 1000L }
        val root = Files.createTempDirectory("input-stats").toFile()
        try {
            val dir = File(root, "input_stats").apply { mkdirs() }
            File(dir, InputStats.STATS_FILE).writeText(json)
            InputStats.configure(root)
            assertEquals(2L, InputStats.snapshot(InputStats.Period.DAY).total.chars)
            assertEquals(2L, InputStats.rank().xp)
            assertTrue(File(dir, InputStats.STATS_FILE).exists())
            val quarantined = dir.listFiles { f ->
                f.name.startsWith(InputStats.STATS_FILE + ".corrupt-")
            }!!
            assertEquals(0, quarantined.size)
        } finally {
            InputStats.resetForTest()
            root.deleteRecursively()
        }
    }

    // ---- S10 一图分享：模块集合→绘制高度（纯函数，与 Canvas 绘制分离） ----

    // S10 补回两栏：高度测试用样本数据（2 个非零类别＋2 个方案）。
    private fun sampleStatsForImageHeight(): InputStats.PeriodStats = InputStats.PeriodStats(
        total = InputStats.Counters(),
        schemes = mapOf(
            "wanxiang" to InputStats.Counters(commits = 10L, chars = 20L),
            "t9" to InputStats.Counters(commits = 5L, chars = 8L),
        ),
        hours = List(24) { 0L },
        categories = mapOf("INPUT" to 100L, "SPACE" to 50L, "DELETE" to 0L),
        avgSpeed = null,
        accuracy = null,
    )

    @Test
    fun shareImageEmptyModulesHeightIsHeaderPlusFooter() {
        // 空集不绘任何模块，只剩表头＋脚注。
        assertEquals(
            InputStatsImage.HEADER_HEIGHT + InputStatsImage.FOOTER_HEIGHT,
            InputStatsImage.imageHeight(emptySet(), sampleStatsForImageHeight()),
            0.001f,
        )
    }

    @Test
    fun shareImageSingleModuleHeightEqualsOwnHeight() {
        val stats = sampleStatsForImageHeight()
        for (module in InputStatsImage.StatModule.entries) {
            assertTrue(InputStatsImage.moduleHeight(module, stats) > 0f)
            assertEquals(
                InputStatsImage.HEADER_HEIGHT + InputStatsImage.FOOTER_HEIGHT +
                    InputStatsImage.moduleHeight(module, stats),
                InputStatsImage.imageHeight(setOf(module), stats),
                0.001f,
            )
        }
    }

    @Test
    fun shareImageMultiModuleHeightIsSumPlusGaps() {
        val stats = sampleStatsForImageHeight()
        val all = InputStatsImage.StatModule.entries.toSet()
        var sum = 0f
        for (module in all) sum += InputStatsImage.moduleHeight(module, stats)
        assertEquals(
            InputStatsImage.HEADER_HEIGHT + InputStatsImage.FOOTER_HEIGHT + sum +
                InputStatsImage.MODULE_GAP * (all.size - 1),
            InputStatsImage.imageHeight(all, stats),
            0.001f,
        )
        // 集合传入顺序不影响总高（拼图按枚举顺序排）。
        assertEquals(
            InputStatsImage.imageHeight(all, stats),
            InputStatsImage.imageHeight(all.reversed().toSet(), stats),
            0.001f,
        )
    }

    @Test
    fun shareImageCategoryHeatHeightCountsNonZeroCategories() {
        val stats = sampleStatsForImageHeight()
        // 2 个非零类别：80＋2×100＋10。
        assertEquals(
            290f,
            InputStatsImage.moduleHeight(InputStatsImage.StatModule.CATEGORY_HEAT, stats),
            0.001f,
        )
        // 零类别只剩标题。
        val empty = stats.copy(categories = emptyMap())
        assertEquals(
            90f,
            InputStatsImage.moduleHeight(InputStatsImage.StatModule.CATEGORY_HEAT, empty),
            0.001f,
        )
    }

    @Test
    fun shareImageBySchemeHeightCountsSchemes() {
        val stats = sampleStatsForImageHeight()
        // 2 个方案：80＋2×70＋10。
        assertEquals(
            230f,
            InputStatsImage.moduleHeight(InputStatsImage.StatModule.BY_SCHEME, stats),
            0.001f,
        )
        // 零方案只剩标题。
        val empty = stats.copy(schemes = emptyMap())
        assertEquals(
            90f,
            InputStatsImage.moduleHeight(InputStatsImage.StatModule.BY_SCHEME, empty),
            0.001f,
        )
    }

    @Test
    fun shareImageNewModulesHeightIsSumPlusGap() {
        val stats = sampleStatsForImageHeight()
        val modules = setOf(
            InputStatsImage.StatModule.CATEGORY_HEAT,
            InputStatsImage.StatModule.BY_SCHEME,
        )
        assertEquals(
            InputStatsImage.HEADER_HEIGHT + InputStatsImage.FOOTER_HEIGHT + 290f + 230f +
                InputStatsImage.MODULE_GAP,
            InputStatsImage.imageHeight(modules, stats),
            0.001f,
        )
    }

    @Test
    fun shareImageFullHeightWithinBitmapLimit() {
        // 全选约 2930（样本数据：2 个非零类别＋2 个方案），不超 Bitmap 上限。
        val height = InputStatsImage.imageHeight(
            InputStatsImage.StatModule.entries.toSet(),
            sampleStatsForImageHeight(),
        )
        assertTrue(height in 2100f..10000f)
    }

    // ---- WO16：九宫格热力＋效率诊断 ----

    @Test
    fun t9HeatDigitsMapToLetterGroupsOnlyOnT9Layout() {
        setup(wallMs(2026, 12, 10), 1000L)
        val t9 = InputStats.LAYOUT_T9
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("3"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("4"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("5"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("6"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("7"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("8"), t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("9"), t9)
        // 无布局／26 键布局下数字键不进九宫格热力（26 键数字行无网格位）。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"))
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), InputStats.LAYOUT_QWERTY)
        // 九宫格主键盘无 1 键。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("1"), t9)
        val heat = InputStats.snapshot(InputStats.Period.DAY).heat
        assertEquals(1L, heat["ABC"])
        assertEquals(1L, heat["DEF"])
        assertEquals(1L, heat["GHI"])
        assertEquals(1L, heat["JKL"])
        assertEquals(1L, heat["MNO"])
        assertEquals(1L, heat["PQRS"])
        assertEquals(1L, heat["TUV"])
        assertEquals(1L, heat["WXYZ"])
        assertNull(heat["2"])
        assertNull(heat["1"])
        assertEquals(11L, InputStats.snapshot(InputStats.Period.DAY).total.keypresses)
    }

    @Test
    fun t9FunctionKeysMapToT9GridLabels() {
        setup(wallMs(2026, 12, 10), 1000L)
        val t9 = InputStats.LAYOUT_T9
        InputStats.noteKeyPress(KeyboardAction.BackspaceAction, t9)
        InputStats.noteKeyPress(KeyboardAction.SpaceAction, t9)
        InputStats.noteKeyPress(KeyboardAction.ReturnAction(), t9)
        InputStats.noteKeyPress(KeyboardAction.CommitAction("\n"), t9)
        InputStats.noteKeyPress(
            KeyboardAction.KeyCodeAction(android.view.KeyEvent.KEYCODE_APOSTROPHE), t9,
        )
        InputStats.noteKeyPress(KeyboardAction.LayoutSwitchAction("Number"), t9)
        InputStats.noteKeyPress(KeyboardAction.LayoutSwitchAction("symbol"), t9)
        InputStats.noteKeyPress(KeyboardAction.RotateSchema, t9)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("."), t9)
        // 无布局时句号仍按 26 键网格走。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("."))
        val heat = InputStats.snapshot(InputStats.Period.DAY).heat
        assertEquals(1L, heat["退格"])
        assertEquals(1L, heat["空格"])
        assertEquals(1L, heat["回车"])
        assertEquals(1L, heat["换行"])
        assertEquals(1L, heat["分词"])
        assertEquals(1L, heat["123"])
        assertEquals(1L, heat["中/英"])
        assertEquals(1L, heat["。"])
        assertEquals(1L, heat["."])
        assertNull(heat["符号"])
    }

    @Test
    fun lastLayoutFollowsMainKeyboardsOnly() {
        setup(wallMs(2026, 12, 10), 1000L)
        assertNull(InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"), InputStats.LAYOUT_T9)
        assertEquals(InputStats.LAYOUT_T9, InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        // 数字／符号等过渡键盘不带偏上次主布局。
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"), "Number")
        assertEquals(InputStats.LAYOUT_T9, InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"), InputStats.LAYOUT_QWERTY)
        assertEquals(InputStats.LAYOUT_QWERTY, InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("a"), "Symbol")
        assertEquals(InputStats.LAYOUT_QWERTY, InputStats.snapshot(InputStats.Period.DAY).lastLayout)
        // 网格选择：九宫格→九宫格，其余→26 键。
        assertEquals(
            listOf("分词", "ABC", "DEF", "退格"),
            InputStats.heatGridForLayout(InputStats.LAYOUT_T9)[0],
        )
        assertEquals(4, InputStats.heatGridForLayout(InputStats.LAYOUT_T9).size)
        assertEquals(InputStats.HEAT_GRID, InputStats.heatGridForLayout(null))
        assertEquals(InputStats.HEAT_GRID, InputStats.heatGridForLayout(InputStats.LAYOUT_QWERTY))
    }

    @Test
    fun candidateSelectAndPageFlipCounters() {
        setup(wallMs(2026, 12, 10), 1000L)
        InputStats.noteCandidateSelect(true)
        InputStats.noteCandidateSelect(true)
        InputStats.noteCandidateSelect(false)
        InputStats.noteCandidatePageFlip()
        InputStats.noteCandidatePageFlip()
        val total = InputStats.snapshot(InputStats.Period.DAY).total
        assertEquals(3L, total.candidateSelects)
        assertEquals(2L, total.firstChoiceSelects)
        assertEquals(2L, total.candidatePageFlips)
    }

    @Test
    fun diagnosisMatchesYuanshuWorkedExample() {
        // 对端录屏数（2026-12-10）：上屏 255、字数 492、击键 1782、
        // 有效击键 1654、键准 92.8%、实际码长 3.62、次均字数 1.93。
        val total = InputStats.Counters(
            commits = 255L,
            chars = 492L,
            keypresses = 1782L,
            wordLen1 = 69L,
            candidateSelects = 500L,
            firstChoiceSelects = 441L,
            candidatePageFlips = 6L,
        )
        val categories = mapOf(
            "INPUT" to 1500L,
            "SPACE" to 100L,
            "CANDIDATE" to 54L,
            "DELETE" to 100L,
            "ENTER" to 20L,
            "SWITCH" to 8L,
        )
        val d = InputStats.diagnose(total, categories)
        assertEquals(1654L, d.effectiveKeypresses)
        assertEquals(0.928, d.keyAccuracy!!, 0.001)
        assertEquals(3.62, d.actualCodeLength!!, 0.01)
        assertEquals(1.93, d.charsPerCommit!!, 0.01)
        assertEquals(0.860, d.phraseCharRatio!!, 0.001)
        assertEquals(0.882, d.firstChoiceRate!!, 0.001)
        assertEquals(0.012, d.pageFlipRate!!, 0.001)
    }

    @Test
    fun diagnosisEmptyHasNoRates() {
        val d = InputStats.diagnose(InputStats.Counters(), emptyMap())
        assertEquals(0L, d.effectiveKeypresses)
        assertNull(d.keyAccuracy)
        assertNull(d.actualCodeLength)
        assertNull(d.charsPerCommit)
        assertNull(d.phraseCharRatio)
        assertNull(d.firstChoiceRate)
        assertNull(d.pageFlipRate)
    }

    @Test
    fun diagnosisRatiosClampedToUnitRange() {
        // 脏数据（如外部导入 wordLen1 > chars、首选数 > 点选数）时，
        // 有界比率钳到 [0,1]，不显示负百分比或超 100%。
        val total = InputStats.Counters(
            commits = 10L,
            chars = 100L,
            keypresses = 50L,
            wordLen1 = 150L,
            candidateSelects = 10L,
            firstChoiceSelects = 12L,
            candidatePageFlips = 3L,
        )
        val categories = mapOf(
            "INPUT" to 40L,
            "SPACE" to 10L,
            "CANDIDATE" to 5L,
        )
        val d = InputStats.diagnose(total, categories)
        assertEquals(0.0, d.phraseCharRatio!!, 0.0)
        assertEquals(1.0, d.firstChoiceRate!!, 0.0)
        assertEquals(1.0, d.keyAccuracy!!, 0.0)
    }

    @Test
    fun newCountersAndLastLayoutRoundTripJson() {
        setup(wallMs(2026, 12, 10), 1000L)
        InputStats.noteKeyPress(KeyboardAction.KeySequenceAction("2"), InputStats.LAYOUT_T9)
        InputStats.noteCandidateSelect(true)
        InputStats.noteCandidateSelect(false)
        InputStats.noteCandidatePageFlip()
        val json = InputStats.exportJson()
        InputStats.resetForTest()
        assertTrue(InputStats.importJson(json))
        val stats = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(2L, stats.total.candidateSelects)
        assertEquals(1L, stats.total.firstChoiceSelects)
        assertEquals(1L, stats.total.candidatePageFlips)
        assertEquals(1L, stats.heat["ABC"])
        assertEquals(InputStats.LAYOUT_T9, stats.lastLayout)
        // 旧文件无新字段，按 0／未知读入。
        val hours = (0 until 24).joinToString(",") { "\"$it\":0" }
        val oldDay = """{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000,"schemes":{"":{"commits":1,"chars":2,"keypresses":3,"deletes":1,"typingMs":1000}},"hours":{$hours},"categories":{}}"""
        val oldJson = """{"version":1,"lifetimeChars":2,"days":{"20261210":$oldDay}}"""
        InputStats.resetForTest()
        assertTrue(InputStats.importJson(oldJson))
        val old = InputStats.snapshot(InputStats.Period.DAY)
        assertEquals(0L, old.total.candidateSelects)
        assertEquals(0L, old.total.firstChoiceSelects)
        assertEquals(0L, old.total.candidatePageFlips)
        assertNull(old.lastLayout)
    }
}
