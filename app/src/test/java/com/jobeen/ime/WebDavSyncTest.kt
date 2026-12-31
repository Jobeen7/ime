// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.engine.rime.data.userdict.UserDictMergeSafety
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync.DictDownloadAction
import com.jobeen.ime.engine.rime.data.userdict.WebDavSync.HttpGetResult
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference

/**
 * WebDAV 同步的 JVM 可测部分：词典/方案下载四态映射与原子替换。
 * 旧目录同步（mtime 末写胜出、删除传播、骤减暂停）已随多目录
 * 改写退场，其纯函数与用例一并删除，不再覆盖。
 * 1.6：远端有坏行时停 PUT（守卫＋模拟服务全流程，见文件末尾）。
 */
class WebDavSyncTest {

    @Test
    fun dictDownloadAction_mapsTriState() {
        assertEquals(DictDownloadAction.IMPORT, WebDavSync.dictDownloadAction(HttpGetResult.OK))
        assertEquals(DictDownloadAction.SKIP, WebDavSync.dictDownloadAction(HttpGetResult.NOT_FOUND))
        assertEquals(DictDownloadAction.FAIL, WebDavSync.dictDownloadAction(HttpGetResult.FAILED))
        // 远端空文件在词典侧仍按本词典失败计（现行部分成功口径不变）。
        assertEquals(DictDownloadAction.FAIL, WebDavSync.dictDownloadAction(HttpGetResult.EMPTY))
    }

    @Test
    fun schemeDownloadAction_mapsQuadState() {
        assertEquals(WebDavSync.SchemeDownloadAction.COUNT, WebDavSync.schemeDownloadAction(HttpGetResult.OK))
        assertEquals(WebDavSync.SchemeDownloadAction.IGNORE, WebDavSync.schemeDownloadAction(HttpGetResult.NOT_FOUND))
        assertEquals(WebDavSync.SchemeDownloadAction.FAIL, WebDavSync.schemeDownloadAction(HttpGetResult.FAILED))
        // 远端空文件在方案侧只跳过、不阻断其余文件提交。
        assertEquals(WebDavSync.SchemeDownloadAction.SKIP_EMPTY, WebDavSync.schemeDownloadAction(HttpGetResult.EMPTY))
    }

    @Test
    fun isSyncSkippedDict_statsOnly() {
        // stats 是输入统计数据库（方案 input_stats.db_name），不是用户词库，同步跳过。
        assertTrue(WebDavSync.isSyncSkippedDict("stats"))
        assertFalse(WebDavSync.isSyncSkippedDict("wanxiang_lite"))
        assertFalse(WebDavSync.isSyncSkippedDict("wanxiang"))
    }

    // ---- 截图 6 项：词典同步健壮性 ----

    @Test
    fun safeDictName_rejectsTraversal() {
        assertTrue(WebDavSync.isSafeDictName("wanxiang_lite"))
        assertFalse(WebDavSync.isSafeDictName(""))
        assertFalse(WebDavSync.isSafeDictName("   "))
        assertFalse(WebDavSync.isSafeDictName("../escape"))
        assertFalse(WebDavSync.isSafeDictName("a/b"))
        assertFalse(WebDavSync.isSafeDictName("a\\b"))
        assertFalse(WebDavSync.isSafeDictName(".."))
        assertFalse(WebDavSync.isSafeDictName("a..b"))
        assertFalse(WebDavSync.isSafeDictName("."))
    }

    @Test
    fun safeRemoteFile_rejectsTraversalSegments() {
        assertTrue(WebDavSync.isSafeRemoteFile("wanxiang_lite.userdict.txt"))
        assertTrue(WebDavSync.isSafeRemoteFile("sub/dir/file.txt"))
        assertFalse(WebDavSync.isSafeRemoteFile(""))
        assertFalse(WebDavSync.isSafeRemoteFile("../escape.txt"))
        assertFalse(WebDavSync.isSafeRemoteFile("a//b.txt"))
        assertFalse(WebDavSync.isSafeRemoteFile("a/./b.txt"))
        assertFalse(WebDavSync.isSafeRemoteFile("a\\b.txt"))
        assertFalse(WebDavSync.isSafeRemoteFile("/abs.txt"))
    }

    @Test
    fun syncQuota_blocksOverBudget() {
        val quota = WebDavSync.SyncQuota(100L)
        assertTrue(quota.tryAdd(60L))
        assertTrue(quota.tryAdd(40L))
        assertEquals(100L, quota.usedBytes)
        assertFalse(quota.tryAdd(1L))
        assertEquals(100L, quota.usedBytes)
        assertFalse(quota.tryAdd(-1L))
    }

    @Test
    fun safeEntryName_rejectsDotDotEscape() {
        assertTrue(WebDavSync.isSafeEntryName("wanxiang_lite.userdict.txt"))
        assertTrue(WebDavSync.isSafeEntryName("sub/file.txt"))
        // '..' 进删除 URL 会被归一化到父目录，必须拦在列表与拼 URL 两处。
        assertFalse(WebDavSync.isSafeEntryName(".."))
        assertFalse(WebDavSync.isSafeEntryName("."))
        assertFalse(WebDavSync.isSafeEntryName(""))
        assertFalse(WebDavSync.isSafeEntryName("a/../b.txt"))
        assertFalse(WebDavSync.isSafeEntryName("a//b.txt"))
        assertFalse(WebDavSync.isSafeEntryName("a\u0001b.txt"))
    }

    @Test
    fun propfindBody_cappedWhileReading() {
        val xml = "<d:multistatus>ok</d:multistatus>"
        assertEquals(
            xml,
            WebDavSync.readPropfindBody(xml.byteInputStream(), maxBytes = 1024L),
        )
        // 恰好等于上限放行，超一字节即抛错（不解析半截列表）。
        assertEquals(
            "abcd",
            WebDavSync.readPropfindBody("abcd".byteInputStream(), maxBytes = 4L),
        )
        assertThrows(IllegalStateException::class.java) {
            WebDavSync.readPropfindBody("abcde".byteInputStream(), maxBytes = 4L)
        }
    }

    @Test
    fun schemeDownloadLimit_shrinksWithQuotaRemaining() {
        // 本轮总配额 100：已下 60 后单文件限额只剩 40，耗尽为 0。
        val quota = WebDavSync.SyncQuota(100L)
        assertEquals(100L, WebDavSync.schemeDownloadFileLimit(quota))
        assertTrue(quota.tryAdd(60L))
        assertEquals(40L, quota.remainingBytes)
        assertEquals(40L, WebDavSync.schemeDownloadFileLimit(quota))
        assertTrue(quota.tryAdd(40L))
        assertEquals(0L, WebDavSync.schemeDownloadFileLimit(quota))
        // 配额比单文件档大时以单文件档为准。
        val big = WebDavSync.SyncQuota(WebDavSync.SYNC_RUN_MAX_BYTES)
        assertEquals(
            WebDavSync.MAX_SYNC_FILE_BYTES,
            WebDavSync.schemeDownloadFileLimit(big),
        )
    }

    @Test
    fun throttleWaitMs_math() {
        // 8MB/s：已读 8MB、耗时 500ms → 还需等 500ms。
        assertEquals(500L, WebDavSync.throttleWaitMs(8L * 1024 * 1024, 500L, 8L * 1024 * 1024))
        // 已读 8MB、耗时 1200ms → 不超速，不等。
        assertEquals(0L, WebDavSync.throttleWaitMs(8L * 1024 * 1024, 1200L, 8L * 1024 * 1024))
        assertEquals(0L, WebDavSync.throttleWaitMs(0L, 0L, 8L * 1024 * 1024))
        assertEquals(0L, WebDavSync.throttleWaitMs(100L, 0L, 0L))
    }

    @Test
    fun throttledStream_passesBytesAtHighRate() {
        val data = "hello webdav".toByteArray()
        val stream = WebDavSync.ThrottledInputStream(
            data.inputStream(), Long.MAX_VALUE / 2,
        )
        val out = stream.readBytes()
        assertTrue(out.contentEquals(data))
        stream.close()
    }

    // ---- C5 原子替换 ----

    @Test
    fun atomicReplace_success_replacesTarget() {
        val dir = Files.createTempDirectory("webdav-atomic").toFile()
        try {
            val target = File(dir, "t.yaml").apply { writeText("old") }
            val tmp = File(dir, "t.yaml.tmp").apply { writeText("new") }
            assertTrue(WebDavSync.atomicReplace(tmp, target))
            assertEquals("new", target.readText())
            assertFalse(tmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun atomicReplace_failure_keepsOldTargetAndDeletesTmp() {
        val dir = Files.createTempDirectory("webdav-atomic").toFile()
        try {
            val target = File(dir, "t.yaml").apply { writeText("old") }
            val tmp = File(dir, "t.yaml.tmp").apply { writeText("new") }
            assertFalse(WebDavSync.atomicReplace(tmp, target) { _, _ -> false })
            assertEquals("old", target.readText())
            assertFalse(tmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---- 上传前父目录链（FAB 方案上传 HTTP 409 修复） ----
    // WebDAV MKCOL 只建单级，PUT 的父目录缺失即 409；上传前必须自顶向下逐级建。

    @Test
    fun remoteParentDirRels_topLevelFile() {
        assertEquals(
            listOf("schemes"),
            WebDavSync.remoteParentDirRels("schemes/file.yaml"),
        )
    }

    @Test
    fun remoteParentDirRels_oneDirLevel() {
        assertEquals(
            listOf("schemes", "schemes/default"),
            WebDavSync.remoteParentDirRels("schemes/default/wanxiang_lite.schema.yaml"),
        )
    }

    @Test
    fun remoteParentDirRels_deepNesting_topDown() {
        assertEquals(
            listOf("schemes", "schemes/default", "schemes/default/a", "schemes/default/a/b"),
            WebDavSync.remoteParentDirRels("schemes/default/a/b/c.yaml"),
        )
    }

    // ---- PUT 前复读重试（词典上传轻量加固，不用 ETag/If-Match） ----
    // 只测决策循环本身（哈希序列驱动），网络与引擎不在此测。

    @Test
    fun putWithRereadRetry_unchanged_putsWithoutMerge() = runBlocking {
        var merges = 0
        var puts = 0
        WebDavSync.putWithRereadRetry(
            initialHash = "A",
            fetchHash = { "A" },
            mergeAndReexport = { merges++; "A" },
            put = { puts++ },
        )
        assertEquals(0, merges)
        assertEquals(1, puts)
    }

    @Test
    fun putWithRereadRetry_firstCreate_putsWithoutMerge() = runBlocking {
        var merges = 0
        var puts = 0
        WebDavSync.putWithRereadRetry(
            initialHash = null,
            fetchHash = { null },
            mergeAndReexport = { merges++; null },
            put = { puts++ },
        )
        assertEquals(0, merges)
        assertEquals(1, puts)
    }

    @Test
    fun putWithRereadRetry_changedOnce_mergesOnceThenPuts() = runBlocking {
        val fetched = mutableListOf("B", "B")
        var merges = 0
        var puts = 0
        WebDavSync.putWithRereadRetry(
            initialHash = "A",
            fetchHash = { fetched.removeAt(0) },
            mergeAndReexport = { merges++; "B" },
            put = { puts++ },
        )
        assertEquals(1, merges)
        assertEquals(1, puts)
    }

    @Test
    fun putWithRereadRetry_missingThenCreated_mergesOnceThenPuts() = runBlocking {
        val fetched = mutableListOf<String?>("X", "X")
        var merges = 0
        var puts = 0
        WebDavSync.putWithRereadRetry(
            initialHash = null,
            fetchHash = { fetched.removeAt(0) },
            mergeAndReexport = { merges++; "X" },
            put = { puts++ },
        )
        assertEquals(1, merges)
        assertEquals(1, puts)
    }

    @Test
    fun putWithRereadRetry_alwaysChanging_putsLatestAfterBound() = runBlocking {
        var fetched = 0
        var merges = 0
        var puts = 0
        WebDavSync.putWithRereadRetry(
            initialHash = "A",
            fetchHash = { "R${++fetched}" },
            mergeAndReexport = { merges++; "R$fetched" },
            put = { puts++ },
            maxAttempts = 3,
        )
        assertEquals(3, merges)
        assertEquals(1, puts)
    }

    @Test
    fun putWithRereadRetry_fetchFails_abortsWithoutPut() = runBlocking {
        var puts = 0
        try {
            WebDavSync.putWithRereadRetry(
                initialHash = "A",
                fetchHash = { throw IllegalStateException("复读失败") },
                mergeAndReexport = { "A" },
                put = { puts++ },
            )
            fail("复读失败应直接抛错，不应 PUT")
        } catch (e: IllegalStateException) {
            assertEquals("复读失败", e.message)
        }
        assertEquals(0, puts)
    }

    // ---- PUT 后复核：HEAD 长度不可信时回读内容哈希 ----
    // 真机症状：PUT 已落盘，HEAD 却回 Content-Length 0，
    // 只看 HEAD 长度会把成功上传误报失败。

    @Test
    fun uploadHeadRecheck_equalLength_noContentVerify() {
        assertFalse(WebDavSync.uploadHeadNeedsContentVerify(497049L, 497049L))
    }

    @Test
    fun uploadHeadRecheck_zeroOrMissingOrMismatch_needsContentVerify() {
        assertTrue(WebDavSync.uploadHeadNeedsContentVerify(0L, 497049L))
        assertTrue(WebDavSync.uploadHeadNeedsContentVerify(null, 497049L))
        assertTrue(WebDavSync.uploadHeadNeedsContentVerify(123L, 497049L))
    }

    @Test
    fun uploadContentVerdict_sameHash_match() = runBlocking {
        assertEquals(
            WebDavSync.UploadContentVerdict.MATCH,
            WebDavSync.uploadContentVerdict("abc") { "abc" },
        )
    }

    @Test
    fun uploadContentVerdict_differentOrMissing_mismatch() = runBlocking {
        assertEquals(
            WebDavSync.UploadContentVerdict.MISMATCH,
            WebDavSync.uploadContentVerdict("abc") { "def" },
        )
        assertEquals(
            WebDavSync.UploadContentVerdict.MISMATCH,
            WebDavSync.uploadContentVerdict("abc") { null },
        )
    }

    @Test
    fun uploadContentVerdict_fetchFails_unknown() = runBlocking {
        assertEquals(
            WebDavSync.UploadContentVerdict.UNKNOWN,
            WebDavSync.uploadContentVerdict("abc") { throw IllegalStateException("回读失败") },
        )
    }

    // ---- 远端坏行不中止同步：跳过行原文回写 ----

    @Test
    fun appendPreservedSkippedLines_noSkips_noChange() {
        val f = File.createTempFile("upload", ".txt").apply { writeText("你好\tni hao\t2\n") }
        try {
            assertEquals(0, WebDavSync.appendPreservedSkippedLines(
                f, UserDictMergeSafety.MergeResult(importedCount = 3), "wanxiang_lite"))
            assertEquals("你好\tni hao\t2\n", f.readText())
        } finally { f.delete() }
    }

    @Test
    fun appendPreservedSkippedLines_withSkips_appendsVerbatim() {
        val f = File.createTempFile("upload", ".txt").apply { writeText("你好\tni hao\t2\n") }
        try {
            val preserved = File.createTempFile("preserved", ".txt")
                .apply { writeText("世界\tshi jie\t-1\n坏\tBAD\t1\n") }
            val n = WebDavSync.appendPreservedSkippedLines(
                f,
                UserDictMergeSafety.MergeResult(
                    importedCount = 2, skippedRows = 2,
                    skippedLineNumbers = setOf(2, 5),
                    preservedSkippedFile = preserved,
                    preservedSkippedCount = 2,
                ),
                "wanxiang_lite",
            )
            assertEquals(2, n)
            assertEquals("你好\tni hao\t2\n世界\tshi jie\t-1\n坏\tBAD\t1\n", f.readText())
            assertTrue(!preserved.exists())
        } finally { f.delete() }
    }

    @Test
    fun appendPreservedSkippedLines_noTrailingNewline_insertsNewline() {
        // 导出文件无尾换行时先补换行，坏行不与末行粘连。
        val f = File.createTempFile("upload", ".txt").apply { writeText("你好\tni hao\t2") }
        try {
            val preserved = File.createTempFile("preserved", ".txt")
                .apply { writeText("世界\tshi jie\t-1\n") }
            val n = WebDavSync.appendPreservedSkippedLines(
                f,
                UserDictMergeSafety.MergeResult(
                    importedCount = 1, skippedRows = 1,
                    preservedSkippedFile = preserved,
                    preservedSkippedCount = 1,
                ),
                "wanxiang_lite",
            )
            assertEquals(1, n)
            assertEquals("你好\tni hao\t2\n世界\tshi jie\t-1\n", f.readText())
        } finally { f.delete() }
    }

    private class MockDictServer(initialContent: String) {
        private val content = AtomicReference(initialContent)
        val putBodies: MutableList<String> =
            Collections.synchronizedList(mutableListOf())
        private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/wanxiang_lite.userdict.txt") { exchange ->
                when (exchange.requestMethod) {
                    "GET" -> {
                        val bytes = content.get().toByteArray(Charsets.UTF_8)
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.write(bytes)
                        exchange.responseBody.close()
                    }
                    "PUT" -> {
                        val body = exchange.requestBody.bufferedReader().readText()
                        putBodies += body
                        content.set(body)
                        exchange.sendResponseHeaders(200, -1)
                        exchange.close()
                    }
                    else -> {
                        exchange.sendResponseHeaders(405, -1)
                        exchange.close()
                    }
                }
            }
            start()
        }
        val url: String get() = "http://127.0.0.1:${server.address.port}/wanxiang_lite.userdict.txt"
        fun stop() = server.stop(0)
    }

    private fun getRemote(client: OkHttpClient, url: String): String {
        client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            assertTrue(response.isSuccessful)
            return response.body!!.string()
        }
    }

    private fun putRemote(client: OkHttpClient, url: String, body: String) {
        client.newCall(
            Request.Builder().url(url)
                .put(body.toRequestBody("text/plain".toMediaType())).build(),
        ).execute().use { response -> assertTrue(response.isSuccessful) }
    }

    private fun entryPhrases(text: String): Set<String> =
        text.lineSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.substringBefore('\t') }
            .toSet()

    private suspend fun mergeDownloaded(
        dir: File,
        filesDir: File,
        file: File,
    ): Pair<UserDictMergeSafety.MergeResult, String?> {
        var importedText: String? = null
        val result = UserDictMergeSafety.mergeValidatedBatch(
            dictName = "wanxiang_lite",
            batchFile = file,
            batchLabel = "wanxiang_lite.userdict.txt",
            filesDir = filesDir,
            cacheDir = dir,
            allowEmpty = true,
            preserveSkippedLines = true,
            exportCurrent = { tmp ->
                tmp.writeText("旧词\tjiu ci\t4\n", Charsets.UTF_8)
                1
            },
            importFile = { f ->
                importedText = f.readText(Charsets.UTF_8)
                importedText!!.lineSequence().filter { it.isNotEmpty() }.count()
            },
        )
        return result to importedText
    }

    @Test
    fun badRemoteRows_downloadMergesGoodRows_uploadPuts_badRowPreserved() = runBlocking {
        // 全流程：坏行跳过不中止，导出后原文回写再 PUT，远端坏行保留。
        val remoteBefore = "你好\tni hao\t2\n世界\tshi jie\t-1\n啦啦啦\tla la\t1\n"
        val server = MockDictServer(remoteBefore)
        val client = OkHttpClient()
        val dir = Files.createTempDirectory("webdav-bad-remote-test").toFile()
        val filesDir = Files.createTempDirectory("webdav-bad-remote-files").toFile()
        try {
            val downloaded = File(dir, "download.txt")
                .apply { writeText(getRemote(client, server.url), Charsets.UTF_8) }
            val (result, importedText) = mergeDownloaded(dir, filesDir, downloaded)
            assertEquals(2, result.importedCount)
            assertEquals(1, result.skippedRows)
            assertEquals(1, result.preservedSkippedCount)
            assertEquals("世界\tshi jie\t-1\n", result.preservedSkippedFile!!.readText())
            assertEquals("你好\tni hao\t2\n啦啦啦\tla la\t1\n", importedText)
            val uploadFile = File(dir, "upload.txt")
                .apply { writeText("你好\tni hao\t2\n啦啦啦\tla la\t1\n本地词\tben di ci\t1\n", Charsets.UTF_8) }
            assertEquals(1, WebDavSync.appendPreservedSkippedLines(uploadFile, result, "wanxiang_lite"))
            var puts = 0
            WebDavSync.putWithRereadRetry(
                initialHash = getRemote(client, server.url),
                fetchHash = { getRemote(client, server.url) },
                mergeAndReexport = { getRemote(client, server.url) },
                put = {
                    puts++
                    putRemote(client, server.url, uploadFile.readText(Charsets.UTF_8))
                },
            )
            assertEquals(1, puts)
            val remoteAfter = getRemote(client, server.url)
            assertTrue(remoteAfter.contains("世界\tshi jie\t-1"))
            assertEquals(setOf("你好", "世界", "啦啦啦", "本地词"), entryPhrases(remoteAfter))
        } finally {
            server.stop()
            dir.deleteRecursively()
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun corruptPlusValidSkip_onlyValidPreserved_corruptDropped() = runBlocking {
        val remoteBefore = "你好\tni hao\t2\n世界\tshi jie\t-1\n坏行\t�\t1\n啦啦啦\tla la\t1\n"
        val server = MockDictServer(remoteBefore)
        val client = OkHttpClient()
        val dir = Files.createTempDirectory("webdav-corrupt-valid-test").toFile()
        val filesDir = Files.createTempDirectory("webdav-corrupt-valid-files").toFile()
        try {
            val downloaded = File(dir, "download.txt")
                .apply { writeText(getRemote(client, server.url), Charsets.UTF_8) }
            val (result, _) = mergeDownloaded(dir, filesDir, downloaded)
            assertEquals(2, result.skippedRows)
            assertEquals(setOf(3), result.corruptSkippedLineNumbers)
            assertEquals(1, result.preservedSkippedCount)
            assertEquals("世界\tshi jie\t-1\n", result.preservedSkippedFile!!.readText())
        } finally {
            server.stop()
            dir.deleteRecursively()
            filesDir.deleteRecursively()
        }
    }

    @Test
    fun cleanRemoteRows_uploadPutsMergedEntries_remoteUpdated() = runBlocking {
        val remoteBefore = "你好\tni hao\t2\n啦啦啦\tla la\t1\n"
        val mergedExport = "你好\tni hao\t2\n啦啦啦\tla la\t1\n本地词\tben di ci\t1\n"
        val server = MockDictServer(remoteBefore)
        val client = OkHttpClient()
        val dir = Files.createTempDirectory("webdav-clean-remote-test").toFile()
        val filesDir = Files.createTempDirectory("webdav-clean-remote-files").toFile()
        try {
            val downloaded = File(dir, "download.txt")
                .apply { writeText(getRemote(client, server.url), Charsets.UTF_8) }
            val (result, _) = mergeDownloaded(dir, filesDir, downloaded)
            assertEquals(0, result.skippedRows)
            assertEquals(0, result.preservedSkippedCount)
            assertTrue(result.preservedSkippedFile == null)
            var puts = 0
            WebDavSync.putWithRereadRetry(
                initialHash = getRemote(client, server.url),
                fetchHash = { getRemote(client, server.url) },
                mergeAndReexport = { getRemote(client, server.url) },
                put = {
                    puts++
                    putRemote(client, server.url, mergedExport)
                },
            )
            assertEquals(1, puts)
            assertEquals(setOf("你好", "啦啦啦", "本地词"), entryPhrases(getRemote(client, server.url)))
        } finally {
            server.stop()
            dir.deleteRecursively()
            filesDir.deleteRecursively()
        }
    }
}
