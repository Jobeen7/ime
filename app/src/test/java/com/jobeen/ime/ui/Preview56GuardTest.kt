// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * .56 守卫：试打改对照测试输入形态——底部表（skipPartiallyExpanded、
 * 无拖拽柄）、标题「测试输入」+关闭、文本/数字/密码三签切换输入
 * 类型、输入框贴键盘上方。表为独立窗口，内容不做 imePadding
 * 横穿主页，无延迟聚焦，中间帧不重影。
 */
class Preview56GuardTest {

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
    fun testInput_bottomSheet_threeTypes_noImeTravel() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
            .substringAfter("fun TestInputOverlay")
            .substringBefore("fun isImeEnabledAndDefault")
        assertTrue(code.contains("ModalBottomSheet("))
        assertTrue(code.contains("skipPartiallyExpanded = true"))
        assertTrue(code.contains("dragHandle = null"))
        assertTrue(code.contains("\"测试输入\""))
        assertTrue(code.contains("\"文本\""))
        assertTrue(code.contains("\"数字\""))
        assertTrue(code.contains("\"密码\""))
        assertTrue(code.contains("KeyboardType.Number"))
        assertTrue(code.contains("KeyboardType.Password"))
        assertTrue(code.contains("PasswordVisualTransformation"))
        assertFalse(code.contains(".imePadding()"))
        assertFalse(code.contains("delay("))
        assertFalse(code.contains("fillMaxSize()"))
    }
}
