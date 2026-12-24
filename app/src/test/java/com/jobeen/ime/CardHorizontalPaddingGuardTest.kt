// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 卡片横向内边距守卫（2026-12-08 用户实拍：命令面板润色结果贴到卡片左边缘；
 * 2026-12-24 全改后口径更新）：GroupCard 统一给卡内横向 24dp
 * （listRowHorizontalPadding），卡内各段不再自带，重复自带会叠成 48dp。
 * 本测试读源码断言：GroupCard 提供该内边距，且下列位置的 Text／文本框
 * 调用里不再出现 listRowHorizontalPadding。
 * （主机无 Robolectric，Compose 布局断言不到，守卫读源码是现有做法，
 * 见 PinYinT9SchemaGuardTest。）
 */
class CardHorizontalPaddingGuardTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir"))
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    private fun linesOf(relative: String): List<String> =
        sourceFile(relative).readLines()

    /**
     * 从 anchor 行起，向前找到最近的 callStart（如 "Text("），再向后按
     * 括号配对找到调用结尾，返回该调用区间。调用里嵌套的 stringResource／
     * Modifier.padding 括号一并计入，不会提前截断。
     */
    private fun callSpan(lines: List<String>, anchorLine: Int, callStart: String): List<String> {
        var start = anchorLine
        while (start >= 0 && !lines[start].contains(callStart)) start--
        require(start >= 0) { "找不到 $callStart（anchor 行 ${anchorLine + 1}）" }
        var depth = 0
        var end = start
        var started = false
        while (end < lines.size) {
            for (ch in lines[end]) {
                if (ch == '(') {
                    depth++
                    started = true
                }
                if (ch == ')') depth--
            }
            if (started && depth <= 0) break
            end++
        }
        return lines.subList(start, end + 1)
    }

    private fun assertCallHasPadding(
        lines: List<String>,
        anchor: String,
        callStart: String,
        what: String,
    ) {
        // 同一文案可出现多次（如剪贴板提示横幅有 3 处）：每处调用都必须带内边距，
        // 只查第一处会漏掉其余几处。
        val anchorLines = lines.indices.filter { lines[it].contains(anchor) }
        assertTrue("找不到 $what（anchor：$anchor）", anchorLines.isNotEmpty())
        for (anchorLine in anchorLines) {
            val span = callSpan(lines, anchorLine, callStart)
            assertTrue(
                "$what（第 ${anchorLine + 1} 行）不许再自带 listRowHorizontalPadding，GroupCard 已统一给 24dp，重复会叠成 48dp",
                span.none { it.contains("listRowHorizontalPadding") },
            )
        }
    }

    @Test
    fun aiResultBlock_hasHorizontalPadding() {
        val lines = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/AiSettingsScreen.kt")
        assertCallHasPadding(lines, "text = runName,", "Text(", "命令面板结果标题")
        assertCallHasPadding(lines, "text = runErrorText,", "Text(", "命令面板错误结果")
        assertCallHasPadding(lines, "text = runResult,", "Text(", "命令面板运行结果")
        assertCallHasPadding(lines, "R.string.ai_copy_result", "PrismTextButton(", "复制结果按钮")
        assertCallHasPadding(
            lines,
            "stringResource(R.string.ai_running)",
            "Text(",
            "命令面板运行中提示",
        )
    }

    @Test
    fun aiProviderEditor_hasHorizontalPadding() {
        val lines = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/AiSettingsScreen.kt")
        assertCallHasPadding(
            lines,
            "R.string.ai_base_url_scheme_error",
            "Text(",
            "服务商地址错误文案",
        )
        assertCallHasPadding(
            lines,
            "R.string.ai_provider_token_info",
            "Text(",
            "服务商 Token 说明文案",
        )
        // 编辑器 14 个文本框（服务商 7＋笔记 3＋联系人 4）：每个调用都必须带内边距。
        val fieldStarts = lines.indices.filter { lines[it].contains("PrismTextField(") }
        assertTrue("编辑器文本框应为 14 个，实际 ${fieldStarts.size} 个", fieldStarts.size == 14)
        for (start in fieldStarts) {
            val span = callSpan(lines, start, "PrismTextField(")
            assertTrue(
                "编辑器文本框不许再自带 listRowHorizontalPadding，GroupCard 已统一给 24dp",
                span.none { it.contains("listRowHorizontalPadding") },
            )
        }
        // 编辑器按钮行在 GroupCard 内，卡已给横向 24dp，满宽 Row 不贴边。
        val component = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/ScreenComponent.kt")
        assertTrue(
            "GroupCard 必须统一提供横向 listRowHorizontalPadding（24dp）",
            component.any { it.contains(".padding(horizontal = PrismMetrics.listRowHorizontalPadding)") },
        )
    }

    @Test
    fun clipboardBanners_haveHorizontalPadding() {
        val lines = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/ClipboardScreen.kt")
        assertCallHasPadding(
            lines,
            "R.string.clipboard_banner_requires_listener",
            "Text(",
            "剪贴板前置提示横幅",
        )
        assertCallHasPadding(
            lines,
            "R.string.clipboard_auto_extract_code_requires_banner",
            "Text(",
            "剪贴板自动提取前置提示",
        )
        assertCallHasPadding(
            lines,
            "R.string.clipboard_sms_code_denied",
            "Text(",
            "剪贴板短信权限拒绝提示",
        )
        assertCallHasPadding(
            lines,
            "R.string.clipboard_entry_not_found",
            "Text(",
            "剪贴板深链目标缺失提示",
        )
    }

    @Test
    fun otherHintTexts_haveHorizontalPadding() {
        val appearance = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/AppearanceScreen.kt")
        assertCallHasPadding(
            appearance,
            "R.string.font_import_failed",
            "Text(",
            "外观字体导入失败提示",
        )
        val voice = linesOf("app/src/main/java/com/jobeen/ime/ui/screen/VoiceSettingsScreen.kt")
        assertCallHasPadding(
            voice,
            "R.string.voice_model_download_failed",
            "Text(",
            "语音模型下载失败提示",
        )
        assertCallHasPadding(
            voice,
            "R.string.update_check_failed",
            "Text(",
            "语音更新检查失败提示",
        )
        assertCallHasPadding(
            voice,
            "R.string.voice_model_update_unverified",
            "Text(",
            "语音模型更新未验证提示",
        )
        val candidate =
            linesOf("app/src/main/java/com/jobeen/ime/ui/screen/CandidateSettingsScreen.kt")
        assertCallHasPadding(
            candidate,
            "R.string.candidate_inline_suggestion_note",
            "Text(",
            "候选内联建议说明",
        )
        val keyboard =
            linesOf("app/src/main/java/com/jobeen/ime/ui/screen/KeyboardSettingsScreen.kt")
        assertCallHasPadding(
            keyboard,
            "R.string.key_custom_sound_error",
            "Text(",
            "键盘自定义音效错误提示",
        )
    }
}
