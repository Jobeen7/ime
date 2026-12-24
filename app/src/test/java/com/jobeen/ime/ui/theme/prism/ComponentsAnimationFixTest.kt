// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import com.jobeen.ime.ui.screen.DialogExitMs
import com.jobeen.ime.ui.screen.dialogEnterScale
import com.jobeen.ime.ui.screen.dialogExitScale
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * §3 通用组件与设置页动画修复守卫（审计报告 P1–P11）。
 * 口径：better-motion——按压精确值 0.96／150ms／ease-out；进场 ease-out、
 * 循环 linear；弹簧 bounce 恒为 0（阻尼比 1.0）；颜色／透明度永不用弹簧；
 * 大面进场从 0.98、退出比进入短小。主机无 Robolectric，守卫读源码是现有做法
 * （见 RowStyleUnificationGuardTest）；对话框缩放另有纯函数可直接断言。
 *
 * 偏离上游的值（期望按新规格断言，不是迁就旧实现）：
 * - P3 对话框进场 0.92→0.98：原值取自 dialog.dart:35，见 dialogEnterScale 注释。
 * - P5 行按压 0.985＋200ms→0.96＋150ms：原值取自 popup.dart 的按压回缩，
 *   见 PrismRow 注释；PopupShrinkMs（200ms）本文件内不再使用。
 */
class ComponentsAnimationFixTest {

    private val delta = 0.001f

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

    // ---- P3/P4：对话框缩放纯函数 ----

    @Test
    fun dialogEnterScale_startsAt098() {
        // 大面进场从 0.98（原上游值 0.92）：起步 0.98、中点 0.99、到位 1。
        assertEquals(0.98f, dialogEnterScale(0f), delta)
        assertEquals(0.99f, dialogEnterScale(0.5f), delta)
        assertEquals(1f, dialogEnterScale(1f), delta)
    }

    @Test
    fun dialogExitScale_endsAt099_andExitShorterThanEnter() {
        // 退出只微缩到 0.99，比进场起步更小；退出 150ms，短于进场 404ms。
        assertEquals(1f, dialogExitScale(1f), delta)
        assertEquals(0.995f, dialogExitScale(0.5f), delta)
        assertEquals(0.99f, dialogExitScale(0f), delta)
        assertEquals(150, DialogExitMs)
        assertTrue(DialogExitMs < PrismMotion.DialogMs)
        assertEquals(404, PrismMotion.DialogMs)
    }

    // ---- P1/P5/P6/P11：PrismComponents ----

    @Test
    fun switchKnob_noBounce_trackColorEaseOut() {
        val text = mainSrc("theme/prism/PrismComponents.kt")
        // P1：旋钮弹簧阻尼比 0.78→1.0（无回弹），刚度 StiffnessMedium 不变。
        // 同一规格串出现 2 次：开关旋钮＋滑块拇指落点（P11）。
        assertEquals(
            2,
            countOf(text, "spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)"),
        )
        assertEquals(0, countOf(text, "0.78f"))
        // P6：轨道颜色 tween(180) 显式 EaseOutCubic，不再用默认缓动。
        assertTrue(
            text.contains("tween(durationMillis = 180, easing = PrismMotion.EaseOutCubic)"),
        )
        assertEquals(0, countOf(text, "tween(180)"))
    }

    @Test
    fun pressScale_unified_096_150ms_easeOut() {
        val text = mainSrc("theme/prism/PrismComponents.kt")
        // P5：行／胶囊按钮／图标按钮／通栏按钮四处统一 0.96＋150ms＋EaseOutCubic
        // （按时长与缓动分别计数）。
        assertEquals(4, countOf(text, "durationMillis = 150")) // 行/胶囊/通栏/顶栏圆钮
        assertEquals(5, countOf(text, "easing = PrismMotion.EaseOutCubic")) // 上四处＋开关轨道变色
        assertEquals(0, countOf(text, "0.985f"))
        assertEquals(0, countOf(text, "0.92f")) // 顶栏圆钮已与行统一 0.96/150ms，无果冻 0.92
        assertEquals(0, countOf(text, "0.97f"))
        // 行不再用 200ms 的 PopupShrinkMs 档（代码引用为零；注释里的“偏离上游”
        // 说明有意保留，不计入）。
        assertEquals(0, countOf(text, "PrismMotion.PopupShrinkMs"))
    }

    @Test
    fun sliderThumb_transitionOnlyWhenNotDragging() {
        val text = mainSrc("theme/prism/PrismComponents.kt")
        // P11：拇指有动画值（Animatable）＋拖动标记；拖动中跟手（shownFrac 取
        // frac），非拖动才由弹簧追值；松手时 snapTo 同步，不跳回旧值。
        assertTrue(text.contains("val thumbAnim = remember { Animatable(frac) }"))
        assertTrue(text.contains("var dragging by remember { mutableStateOf(false) }"))
        assertTrue(text.contains("val shownFrac = if (dragging) frac else thumbAnim.value"))
        assertTrue(text.contains(".offset(x = (trackWidth - thumb) * shownFrac)"))
        assertTrue(text.contains("thumbAnim.snapTo(f)"))
        assertTrue(text.contains("thumbAnim.snapTo(latestFrac.value)"))
    }

    // ---- P2：InitActivity 加载循环 ----

    @Test
    fun loadingIndicator_linearEasing_allThree() {
        val text = mainSrc("InitActivity.kt")
        // P2：rotation／headAngle／tailAngle 三处 tween 均显式 LinearEasing。
        assertEquals(3, countOf(text, "easing = LinearEasing"))
        assertEquals(0, countOf(text, "tween(1200)"))
    }

    // ---- P3/P4：SettingsPage 对话框 ----

    @Test
    fun dialog_enterUses098_exitStateMachine() {
        val text = mainSrc("screen/SettingsPage.kt")
        // P3：进场缩放走 dialogGrowScale（G-RM 后由它组合进场×退出缩放；
        // 不减弱时仍是 dialogEnterScale 起步 0.98），旧式 0.92＋0.08 已删。
        assertTrue(text.contains("dialogGrowScale("))
        assertTrue(
            text.contains(
                "if (reducedMotion) 1f else dialogEnterScale(enterProgress) * dialogExitScale(exitProgress)",
            ),
        )
        assertEquals(0, countOf(text, "0.92f + 0.08f"))
        // P4：退出状态机——先播 150ms 退出（淡出＋微缩到 0.99）再回调关闭。
        assertTrue(text.contains("fun requestDismiss()"))
        assertTrue(text.contains("exit.animateTo("))
        assertTrue(text.contains("alpha = enter.value * exit.value"))
        assertTrue(text.contains("dialogExitScale(exitProgress)"))
        assertTrue(text.contains("onDismissRequest = { requestDismiss() }"))
    }

    // ---- P7：ScreenComponent 分组展开 ----

    @Test
    fun groupExpand_exitShorterThanEnter() {
        val text = mainSrc("screen/ScreenComponent.kt")
        val enterAt = text.indexOf("enter = if (reducedMotion)")
        val exitAt = text.indexOf("exit = if (reducedMotion)")
        assertTrue(enterAt >= 0)
        assertTrue(exitAt > enterAt)
        val enterBlock = text.substring(enterAt, exitAt)
        val exitBlock = text.substring(exitAt, minOf(exitAt + 1000, text.length))
        // 进场 300ms 淡入＋展开，退出 150ms 淡出＋收缩，退出比进场短小。
        // G-RM 后进出各分减弱／不减弱两支：减弱支只淡入淡出，不减弱支
        // 淡入淡出＋展开／收缩；两支时长不变，故每档各计 3 处。
        assertEquals(3, countOf(enterBlock, "durationMillis = 300"))
        assertEquals(3, countOf(exitBlock, "durationMillis = 150"))
        assertTrue(exitBlock.contains("shrinkVertically("))
        assertTrue(enterBlock.contains("expandVertically("))
    }

    // ---- P8/P10：SetupActivity ----

    @Test
    fun setupActivity_colorTween_buttonScaleNoBounce() {
        val text = mainSrc("SetupActivity.kt")
        // P8：图标颜色改 tween 180ms＋EaseOutCubic，不再用弹簧。
        assertTrue(text.contains("label = \"iconColor\""))
        assertTrue(
            text.contains("tween(\n            durationMillis = 180,"),
        )
        // P10：底部按钮状态缩放改无回弹弹簧；文件内不再有回弹弹簧。
        assertEquals(0, countOf(text, "Spring.DampingRatioMediumBouncy"))
        assertEquals(1, countOf(text, "Spring.DampingRatioNoBouncy"))
        // 两层缩放都保留：外层状态缩放与内层按钮按压缩放目的不同。
        assertTrue(text.contains(".scale(buttonScale)"))
    }

    // ---- P9：SchemaSettingsScreen 拖动缩放 ----

    @Test
    fun dragScale_noBounce() {
        val text = mainSrc("screen/SchemaSettingsScreen.kt")
        // P9：拖动缩放改无回弹弹簧，刚度 StiffnessMedium 不变；跟手位移不动。
        assertEquals(0, countOf(text, "Spring.DampingRatioMediumBouncy"))
        assertTrue(
            text.contains(
                "animationSpec = spring(\n                    dampingRatio = Spring.DampingRatioNoBouncy,",
            ),
        )
        assertTrue(text.contains("label = \"dragScale\""))
    }
}
