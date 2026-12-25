// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** .51 守卫：三点删、我的键盘删、设置迁主页、设置签删、动画时序。 */
class Preview51GuardTest {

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
    fun noSettingsTab_noAllCategories_noMyKeyboard() {
        val main = File(root(), "app/src/main/java").walkTopDown()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertFalse(main.contains("SettingsHubActivity"))
        assertFalse(main.contains("SettingsHubScreen"))
        assertFalse(main.contains("\"全部分类\""))
        val home = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeDashboard.kt")
        assertFalse(home.contains("完整体验"))
        assertTrue(home.contains("settingsRootSections()"))
        assertEquals(listOf("主页", "文件", "工具", "关于"), dockTabs().map { it.label })
    }

    @Test
    fun fabFanout_noHeightAnimation_testSheetNoImePadding() {
        val fab = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/PrismFabStack.kt")
        assertFalse(fab.contains("expandVertically(\n"))
        assertFalse(fab.contains("shrinkVertically("))
        assertTrue(fab.contains("slideInVertically("))
        val overlay = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
            .substringAfter("fun TestInputOverlay")
        assertFalse(overlay.contains(".imePadding()"))
        assertTrue(overlay.contains("delay(350)"))
    }
}
