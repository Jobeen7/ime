// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * m39：输入统计 JSON 导入漏关流（此前 openInputStream→bufferedReader→
 * readText 全程无 .use，每次导入漏一个 fd）。[readStatsImportText]
 * 是该读取的唯一入口径：读完即关底层流。
 */
class InputStatsImportTest {

    /** 记 close() 调用的假流。 */
    private class TrackingInputStream(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closed = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }

    @Test
    fun readStatsImportText_returnsContentAndClosesStream() {
        val stream: TrackingInputStream =
            TrackingInputStream("{\"version\":1}".toByteArray(Charsets.UTF_8))
        val text = readStatsImportText(stream)
        assertEquals("{\"version\":1}", text)
        assertTrue("读完必须关流，否则每次导入漏一个 fd", stream.closed)
    }

    @Test
    fun readStatsImportText_closesStreamEvenWhenContentIsEmpty() {
        val stream = TrackingInputStream(ByteArray(0))
        assertEquals("", readStatsImportText(stream))
        assertTrue(stream.closed)
    }

    @Test
    fun readStatsImportText_closesStreamOnReadFailure() {
        // 读中途抛错也要关流（.use 的 finally 语义）：喂一个读即抛的流。
        val failing = object : InputStream() {
            var closed = false
            override fun read(): Int = throw java.io.IOException("boom")
            override fun close() {
                closed = true
            }
        }
        var threw = false
        try {
            readStatsImportText(failing)
        } catch (_: java.io.IOException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue("读失败也必须关流", failing.closed)
    }
}
