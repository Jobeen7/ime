// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** .50 守卫：关于图标、FAB 双触发、窗口转场、覆盖层挂载。 */
class Preview50GuardTest {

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
    fun noPainterResourceOnMipmap_anywhere() {
        val bad = mutableListOf<String>()
        File(root(), "app/src/main/java").walkTopDown()
            .filter { it.extension == "kt" }
            .forEach { f ->
                val code = f.readText()
                if (Regex("""painterResource\s*\(\s*(?:[\w.]+\.)?R\.mipmap\.""")
                        .containsMatchIn(code)
                ) bad += f.name
            }
        assertTrue("painterResource 不许加载 mipmap（自适应图标会崩）: $bad", bad.isEmpty())
    }

    @Test
    fun aboutIcon_rasterForegroundOnBackgroundContainer() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt")
        assertTrue(code.contains("R.drawable.ic_application_logo"))
        assertTrue(code.contains(".size(72.dp)"))
        assertTrue(code.contains("RoundedCornerShape"))
        assertTrue(code.contains("Color.White"))
    }

    @Test
    fun licenseList_wrappedInRunCatching() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/LicenseScreen.kt")
        val at = code.indexOf("assets.list")
        assertTrue(at >= 0)
        assertTrue(code.substring(0, at).lastIndexOf("runCatching") >
            code.substring(0, at).lastIndexOf("LaunchedEffect"))
    }

    @Test
    fun fab_clickGuardChecksDragging_andPointerInputUnit() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/PrismFabStack.kt")
        assertTrue(code.contains("pointerInput(Unit)"))
        assertFalse(code.contains("pointerInput(containerSize)"))
        val clickAt = code.indexOf("main click")
        val guard = code.substring(0, clickAt)
        assertTrue(
            "clickable 须先查 dragging 本身",
            guard.lastIndexOf("if (dragging)") > guard.lastIndexOf(".clickable("),
        )
        assertTrue(code.contains("lastDragEndMs"))
    }

    @Test
    fun windowTransition_zeroedInOnCreate_api34() {
        val code = codeOf("app/src/main/java/com/jobeen/ime/ui/ImeActivity.kt")
        val onCreate = code.indexOf("override fun onCreate")
        val setContent = code.indexOf("setContent {", onCreate)
        val head = code.substring(onCreate, setContent)
        assertTrue(head.contains("UPSIDE_DOWN_CAKE"))
        assertTrue(head.contains("overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)"))
        assertTrue(head.contains("overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)"))
        assertTrue(code.contains("overridePendingTransition(0, 0)"))
    }

    @Test
    fun testInput_isModalBottomSheet_searchFades() {
        val overlay = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/HomeOverlays.kt")
        assertTrue(overlay.contains("ModalBottomSheet("))
        assertTrue(overlay.contains("skipPartiallyExpanded = true"))
        assertTrue(overlay.contains("containerColor = Color.Transparent"))
        assertTrue(overlay.contains("scrimColor = Color.Black.copy(alpha = 0.18f)"))
        assertTrue(overlay.contains("onDismissRequest"))
        val host = codeOf("app/src/main/java/com/jobeen/ime/ui/screen/ReferencePages.kt")
        assertTrue(host.contains("AnimatedVisibility("))
        assertTrue(host.contains("visible = searchOpen"))
        assertTrue(host.contains("fadeIn(animationSpec = tween(300, easing = PrismMotion.EaseOutCubic))"))
        assertTrue(host.contains("fadeOut(animationSpec = tween(150, easing = PrismMotion.EaseOutCubic))"))
        assertFalse(host.contains("if (searchOpen) {"))
    }
}
