// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.keyboard.theme

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

/**
 * Claude 皮肤除颜色外全按原内置皮肤（2026-12-27 Jobeen 令）：
 * 预设源码的 BinDark/BinLight 段不得写尺寸字段（圆角/边距/
 * 描边宽），走 ColorScheme 默认与暗夜/素白一致；源包尺寸
 * （cornerRadius 9.5、borderSize 0.5）不带入。预设初始化调
 * android.graphics.Color，主机单测读源码钉死（同守卫做法）。
 */
class ClaudePresetDimensionsTest {

    @Test
    fun claudePresetsWriteNoDimensionFields() {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        var file: File? = null
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(
                current,
                "app/src/main/java/com/jobeen/ime/data/keyboard/theme/KeyboardThemePresets.kt",
            )
            if (candidate.isFile) file = candidate
            dir = current.parentFile
        }
        val source = (file ?: fail("找不到 KeyboardThemePresets.kt")).let {
            (it as File).readText()
        }
        val binSection = source.substringAfter("val BinDark").substringBefore("val Monet")
        for (field in listOf("cornerRadius =", "keyHMargin =", "keyVMargin =", "keyBorderWidthDp =")) {
            assertFalse("Claude 预设不得写尺寸字段 $field", binSection.contains(field))
        }
    }
}
