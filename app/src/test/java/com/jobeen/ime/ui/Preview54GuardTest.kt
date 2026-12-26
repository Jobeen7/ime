// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * .54 守卫：键盘菜单三点弹层走全屏 overlay（挂顶栏 actions 盒内
 * 被裁切、只剩遮罩盖标题）；工具栏选择/新建入口各只留一处。
 */
class Preview54GuardTest {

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

    private fun count(code: String, needle: String): Int =
        code.split(needle).size - 1

    @Test
    fun keyboardMenu_menuInOverlay_notInActionsBox() {
        val code = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardMenuSettingsScreen.kt",
        )
        assertTrue(code.contains("overlay = {"))
        assertTrue(code.contains("offset = topBarMenuOffset()"))
        // 复制钮无作用（配置去重），整删。
        assertFalse(code.contains("ContentCopy"))
    }

    @Test
    fun toolbar_selectAndNew_singleEntryEach() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/ToolbarScreen.kt")
        // 选择：只剩当前栏行点按（菜单项与宽按钮删）；对话框标题一处。
        assertEquals(1, count(code, "selectDialog = true"))
        // 新建：只剩键盘工具栏页宽按钮（菜单项与设置页行删）。
        assertEquals(1, count(code, "toolbarFormId = null"))
        // 工具栏页不再有三点菜单。
        assertFalse(code.contains("moreOpen"))
    }

    @Test
    fun testInput_sameWindowInstant_noBottomSheet() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
            .substringAfter("fun TestInputOverlay")
        // 独立窗口底部表与键盘两套动画必错拍；同窗口即时卡片，
        // 点击马上弹出，imePadding 随键盘 inset 同步。
        assertFalse(code.contains("ModalBottomSheet"))
        assertFalse(code.contains(".imePadding()"))
    }
}
