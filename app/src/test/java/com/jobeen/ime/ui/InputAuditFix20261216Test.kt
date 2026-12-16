// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-16 核查输入分区守卫：铃声门接线、符号种类显式传、
 * 符号页草稿按种类重置、候选页焦点定位链。主机无 Robolectric，
 * 源码守卫是现有做法（同 AuditFix20261216Test）。
 */
class InputAuditFix20261216Test {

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

    /** 高4：按键音入口须过铃声门，静音/振动不响（试听同入口）。 */
    @Test
    fun soundEffect_gatedByRingerMode() {
        val feedbacks = source(
            "app/src/main/java/com/jobeen/ime/base/feedback/InputFeedbacks.kt",
        )
        assertTrue(feedbacks.contains("RingerGate.shouldPlay(context)"))
    }

    /** B2：四处符号设置入口显式传种类，不靠 Activity 默认 T9。 */
    @Test
    fun symbolBarEntries_passKindExplicitly() {
        for (file in listOf(
            "app/src/main/java/com/jobeen/ime/input/keyboard/impl/CompactKeyboard.kt",
            "app/src/main/java/com/jobeen/ime/input/keyboard/impl/SymbolKeyboard.kt",
            "app/src/main/java/com/jobeen/ime/input/keyboard/impl/T9Keyboard.kt",
        )) {
            assertTrue(
                file,
                source(file).replace(Regex("\\s+"), "").contains(
                    "putExtra(SymbolBarSettingsActivity.EXTRA_KIND,SymbolBarKind.T9.name)",
                ),
            )
        }
        val routes = source(
            "app/src/main/java/com/jobeen/ime/ui/SettingsRoutes.kt",
        ).replace(Regex("\\s+"), "")
        assertTrue(routes.contains("putExtra(SymbolBarSettingsActivity.EXTRA_KIND,"))
        assertTrue(routes.contains("SymbolBarKind.NUMBER.name"))
        assertTrue(routes.contains("SymbolBarKind.T9.name"))
    }

    /** B3：草稿三件按 kind 记，种类切换整份重置防串写。 */
    @Test
    fun symbolBarDraft_keyedByKind() {
        val screen = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/SymbolBarSettingsScreen.kt",
        )
        assertTrue(screen.contains("var config by remember(kind)"))
        assertTrue(screen.contains("val draft = remember(kind)"))
        assertTrue(screen.contains("var savedSnapshot by remember(kind)"))
    }

    /** 候选页焦点定位：Activity extra → 屏参数 → 脚手架 focusTitle。 */
    @Test
    fun candidateFocus_wiredFromActivityToScaffold() {
        val activity = source(
            "app/src/main/java/com/jobeen/ime/ui/PredictionSettingsActivity.kt",
        )
        assertTrue(activity.contains("EXTRA_FOCUS_TITLE"))
        assertTrue(activity.contains("focusTitle = intent?.getStringExtra(EXTRA_FOCUS_TITLE)"))
        val screen = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/CandidateSettingsScreen.kt",
        )
        assertTrue(screen.contains("focusTitle: String? = null"))
        assertTrue(screen.contains("focusTitle = focusTitle"))
    }

    /** 删空恢复默认只留 commitDraft 按种类一份，死函数不再回来。 */
    @Test
    fun removeAtOrRestoreDefault_gone() {
        val ops = source(
            "app/src/main/java/com/jobeen/ime/skin/symbol/UserSymbolBar.kt",
        )
        assertFalse(ops.contains("removeAtOrRestoreDefault"))
        val screen = source(
            "app/src/main/java/com/jobeen/ime/ui/screen/SymbolBarSettingsScreen.kt",
        )
        assertTrue(screen.contains("config.copy(symbols = defaults)"))
    }
}
