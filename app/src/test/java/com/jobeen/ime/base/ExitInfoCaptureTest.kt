package com.jobeen.ime.base

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 进程退出取证格式化：reason 必须可读，native 崩溃一眼可辨。 */
class ExitInfoCaptureTest {

    @Test
    fun format_nativeCrash_readable() {
        val line = ExitInfoCapture.formatRecord(
            ExitInfoCapture.ExitRecord(
                timestampMs = 123L,
                processName = "com.jobeen.ime",
                pid = 42,
                reason = ApplicationExitInfo.REASON_CRASH_NATIVE,
                status = 11,
                importance = 100,
                pssKb = 1000,
                rssKb = 2000,
                description = "signal 11",
            ),
        )
        assertTrue(line.contains("reason=CRASH_NATIVE"))
        assertTrue(line.contains("process=com.jobeen.ime"))
        assertTrue(line.startsWith("123 "))
    }

    @Test
    fun reasonName_unknownCode_keepsNumber() {
        assertEquals("REASON_999", ExitInfoCapture.reasonName(999))
    }
}
