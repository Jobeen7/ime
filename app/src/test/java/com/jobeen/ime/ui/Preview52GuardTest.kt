// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import com.jobeen.ime.ui.screen.settingsRootSections
import com.jobeen.ime.ui.screen.settingsSearchIndex
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * .52 守卫：试打时序照参照（打开即聚焦、imePadding 随键盘同步、
 * 关闭立即卸载），RIME 行保留入口、页内不重复部署同步。
 */
class Preview52GuardTest {

    private fun root(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            if (File(current, "app/src/main/java").isDirectory) return current
            dir = current.parentFile
        }
        error("找不到仓库根")
    }

    private fun codeOf(relative: String): String {
        val kept = mutableListOf<String>()
        var inBlock = false
        for (line in File(root(), relative).readLines()) {
            val t = line.trimStart()
            when {
                inBlock -> if (t.contains("*/")) inBlock = false
                t.startsWith("/*") -> if (!t.contains("*/")) inBlock = true
                t.startsWith("//") -> Unit
                else -> kept += line
            }
        }
        return kept.joinToString("\n")
    }

    @Test
    fun testSheet_immediateFocus_imePadding_immediateClose() {
        val overlay = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
            .substringAfter("fun TestInputOverlay")
        assertFalse(overlay.contains(".imePadding()"))
        assertFalse(overlay.contains("delay("))
        assertFalse(overlay.contains("sheetState.hide()"))
    }

    @Test
    fun rimeRow_keptRenamed_pageHasNoDeploySyncRows() {
        val row = settingsRootSections().flatMap { it.rows }.single { it.key == "rime" }
        assertEquals("RIME", row.title)
        assertEquals("部署、同步与通知", row.subtitle)
        assertTrue(settingsSearchIndex().any { it.key == "rime" && it.title == "RIME" })
        val page = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/RimeScreen.kt")
        assertFalse(page.contains("R.string.rime_deploy)"))
        assertFalse(page.contains("R.string.rime_sync)"))
        assertTrue(page.contains("R.string.rime_reset"))
        assertTrue(page.contains("R.string.rime_notice"))
        assertTrue(page.contains("R.string.rime_sync_folder)"))
        assertTrue(page.contains("R.string.rime_sync_cleanup_orphans"))
        // 独立页整删：无 Activity 文件、清单与路由均不指向它，
        // 主页二级页承接（ReferencePages 内展开）。
        assertFalse(File(root(), "app/src/main/java/com/jobeen/ime/ui/RimeActivity.kt").exists())
        assertFalse(codeOf("app/src/main/AndroidManifest.xml").contains("RimeActivity"))
        assertFalse(codeOf("app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt").contains("RimeActivity"))
        assertTrue(codeOf("app/src/main/java/com/jobeen/ime/ui/screen/ReferencePages.kt")
            .contains("RimeScreen(onBack"))
    }

    @Test
    fun about_iconTintGray_versionPillLight() {
        val about = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt")
        assertTrue(about.contains(".background(prismColors.fill)"))
        val component = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/ScreenComponent.kt")
            .substringAfter("fun ActionRow")
        assertTrue(component.contains("tint = prismColors.secondaryLabel"))
    }
}
