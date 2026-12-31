// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.ui.screen

import com.jobeen.ime.engine.rime.data.userdict.UserDictPrefs
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 正式版修复批2守卫：搜索定位残留、WebDAV 地址脱敏、文件页根边界。 */
class FixBatch2GuardTest {

    @Test
    fun pendingFocus_clearedWhenNavigatingElsewhere() {
        PendingFocus.request("剪贴板", "数据与同步", "clipboard", nowMs = 1_000L)
        PendingFocus.clearIfNotTarget("voice")
        val (title, section) = PendingFocus.consume(nowMs = 1_100L)
        assertNull(title)
        assertNull(section)
    }

    @Test
    fun pendingFocus_keptForTargetAndConsumedOnce() {
        PendingFocus.request("剪贴板", "数据与同步", "clipboard", nowMs = 1_000L)
        PendingFocus.clearIfNotTarget("clipboard")
        val (title, section) = PendingFocus.consume(nowMs = 1_100L)
        assertEquals("剪贴板", title)
        assertEquals("数据与同步", section)
        assertNull(PendingFocus.consume(nowMs = 1_200L).first)
    }

    @Test
    fun pendingFocus_staleRequestDropped() {
        PendingFocus.request("剪贴板", null, "clipboard", nowMs = 1_000L)
        assertNull(PendingFocus.consume(nowMs = 1_000L + 60_000L).first)
    }

    @Test
    fun webDavAddress_userInfoRejectedAndHostOnlyLogged() {
        assertTrue(UserDictPrefs.hasUserInfo("https://user:pass@dav.example.com/dav"))
        assertFalse(UserDictPrefs.hasUserInfo("https://dav.example.com/dav"))
        assertEquals(
            "https://dav.example.com",
            UserDictPrefs.redactedHost("https://user:pass@dav.example.com/dav/rime_sync?x=1"),
        )
        assertEquals(
            "https://dav.example.com:8443",
            UserDictPrefs.redactedHost("https://dav.example.com:8443/dav"),
        )
        assertEquals("(invalid url)", UserDictPrefs.redactedHost("not a url"))
    }

    @Test
    fun appFilesRoot_containment() {
        val root = Files.createTempDirectory("appfiles").toFile()
        try {
            val child = File(root, "sub/file.txt")
            assertTrue(isWithinAppFilesRoot(root, root))
            assertTrue(isWithinAppFilesRoot(root, child))
            assertFalse(isWithinAppFilesRoot(root, File(root.parentFile, "outside.txt")))
            assertFalse(isWithinAppFilesRoot(root, File(root, "../escape.txt")))
        } finally {
            root.deleteRecursively()
        }
    }
}
