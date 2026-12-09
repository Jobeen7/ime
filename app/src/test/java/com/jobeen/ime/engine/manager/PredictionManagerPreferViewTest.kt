// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.manager

import android.content.ContextWrapper
import com.jobeen.ime.data.database.CandidatePrefer
import com.jobeen.ime.data.database.CandidatePreferDao
import com.jobeen.ime.data.manager.CandidatePreferCache
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * P0-1：预测路径偏好读口径（与重排路径同款）。
 *
 * 旧实现在 modelPredictions 里调 CandidatePreferCache.snapshot(context)，
 * 每轮预测全量拷贝上限 5000 条的 HashMap。改后：已加载走 readOnlyView
 * （零拷贝活视图），未加载不挂起等库、先用当前缓存出本轮。
 *
 * 缝：PredictionManager.prefersView()（internal）。host 单测不碰
 * Room（FakePreferDao 驱动 loadSnapshot）与真模型文件（只测偏好
 * 读口径，不测预测本身）。
 */
class PredictionManagerPreferViewTest {

    private class FakeContext : ContextWrapper(null)

    private class FakePreferDao : CandidatePreferDao {
        private val counts = ConcurrentHashMap<String, Int>()

        fun setCount(text: String, count: Int) {
            counts[text] = count
        }

        override suspend fun get(text: String): CandidatePrefer? = null

        override suspend fun getAllByTextIn(texts: List<String>): List<CandidatePrefer> =
            emptyList()

        override suspend fun getAllCounts(): List<CandidatePreferDao.PreferCount> =
            counts.map { (text, count) -> CandidatePreferDao.PreferCount(text, count) }

        override suspend fun upsert(text: String, context: String, now: Long) {
            counts[text] = (counts[text] ?: 0) + 1
        }

        override suspend fun insertOrIgnoreZero(text: String, context: String, now: Long) {
            counts.putIfAbsent(text, 0)
        }

        override suspend fun incrementExisting(text: String, context: String, now: Long) {
            counts.merge(text, 1, Int::plus)
        }

        override suspend fun count(): Int = counts.size

        override suspend fun getAllFull(): List<CandidatePrefer> = emptyList()

        override suspend fun insertAll(items: List<CandidatePrefer>) = Unit

        override suspend fun deleteAll() {
            counts.clear()
        }

        override suspend fun pruneToLimit(limit: Int) = Unit
    }

    @Before
    fun reset() {
        CandidatePreferCache.invalidate()
    }

    @After
    fun tearDown() {
        CandidatePreferCache.invalidate()
    }

    @Test
    fun prefersView_loaded_returnsLiveViewNotCopy() = runBlocking {
        val dao = FakePreferDao().apply { setCount("你好", 5) }
        CandidatePreferCache.loadSnapshot(dao)
        assertTrue(CandidatePreferCache.isLoaded())

        val manager = PredictionManager(FakeContext())
        val view = manager.prefersView()
        assertEquals(5, view["你好"])
        // 活视图：拿到视图之后落点的新点击，同一张视图里可见；
        // 全量拷贝会永远停在 5。
        CandidatePreferCache.noteUpsert("你好")
        CandidatePreferCache.flushLandings()
        assertEquals(6, view["你好"])
    }

    @Test
    fun prefersView_loaded_reflectsLoadedCounts() = runBlocking {
        val dao = FakePreferDao().apply {
            setCount("谢谢", 3)
            setCount("收到", 7)
        }
        CandidatePreferCache.loadSnapshot(dao)

        val manager = PredictionManager(FakeContext())
        val view = manager.prefersView()
        assertEquals(3, view["谢谢"])
        assertEquals(7, view["收到"])
        assertEquals(null, view["不存在"])
    }

    @Test
    fun prefersView_unloaded_returnsPromptlyWithoutWaitingForLoad() = runBlocking {
        assertFalse(CandidatePreferCache.isLoaded())
        val manager = PredictionManager(FakeContext())
        // 未加载时不得挂起等库：5 秒内必须返回（旧 snapshot 口径
        // 会在本轮等加载完成）。
        val view = withTimeout(5_000) { manager.prefersView() }
        assertTrue(view.isEmpty())
        // prefersView 本身不触发加载（触发是 modelPredictions 的事，
        // 见 ensureLoadInBackground）；此处只断言不等待。
        assertFalse(CandidatePreferCache.isLoaded())
    }

    @Test
    fun prefersView_unloaded_seesDirectlyLandedCounts() = runBlocking {
        assertFalse(CandidatePreferCache.isLoaded())
        CandidatePreferCache.noteUpsert("再见")
        CandidatePreferCache.flushLandings()

        val manager = PredictionManager(FakeContext())
        assertEquals(1, manager.prefersView()["再见"])
    }

    @Test
    fun prefersView_atPreferLimit_isStillLiveViewNotCopy() = runBlocking {
        // 验收补强（5000 条规模）：满上限时仍走活视图、不是全量拷贝。
        // 5000 条全拷贝是 HashMap(cache)；活视图的证明与小规模同一招：
        // 拿到视图后落点的新点击，同一张视图里可见。
        val dao = FakePreferDao().apply {
            repeat(5_000) { i -> setCount("词$i", i % 7 + 1) }
        }
        CandidatePreferCache.loadSnapshot(dao)
        assertTrue(CandidatePreferCache.isLoaded())

        val manager = PredictionManager(FakeContext())
        val view = manager.prefersView()
        assertEquals(5_000, view.size)
        assertEquals(3, view["词2"])
        CandidatePreferCache.noteUpsert("词2")
        CandidatePreferCache.flushLandings()
        assertEquals(4, view["词2"])
    }

    @Test
    fun prefersView_sameValuesAsSnapshot() = runBlocking {
        // 偏好加权与改前一致的依据：同一时刻，readOnlyView 与旧
        // snapshot() 读到同一张表的同一组值（只差活视图与拷贝，
        // 不差内容）。改前 modelPredictions 用 snapshot() 的值打分，
        // 改后用 prefersView() 的值打分，期望分／排序不变。
        val dao = FakePreferDao().apply {
            setCount("谢谢", 3)
            setCount("收到", 7)
        }
        CandidatePreferCache.loadSnapshot(dao)

        val manager = PredictionManager(FakeContext())
        val view = manager.prefersView()
        val snapshot = CandidatePreferCache.snapshot(FakeContext())
        assertEquals(snapshot, view)
    }
}
