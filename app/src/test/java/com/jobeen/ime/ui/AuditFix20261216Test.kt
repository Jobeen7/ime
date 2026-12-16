// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.filePageSections
import com.jobeen.ime.ui.screen.mainPageSections
import com.jobeen.ime.ui.screen.settingsPageSections
import com.jobeen.ime.ui.screen.toolPageSections
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-16 全面核查清单补修守卫：A2/A3/A4/A5、B9/B10/B11、
 * D 行名统一、E 直达转场置零、C14 insets 重查。主机无
 * Robolectric，源码守卫是现有做法（同 SettingsNavGuardTest）。
 */
class AuditFix20261216Test {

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

    /** A2：中文九键符号与数字键盘符号并列在输入行为页，设置二级页不重复。 */
    @Test
    fun behaviorPage_bothSymbolBarRows() {
        val screen = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt",
        )
        assertTrue(screen.contains("R.string.symbol_bar_t9_title"))
        assertTrue(screen.contains("R.string.symbol_bar_number_title"))
        assertFalse(settingsPageSections().flatMap { it.rows }.any { it.key == "symbol_bar" })
    }

    /** A3：键盘菜单关于直达 AboutActivity，不绕主页深链叠层。 */
    @Test
    fun panelAbout_directToAboutActivity() {
        val listener = source(
            "app/src/main/java/com/jobeen/ime/input/PanelActionListener.kt",
        )
        assertTrue(listener.contains("com.jobeen.ime.ui.AboutActivity::class.java"))
        assertFalse(listener.contains("jime://com.jobeen.ime/about"))
    }

    /** A4：振动快捷带触感分类 extra。 */
    @Test
    fun vibrationShortcut_carriesHapticsCategory() {
        val listener = source(
            "app/src/main/java/com/jobeen/ime/input/KeyActionListener.kt",
        )
        assertTrue(listener.contains("EXTRA_CATEGORY"))
        assertTrue(listener.contains("\"HAPTICS\""))
    }

    /** A5：settings 深链有落点，settings_hub 深链可达。 */
    @Test
    fun settingsDeepLink_reachable() {
        val routes = source("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt")
        assertFalse(routes.contains("\"settings\" -> Unit"))
        assertEquals(
            "settings_hub",
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/settings_hub",
            )?.pageKey,
        )
        assertEquals(
            "settings",
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/settings",
            )?.pageKey,
        )
    }

    /** B9/B10/B11：三页系统返回分层。 */
    @Test
    fun systemBack_layered() {
        val schema = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/SchemaSettingsScreen.kt",
        )
        assertTrue(schema.contains("BackHandler { handleBack() }"))
        assertTrue(schema.contains("if (importBusy || dirSwitching) return"))
        val phrase = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/PhraseSettingsScreen.kt",
        )
        assertTrue(phrase.contains("BackHandler(enabled = editing != null || creating)"))
        val license = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/LicenseScreen.kt",
        )
        assertTrue(license.contains("BackHandler {"))
        assertTrue(license.contains("if (selected != null) selected = null else onBack()"))
    }

    /** D：行名与落页标题统一（入口行一侧）。 */
    @Test
    fun rowTitles_matchLandingTitles() {
        val byKey = (mainPageSections() + settingsPageSections() +
            filePageSections() + toolPageSections())
            .flatMap { it.rows }.associateBy { it.key }
        assertEquals("RIME", byKey["rime"]?.title)
        assertEquals("候选词", byKey["candidates"]?.title)
        assertEquals("工具栏", byKey["toolbar"]?.title)
        assertEquals("备份与还原", byKey["backup"]?.title)
        assertEquals("剪切板", byKey["clipboard"]?.title)
        assertEquals("命令面板", byKey["ai"]?.title)
        val strings = source("app/src/main/res/values/strings.xml")
        assertTrue(strings.contains("<string name=\"about_us\">关于</string>"))
        assertTrue(strings.contains("<string name=\"keyboard_fonts_title\">键盘字体</string>"))
        assertTrue(strings.contains("<string name=\"appearance_theme_title\">外观与主题</string>"))
    }

    /** E：基类统一置零直达跳转转场；复用实例更新 Intent。 */
    @Test
    fun directNavigation_noSystemTransition() {
        val activity = source("app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt")
        assertTrue(activity.contains("override fun startActivity(intent: Intent)"))
        assertTrue(activity.contains("override fun onNewIntent(intent: Intent)"))
    }

    /** C14：面板顶边变化触发 insets 重查。 */
    @Test
    fun panelTopChange_requestsInsetsRecompute() {
        val view = source(
            "app/src/main/java/com/jobeen/ime/input/keyboard/window/KeyboardWindowView.kt",
        )
        assertTrue(view.contains("requestInsetsRecompute()"))
        assertTrue(view.contains("lastNotifiedPanelTopPx"))
        val service = source(
            "app/src/main/java/com/jobeen/ime/input/ImeInputMethodService.kt",
        )
        assertTrue(service.contains("fun requestInsetsRecompute()"))
        assertTrue(service.contains("decorView?.requestLayout()"))
    }
}
