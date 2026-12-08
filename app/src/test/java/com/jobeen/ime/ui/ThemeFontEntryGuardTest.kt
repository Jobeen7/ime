// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 应用外观页字体入口守卫（2026-12-08 用户实拍：关于页经外观与主题进应用
 * 外观页，里面「字体」段与主页键盘字体同到一页，属重复入口）。钉死：
 * PrismThemePage 里不再有字体段与 onOpenFonts 回调；字体页本身未删，
 * AppearanceScreen 的 FONTS 分组与分类列表的字体行仍在（主页键盘字体
 * 与调色板入口仍走它们）。主机无 Robolectric，守卫读源码是现有做法。
 */
class ThemeFontEntryGuardTest {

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

    /** 应用外观页不再有字体段：行文案与回调都不剩。 */
    @Test
    fun themePage_hasNoFontEntry() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        assertTrue(!theme.contains("键盘字体与导入字体"))
        assertTrue(!theme.contains("onOpenFonts"))
        assertTrue(!theme.contains("ChoiceGroup(\"字体\")"))
    }

    /** 字体页本身未删：FONTS 分组与分类列表的字体行仍在。 */
    @Test
    fun fontPageItself_stillExists() {
        val appearance = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/AppearanceScreen.kt",
        )
        assertTrue(appearance.contains("AppearanceCategory.FONTS"))
        assertTrue(appearance.contains("R.string.fonts_title"))
        assertTrue(appearance.contains("AppearanceCategoryStack"))
    }
}
