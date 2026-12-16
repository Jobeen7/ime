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
 * 主机无 Robolectric，守卫读源码是现有做法。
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

    /** 标题：keyboard_settings 必须是「键盘设置」，不是分类名「键盘布局」。 */
    @Test
    fun keyboardSettingsTitle_isKeyboardSettings() {
        val strings = source("app/src/main/res/values/strings.xml")
        assertTrue(
            strings.contains("<string name=\"keyboard_settings\">键盘设置</string>"),
        )
    }

    /** 键盘设置列表不再重复设置二级页已有的输入行为。 */
    @Test
    fun keyboardSettingsList_excludesBehavior() {
        assertFalse(KeyboardCategory.BEHAVIOR in keyboardSettingsListCategories())
        assertEquals(5, keyboardSettingsListCategories().size)
    }

    /** 键盘设置页不再重复设置二级页已有的键盘菜单设置行。 */
    @Test
    fun keyboardSettingsScreen_noKeyboardMenuRow() {
        val screen = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt",
        )
        assertFalse(screen.contains("SettingsRoutes.open(context, \"keyboardMenu\")"))
    }

    /** 页面切换无重影：二级页跳转与返回都置零系统转场。 */
    @Test
    fun navigation_noSystemTransition() {
        val routes = source("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt")
        assertTrue(routes.contains("overridePendingTransition(0, 0)"))
        val activity = source("app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt")
        assertTrue(activity.contains("override fun finish()"))
    }

    /** 工具栏态条区底色取键盘底色，不再用面板黑底与键盘断开。 */
    @Test
    fun toolbarStrip_usesKeyboardBackground() {
        val panel = source(
            "app/src/main/java/com/jobeen/ime/input/panel/KawaiiPanelView.kt",
        )
        assertTrue(panel.contains("paints.keyboardBackground"))
        assertFalse(panel.contains("else {\n                paints.bgPaint.color"))
    }
}
