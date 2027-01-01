package com.jobeen.ime.skin.perf

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 键盘性能埋点（2026-10-29 item-1 B）：聚合、配对、落盘。 */
class PerfMonitorTest {

    // 聚合是跨测试类的静态状态：每个测试结束都复位，防止漏到别的测试类。
    @After
    fun tearDown() {
        PerfMonitor.resetForTest()
    }

    @Test
    fun aggregatesTrackCountAvgMax() {
        PerfMonitor.resetForTest()
        PerfMonitor.record(PerfMonitor.Event.SKIN_APPLY, 100)
        PerfMonitor.record(PerfMonitor.Event.SKIN_APPLY, 200)
        PerfMonitor.record(PerfMonitor.Event.SKIN_APPLY, 300)
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.SKIN_APPLY]!!
        assertEquals(3L, agg.count)
        assertEquals(200.0, agg.avg, 0.001)
        assertEquals(300L, agg.max)
    }

    @Test
    fun keyToCommitPairsFirstCommitWithinWindow() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteKeyPress()
        now = 1150L
        PerfMonitor.noteCommit()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_TO_COMMIT]!!
        assertEquals(1L, agg.count)
        assertEquals(150L, agg.max)
        // 无新按键的提交不记
        now = 1200L
        PerfMonitor.noteCommit()
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.KEY_TO_COMMIT]!!.count)
    }

    @Test
    fun staleKeyPressNotPaired() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteKeyPress()
        now = 1000L + PerfMonitor.KEY_COMMIT_WINDOW_MS + 1L
        PerfMonitor.noteCommit()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_TO_COMMIT])
    }

    // 候选点选重定锚点（2026-12-09 根因：候选点选不走 onAction、不记
    // 按键时间，KEY_TO_COMMIT 错配到末字母、含用户选词决策时间）：
    // 点选时刻应成为配对锚点，提交量“点选→上屏”，不含决策时间。
    @Test
    fun keyToCommitPairsCandidateTapNotStaleKeyPress() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteKeyPress() // 末字母按键（t=1000）
        now = 2000L // 用户看候选、选词 1000ms（决策时间）
        PerfMonitor.noteCandidateTap() // 候选点选（t=2000）
        now = 2005L // 提交 5ms 后到
        PerfMonitor.noteCommit()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_TO_COMMIT]!!
        assertEquals(1L, agg.count)
        assertEquals(5L, agg.max) // 点选→上屏，不是 1005ms
    }

    @Test
    fun keyToCommitPairsCandidateTapWithoutPriorKeyPress() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteCandidateTap()
        now = 1008L
        PerfMonitor.noteCommit()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_TO_COMMIT]!!
        assertEquals(1L, agg.count)
        assertEquals(8L, agg.max)
    }

    @Test
    fun frameLagRecordsOnlyAboveThreshold() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.uptimeMs = { now }
        // vsync 在 975，主线程 25ms 后才跑回调：超 16ms 阈值，记一次
        PerfMonitor.noteFrameLag(975L)
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.FRAME_LAG]!!
        assertEquals(1L, agg.count)
        assertEquals(25L, agg.max)
        // 迟到 5ms 不记
        PerfMonitor.noteFrameLag(995L)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.FRAME_LAG]!!.count)
    }

    @Test
    fun frameIntervalOverSuspendCapGoesToSuspendEvent() {
        PerfMonitor.resetForTest()
        // 61 秒间隔是后台挂起/恢复间隙，不是掉帧：不再污染 SLOW_FRAME 最大值
        PerfMonitor.noteFrameInterval(61_000L, 61_000L)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME])
        val susp = PerfMonitor.aggregates()[PerfMonitor.Event.FRAME_SUSPEND]!!
        assertEquals(1L, susp.count)
        assertEquals(61_000L, susp.max)
        // 150ms 仍记 SLOW_FRAME（按键后活动窗口内）
        var now = 100_000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.uptimeMs = { now }
        PerfMonitor.noteKeyPress()
        now += 150L
        PerfMonitor.noteFrameInterval(150L, now)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME]!!.count)
    }

    @Test
    fun coldStartRecordedOnce() {
        PerfMonitor.resetForTest()
        var now = 1500L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteProcessStart(500L)
        PerfMonitor.noteFirstFrame()
        PerfMonitor.noteFirstFrame()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.COLD_START]!!
        assertEquals(1L, agg.count)
        assertEquals(1000L, agg.max)
    }

    @Test
    fun slowFrameThreshold() {
        PerfMonitor.resetForTest()
        var now = 100_000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.uptimeMs = { now }
        PerfMonitor.noteKeyPress()
        now += 50L
        PerfMonitor.noteFrameInterval(50L, now)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME])
        now += 150L
        PerfMonitor.noteFrameInterval(150L, now)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME]!!.count)
    }

    @Test
    fun slowFrameOnlyNearActivity_idleCadenceIgnored() {
        // 诊断 20270101：键盘静止时帧回调约 263ms 一次的空闲节律
        // 被全记成掉帧（一天 8434 条）。无近期按键/点选不记；
        // 按键后 2 秒内的长帧间隔才记。
        PerfMonitor.resetForTest()
        var now = 10_000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.uptimeMs = { now }
        PerfMonitor.noteFrameInterval(263L, now)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME])
        PerfMonitor.noteKeyPress()
        now += 263L
        PerfMonitor.noteFrameInterval(263L, now)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME]!!.count)
        now += 5_000L
        PerfMonitor.noteFrameInterval(263L, now)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME]!!.count)
    }

    @Test
    fun coldStartOverCapNotRecorded() {
        // 进程可能先为设置页/同步启动，几十秒后才首挂键盘：
        // 那不是冷启动耗时（诊断里 35 秒即此物），超上限不记。
        PerfMonitor.resetForTest()
        var now = 40_000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteProcessStart(5_000L)
        PerfMonitor.noteFirstFrame()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.COLD_START])
    }

    @Test
    fun jsonlWrittenWithEventAndMetaOnly() {
        PerfMonitor.resetForTest()
        val root = Files.createTempDirectory("perf").toFile()
        try {
            PerfMonitor.configure(root)
            PerfMonitor.record(
                PerfMonitor.Event.SKIN_APPLY, 123,
                mapOf("skinId" to "skin-1"),
            )
            PerfMonitor.flush()
            val dir = File(root, "Logs/performance")
            val files = dir.listFiles { f -> f.name.endsWith(".jsonl") }!!
            assertEquals(1, files.size)
            val parsed = Json.parseToJsonElement(files.single().readText().trim()).jsonObject
            assertEquals("SKIN_APPLY", parsed["event"]!!.jsonPrimitive.content)
            assertEquals(123L, parsed["value"]!!.jsonPrimitive.content.toLong())
            assertEquals(
                "skin-1",
                parsed["meta"]!!.jsonObject["skinId"]!!.jsonPrimitive.content,
            )
        } finally {
            root.deleteRecursively()
        }
    }
}
