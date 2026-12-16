package com.jobeen.ime.input

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导航栏图标明暗（2026-12-16 第三方核查窗口节）：导航栏底色与键盘
 * 底色同色，图标明暗须随底色亮度切换，浅底用深图标、深底用浅图标。
 */
class NavigationBarAppearanceTest {

    @Test
    fun lightBackground_darkIcons() {
        assertTrue(appearanceLightNavigationBars(0xFFF2F2F7.toInt()))
        assertTrue(appearanceLightNavigationBars(0xFFFFFFFF.toInt()))
    }

    @Test
    fun darkBackground_lightIcons() {
        assertFalse(appearanceLightNavigationBars(0xFF1C1C1E.toInt()))
        assertFalse(appearanceLightNavigationBars(0xFF000000.toInt()))
    }
}
