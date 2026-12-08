// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.fail

/**
 * showDivider 死参数守卫（2026-12-08 清理）。
 * 核实：showDivider 在 ScreenComponent.kt 里 SwitchRow／ActionRow／SliderRow
 * 三处声明，函数体都不引用它、不传给 PrismRow（PrismRow 根本没有这个参数）、
 * 不画分隔线；分隔线靠 PrismRowDivider／GroupDivider 显式画。
 * 已清：SwitchRow 与 SliderRow 的声明＋45 处调用实参（提交 aa79c743）。
 * ActionRow 的声明＋2 处调用（AboutScreen.kt、CandidateSettingsScreen.kt）
 * 当时故意保留，因 AboutScreen.kt 正被另一路施工员（删外观页中间层）
 * 改着、未提交；那路落袋（9f3b949d）后由行风格统一批顺手清掉（本批），
 * 全树 showDivider 归零。
 * 主机无 Robolectric，守卫读源码是现有做法。
 */
class ShowDividerGuardTest {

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

    private fun countOf(text: String, needle: String): Int =
        text.split(needle).size - 1

    private fun screenComponent(): String = textOf(
        "app/src/main/java/com/jobeen/ime/ui/screen/ScreenComponent.kt",
    )

    /** SwitchRow／ActionRow／SliderRow 三处声明里全无 showDivider。 */
    @Test
    fun noRow_hasShowDividerParam() {
        val text = screenComponent()
        assertEquals(0, countOf(text, "showDivider"))
        val switchChunk = text.substringAfter("fun SwitchRow(")
            .substringBefore("fun ActionRow(")
        assertTrue(!switchChunk.contains("showDivider"))
        val sliderChunk = text.substringAfter("fun SliderRow(")
        assertTrue(!sliderChunk.contains("showDivider"))
        val actionChunk = text.substringAfter("fun ActionRow(")
            .substringBefore("fun SliderRow(")
        assertTrue(!actionChunk.contains("showDivider"))
    }

    /** 五个调用文件里 showDivider 已清零。 */
    @Test
    fun callSites_haveNoShowDivider() {
        listOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/AboutScreen.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/ClipboardScreen.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/CloudVoicePluginsScreen.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt",
            "app/src/main/java/com/jobeen/ime/ui/screen/UserDictScreen.kt",
        ).forEach { relative ->
            assertEquals(relative, 0, countOf(textOf(relative), "showDivider"))
        }
    }

    /** CandidateSettingsScreen 里 showDivider 已清零。 */
    @Test
    fun candidateScreen_hasNoShowDivider() {
        val text = textOf(
            "app/src/main/java/com/jobeen/ime/ui/screen/CandidateSettingsScreen.kt",
        )
        assertEquals(0, countOf(text, "showDivider"))
    }
}
