package com.jobeen.ime.skin.perf

/**
 * 主线程阻塞看门狗（P4，与帧间隔探针互补：帧探针只计掉帧数，
 * 本看门狗量主线程单次停顿的时长）。
 *
 * 机制：向主 Looper 投一个带时间戳的 runnable；它跑起来时算
 * posted→run 的滞后，超阈值上报一次，随后延时重投（下一次停顿
 * 再报一次，不刷屏）。停顿期间只有一个待跑的 runnable，故一次
 * 长阻塞只产生一次上报——不存在按帧重复报警。
 *
 * 重投必须走延时投递：无延时立即重投等于主线程空转死循环
 * （诊断模式开着后台 1 小时 CPU 56 分钟，2026-12-09 真机确认）。
 *
 * post/postDelayed/remove/clock 全部可注入：生产走主 Handler + uptimeMillis（不含深睡），
 * 单测走手动调度。stop 后已投的 runnable 即使被跑到也是 no-op，
 * 且 onLag 里 stop 也不会再重投。
 *
 * 真卡死上报：主线程冻住时 tick 本身跑不了、恢复前无从上报（进程
 * 被系统杀掉则永远丢）。[freezeChecker] 开时另起一条守护线程，
 * 每 [CHECK_INTERVAL_MS] 看一次待跑 tick 的年龄，超阈值即从后台
 * 线程上报一次（同一 tick 不重复报，主线程恢复后 tick 也不再补报）。
 * 电池窗口：只在诊断门控开时存在，stop 即退出；250ms 一次醒转
 * 只做一次减法比较，不持 wakelock、深睡时随进程一起睡。
 */
class MainThreadWatchdog(
    private val post: (Runnable) -> Unit,
    private val postDelayed: (Runnable, Long) -> Unit,
    private val remove: (Runnable) -> Unit,
    private val clockMs: () -> Long,
    private val thresholdMs: Long = MAIN_LAG_THRESHOLD_MS,
    private val freezeChecker: Boolean = false,
    private val onLag: (Long) -> Unit,
) {
    companion object {
        /** 主线程停顿上报阈值：1 秒（帧掉阈 100ms 已由 SLOW_FRAME 覆盖；此处只抓真阻塞，ANR 线是 5 秒）。 */
        const val MAIN_LAG_THRESHOLD_MS = 1000L

        /** tick 重投间隔：100ms（1000ms 阈值的十分之一，够密到不错过真阻塞、又不空转）。 */
        const val TICK_INTERVAL_MS = 100L

        /** 后台冻结检查间隔：250ms（阈值的四分之一；诊断开时才有此线程）。 */
        const val CHECK_INTERVAL_MS = 250L

        /** 挂起间隙阈值：lag 超过它不是主线程阻塞，是进程挂起/深睡间隙，不上报。 */
        const val SUSPEND_GAP_MS = 60_000L
    }

    private val tick = Runnable { onTick() }

    @Volatile
    private var running = false

    @Volatile
    private var postedAtMs = 0L

    /** 已为哪个 postedAt 上报过（后台检查与主线程 tick 共用，防重复报）。 */
    @Volatile
    private var reportedForMs = -1L

    private var checkerThread: Thread? = null

    /** 上报认领锁：后台检查与主线程 tick 谁先认领谁报，另一个跳过。 */
    private val reportLock = Any()

    fun start() {
        if (running) return
        running = true
        reportedForMs = -1L
        postedAtMs = clockMs()
        post(tick)
        if (freezeChecker) {
            checkerThread = Thread({
                while (running) {
                    try {
                        Thread.sleep(CHECK_INTERVAL_MS)
                    } catch (ignored: InterruptedException) {
                        break
                    }
                    checkFreeze()
                }
            }, "main-thread-watchdog").apply {
                isDaemon = true
                start()
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        checkerThread?.interrupt()
        checkerThread = null
        remove(tick)
    }

    /**
     * 后台冻结检查（守护线程周期调，单测可直调）：待跑 tick 年龄
     * 超阈值且未报过即上报。注意 postedAt 是排程时刻、tick 本应
     * 在 TICK_INTERVAL 后跑，故年龄含一个 tick 间隔基线，与主线程
     * tick 自报的 lag 同口径。
     */
    internal fun checkFreeze() {
        if (!running) return
        val posted = postedAtMs
        val lag = clockMs() - posted
        val claim = synchronized(reportLock) {
            if (lag > thresholdMs && lag <= SUSPEND_GAP_MS &&
                reportedForMs != posted
            ) {
                reportedForMs = posted
                true
            } else {
                false
            }
        }
        if (claim) onLag(lag)
    }

    private fun onTick() {
        if (!running) return
        val now = clockMs()
        val lag = now - postedAtMs
        val claim = synchronized(reportLock) {
            if (lag > thresholdMs && lag <= SUSPEND_GAP_MS &&
                reportedForMs != postedAtMs
            ) {
                reportedForMs = postedAtMs
                true
            } else {
                false
            }
        }
        if (claim) onLag(lag)
        if (!running) return
        postedAtMs = now
        postDelayed(tick, TICK_INTERVAL_MS)
    }
}
