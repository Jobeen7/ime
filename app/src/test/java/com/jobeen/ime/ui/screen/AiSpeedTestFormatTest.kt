// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Test

/** AI 设置页测速结果行（纯函数）：服务商名 · 首字 X.X 秒，总耗时 Y.Y 秒。 */
class AiSpeedTestFormatTest {

    @Test
    fun formatWithProviderAndTtft() {
        assertEquals(
            "GLM · 首字 7.3 秒，总耗时 10.8 秒",
            formatAiSpeedTest("GLM", 7300, 10800),
        )
        assertEquals(
            "DeepSeek · 首字 0.5 秒，总耗时 2.1 秒",
            formatAiSpeedTest("DeepSeek", 500, 2100),
        )
    }

    @Test
    fun formatWithoutTtftShowsTotalOnly() {
        assertEquals(
            "GLM · 总耗时 3.0 秒",
            formatAiSpeedTest("GLM", null, 3000),
        )
    }

    @Test
    fun formatWithoutProviderShowsTimingOnly() {
        assertEquals(
            "首字 1.2 秒，总耗时 4.0 秒",
            formatAiSpeedTest("", 1200, 4000),
        )
        assertEquals("总耗时 0.0 秒", formatAiSpeedTest("", null, 0))
    }

    @Test
    fun speedTestSentenceIsFixed() {
        assertEquals("你好，很高兴认识你。", SPEED_TEST_SENTENCE)
    }
}
