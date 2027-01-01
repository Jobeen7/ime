package com.jobeen.ime.skin.perf

import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 键盘性能埋点与报告（2026-10-29 item-1 B）。
 *
 * - 事件（只记元数据与耗时，绝不记输入内容、候选词、剪贴板）：
 *   COLD_START（进程启动→首个键盘窗口挂接，超 15 秒不记：进程
 *   可能先为设置页/同步启动，间隔不是冷启动耗时）、KEY_TO_COMMIT
 *   （触发提交的动作→引擎提交上屏，近似值：最近一次按键或候选
 *   点选到其后首次提交的间隔，含引擎异步，仅作趋势参考；
 *   2026-12-09 之前只记按键锚点，候选点选错配到末字母、含决策
 *   时间，现已由 noteCandidateTap 重定锚点）、SKIN_APPLY
 *   （皮肤应用事务耗时）、SLOW_FRAME（活动窗口内帧间隔＞100ms
 *   的掉帧；键盘静止时帧回调约 263ms 一次的空闲节律不记，
 *   2027-01-01 诊断一天 8434 条即此物；间隔＞60s 是后台挂起
 *   间隙，另记 FRAME_SUSPEND，不污染最大值）、
 *   MEMORY（进程 PSS，value 字段单位 KB，非耗时）、
 *   FRAME_LAG（vsync 到回调执行的迟到，主线程忙的信号）、
 *   FRAME_SUSPEND（帧间隔＞60s 的挂起间隙计数）。
 * - 聚合：进程内计数＋均值＋最大值（开发页直接读）。
 * - 落盘：JSONL 按日分文件写 `Logs/performance/perf-<日期>.jsonl`
 *  （filesDir 下），后台单线程追加，不阻塞主线程；诊断 zip
 *   导出时一并打包（见 DiagExporter）。
 * - 自动化基准需真机／CI：本 VM 无模拟器，埋点本身不产生
 *   基准数字；基线数据以真机实测为准，不在此处伪造。
 */
object PerfMonitor {

    enum class Event {
        COLD_START, KEY_TO_COMMIT, SKIN_APPLY, SLOW_FRAME, MEMORY,
        FRAME_LAG, FRAME_SUSPEND,
    }

    data class Aggregate(val count: Long, val avg: Double, val max: Long)

    /** 掉帧阈值：帧间隔超过它记一次 SLOW_FRAME。 */
    const val SLOW_FRAME_THRESHOLD_MS = 100L

    /** 帧回调迟到阈值：vsync 到回调执行的间隔超过它记一次 FRAME_LAG。 */
    const val FRAME_LAG_THRESHOLD_MS = 16L

    /** 帧间隔挂起阈值：超过它不是掉帧，是后台挂起/恢复间隙，记 FRAME_SUSPEND。 */
    const val FRAME_SUSPEND_THRESHOLD_MS = 60_000L

    /** 冷启动上限：超过它进程多半先为别的事启动，间隔不作冷启动耗时。 */
    const val COLD_START_CAP_MS = 15_000L

    /** 掉帧活动窗口：按键/点选后这段时间内长帧间隔才算掉帧。 */
    const val SLOW_FRAME_ACTIVITY_WINDOW_MS = 2_000L

    /** 按键→提交配对窗口：超过它视为无配对（引擎异步滞后，不记）。 */
    const val KEY_COMMIT_WINDOW_MS = 2000L

    /** perf JSONL 单文件轮转上限（8 MiB）。 */
    const val MAX_PERF_FILE_BYTES = 8L * 1024 * 1024

    /** perf JSONL 保留文件数（按修改时间留最新，含 .1 轮转件）。 */
    const val MAX_PERF_FILES = 7

    /** 轮转清理：perf-*.jsonl(.1) 只留最新 [MAX_PERF_FILES] 个。 */
    internal fun prunePerfFiles(dir: File) {
        val files = dir.listFiles { f ->
            f.isFile && f.name.startsWith("perf-") &&
                (f.name.endsWith(".jsonl") || f.name.endsWith(".jsonl.1"))
        }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_PERF_FILES).forEach { it.delete() }
    }

    internal var clockMs: () -> Long = { SystemClock.elapsedRealtime() }

    /** uptime 时钟（Choreographer 的 frameTimeNanos 与它同基；elapsedRealtime 含深睡，不可混用）。 */
    internal var uptimeMs: () -> Long = { SystemClock.uptimeMillis() }

    private val lock = Any()
    private val aggregates = mutableMapOf<Event, Aggregate>()
    private var perfDir: File? = null
    private var processStartMs: Long = -1L
    private var coldStartRecorded = false
    private var lastPressMs: Long = 0L

    /** 最近按键/点选的 uptime 时刻（帧时间同基，掉帧活动门控用）。 */
    private var lastActivityUptimeMs: Long = -1L

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "perf-writer").apply { isDaemon = true }
    }

    /** 应用启动时调用一次（filesDir 锚定落盘目录）。 */
    fun configure(filesDir: File) {
        synchronized(lock) {
            perfDir = File(filesDir, "Logs/performance")
        }
    }

    /** 进程启动时刻（调用方传 Process.getStartElapsedRealtime()）。 */
    fun noteProcessStart(startElapsedMs: Long) {
        synchronized(lock) { processStartMs = startElapsedMs }
    }

    /** 首个键盘窗口挂接时调用一次：冷启动耗时只记首个窗口。 */
    fun noteFirstFrame() {
        val now = clockMs()
        val start = synchronized(lock) {
            if (coldStartRecorded) return
            coldStartRecorded = true
            processStartMs
        }
        if (start > 0L) {
            val duration = now - start
            if (duration in 0..COLD_START_CAP_MS) record(Event.COLD_START, duration)
        }
    }

    /** 按键分发起点（BaseKeyboard.onAction 入口）。 */
    fun noteKeyPress() {
        synchronized(lock) {
            lastPressMs = clockMs()
            lastActivityUptimeMs = uptimeMs()
        }
    }

    /**
     * 候选点选起点（RimeEngine.selectCandidate 入口，2026-12-09 根因修测量）：
     * 候选点选不走 onAction、不调 [noteKeyPress]，不记它，KEY_TO_COMMIT
     * 会错配到点选前的最后一个按键、把用户选词的决策时间算进提交耗时。
     * 点选与按键共用同一个单槽锚点 [lastPressMs]——点选覆盖掉陈旧的
     * 按键锚点，提交配对“点选→上屏”。数字键选词（#2）本身走 onAction，
     * 已在按键时设过锚点，点选再设一次是同一时刻（微秒级），无影响。
     */
    fun noteCandidateTap() {
        synchronized(lock) {
            lastPressMs = clockMs()
            lastActivityUptimeMs = uptimeMs()
        }
    }

    /** 引擎提交终点（MessageHandler 处理 Commit 前）：首个提交配对一次。 */
    fun noteCommit() {
        val now = clockMs()
        val press = synchronized(lock) {
            val p = lastPressMs
            lastPressMs = 0L
            p
        }
        if (press > 0L) {
            val duration = now - press
            if (duration in 0..KEY_COMMIT_WINDOW_MS) record(Event.KEY_TO_COMMIT, duration)
        }
    }

    /**
     * 帧间隔（Choreographer 回调）：活动窗口内超阈值记一次掉帧；
     * 超挂起阈值另记 FRAME_SUSPEND。[frameTimeMs] 是 vsync 的
     * uptime 时刻，与活动锚点同基。
     */
    fun noteFrameInterval(intervalMs: Long, frameTimeMs: Long = uptimeMs()) {
        if (intervalMs > FRAME_SUSPEND_THRESHOLD_MS) {
            // 后台挂起/恢复间隙（实测可达 20 分钟）不是掉帧：另记事件，
            // 不再污染 SLOW_FRAME 的最大值（2026-12-09 设备报告 722077ms 即此物）。
            record(Event.FRAME_SUSPEND, intervalMs)
        } else if (intervalMs > SLOW_FRAME_THRESHOLD_MS) {
            // 键盘静止时帧回调是约 263ms 一次的空闲节律，不是掉帧：
            // 只记按键/点选后活动窗口内的长帧间隔。
            val active = synchronized(lock) {
                lastActivityUptimeMs >= 0L &&
                    frameTimeMs - lastActivityUptimeMs in 0..SLOW_FRAME_ACTIVITY_WINDOW_MS
            }
            if (active) record(Event.SLOW_FRAME, intervalMs)
        }
    }

    /**
     * 帧回调迟到（Choreographer 回调）：vsync 时刻到回调执行的间隔。
     * 主线程正忙时回调被推迟，迟到量即主线程忙的信号；超一帧（16ms）才记。
     * frameTimeMs 与 uptimeMs 同基（elapsedRealtime 含深睡，不可混用）。
     */
    fun noteFrameLag(frameTimeMs: Long) {
        val lag = uptimeMs() - frameTimeMs
        if (lag > FRAME_LAG_THRESHOLD_MS) record(Event.FRAME_LAG, lag)
    }

    /** 通用记录：聚合＋JSONL 落盘（只记事件名、数值、元数据字符串）。 */
    fun record(event: Event, value: Long, meta: Map<String, String> = emptyMap()) {
        synchronized(lock) {
            val prev = aggregates[event]
            aggregates[event] = if (prev == null) {
                Aggregate(1, value.toDouble(), value)
            } else {
                Aggregate(
                    prev.count + 1,
                    (prev.avg * prev.count + value) / (prev.count + 1),
                    maxOf(prev.max, value),
                )
            }
        }
        val dir = synchronized(lock) { perfDir } ?: return
        val ts = System.currentTimeMillis()
        val line = buildJsonObject {
            put("ts", ts)
            put("event", event.name)
            put("value", value)
            put("meta", JsonObject(meta.mapValues { (_, v) -> kotlinx.serialization.json.JsonPrimitive(v) }))
        }.toString()
        writer.execute {
            runCatching {
                dir.mkdirs()
                val name = "perf-" +
                    SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ts)) + ".jsonl"
                val file = File(dir, name)
                // 单文件轮转上限：超限旧文件改名 .1（覆盖更旧），
                // 当日新文件从头写，长跑不无界涨盘。
                if (file.length() > MAX_PERF_FILE_BYTES) {
                    val rotated = File(dir, "$name.1")
                    rotated.delete()
                    file.renameTo(rotated)
                }
                file.appendText(line + "\n", Charsets.UTF_8)
                prunePerfFiles(dir)
            }
        }
    }

    /** 开发页读数：各事件聚合快照（MEMORY 的 avg/max 单位为 KB）。 */
    fun aggregates(): Map<Event, Aggregate> = synchronized(lock) { aggregates.toMap() }

    /** 等待后台写盘完成（测试与关机路径用）。 */
    fun flush() {
        runCatching { writer.submit {}.get() }
    }

    /** 仅测试用：清聚合与配对状态（不碰落盘目录配置）。 */
    internal fun resetForTest() {
        // 测试时钟：uptime 默认跟随 clockMs，单测只设 clockMs 也不
        // 会打到 Android SystemClock 桩。
        uptimeMs = { clockMs() }
        synchronized(lock) {
            aggregates.clear()
            coldStartRecorded = false
            lastPressMs = 0L
            lastActivityUptimeMs = -1L
            processStartMs = -1L
        }
    }
}
