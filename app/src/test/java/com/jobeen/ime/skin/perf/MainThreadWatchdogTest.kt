package com.jobeen.ime.skin.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P4 主线程阻塞看门狗：滞后上报、重投、停止语义（手动调度驱动）。 */
class MainThreadWatchdogTest {

    private class Harness(
        var now: Long = 0L,
        onLag: ((Long) -> Unit)? = null,
    ) {
        /** 立即投递（start 首投）。 */
        val posts = mutableListOf<Runnable>()
        /** 延时投递（tick 重投）：每项为（runnable，延时毫秒）。 */
        val delayedPosts = mutableListOf<Pair<Runnable, Long>>()
        val removes = mutableListOf<Runnable>()
        val lags = mutableListOf<Long>()
        val watchdog = MainThreadWatchdog(
            post = { r -> posts.add(r) },
            postDelayed = { r, delayMs -> delayedPosts.add(r to delayMs) },
            remove = { r -> removes.add(r) },
            clockMs = { now },
            onLag = onLag ?: { lag -> lags += lag },
        )

        /** 跑最近一次排上的 tick（首投走 posts，重投走 delayedPosts）。 */
        fun runLastTick() {
            val lastDelayed = delayedPosts.lastOrNull()
            if (lastDelayed != null) {
                lastDelayed.first.run()
            } else {
                posts.last().run()
            }
        }
    }

    @Test
    fun lagOverThreshold_reportsOnceAndReposts() {
        val h = Harness()
        h.watchdog.start()
        assertEquals(1, h.posts.size)
        h.now = 1500L
        h.runLastTick()
        assertEquals(listOf(1500L), h.lags)
        assertEquals(1, h.delayedPosts.size)
        assertEquals(MainThreadWatchdog.TICK_INTERVAL_MS, h.delayedPosts.single().second)
        h.now = 1600L
        h.runLastTick()
        assertEquals(listOf(1500L), h.lags)
        assertEquals(2, h.delayedPosts.size)
    }

    @Test
    fun lagAtOrUnderThreshold_noReport() {
        val h = Harness()
        h.watchdog.start()
        h.now = 1000L
        h.runLastTick()
        assertTrue(h.lags.isEmpty())
        assertEquals(1, h.delayedPosts.size)
        h.now = 1500L
        h.runLastTick()
        assertTrue(h.lags.isEmpty())
    }

    @Test
    fun stop_preventsTickWork() {
        val h = Harness()
        h.watchdog.start()
        val tick = h.posts.single()
        h.watchdog.stop()
        assertEquals(listOf(tick), h.removes)
        h.now = 5000L
        tick.run()
        assertTrue(h.lags.isEmpty())
        assertEquals(1, h.posts.size)
        assertTrue(h.delayedPosts.isEmpty())
    }

    @Test
    fun stopFromOnLag_noRepost() {
        lateinit var h: Harness
        h = Harness(onLag = { lag ->
            h.lags.add(lag)
            h.watchdog.stop()
        })
        h.watchdog.start()
        h.now = 2000L
        h.runLastTick()
        assertEquals(listOf(2000L), h.lags)
        assertEquals(1, h.posts.size)
        assertTrue(h.delayedPosts.isEmpty())
    }

    @Test
    fun doubleStart_postsOnce() {
        val h = Harness()
        h.watchdog.start()
        h.watchdog.start()
        assertEquals(1, h.posts.size)
        assertTrue(h.delayedPosts.isEmpty())
    }

    /**
     * 回归：tick 重投必须走延时投递、不能无延时立即重投。
     * 无延时重投等于主线程空转死循环（诊断模式开着后台 1 小时 CPU 56 分钟，
     * 关诊断模式后 CPU 停在 56 分钟不再涨，2026-12-09 真机确认）。
     */
    @Test
    fun repostUsesDelay_notImmediatePost() {
        val h = Harness()
        h.watchdog.start()
        assertEquals(1, h.posts.size)
        h.now = 100L
        h.runLastTick()
        // 重投只能走延时通道，立即投递数不涨。
        assertEquals(1, h.posts.size)
        assertEquals(1, h.delayedPosts.size)
        assertEquals(MainThreadWatchdog.TICK_INTERVAL_MS, h.delayedPosts.single().second)
    }
}
