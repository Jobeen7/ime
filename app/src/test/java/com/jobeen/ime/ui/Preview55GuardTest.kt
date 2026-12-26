// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * .55 守卫：试打改全屏不透明页（输入框置顶），点击同帧整页出现、
 * 关闭同帧消失；键盘只在页面底部滑入滑出，不再有半透明遮罩透出
 * 主页文字、底部卡随 inset 上移的中间帧重影。
 */
class Preview55GuardTest {

    private fun root(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            if (File(current, "app/src/main/java").isDirectory) return current
            dir = current.parentFile
        }
        error("找不到仓库根")
    }

    private fun codeOf(relative: String): String {
        val kept = mutableListOf<String>()
        var inBlock = false
        for (line in File(root(), relative).readLines()) {
            val t = line.trimStart()
            when {
                inBlock -> if (t.contains("*/")) inBlock = false
                t.startsWith("/*") -> if (!t.contains("*/")) inBlock = true
                t.startsWith("//") -> Unit
                else -> kept += line
            }
        }
        return kept.joinToString("\n")
    }

    @Test
    fun testInput_opaqueFullPage_noScrim_noImeTravel() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
            .substringAfter("fun TestInputOverlay")
            .substringBefore("fun isImeEnabledAndDefault")
        // 全屏不透明页底，主页文字零透出。
        assertTrue(code.contains(".background(prismColors.page)"))
        // 无半透明遮罩、无底部锚定、无 imePadding 随键盘上移。
        assertFalse(code.contains("Color.Black.copy"))
        assertFalse(code.contains("Alignment.BottomCenter"))
        assertFalse(code.contains(".imePadding()"))
        assertFalse(code.contains("ModalBottomSheet"))
        assertFalse(code.contains("delay("))
    }
}
