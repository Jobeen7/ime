// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.fail

/**
 * 莫奈色模式守卫（2026-12-08 加）。
 *
 * 后端早已完整：AppAppearanceMode.MONET（"monet"）、themeModeFor
 *（莫奈色跟随系统深浅）、useDynamicColorFor（仅莫奈色且 S+ 才动态
 * 取色）、AppAppearance.setMode／getMode 落盘、ImeActivity 经
 * AppAppearanceState 把 themeMode＋dynamicColor 传进 ImeTheme——
 * 以上都已有 AppAppearanceTest 覆盖。本守卫只断言缺的那一块：
 * 应用外观页「主题模式」组里有「莫奈色」选项，与深色／浅色并列。
 * 主机无 Robolectric，守卫读源码是现有做法。
 */
class ThemeMonetModeTest {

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

    private fun themePage(): String = textOf(
        "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
    )

    /** 「主题模式」组里有「莫奈色」行：选中态、点击、文案三处都指 MONET。 */
    @Test
    fun themeModeGroup_containsMonetRow() {
        val group = themePage()
            .substringAfter("ChoiceGroup(\"主题模式\")")
            .substringBefore("// ---- _PureBlackItem ----")
        assertTrue(group.contains("label = \"莫奈色\""))
        assertTrue(group.contains("selected = mode == AppAppearanceMode.MONET"))
        assertTrue(group.contains("onClick = { onModeChange(AppAppearanceMode.MONET) }"))
    }

    /** 四行顺序与枚举一致：跟随系统、莫奈色、浅色、深色。 */
    @Test
    fun monetRow_orderFollowsEnum() {
        val text = themePage()
        val followIndex = text.indexOf("AppAppearanceMode.FOLLOW_SYSTEM")
        val monetIndex = text.indexOf("AppAppearanceMode.MONET")
        val lightIndex = text.indexOf("AppAppearanceMode.LIGHT")
        val darkIndex = text.indexOf("AppAppearanceMode.DARK")
        assertTrue(followIndex >= 0 && monetIndex >= 0 && lightIndex >= 0 && darkIndex >= 0)
        assertTrue(followIndex < monetIndex)
        assertTrue(monetIndex < lightIndex)
        assertTrue(lightIndex < darkIndex)
    }

    /** 莫奈色行缩略图：跟随系统深浅（split）＋壁纸动态主色，不是固定强调色。 */
    @Test
    fun monetRow_thumbShowsDynamicColor() {
        val text = themePage()
        val monetChunk = text.substringAfter("label = \"莫奈色\"")
            .substringBefore("label = \"浅色\"")
        assertTrue(monetChunk.contains("split = true"))
        assertTrue(monetChunk.contains("dynamicPrimary("))
        // 动态主色取自壁纸（S+ 动态取色，低版本回落固定色）。
        assertTrue(text.contains("dynamicDarkColorScheme(context).primary"))
        assertTrue(text.contains("dynamicLightColorScheme(context).primary"))
    }

    /** 互斥：四行各以 mode == 某一项为选中态，单值枚举保证同一时间只选中一行。 */
    @Test
    fun themeModeRows_areMutuallyExclusiveBySelection() {
        val group = themePage()
            .substringAfter("ChoiceGroup(\"主题模式\")")
            .substringBefore("// ---- _PureBlackItem ----")
        assertTrue(group.contains("selected = mode == AppAppearanceMode.FOLLOW_SYSTEM"))
        assertTrue(group.contains("selected = mode == AppAppearanceMode.MONET"))
        assertTrue(group.contains("selected = mode == AppAppearanceMode.LIGHT"))
        assertTrue(group.contains("selected = mode == AppAppearanceMode.DARK"))
    }

    /** 莫奈色模式整套走壁纸色：ImeTheme 里 dynamicColor 也跳过固定强调色覆盖。 */
    @Test
    fun monetMode_accentFollowsWallpaper() {
        val theme = textOf(
            "app/src/main/java/com/jobeen/ime/ui/theme/Theme.kt",
        )
        assertTrue(theme.contains("val useDynamic = (dynamicColor || palette.dynamic) &&"))
        assertTrue(theme.contains("val colorScheme = if (useDynamic) {"))
    }
}
