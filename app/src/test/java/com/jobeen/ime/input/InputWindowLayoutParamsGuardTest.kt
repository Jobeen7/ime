// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 窗口层 LayoutParams 守卫（2026-12-16 .24 真机崩溃）：
 * android.R.id.inputArea 的父容器是系统 LinearLayout，给它换上
 * FrameLayout.LayoutParams 会在 LinearLayout.measureVertical 强转
 * 崩溃、键盘打不开。满高只能改现有 LayoutParams 的宽高，
 * 不许换类型。主机无 Robolectric，守卫读源码（现有做法）。
 */
class InputWindowLayoutParamsGuardTest {

    private fun sourceText(): String {
        val relative =
            "app/src/main/java/com/jobeen/ime/input/ImeInputMethodService.kt"
        var dir: File? = File(System.getProperty("user.dir"))
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    @Test
    fun setInputView_neverReplacesLayoutParamsType() {
        val source = sourceText()
        assertFalse(
            "不许给 inputArea/键盘视图换 LayoutParams 类型（父容器类型不一，强转崩溃）",
            source.contains("FrameLayout.LayoutParams("),
        )
        assertTrue(
            "满高须原地改现有 LayoutParams 宽高",
            source.contains("stretchToMatchParent("),
        )
    }
}
