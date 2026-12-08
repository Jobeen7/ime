// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import com.jobeen.ime.ui.screen.DialogExitMs
import com.jobeen.ime.ui.screen.DialogExitRestoreGraceMs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * §3 P4 第二波：对话框退出动画的操作字点按路径。
 * 口径：better-motion——退出比进入短小（退出 150ms、进场 404ms）、大面退出
 * 只微缩到 0.99、透明度用 ease-out＋时长；同一细节只一种做法（全部操作字
 * 共用 SettingsDialog 内部同一退出状态机，不在各调用点各写一套）。
 * 主机无 Robolectric，守卫读源码是现有做法（见 ComponentsAnimationFixTest）。
 *
 * 逐处核查结论（58 处调用点全量分类，见本文件断言）：
 * - 标准操作字（关闭型）：全部由 SettingsDialog 内部渲染，点按先播 150ms
 *   退出、播完再调 onClick，调用点一行不用改。
 * - 不关闭／条件关闭的操作字（10 处＋1 处确认框）：标 dismisses=false／
 *   confirmDismisses=false，立即调回调、不播退出，否则回调不关闭会把
 *   对话框以透明状态挂在界面上。
 * - body 里自画的关闭行（12 处）：本次不修——需另暴露退出状态机并逐处改，
 *   属“为全修逐个改出行为风险”，留待后续定。
 */
class DialogExitActionTest {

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

    private fun mainSrc(relative: String): String =
        textOf("app/src/main/java/com/jobeen/ime/ui/$relative")

    // ---- 退出数值：新值按规格断言，不迁就旧实现 ----

    @Test
    fun exitValues_exit150ms_restoreGrace500ms() {
        // 退出 150ms（短于进场 404ms）；兜底宽限 500ms，远长于本地快速操作。
        assertEquals(150, DialogExitMs)
        assertEquals(500L, DialogExitRestoreGraceMs)
        assertTrue(DialogExitRestoreGraceMs > DialogExitMs)
        assertTrue(DialogExitMs < PrismMotion.DialogMs)
    }

    // ---- 操作字点按走同一退出状态机 ----

    @Test
    fun actionClick_routesThroughExitStateMachine() {
        val text = mainSrc("screen/SettingsPage.kt")
        // 操作字默认关闭：dismisses 缺省 true。
        assertTrue(text.contains("val dismisses: Boolean = true"))
        // 点按先播退出再调回调；旧的直接调 onClick 接线已删。
        assertTrue(text.contains("if (action.dismisses) requestDismissThen(action.onClick)"))
        assertEquals(0, countOf(text, "onClick = action.onClick"))
        // 返回键／点框外与操作字共用同一状态机。
        assertTrue(text.contains("fun requestDismissThen(afterExit: () -> Unit)"))
        assertTrue(text.contains("fun requestDismiss() = requestDismissThen(onDismissRequest)"))
        assertTrue(text.contains("onDismissRequest = { requestDismiss() }"))
    }

    @Test
    fun exitStateMachine_callbackNeverLost_andRestoresIfNotDismissed() {
        val text = mainSrc("screen/SettingsPage.kt")
        // 点按已发生，回调不能因退出中途被外部卸载而丢失。
        assertTrue(text.contains("kotlinx.coroutines.NonCancellable"))
        // 兜底：回调未撤掉对话框时播回可见、恢复可点按，避免隐形框卡死界面。
        assertTrue(text.contains("kotlinx.coroutines.delay(DialogExitRestoreGraceMs)"))
        assertTrue(text.contains("dismissing = false"))
        // 退出与播回各一次：退出到 0、播回到 1。
        assertEquals(2, countOf(text, "exit.animateTo("))
    }

    // ---- 确认框：确认字默认关闭，第一步推进不关闭 ----

    @Test
    fun confirmDialog_confirmDismissesDefaultsTrue() {
        val text = mainSrc("screen/SettingsPage.kt")
        assertTrue(text.contains("confirmDismisses: Boolean = true"))
        assertTrue(text.contains("dismisses = confirmDismisses"))
    }

    // ---- 不关闭／条件关闭的操作字：逐文件钉死标 false 的集合 ----

    @Test
    fun nonDismissingActions_markedFalse() {
        // 10 处操作字 dismisses=false（各文件计数之和）；另 1 处确认框
        // confirmDismisses=false（重置第一步，只推进到第二步）。
        assertEquals(1, countOf(mainSrc("screen/BackupScreen.kt"), "dismisses = false"))
        assertEquals(2, countOf(mainSrc("screen/RimeScreen.kt"), "dismisses = false"))
        assertEquals(2, countOf(mainSrc("screen/BuiltinThemeScreen.kt"), "dismisses = false"))
        assertEquals(1, countOf(mainSrc("screen/ScreenComponent.kt"), "dismisses = false"))
        assertEquals(
            1,
            countOf(mainSrc("screen/ScreenComponent.kt"), "confirmDismisses = false"),
        )
        assertEquals(1, countOf(mainSrc("screen/InputStatsScreen.kt"), "dismisses = false"))
        assertEquals(3, countOf(mainSrc("screen/ToolbarScreen.kt"), "dismisses = false"))
        // 其余调用点一律默认关闭：全树 dismisses=false 只应有这 10 处。
        var total = 0
        for (file in listOf(
            "screen/BackupScreen.kt",
            "screen/RimeScreen.kt",
            "screen/BuiltinThemeScreen.kt",
            "screen/ScreenComponent.kt",
            "screen/InputStatsScreen.kt",
            "screen/ToolbarScreen.kt",
            "screen/SettingsPage.kt",
            "screen/CloudVoicePluginsScreen.kt",
            "screen/AiSettingsScreen.kt",
            "screen/PhraseSettingsScreen.kt",
            "screen/UserDictScreen.kt",
            "screen/VoiceSettingsScreen.kt",
            "screen/AppearanceScreen.kt",
            "screen/SchemaSettingsScreen.kt",
        )) {
            total += countOf(mainSrc(file), "dismisses = false")
        }
        assertEquals(10, total)
    }
}
