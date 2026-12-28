// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.data.keyboard.theme

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Claude 皮肤尺寸按源包（2026-12-28 Jobeen 令，取代只换色）：
 * BinDark/BinLight 预设写源包尺寸——圆角 9.5（源包
 * pinyin_iphone_portrait.yaml:22）、描边宽 0.5（:23）、键
 * 内缩左右 3/上下 4（:15-19）；resolve 对 Claude 不用用户
 * 圆角/间隙设置覆盖，其余主题照旧覆盖。预设初始化调
 * android.graphics.Color，主机单测读源码钉死（同守卫做法）。
 */
class ClaudePresetDimensionsTest {

    private fun presetSource(): String {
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
        return (file ?: fail("找不到 KeyboardThemePresets.kt")).let {
            (it as File).readText()
        }
    }

    @Test
    fun claudePresetsWriteSourceDimensions() {
        val binSection = presetSource()
            .substringAfter("val BinDark").substringBefore("val Monet")
        for (field in listOf(
            "cornerRadius = 9.5f",
            "keyBorderWidthDp = 0.5f",
            "keyHMargin = 3f",
            "keyVMargin = 4f",
        )) {
            // 深浅两套各写一份。
            assertEquals(field, 2, binSection.split(field).size - 1)
        }
    }

    @Test
    fun claudeGeometryNotOverriddenByUserSettings() {
        val scheme = KeyboardColors.ColorScheme(
            keyBackground = 0, keyPressed = 0, keyBorderStroke = 0,
            specialKeyBackground = 0, specialKeyPressed = 0,
            specialKeyBorderStroke = 0, accentKeyBackground = 0,
            accentKeyPressed = 0, accentKeyBorderStroke = 0,
            keyText = 0, specialKeyText = 0, accentKeyText = 0,
            altText = 0, background = 0,
            cornerRadius = 9.5f, keyBorderWidthDp = 0.5f,
            keyHMargin = 3f, keyVMargin = 4f,
            panel = KeyboardColors.ColorScheme.PanelColors(
                background = 0, toolbarText = 0, toolbarActived = 0,
                toolbarIcon = 0, candidateBackground = 0,
                candidateText = 0, candidateIndex = 0,
                candidateDivider = 0, toolbarPressed = 0,
            ),
            pinner = KeyboardColors.ColorScheme.PinnerColors(0, 0, 0),
        )
        for (id in listOf(KeyboardTheme.BIN_LIGHT_ID, KeyboardTheme.BIN_DARK_ID)) {
            val resolved = KeyboardColors.applyUserGeometry(scheme, id, 9f, 4f, 3f)
            assertEquals(9.5f, resolved.cornerRadius, 0f)
            assertEquals(3f, resolved.keyHMargin, 0f)
            assertEquals(4f, resolved.keyVMargin, 0f)
        }
        val other = KeyboardColors.applyUserGeometry(scheme, "light", 9f, 4f, 3f)
        assertEquals(9f, other.cornerRadius, 0f)
        assertEquals(4f, other.keyHMargin, 0f)
        assertEquals(3f, other.keyVMargin, 0f)
    }

    @Test
    fun altLabelPositionJudgesActualSchemeNotPreference() {
        // Claude 副标在下只对实际生效皮肤：KeyView 判定须看传入
        // 的 colors（isClaudeScheme），不看偏好主题 id（themeFor）
        // ——缓存未刷新/预览别家色板时两者不一致。预设初始化调
        // android.graphics.Color，主机单测读源码钉死（同上做法）。
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        var file: File? = null
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(
                current,
                "app/src/main/java/com/jobeen/ime/input/keyboard/key/KeyView.kt",
            )
            if (candidate.isFile) file = candidate
            dir = current.parentFile
        }
        val source = (file ?: fail("找不到 KeyView.kt")).let { (it as File).readText() }
        assertTrue(source.contains("KeyboardColors.isClaudeScheme(colors)"))
        assertFalse(source.contains("themeFor(context).id"))
    }
}
