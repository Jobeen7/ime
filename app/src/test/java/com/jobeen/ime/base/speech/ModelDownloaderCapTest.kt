// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.base.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * F-dbff18802b：语音模型下载流式硬上限。分块传输（total=-1）
 * 也必须在累计超限时中止，且不把超限的那块写出去。
 */
class ModelDownloaderCapTest {

    private fun stream(
        data: ByteArray,
        startAt: Long = 0L,
        total: Long = -1L,
        maxBytes: Long,
    ): Pair<Boolean, ByteArrayOutputStream> {
        val out = ByteArrayOutputStream()
        val ok = ModelDownloader.streamWithCap(
            ByteArrayInputStream(data), out, startAt, total, maxBytes,
            onRead = { _, _ -> },
            checkActive = {},
        )
        return ok to out
    }

    @Test
    fun chunkedUnknownTotal_exceedingCap_abortsBeforeWritingOverCap() {
        val data = ByteArray(100_000) { 1 }
        val (ok, out) = stream(data, total = -1L, maxBytes = 10_000L)
        assertFalse("over-cap stream must abort", ok)
        assertTrue("written must stay within cap, was ${out.size()}", out.size() <= 10_000)
    }

    @Test
    fun atCap_succeeds() {
        val data = ByteArray(10_000) { 2 }
        val (ok, out) = stream(data, total = -1L, maxBytes = 10_000L)
        assertTrue(ok)
        assertEquals(10_000, out.size())
    }

    @Test
    fun resumeStart_countsTowardCap() {
        // 续传起点已接近上限：再来一块即超限，中止且不写。
        val (ok, out) = stream(
            ByteArray(100) { 3 }, startAt = 9_950L, total = -1L, maxBytes = 10_000L,
        )
        assertFalse(ok)
        assertTrue(out.size() <= 50)
    }

    @Test
    fun resumeStartAlreadyOverCap_abortsImmediately() {
        val (ok, out) = stream(
            ByteArray(100) { 4 }, startAt = 20_000L, total = -1L, maxBytes = 10_000L,
        )
        assertFalse(ok)
        assertEquals(0, out.size())
    }

    @Test
    fun knownTotalWithinCap_completesAndReports() {
        val reported = mutableListOf<Pair<Long, Long>>()
        val out = ByteArrayOutputStream()
        val ok = ModelDownloader.streamWithCap(
            ByteArrayInputStream(ByteArray(5_000) { 5 }), out,
            startAt = 0L, total = 5_000L, maxBytes = 10_000L,
            onRead = { downloaded, total -> reported.add(downloaded to total) },
            checkActive = {},
        )
        assertTrue(ok)
        assertEquals(5_000, out.size())
        assertEquals(5_000L to 5_000L, reported.last())
    }
}
