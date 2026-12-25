// SPDX-License-Identifier: GPL-3.0-only

package com.jobeen.ime.input.keyboard.key

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按压淡出取消递归守卫：淡出动画的 onAnimationCancel 若回调用
 * forceResetPressedVisual，后者再 cancel 同一动画器，取消回调
 * 无限重入直至 StackOverflow（切数字/符号键盘时脱窗触发）。
 * 取消回调只能做不碰动画器的视觉归零；forceReset 须先摘引用
 * 再 cancel。
 */
class PressAnimCancelRecursionTest {

    private fun keyViewSource(): String {
        val path = "com/jobeen/ime/input/keyboard/key/KeyView.kt"
        return listOf(File("app/src/main/java/$path"), File("src/main/java/$path"))
            .first { it.exists() }.readText()
    }

    @Test
    fun releaseCancelCallbackDoesNotCallForceReset() {
        val src = keyViewSource()
        val cancelBlock = src.substringAfter("override fun onAnimationCancel(animation: Animator) {")
            .substringBefore("}")
        assertFalse(
            "onAnimationCancel 不得回调用 forceResetPressedVisual（取消递归崩溃）",
            cancelBlock.contains("forceResetPressedVisual()"),
        )
    }

    @Test
    fun forceResetDetachesAnimatorBeforeCancel() {
        val src = keyViewSource()
        val body = src.substringAfter("private fun cancelBgAnimator() {")
            .substringBefore("\n    }")
        val detach = body.indexOf("bgAnimator = null")
        val cancel = body.indexOf(".cancel()")
        assertTrue("forceReset 须先摘动画器引用再 cancel", detach in 0 until cancel)
    }
}
