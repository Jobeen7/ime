// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.R
import com.jobeen.ime.base.deeplink.DeepLinkRouter
import com.jobeen.ime.ui.screen.catalogPageKeys
import com.jobeen.ime.ui.screen.catalogPages
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 外观页中间层删除守卫（2026-12-08 用户令：不应该有外观页了）。
 * 钉死：主页键盘字体直达字体页、关于外观与主题直达应用外观页、键盘
 * 调色板动作直达应用外观页；分类列表页已删，返回不经过任何中间页。
 * 目录与深链走真实函数断言；删列表走源码守卫（主机无 Robolectric，
 * 守卫读源码是现有做法）。
 */
class AppearanceDirectNavigationTest {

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

    private fun pageOf(uri: String): String? =
        DeepLinkRouter.resolve(DeepLinkRouter.ACTION_VIEW, uri)?.pageKey

    /** 目录登字体页与应用外观页直达入口，不再有 appearance 中间页登记。 */
    @Test
    fun catalog_registersFontsAndAppAppearanceDirect() {
        val keys = catalogPageKeys()
        assertTrue("fonts" in keys)
        assertTrue("app_appearance" in keys)
        assertFalse("appearance" in keys)
        val byKey = catalogPages().associateBy { it.key }
        assertEquals(R.string.fonts_title, byKey["fonts"]?.titleRes)
        assertEquals(R.string.appearance_title, byKey["app_appearance"]?.titleRes)
        assertNull(byKey["appearance"])
    }

    /** 深链：fonts 与 app_appearance 直达；旧 appearance 改道到应用外观页。 */
    @Test
    fun deepLink_oldAppearanceRetargetsToAppAppearance() {
        assertEquals("fonts", pageOf("jime://com.jobeen.ime/fonts"))
        assertEquals("app_appearance", pageOf("jime://com.jobeen.ime/app_appearance"))
        assertEquals("app_appearance", pageOf("jime://com.jobeen.ime/appearance"))
    }

    /** 外观页无分类列表：无分组栈、无列表分支、无列表行，分类必传、返回直接出页。 */
    @Test
    fun appearanceScreen_hasNoCategoryList() {
        val appearance = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/AppearanceScreen.kt",
        )
        assertTrue(!appearance.contains("AppearanceCategoryStack"))
        assertTrue(!appearance.contains("categoryStack"))
        assertTrue(!appearance.contains("open == null"))
        assertTrue(!appearance.contains("GroupCard"))
        assertTrue(!appearance.contains("R.string.app_appearance"))
        assertTrue(!appearance.contains("handleBack"))
        assertTrue(appearance.contains("initialCategory: AppearanceCategory,"))
        assertTrue(!appearance.contains("initialCategory: AppearanceCategory?"))
        assertTrue(appearance.contains("BackHandler { onBack() }"))
    }

    /** 路由键直达：fonts 与 app_appearance 各带分类；旧 appearance 分支已删。 */
    @Test
    fun settingsRoutes_directKeys() {
        val routes = textOf(
            "app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt",
        )
        assertTrue(routes.contains("\"fonts\" ->"))
        assertTrue(routes.contains("putExtra(\"appearance_category\", \"fonts\")"))
        assertTrue(routes.contains("\"app_appearance\" ->"))
        assertTrue(routes.contains("putExtra(\"appearance_category\", \"app\")"))
        assertTrue(!routes.contains("\"appearance\" ->"))
    }

    /** 调色板动作直达应用外观页（调设置页外观颜色，九套配色）。 */
    @Test
    fun paletteAction_goesToAppAppearance() {
        val listener = textOf(
            "app/src/main/java/com/jobeen/ime/input/PanelActionListener.kt",
        )
        assertTrue(listener.contains("AppearanceActivity::class.java"))
        assertTrue(listener.contains("putExtra(\"appearance_category\", \"app\")"))
    }

    /** 入口缺失分类时默认应用外观（不再有“未选分类”的空列表状态）。 */
    @Test
    fun appearanceActivity_defaultsMissingExtraToApp() {
        val activity = textOf(
            "app/src/main/java/com/jobeen/ime/ui/AppearanceActivity.kt",
        )
        assertTrue(
            activity.contains(
                "else -> com.jobeen.ime.ui.screen.AppearanceCategory.APP",
            ),
        )
        assertTrue(!activity.contains("else -> null"))
    }
}
