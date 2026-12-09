// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.manager

import com.jobeen.ime.data.database.PhraseDao
import com.jobeen.ime.data.database.PhraseRecord
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * P1-2：常用语输入码查询改内存缓存。
 *
 * 缝：PhraseManager.getByShortcutCached(dao, code)（internal）＋
 * invalidateShortcutCache()（internal）。host 单测不碰 Room，
 * 以 FakePhraseDao 驱动缓存状态机；DAO 调用次数即“走库／走缓存”
 * 的断言。
 *
 * 写路径（insert／update／applyOrder／delete／deleteAll／setPinned）
 * 的失效调用需 Room，主机上跑不起来——收尾时以代码核对每条写路径
 * 都调 invalidateShortcutCache()，见报告；此处只测失效原语本身。
 * markUsed 不失效：getByShortcut 的 DAO 语句按 pinned／sortOrder／
 * createdAt 排序，lastUsedAt 从不参与（见 PhraseShortcutTest 的
 * daoGetByShortcut_doesNotUseLastUsed），故 markUsed 改 lastUsedAt
 * 在自动排序开／关两种状态下都不影响 getByShortcut 的结果。
 */
class PhraseShortcutCacheTest {

    private class FakePhraseDao : PhraseDao {
        val records = mutableListOf<PhraseRecord>()
        var getByShortcutCalls = 0
        var failGetByShortcut = false

        override suspend fun insert(record: PhraseRecord): Long {
            val id = (records.maxOfOrNull { it.id } ?: 0L) + 1
            records += record.copy(id = id)
            return id
        }

        override suspend fun insertAll(records: List<PhraseRecord>) {
            this.records += records
        }

        override suspend fun update(record: PhraseRecord): Int {
            val i = records.indexOfFirst { it.id == record.id }
            if (i < 0) return 0
            records[i] = record
            return 1
        }

        override suspend fun getAll(): List<PhraseRecord> = records.toList()

        override suspend fun getAllAutoSorted(): List<PhraseRecord> = records.toList()

        override suspend fun getByShortcut(code: String): List<PhraseRecord> {
            getByShortcutCalls++
            if (failGetByShortcut) throw IllegalStateException("fake db failure")
            // 与 DAO 语句同口径：pinned DESC, sortOrder ASC, createdAt DESC。
            return records.filter { it.shortcut == code }
                .sortedWith(
                    compareByDescending<PhraseRecord> { it.pinned }
                        .thenBy { it.sortOrder }
                        .thenByDescending { it.createdAt },
                )
        }

        override suspend fun setLastUsedById(id: Long, at: Long): Int {
            val i = records.indexOfFirst { it.id == id }
            if (i < 0) return 0
            records[i] = records[i].copy(lastUsedAt = at)
            return 1
        }

        override suspend fun setPinnedById(id: Long, pinned: Boolean): Int {
            val i = records.indexOfFirst { it.id == id }
            if (i < 0) return 0
            records[i] = records[i].copy(pinned = pinned)
            return 1
        }

        override suspend fun minSortOrder(): Long? = records.minOfOrNull { it.sortOrder }

        override suspend fun getById(id: Long): PhraseRecord? =
            records.firstOrNull { it.id == id }

        override suspend fun deleteById(id: Long): Int =
            if (records.removeIf { it.id == id }) 1 else 0

        override suspend fun deleteAll(): Int {
            val n = records.size
            records.clear()
            return n
        }

        override suspend fun search(query: String): List<PhraseRecord> = emptyList()
    }

    @Before
    fun reset() {
        PhraseManager.invalidateShortcutCache()
    }

    private fun phrase(id: Long, text: String, shortcut: String, sortOrder: Long = 0) =
        PhraseRecord(
            id = id, text = text, label = text, createdAt = 1_000L + id,
            sortOrder = sortOrder, shortcut = shortcut,
        )

    @Test
    fun firstReadHitsDao_secondReadServedFromCache() = runBlocking {
        val dao = FakePhraseDao().apply {
            records += phrase(1, "辛苦了", "rq", sortOrder = 2)
            records += phrase(2, "收到", "rq", sortOrder = 1)
        }
        val first = PhraseManager.getByShortcutCached(dao, "rq")
        assertEquals(1, dao.getByShortcutCalls)
        assertEquals(listOf("收到", "辛苦了"), first.map { it.text })

        val second = PhraseManager.getByShortcutCached(dao, "rq")
        assertEquals(1, dao.getByShortcutCalls)
        assertEquals(first, second)
    }

    @Test
    fun differentCodeHitsDaoSeparately() = runBlocking {
        val dao = FakePhraseDao().apply {
            records += phrase(1, "辛苦了", "rq")
            records += phrase(2, "你好", "nh")
        }
        PhraseManager.getByShortcutCached(dao, "rq")
        PhraseManager.getByShortcutCached(dao, "nh")
        assertEquals(2, dao.getByShortcutCalls)
        // 各自走缓存后不再查库。
        PhraseManager.getByShortcutCached(dao, "rq")
        PhraseManager.getByShortcutCached(dao, "nh")
        assertEquals(2, dao.getByShortcutCalls)
    }

    @Test
    fun invalidateClearsCache_nextReadSeesNewData() = runBlocking {
        val dao = FakePhraseDao().apply {
            records += phrase(1, "辛苦了", "rq")
        }
        assertEquals(listOf("辛苦了"), PhraseManager.getByShortcutCached(dao, "rq").map { it.text })
        assertEquals(1, dao.getByShortcutCalls)

        // 库里改了（模拟一次写路径成功后的状态），失效后下次读到新值。
        dao.records += phrase(2, "收到", "rq", sortOrder = -1)
        PhraseManager.invalidateShortcutCache()
        assertEquals(
            listOf("收到", "辛苦了"),
            PhraseManager.getByShortcutCached(dao, "rq").map { it.text },
        )
        assertEquals(2, dao.getByShortcutCalls)
    }

    @Test
    fun daoFailureReturnsEmptyAndDoesNotCache() = runBlocking {
        val dao = FakePhraseDao().apply {
            records += phrase(1, "辛苦了", "rq")
            failGetByShortcut = true
        }
        assertTrue(PhraseManager.getByShortcutCached(dao, "rq").isEmpty())
        assertEquals(1, dao.getByShortcutCalls)

        // 失败不缓存为空：恢复后下次读重新查库、拿到数据。
        dao.failGetByShortcut = false
        assertEquals(listOf("辛苦了"), PhraseManager.getByShortcutCached(dao, "rq").map { it.text })
        assertEquals(2, dao.getByShortcutCalls)
    }

    @Test
    fun emptyResultIsCached() = runBlocking {
        val dao = FakePhraseDao()
        assertTrue(PhraseManager.getByShortcutCached(dao, "rq").isEmpty())
        assertEquals(1, dao.getByShortcutCalls)
        // 空结果同样缓存：同码再读不查库（该码无常用语是稳定事实，
        // 有新增时写路径失效）。
        assertTrue(PhraseManager.getByShortcutCached(dao, "rq").isEmpty())
        assertEquals(1, dao.getByShortcutCalls)
    }
}
