// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.input.keyboard.key

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 焦点残影守卫：语音浮层可聚焦时，浮层隐藏后焦点转移到第一个
 * 可聚焦按键（九宫格分词键），系统焦点高亮残留成灰色阴影。
 * 按键与语音浮层一律不可聚焦，触摸路径不受影响。
 */
class KeyFocusGuardTest {

    private fun source(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/$path"),
            File("src/main/java/$path"),
        )
        return candidates.first { it.exists() }.readText()
    }

    @Test
    fun keyViewsAreNotFocusable() {
        val src = source("com/jobeen/ime/input/keyboard/key/CustomGestureView.kt")
        assertTrue(src.contains("isFocusable = false"))
        assertTrue(src.contains("isFocusableInTouchMode = false"))
    }

    @Test
    fun voiceOverlayIsNotFocusable() {
        val src = source("com/jobeen/ime/input/speech/SpeechOverlayView.kt")
        assertFalse(src.contains("isFocusable = true"))
    }
}
