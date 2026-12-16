// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.KeyboardCategory
import com.jobeen.ime.ui.screen.keyboardSettingsListCategories
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置导航核查守卫（2026-12-16 真机视频）：标题与内容不符、
 * 键盘设置内重复行、页面切换重影、工具栏黑底断色，四项钉死不回潮。
 *
 * 结构解析（2026-12-16 核查 D1）：去注释后按函数体／赋值式
 * 断言，换直达 Intent 绕过、把标记写进注释都红；能走纯函数
 * 的（分类列表）走行为断言。主机无 Robolectric。
 */
class SettingsNavGuardTest {

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        error("找不到源码：$relative")
    }

    /**
     * 去块注释与整行注释：注释里的标记不算数。块注释只认
     * 行首的块注释开头（字符串里的同形序列不是注释开头）。
     */
    private fun codeOf(relative: String): String {
        val kept = mutableListOf<String>()
        var inBlockComment = false
        for (line in source(relative).lines()) {
            val trimmed = line.trimStart()
            when {
                inBlockComment -> if (trimmed.contains("*/")) inBlockComment = false
                trimmed.startsWith("/*") -> {
                    if (!trimmed.contains("*/")) inBlockComment = true
                }
                trimmed.startsWith("//") -> Unit
                else -> kept += line
            }
        }
        return kept.joinToString("\n")
    }

    /** 从 [marker] 后第一个 `{` 起按花括号配平提取块体（含外层括号）。 */
    private fun blockAfter(code: String, marker: String): String {
        val markerAt = code.indexOf(marker)
        assertTrue("找不到标记：$marker", markerAt >= 0)
        val open = code.indexOf('{', markerAt)
        assertTrue("标记后无块体：$marker", open >= 0)
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return code.substring(open, i + 1)
                }
            }
        }
        error("块体不配平：$marker")
    }

    /** 标题：keyboard_settings 必须是「键盘设置」，不是分类名「键盘布局」。 */
    @Test
    fun keyboardSettingsTitle_isKeyboardSettings() {
        val strings = Regex("<string name=\"([^\"]+)\">([^<]*)</string>")
            .findAll(source("app/src/main/res/values/strings.xml"))
            .associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals("键盘设置", strings["keyboard_settings"])
    }

    /** 键盘设置列表不再重复设置二级页已有的输入行为。 */
    @Test
    fun keyboardSettingsList_excludesBehavior() {
        assertFalse(KeyboardCategory.BEHAVIOR in keyboardSettingsListCategories())
        assertEquals(5, keyboardSettingsListCategories().size)
        assertEquals(
            keyboardSettingsListCategories().size,
            keyboardSettingsListCategories().toSet().size,
        )
    }

    /**
     * 键盘设置页不再重复设置二级页已有的键盘菜单行：
     * 代码里不许出现 keyboardMenu 键、菜单 Activity 或路由分发，
     * 直达 Intent 绕过同样红。
     */
    @Test
    fun keyboardSettingsScreen_noKeyboardMenuRow() {
        val code = codeOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt",
        )
        assertFalse(code.contains("\"keyboardMenu\""))
        assertFalse(code.contains("KeyboardMenuSettingsActivity"))
        assertFalse(code.contains("SettingsRoutes"))
    }

    /** 页面切换无重影：路由 open 与基类 finish 体内都置零系统转场。 */
    @Test
    fun navigation_noSystemTransition() {
        val routes = codeOf("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt")
        val open = blockAfter(routes, "fun open(")
        assertTrue(open.contains("openPage(context, pageKey"))
        assertTrue(
            open.indexOf("openPage(context, pageKey") <
                open.indexOf("overridePendingTransition(0, 0)"),
        )
        val activity = codeOf("app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt")
        val finish = blockAfter(activity, "override fun finish() {")
        assertTrue(finish.contains("super.finish()"))
        assertTrue(
            finish.indexOf("super.finish()") <
                finish.indexOf("overridePendingTransition(0, 0)"),
        )
    }

    /** 工具栏态条区底色取键盘底色：bgColor 的 else 分支赋值式断言。 */
    @Test
    fun toolbarStrip_usesKeyboardBackground() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/input/panel/KawaiiPanelView.kt")
        assertTrue(
            Regex(
                "val bgColor = if \\(currentRenderer is ComposingRenderer\\) \\{" +
                    "\\s*paints\\.candidateStripBg \\?: paints\\.bgPaint\\.color" +
                    "\\s*\\} else \\{\\s*paints\\.keyboardBackground\\s*\\}",
            ).containsMatchIn(code),
        )
    }
}
