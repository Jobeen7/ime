// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.data.keyboard.theme.FontChoice
import com.jobeen.ime.data.keyboard.theme.FontRole
import com.jobeen.ime.data.keyboard.theme.GlobalFonts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 全局字体分层纯逻辑：皮肤字族＞全局选择＞系统默认，未知回落默认。 */
class GlobalFontsTest {



    @Test
    fun choiceParseStoreRoundTrip() {
        val choices = listOf(
            FontChoice.Follow,
            FontChoice.System("sans-serif"),
            FontChoice.System("serif"),
            FontChoice.System("monospace"),
            FontChoice.Imported("abc123def456.otf"),
        )
        for (choice in choices) {
            assertEquals(choice, FontChoice.parse(FontChoice.store(choice)))
        }
    }

    @Test
    fun unknownStoredValueParsesAsFollow() {
        assertEquals(FontChoice.Follow, FontChoice.parse("bogus"))
        assertEquals(FontChoice.Follow, FontChoice.parse("file:"))
        assertEquals(FontChoice.Follow, FontChoice.parse(null))
    }

    // ---- 导入字体删除管理（施工单 9 特征 2，纯函数） ----

    @Test
    fun deletableFileNameAcceptsFourExtensions() {
        assertTrue(GlobalFonts.isDeletableFileName("abcdef123456.ttf"))
        assertTrue(GlobalFonts.isDeletableFileName("abcdef123456.otf"))
        assertTrue(GlobalFonts.isDeletableFileName("abcdef123456.ttc"))
        assertTrue(GlobalFonts.isDeletableFileName("abcdef123456.otc"))
        assertTrue(GlobalFonts.isDeletableFileName("MyFont.TTF"))
    }

    @Test
    fun deletableFileNameRejectsTraversalAndBadExt() {
        assertTrue(!GlobalFonts.isDeletableFileName(""))
        assertTrue(!GlobalFonts.isDeletableFileName("abc.txt"))
        assertTrue(!GlobalFonts.isDeletableFileName("noext"))
        assertTrue(!GlobalFonts.isDeletableFileName(".ttf"))
        assertTrue(!GlobalFonts.isDeletableFileName("../secret.ttf"))
        assertTrue(!GlobalFonts.isDeletableFileName("sub/dir.ttf"))
        assertTrue(!GlobalFonts.isDeletableFileName("a\\b.ttf"))
        assertTrue(!GlobalFonts.isDeletableFileName("a..ttf"))
    }

    @Test
    fun purgeReferencesResetsOnlyReferencingRoles() {
        val choices = mapOf(
            FontRole.KEY to FontChoice.Imported("abcdef123456.ttf"),
            FontRole.CANDIDATE to FontChoice.Imported("abcdef123456.ttf"),
            FontRole.POPUP to FontChoice.System("serif"),
            FontRole.TOOLBAR to FontChoice.Follow,
        )
        val (updated, reset) = GlobalFonts.purgeReferences(choices, "abcdef123456.ttf")
        assertEquals(listOf(FontRole.KEY, FontRole.CANDIDATE), reset)
        assertEquals(FontChoice.Follow, updated[FontRole.KEY])
        assertEquals(FontChoice.Follow, updated[FontRole.CANDIDATE])
        assertEquals(FontChoice.System("serif"), updated[FontRole.POPUP])
        assertEquals(FontChoice.Follow, updated[FontRole.TOOLBAR])
    }

    @Test
    fun purgeReferencesWithNoMatchLeavesMapUntouched() {
        val choices = mapOf(
            FontRole.KEY to FontChoice.Imported("abcdef123456.ttf"),
            FontRole.CANDIDATE to FontChoice.Follow,
        )
        val (updated, reset) = GlobalFonts.purgeReferences(choices, "000000000000.otf")
        assertTrue(reset.isEmpty())
        assertEquals(choices, updated)
    }

    // ---- P0-4：字体缓存加 cap（LRU 语义＋日志集合封顶＋clearCaches） ----

    @Test
    fun boundedLru_evictsEldestPastCap() {
        val cache = GlobalFonts.boundedLru<String, Int>(3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        assertEquals(3, cache.size)
        cache["d"] = 4
        assertEquals(3, cache.size)
        assertFalse(cache.containsKey("a"))
        assertTrue(cache.containsKey("b"))
        assertTrue(cache.containsKey("c"))
        assertTrue(cache.containsKey("d"))
    }

    @Test
    fun boundedLru_accessOrder_keepsRecentlyUsed() {
        val cache = GlobalFonts.boundedLru<String, Int>(3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3
        // 读一次 a：访问序下 a 变最新，淘汰时应留 a、淘汰 b
        // （插入序会错淘汰 a）。
        assertEquals(1, cache["a"])
        cache["d"] = 4
        assertEquals(3, cache.size)
        assertTrue(cache.containsKey("a"))
        assertFalse(cache.containsKey("b"))
        assertTrue(cache.containsKey("c"))
        assertTrue(cache.containsKey("d"))
    }

    @Test
    fun boundedLru_atCapNothingEvicted() {
        val cache = GlobalFonts.boundedLru<String, Int>(GlobalFonts.SYSTEM_FONT_CACHE_CAP)
        repeat(GlobalFonts.SYSTEM_FONT_CACHE_CAP) { cache["k$it"] = it }
        assertEquals(GlobalFonts.SYSTEM_FONT_CACHE_CAP, cache.size)
        assertTrue(cache.containsKey("k0"))
    }

    @Test
    fun fileFontKey_replaceChangesKey() {
        val oldKey = GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 100L, 1_000L)
        val newKey = GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 200L, 2_000L)
        assertFalse(oldKey == newKey)
        assertEquals(
            oldKey,
            GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 100L, 1_000L),
        )
    }

    @Test
    fun fileCache_replacedFileOldKeyEvictedOnOverflow() {
        // 同名文件被替换：旧键因长度／mtime 不同而失效（上条测键不等），
        // 但 LRU 只在超上限时淘汰——旧键是本表最久未用的，插入新键
        // 顶满 32 后旧键被淘汰、新键在位。旧键在淘汰前也命中不了新
        // 文件（键不同），故只是占位、不错读。
        val oldKey = GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 100L, 1_000L)
        val newKey = GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 200L, 2_000L)
        val cache = GlobalFonts.fileCache
        cache.clear()
        cache[oldKey] = android.graphics.Typeface.DEFAULT
        repeat(GlobalFonts.FILE_FONT_CACHE_CAP - 1) { i ->
            cache[GlobalFonts.FileFontKey("other$i.ttf", 0, i.toLong(), i.toLong())] =
                android.graphics.Typeface.DEFAULT
        }
        assertEquals(GlobalFonts.FILE_FONT_CACHE_CAP, cache.size)
        assertTrue(cache.containsKey(oldKey))
        cache[newKey] = android.graphics.Typeface.DEFAULT
        assertEquals(GlobalFonts.FILE_FONT_CACHE_CAP, cache.size)
        assertFalse(cache.containsKey(oldKey))
        assertTrue(cache.containsKey(newKey))
        cache.clear()
    }

    @Test
    fun logOnce_capsAtLimit() {
        val logged = mutableSetOf<String>()
        repeat(GlobalFonts.LOG_SET_CAP) { assertTrue(GlobalFonts.logOnce(logged, "f$it")) }
        assertEquals(GlobalFonts.LOG_SET_CAP, logged.size)
        // 已到上限：新值不再记入、不增长。
        assertFalse(GlobalFonts.logOnce(logged, "overflow"))
        assertEquals(GlobalFonts.LOG_SET_CAP, logged.size)
        assertFalse(logged.contains("overflow"))
        // 已记过的值不重复记、不增长。
        assertFalse(GlobalFonts.logOnce(logged, "f0"))
        assertEquals(GlobalFonts.LOG_SET_CAP, logged.size)
    }

    @Test
    fun clearCaches_emptiesCachesAndRebuildable() {
        // 生产缓存是 internal：直接放条目、清缓存、断言为空且可重建。
        // 字体解析本身要 Android Typeface，主机上不走 typefaceFor。
        GlobalFonts.systemCache["sans-serif" to 0] =
            android.graphics.Typeface.DEFAULT
        GlobalFonts.fileCache[GlobalFonts.FileFontKey("abcdef123456.ttf", 0, 1L, 1L)] =
            android.graphics.Typeface.DEFAULT
        assertEquals(1, GlobalFonts.systemCache.size)
        assertEquals(1, GlobalFonts.fileCache.size)
        GlobalFonts.clearCaches()
        assertEquals(0, GlobalFonts.systemCache.size)
        assertEquals(0, GlobalFonts.fileCache.size)
        GlobalFonts.systemCache["serif" to 0] =
            android.graphics.Typeface.DEFAULT
        assertEquals(1, GlobalFonts.systemCache.size)
        GlobalFonts.clearCaches()
    }
}
