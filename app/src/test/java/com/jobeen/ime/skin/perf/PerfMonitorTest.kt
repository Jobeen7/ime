package com.jobeen.ime.skin.perf

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 键盘性能埋点（2026-10-29 item-1 B）：聚合、配对、落盘。 */
class PerfMonitorTest {

    // 门控是跨测试类的静态状态：每个测试结束都复位，防止 gate-on 漏到别的测试类。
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

    // ---- 细化探针（2026-12-09）：按键异步排队、候选刷新、帧迟到/挂起 ----

    @Test
    fun keyQueueRecordsDispatchToReduce() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteKeyQueued()
        now = 1005L
        PerfMonitor.noteKeyDequeued()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE]!!
        assertEquals(1L, agg.count)
        assertEquals(5L, agg.max)
        // 锚点已消费：再次出队不记
        PerfMonitor.noteKeyDequeued()
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE]!!.count)
    }

    @Test
    fun keyQueueFifoPairsEachKey() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteKeyQueued()
        now = 1010L
        PerfMonitor.noteKeyQueued()
        now = 1030L
        PerfMonitor.noteKeyDequeued()
        PerfMonitor.noteKeyDequeued()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE]!!
        // FIFO：两键等待 30 与 20，均值 25（单槽覆盖只会剩一键 20）。
        assertEquals(2L, agg.count)
        assertEquals(25.0, agg.avg, 0.001)
        assertEquals(30L, agg.max)
    }

    @Test
    fun diagnosticReopen_clearsProbeHistoryKeepsBase() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteKeyQueued()
        now = 1050L
        PerfMonitor.noteKeyDequeued()
        PerfMonitor.record(PerfMonitor.Event.SKIN_APPLY, 123L)
        PerfMonitor.setDiagnosticEnabled(false)
        PerfMonitor.setDiagnosticEnabled(true)
        // 上一轮探针值清掉，基础五项保留。
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE])
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SKIN_APPLY]!!.count)
    }

    @Test
    fun keyQueueWithoutDispatchNotRecorded() {
        PerfMonitor.resetForTest()
        PerfMonitor.clockMs = { 1000L }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteKeyDequeued()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE])
    }

    @Test
    fun keyQueueStaleDispatchNotRecorded() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteKeyQueued()
        now = 1000L + PerfMonitor.KEY_QUEUE_WINDOW_MS + 1L
        PerfMonitor.noteKeyDequeued()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE])
    }

    @Test
    fun rimeQueueRecordsReduceToNative() {
        PerfMonitor.resetForTest()
        var now = 2000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteRimeQueued()
        now = 2012L
        PerfMonitor.noteRimeDequeued()
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_RIME_QUEUE]!!
        assertEquals(1L, agg.count)
        assertEquals(12L, agg.max)
    }

    @Test
    fun rimeQueueWithoutDispatchNotRecorded() {
        PerfMonitor.resetForTest()
        PerfMonitor.clockMs = { 2000L }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.noteRimeDequeued()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_RIME_QUEUE])
    }

    @Test
    fun gateOff_queueProbesRecordNothing() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.noteKeyQueued()
        now = 1005L
        PerfMonitor.noteKeyDequeued()
        PerfMonitor.noteRimeQueued()
        now = 1010L
        PerfMonitor.noteRimeDequeued()
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_QUEUE])
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_RIME_QUEUE])
    }

    @Test
    fun candidateRestoreStageRecordsWhenGateOn() {
        PerfMonitor.resetForTest()
        var now = 3000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        val start = PerfMonitor.stageStart()
        now = 3040L
        PerfMonitor.noteStage(PerfMonitor.Event.CANDIDATE_RESTORE, start)
        assertEquals(40L, PerfMonitor.aggregates()[PerfMonitor.Event.CANDIDATE_RESTORE]!!.max)
    }

    @Test
    fun candidatePanelStageRecordsWhenGateOn() {
        PerfMonitor.resetForTest()
        var now = 4000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        val start = PerfMonitor.stageStart()
        now = 4007L
        PerfMonitor.noteStage(PerfMonitor.Event.CANDIDATE_PANEL, start)
        assertEquals(7L, PerfMonitor.aggregates()[PerfMonitor.Event.CANDIDATE_PANEL]!!.max)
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
        PerfMonitor.noteFrameInterval(61_000L)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME])
        val susp = PerfMonitor.aggregates()[PerfMonitor.Event.FRAME_SUSPEND]!!
        assertEquals(1L, susp.count)
        assertEquals(61_000L, susp.max)
        // 150ms 仍记 SLOW_FRAME
        PerfMonitor.noteFrameInterval(150L)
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
        PerfMonitor.noteFrameInterval(50L)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME])
        PerfMonitor.noteFrameInterval(150L)
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.SLOW_FRAME]!!.count)
    }

    // ---- P4：诊断门控与分段探针 ----

    @Test
    fun gateOff_probes_recordNothing() {
        PerfMonitor.resetForTest()
        assertEquals(-1L, PerfMonitor.stageStart())
        PerfMonitor.noteStage(PerfMonitor.Event.KEY_ENGINE, -1L)
        val out = PerfMonitor.measureStage(PerfMonitor.Event.KEY_ENGINE) { "ok" }
        assertEquals("ok", out)
        PerfMonitor.noteStartupStep("setupEngine", 321L, true)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_ENGINE])
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.STARTUP_STEP])
    }

    @Test
    fun gateOff_measureStage_propagatesExceptionWithoutRecording() {
        PerfMonitor.resetForTest()
        var threw = false
        try {
            PerfMonitor.measureStage(PerfMonitor.Event.KEY_ENGINE) { throw IllegalStateException("x") }
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertNull(PerfMonitor.aggregates()[PerfMonitor.Event.KEY_ENGINE])
    }

    @Test
    fun gateOn_measureStage_recordsDuration() {
        PerfMonitor.resetForTest()
        var now = 1000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        val out = PerfMonitor.measureStage(PerfMonitor.Event.KEY_ENGINE) {
            now = 1140L
            "ok"
        }
        assertEquals("ok", out)
        val agg = PerfMonitor.aggregates()[PerfMonitor.Event.KEY_ENGINE]!!
        assertEquals(1L, agg.count)
        assertEquals(140L, agg.max)
    }

    @Test
    fun gateOn_measureStage_recordsEvenOnThrow() {
        PerfMonitor.resetForTest()
        var now = 2000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        try {
            PerfMonitor.measureStage(PerfMonitor.Event.KEY_ENGINE) {
                now = 2050L
                throw IllegalStateException("x")
            }
        } catch (ignored: IllegalStateException) {
        }
        assertEquals(50L, PerfMonitor.aggregates()[PerfMonitor.Event.KEY_ENGINE]!!.max)
    }

    @Test
    fun gateOn_noteStage_recordsDuration() {
        PerfMonitor.resetForTest()
        var now = 3000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        val start = PerfMonitor.stageStart()
        now = 3075L
        PerfMonitor.noteStage(PerfMonitor.Event.KEY_DISPATCH, start)
        assertEquals(75L, PerfMonitor.aggregates()[PerfMonitor.Event.KEY_DISPATCH]!!.max)
    }

    @Test
    fun gateToggle_stopsRecording() {
        PerfMonitor.resetForTest()
        var now = 4000L
        PerfMonitor.clockMs = { now }
        PerfMonitor.setDiagnosticEnabled(true)
        PerfMonitor.measureStage(PerfMonitor.Event.KEY_COMMIT) { now = 4010L }
        PerfMonitor.setDiagnosticEnabled(false)
        PerfMonitor.measureStage(PerfMonitor.Event.KEY_COMMIT) { now = 4999L }
        assertEquals(1L, PerfMonitor.aggregates()[PerfMonitor.Event.KEY_COMMIT]!!.count)
    }

    @Test
    fun gateOn_startupStep_recordsWithMeta() {
        PerfMonitor.resetForTest()
        val root = Files.createTempDirectory("perf").toFile()
        try {
            PerfMonitor.configure(root)
            PerfMonitor.setDiagnosticEnabled(true)
            PerfMonitor.noteStartupStep("setupEngine", 321L, true)
            PerfMonitor.noteStartupStep("setupEngine", 50L, false)
            val agg = PerfMonitor.aggregates()[PerfMonitor.Event.STARTUP_STEP]!!
            assertEquals(2L, agg.count)
            assertEquals(321L, agg.max)
            PerfMonitor.flush()
            val dir = File(root, "Logs/performance")
            val lines = dir.listFiles { f -> f.name.endsWith(".jsonl") }!!
                .single().readText().trim().lines()
            assertEquals(2, lines.size)
            val first = Json.parseToJsonElement(lines[0]).jsonObject
            assertEquals("STARTUP_STEP", first["event"]!!.jsonPrimitive.content)
            assertEquals(321L, first["value"]!!.jsonPrimitive.content.toLong())
            assertEquals("setupEngine", first["meta"]!!.jsonObject["step"]!!.jsonPrimitive.content)
            assertEquals("true", first["meta"]!!.jsonObject["ok"]!!.jsonPrimitive.content)
            val second = Json.parseToJsonElement(lines[1]).jsonObject
            assertEquals("false", second["meta"]!!.jsonObject["ok"]!!.jsonPrimitive.content)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun gateOn_watchdogFactory_startStop() {
        PerfMonitor.resetForTest()
        val posts = mutableListOf<Runnable>()
        val removes = mutableListOf<Runnable>()
        PerfMonitor.watchdogFactory = { onLag ->
            MainThreadWatchdog(
                post = { r -> posts.add(r) },
                postDelayed = { _, _ -> },
                remove = { r -> removes.add(r) },
                clockMs = { 0L },
                onLag = onLag,
            )
        }
        PerfMonitor.setDiagnosticEnabled(true)
        assertEquals(1, posts.size)
        PerfMonitor.setDiagnosticEnabled(true)
        assertEquals(1, posts.size)
        PerfMonitor.setDiagnosticEnabled(false)
        assertEquals(1, removes.size)
        assertTrue(removes.single() === posts.single())
        PerfMonitor.setDiagnosticEnabled(true)
        assertEquals(2, posts.size)
        assertFalse(removes.last() === posts.last())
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
