// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.catalogPageKeys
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
 * 2026-12-16 导航分区核查守卫：返回栈不露旧二级页、二级页不叠
 * 多实例、深链不叠双主页／不绕引导、设置落点统一、符号深链
 * 直达对应种类、目录与入口对齐。主机无 Robolectric，栈行为
 * 以 flags／launchMode 源码守卫钉死（同 SettingsNavGuardTest）。
 */
class NavigationAudit20261216Test {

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

    /** 符号深链直达符号页且种类参数透传，不再落无入口的键盘列表。 */
    @Test
    fun symbolDeepLink_landsOnSymbolPageWithKindParam() {
        val numeric = DeepLinkRouter.resolve(
            DeepLinkRouter.ACTION_VIEW,
            "jime://com.jobeen.ime/keyboardSettings?action=numericSymbols",
        )
        assertEquals("symbol_bar", numeric?.pageKey)
        assertEquals("numericSymbols", numeric?.params?.get("action"))
        val t9 = DeepLinkRouter.resolve(
            DeepLinkRouter.ACTION_VIEW,
            "jime://com.jobeen.ime/keyboardSettings?action=t9Symbols",
        )
        assertEquals("symbol_bar", t9?.pageKey)
        assertEquals("t9Symbols", t9?.params?.get("action"))
        // 无 action 的 keyboardSettings 仍落键盘设置列表。
        assertEquals(
            "keyboard",
            DeepLinkRouter.resolve(
                DeepLinkRouter.ACTION_VIEW,
                "jime://com.jobeen.ime/keyboardSettings",
            )?.pageKey,
        )
    }

    /** 目录登记 settings_hub；四页入口行键全在目录内，无豁免。 */
    @Test
    fun catalog_registersSettingsHubAndAllHubRows() {
        val keys = catalogPageKeys()
        assertTrue("settings_hub" in keys)
        // symbol_bar／app_appearance 无入口行、深链直达，口径保留登记。
        assertTrue("symbol_bar" in keys)
        assertTrue("app_appearance" in keys)
        val hubKeys = (mainPageSections() + settingsPageSections() +
            filePageSections() + toolPageSections())
            .flatMap { it.rows }.map { it.key }
        // files 行走系统文件浏览／应用内文件页，键在目录内但深链禁达。
        assertTrue(hubKeys.all { it in keys })
    }

    /** 底栏与页签返回统一 CLEAR_TOP，不再 REORDER 露旧二级页。 */
    @Test
    fun dockNavigation_clearsIntermediatePages() {
        val activity = source(
            "app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt",
        )
        assertFalse(activity.contains("FLAG_ACTIVITY_REORDER_TO_FRONT"))
        assertTrue(activity.contains("FLAG_ACTIVITY_CLEAR_TOP"))
        assertTrue(activity.contains("FLAG_ACTIVITY_SINGLE_TOP"))
    }

    /** 二级页分发统一 CLEAR_TOP+SINGLE_TOP，关于与其它页同口径。 */
    @Test
    fun settingsRoutes_uniformClearTopAndParams() {
        val routes = source(
            "app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt",
        )
        assertTrue(routes.contains("params: Map<String, String>"))
        assertTrue(routes.contains("FLAG_ACTIVITY_CLEAR_TOP"))
        assertTrue(routes.contains("FLAG_ACTIVITY_SINGLE_TOP"))
        // 符号种类由深链 params 决定，不靠默认。
        assertTrue(routes.contains("numericSymbols"))
        assertTrue(routes.contains("SymbolBarKind.NUMBER"))
    }

    /** MainActivity singleTask：深链／启动器不叠双主页。 */
    @Test
    fun mainActivity_singleTask() {
        val manifest = source("app/src/main/AndroidManifest.xml")
        val mainBlock = manifest.substringAfter(".ui.MainActivity")
            .substringBefore("</activity>")
        assertTrue(mainBlock.contains("android:launchMode=\"singleTask\""))
    }

    /** 冷启动深链等引导完成才消费，params 不丢弃。 */
    @Test
    fun deepLink_waitsForGuideAndCarriesParams() {
        val main = source(
            "app/src/main/java/com/jobeen/ime/ui/MainActivity.kt",
        )
        assertTrue(main.contains("pendingDeepLink"))
        assertTrue(main.contains("guidePending"))
        assertTrue(main.contains("pendingTarget.params"))
        assertFalse(main.contains("pendingDeepLinkPageKey"))
    }

    /** 设置落点统一设置二级页；主页钮走主页目标，文案不变。 */
    @Test
    fun settingsLanding_unifiedToSettingsHub() {
        val panel = source(
            "app/src/main/java/com/jobeen/ime/input/PanelActionListener.kt",
        )
        val panelSettings = panel.substringAfter("PanelAction.Settings ->")
            .substringBefore("PanelAction.SchemaSettings")
        assertTrue(panelSettings.contains("SettingsHubActivity"))
        val key = source(
            "app/src/main/java/com/jobeen/ime/input/KeyActionListener.kt",
        )
        val settingsAction = key.substringAfter("is KeyboardAction.SettingsAction ->")
            .substringBefore("is KeyboardAction.SystemSettingsAction")
        assertTrue(settingsAction.contains("SettingsHubActivity"))
        // 主页钮仍回主页，不与设置动作共用落点。
        val panelBoard = source(
            "app/src/main/java/com/jobeen/ime/input/keyboard/impl/PanelKeyboard.kt",
        )
        assertTrue(panelBoard.contains("PanelShortcutTarget.HOME"))
        val floatBoard = source(
            "app/src/main/java/com/jobeen/ime/input/keyboard/impl/FloatPanelKeyboard.kt",
        )
        assertTrue(floatBoard.contains("PanelShortcutTarget.HOME"))
    }

    /** 主页＋设置二级行图标不重复，设置副标题覆盖六项。 */
    @Test
    fun hubRows_iconsUniqueAndSettingsSubtitleComplete() {
        val rows = (mainPageSections() + settingsPageSections())
            .flatMap { it.rows }
        assertEquals(rows.size, rows.map { it.icon }.toSet().size)
        val settings = rows.single { it.key == "settings_hub" }
        assertTrue(settings.subtitle.contains("字体"))
        assertTrue(settings.subtitle.contains("菜单"))
    }

    /** 过期注释清零（导航相关）。 */
    @Test
    fun staleNavigationComments_removed() {
        val hub = source(
            "app/src/main/java/com/jobeen/ime/ui/SettingsHubActivity.kt",
        )
        assertFalse(hub.contains("七项"))
        val activity = source(
            "app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt",
        )
        assertFalse(activity.contains("5 个页签"))
        for (path in listOf(
            "app/src/main/java/com/jobeen/ime/ui/AppearanceActivity.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/AppearanceScreen.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/PrismThemePage.kt",
        )) {
            assertFalse(path, source(path).contains("主页键盘字体"))
        }
        val router = source(
            "app/src/main/java/com/jobeen/ime/base/deeplink/DeepLinkRouter.kt",
        )
        assertFalse(router.contains("no-op"))
    }
}
