// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 方案选择框点框外空白区关闭（2026-12-10 施工单 18 第 3 项）：
 * 根因是 SettingsDialog 的内容根 Box(Modifier.fillMaxSize()) 铺满
 * 整个 Dialog 窗口，Compose 的 Dialog 点框外检测永远触发不了
 * （没有“框外”）。修法：外层 Box 可点按（无波纹）调
 * requestDismiss()，卡片用 pointerInput 消费卡内点按（不关闭）。
 * 改的是共用 SettingsDialog，全部 36 处调用点同行为；返回键本就
 * 走同一 requestDismiss()，点框外与返回键一致，不是一类新行为。
 * 主机无 Robolectric，守卫读源码是现有做法（见 DialogExitActionTest）。
 */
class SettingsDialogOutsideTapTest {

    private fun settingsDialogBody(): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, "app/src/main/java/com/jobeen/ime/ui/screen/SettingsPage.kt")
            if (candidate.isFile) {
                val text = candidate.readText()
                val start = text.indexOf("fun SettingsDialog(")
                val end = text.indexOf("fun SettingsConfirmDialog(", start)
                assertTrue(start >= 0 && end > start)
                return text.substring(start, end)
            }
            dir = current.parentFile
        }
        throw AssertionError("找不到 SettingsPage.kt")
    }

    @Test
    fun outerBox_clickableDismisses() {
        val body = settingsDialogBody()
        // 外层满屏 Box：fillMaxSize 后紧跟可点按（无波纹），点按调 requestDismiss。
        val fill = body.indexOf("fillMaxSize()")
        assertTrue(fill >= 0)
        val click = body.indexOf(".clickable(", fill)
        assertTrue(click > fill)
        assertTrue(body.indexOf("requestDismiss()", click) > click)
        assertTrue(body.contains("indication = null"))
    }

    @Test
    fun card_consumesTapsWithoutDismissing() {
        val body = settingsDialogBody()
        // 卡片（GlassSurface）在点按链上消费卡内点按，不冒泡到外层关闭。
        val card = body.indexOf("GlassSurface(")
        assertTrue(card >= 0)
        assertTrue(body.indexOf("detectTapGestures", card) > card)
    }

    @Test
    fun backPress_stillUsesSameDismissPath() {
        // 返回键仍走 Dialog 的 onDismissRequest → 同一 requestDismiss()。
        val body = settingsDialogBody()
        assertTrue(body.contains("onDismissRequest = { requestDismiss() }"))
    }
}
