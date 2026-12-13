// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Test

/** 输入统计第 3 项新增格式化（纯函数，可单测）。 */
class InputStatsFormatTest {

    @Test
    fun formatMonthDay_stripsYear() {
        assertEquals("12/10", formatMonthDay("20261210"))
        assertEquals("01/05", formatMonthDay("20260105"))
    }

}
