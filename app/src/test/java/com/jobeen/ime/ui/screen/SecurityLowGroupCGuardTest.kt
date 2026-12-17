// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 安全审计低危 C 组守卫（2026-12-14）：主机无 Robolectric，
 * 清单与 Compose 展示口径读源码钉死（与现有守卫同做法）。
 * 统计导入限大小是纯函数，在 InputStatsImportTest 里测行为；
 * 深链敏感页禁达在 DeepLinkRouterTest 里测行为。
 */
class SecurityLowGroupCGuardTest {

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

    private fun textOf(relative: String): String = sourceFile(relative).readText()

    // F-388f2b0acd：SetupActivity 不导出（64445eaa 已修，此处防回潮）。
    @Test
    fun setupActivity_notExportedInMainManifest() {
        val manifest = textOf("app/src/main/AndroidManifest.xml")
        val block = Regex(
            """<activity\s+android:name="\.ui\.SetupActivity"\s+android:exported="(\w+)"""",
        ).find(manifest)
        assertTrue("主清单应有 SetupActivity 声明", block != null)
        assertTrue(
            "SetupActivity 必须 exported=false，实际 ${block?.groupValues?.get(1)}",
            block?.groupValues?.get(1) == "false",
        )
    }

    // debug 清单：设置页导出供 adb 直启，但每条必须挂 DUMP 权限
    // （普通应用拿不到），不许裸导出；ExternalAction 不得在此导出。
    @Test
    fun debugManifest_exportsOnlyBehindDumpPermission() {
        val manifest = textOf("app/src/debug/AndroidManifest.xml")
        val exportedLines = manifest.lines().filter { it.contains("android:exported=\"true\"") }
        assertTrue("debug 清单应导出设置页供 adb 直启", exportedLines.isNotEmpty())
        assertTrue(
            "每条 debug 导出必须挂 DUMP 权限",
            exportedLines.all { it.contains("android:permission=\"android.permission.DUMP\"") },
        )
        assertFalse(manifest.contains("android:name=\".ui.ExternalActionActivity\""))
    }

    // F-a6cb73c54b：复制日志走敏感标记，不再裸写剪贴板。
    @Test
    fun copyLogs_routesThroughSensitiveClip() {
        val logScreen = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/LogScreen.kt",
        )
        assertFalse(
            "LogScreen 不得裸用 ClipData.newPlainText（无敏感标记）",
            logScreen.contains("ClipData.newPlainText"),
        )
        val copyLogs = logScreen.substringAfter("private fun copyLogs")
            .substringBefore("private fun copySensitiveClip")
        assertTrue(
            "copyLogs 必须转 copySensitiveClip",
            copyLogs.contains("copySensitiveClip(context, text, label)"),
        )
    }

    // F-03e6bf73db：标了敏感的常用语变量值打码显示。
    @Test
    fun securePhraseVariableValue_isMasked() {
        val phrase = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/PhraseSettingsScreen.kt",
        )
        assertTrue(
            "变量值字段必须按 draft.isSecure 打码",
            phrase.contains("if (draft.isSecure)") &&
                phrase.contains("PasswordVisualTransformation()"),
        )
    }
}
