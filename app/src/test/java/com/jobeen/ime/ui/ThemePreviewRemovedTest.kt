// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.fail

/**
 * 主题预览卡片删除守卫（2026-12-08 用户令：主题预览卡片删除）。
 * 应用外观页顶部的主题预览卡片整张删掉：卡片、点开放大预览的
 * clickable、showEnlargedPreview 状态、放大预览 Dialog、共用的
 * ThemeLivePreviewThumb；旧放大测试 ThemePreviewEnlargeTest.kt
 * 随功能一起删。MiniScreenThumb 留着（各 ChoiceRow 的小屏预览
 * 还在用它）。其余控制（主题模式／深色模式／主题色／导航栏／
 * 标签动画／液态玻璃／字号）一字不动。
 * 主机无 Robolectric，守卫读源码是现有做法。
 */
class ThemePreviewRemovedTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    private fun textOf(relative: String): String =
        sourceFile(relative).readText()

    private fun countOf(text: String, needle: String): Int =
        text.split(needle).size - 1

    private fun themePage(): String = textOf(
        "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
    )

    /** 预览卡片、放大状态、放大对话框、共用预览一律无残留。 */
    @Test
    fun noThemePreviewCard() {
        val text = themePage()
        assertEquals(0, countOf(text, "ThemeLivePreview"))
        assertEquals(0, countOf(text, "showEnlargedPreview"))
        assertEquals(0, countOf(text, "主题预览"))
        assertEquals(0, countOf(text, "Dialog("))
    }

    /** 其余七组控制一字未动。 */
    @Test
    fun otherControlsStillPresent() {
        val text = themePage()
        listOf("主题模式", "深色模式", "主题色", "导航栏", "标签动画", "液态玻璃", "字号")
            .forEach { title ->
                assertTrue("缺控制：$title", text.contains("ChoiceGroup(\"$title\")"))
            }
    }

    /** MiniScreenThumb 留着：定义 1 处＋各 ChoiceRow 调用 11 处（主题模式 4 行、深色模式 2 行、导航栏 2 行、标签动画 2 行、主题色 1 行）。 */
    @Test
    fun miniScreenThumbStillUsed() {
        val text = themePage()
        assertEquals(12, countOf(text, "MiniScreenThumb("))
    }
}
