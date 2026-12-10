// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

/** 输入统计第 3 项新增格式化（纯函数，可单测）。 */
class InputStatsFormatTest {

    private fun wallMs(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun formatMonthDay_stripsYear() {
        assertEquals("12/10", formatMonthDay("20261210"))
        assertEquals("01/05", formatMonthDay("20260105"))
    }

    @Test
    fun formatSessionTime_todayShowsTodayOtherwiseMonthDay() {
        assertEquals(
            "今天 15:47",
            formatSessionTime(
                wallMs(2026, 12, 10, 15, 47),
                wallMs(2026, 12, 10, 18, 0),
            ),
        )
        assertEquals(
            "12/09 15:47",
            formatSessionTime(
                wallMs(2026, 12, 9, 15, 47),
                wallMs(2026, 12, 10, 18, 0),
            ),
        )
    }

    @Test
    fun formatSeconds1_oneDecimalOrDash() {
        assertEquals("6.5秒", formatSeconds1(6500L))
        assertEquals("1.0秒", formatSeconds1(1000L))
        assertEquals("—", formatSeconds1(0L))
    }
}
