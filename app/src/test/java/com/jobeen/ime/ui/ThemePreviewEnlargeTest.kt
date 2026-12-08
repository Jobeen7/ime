// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 主题预览放大守卫（2026-12-08 用户定：点一下放大预览）。
 * 主机无 Robolectric，守卫读源码是现有做法。钉死：
 * 预览卡可点、点开对话框、对话框只放放大后的同一份预览、
 * 点空白处／返回键关、不加别的按钮。
 */
class ThemePreviewEnlargeTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir") ?: "."}）")
        error("unreachable")
    }

    private fun textOf(relative: String): String =
        sourceFile(relative).readText()

    /** 预览卡可点，点一下打开放大预览。 */
    @Test
    fun previewCard_isClickableToEnlarge() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        assertTrue(theme.contains("showEnlargedPreview"))
        assertTrue(
            theme.contains(
                "Modifier.clickable(onClick = { showEnlargedPreview = true })",
            ),
        )
    }

    /** 放大对话框点空白处／返回键关（纯 Dialog 口径，非默认宽度）。 */
    @Test
    fun enlargedDialog_dismissesOnOutsideTapOrBack() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        assertTrue(theme.contains("Dialog("))
        assertTrue(
            theme.contains("onDismissRequest = { showEnlargedPreview = false }"),
        )
        assertTrue(theme.contains("usePlatformDefaultWidth = false"))
    }

    /** 卡片与对话框共用同一处渲染：共用预览只定义一次、调用两次。 */
    @Test
    fun cardAndDialog_shareOneThumbRendering() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        assertEquals(
            3,
            "ThemeLivePreviewThumb\\(".toRegex().findAll(theme).count(),
        )
        assertTrue(
            theme.contains("ThemeLivePreviewThumb(modifier = Modifier.height(64.dp))"),
        )
        assertTrue(
            theme.contains("ThemeLivePreviewThumb(modifier = Modifier.height(360.dp))"),
        )
    }

    /** 共用预览读的是同一份主题数据（深浅／强调色／纯黑／底栏／玻璃）。 */
    @Test
    fun sharedThumb_readsSameThemeData() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        val body = theme.substringAfter("private fun ThemeLivePreviewThumb")
            .substringBefore("\n}\n")
        assertTrue(body.contains("MiniScreenThumb("))
        assertTrue(body.contains("prismColors.isDark"))
        assertTrue(body.contains("MaterialTheme.colorScheme.primary"))
        assertTrue(body.contains("PrismThemeSettings.pureBlack"))
        assertTrue(body.contains("PrismThemeSettings.floatingBar"))
        assertTrue(body.contains("PrismThemeSettings.liquidGlass"))
    }

    /** 放大对话框不加别的按钮：不用带操作字的重型对话框。 */
    @Test
    fun enlargedDialog_hasNoExtraButtons() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )
        assertTrue(!theme.contains("SettingsDialog"))
        assertTrue(!theme.contains("SettingsDialogAction"))
    }
}
