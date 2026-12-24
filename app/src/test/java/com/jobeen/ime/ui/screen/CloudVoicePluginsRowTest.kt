// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import com.jobeen.ime.base.speech.cloud.PluginMeta
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 云端语音插件列表行：2026-12-08 域名隐藏——行显示模型只含名／版本／状态，
 * 不含域名。Compose 主机无渲染手段，钉的是列表行抽出的纯函数
 * [cloudPluginRowDisplay]；行内排版仍须真机验收。
 */
class CloudVoicePluginsRowTest {

    private fun doubaoMeta() = PluginMeta(
        id = "builtin.doubao",
        version = "1.4",
        hosts = listOf("openspeech.bytedance.com"),
        capabilities = listOf("voice"),
    )

    private fun nlsMeta() = PluginMeta(
        id = "builtin.nls",
        version = "1.0",
        hosts = listOf(
            "nls-meta.cn-shanghai.aliyuncs.com",
            "nls-gateway-cn-shanghai.aliyuncs.com",
        ),
        capabilities = listOf("voice"),
    )

    private fun tencentMeta() = PluginMeta(
        id = "builtin.tencent",
        version = "1.1",
        hosts = listOf("asr.cloud.tencent.com"),
        capabilities = listOf("voice"),
    )

    @Test
    fun rowHidesHostsKeepsVersionAndPreferred() {
        val row = cloudPluginRowDisplay(
            plugin = doubaoMeta(),
            displayName = "豆包",
            isPreferred = true,
            budgetDisabled = false,
            missingKeys = false,
        )
        assertEquals("豆包", row.name)
        assertEquals("1.4", row.version)
        assertTrue(row.isBuiltin)
        assertTrue(row.isPreferred)
        assertFalse(row.toString().contains("openspeech.bytedance.com"))
    }

    @Test
    fun rowHidesMultipleLongHosts() {
        val row = cloudPluginRowDisplay(
            plugin = nlsMeta(),
            displayName = "阿里云",
            isPreferred = false,
            budgetDisabled = false,
            missingKeys = false,
        )
        assertEquals("阿里云", row.name)
        assertEquals("1.0", row.version)
        assertTrue(row.isBuiltin)
        assertFalse(row.toString().contains("nls-meta.cn-shanghai.aliyuncs.com"))
        assertFalse(row.toString().contains("nls-gateway-cn-shanghai.aliyuncs.com"))
    }

    @Test
    fun rowKeepsMissingKeysState() {
        val row = cloudPluginRowDisplay(
            plugin = tencentMeta(),
            displayName = "腾讯",
            isPreferred = false,
            budgetDisabled = false,
            missingKeys = true,
        )
        assertEquals("腾讯", row.name)
        assertEquals("1.1", row.version)
        assertTrue(row.missingKeys)
        assertFalse(row.toString().contains("asr.cloud.tencent.com"))
    }

    // ---- 行间距守卫（2026-12-08 用户实拍：插件三行挤在一起）----
    // 标准单行＝PrismRow（PrismComponents.kt:158）：纵向 15.5dp（PrismTokens.kt:52）、
    // 最小高 54dp（PrismTokens.kt:49）、横向 24dp（PrismTokens.kt:64）；
    // 插件行之前 vertical 6.dp、无最小高，行高只有约 32dp。
    // 主机无 Robolectric，Compose 布局断言不到，守卫读源码是现有做法，
    // 见 CardHorizontalPaddingGuardTest。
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

    /** 从 from 行起找到第一个含 callStart 的行，再按括号配对取到调用结尾。 */
    private fun callSpanFrom(lines: List<String>, from: Int, callStart: String): List<String> {
        var start = from
        while (start < lines.size && !lines[start].contains(callStart)) start++
        require(start < lines.size) { "找不到 $callStart（从第 ${from + 1} 行起）" }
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

    @Test
    fun pluginRowUsesStandardRowMetrics() {
        val lines =
            linesOf("app/src/main/java/com/jobeen/ime/ui/screen/CloudVoicePluginsScreen.kt")
        val loopLine =
            lines.indexOfFirst { it.contains("for ((index, plugin) in plugins.withIndex())") }
        assertTrue("找不到插件列表循环", loopLine >= 0)
        val span = callSpanFrom(lines, loopLine, "Column(")
        assertTrue(
            "插件行纵向内边距必须用 PrismMetrics.listRowVerticalPadding（15.5dp，标准单行），不许写死 6.dp",
            span.any { it.contains("listRowVerticalPadding") },
        )
        assertTrue(
            "插件行必须有 heightIn(min = PrismMetrics.listRowMinHeight)（54dp，标准单行最小高）",
            span.any { it.contains("listRowMinHeight") },
        )
        assertTrue(
            "插件行不许再用 vertical = 6.dp（行高只有约 32dp，三行挤在一起）",
            span.none { it.contains("vertical = 6.dp") },
        )
        assertTrue(
            "插件行在 GroupCard 内，横向 24dp 由卡统一提供，行不许再自带 listRowHorizontalPadding",
            span.none { it.contains("listRowHorizontalPadding") },
        )
    }

    @Test
    fun pluginRowsHaveHairlineDividers() {
        val lines =
            linesOf("app/src/main/java/com/jobeen/ime/ui/screen/CloudVoicePluginsScreen.kt")
        val dividerLines = lines.indices.filter { lines[it].contains("GroupDivider()") }
        assertTrue("插件列表应有 GroupDivider 发丝线，实际 0 处", dividerLines.size >= 2)
        // 列表顶那条：由 plugins.isNotEmpty() 守卫，隔开「导入插件脚本」行。
        val topGuard = lines.indexOfFirst { it.contains("if (plugins.isNotEmpty())") }
        assertTrue("插件列表顶应有 if (plugins.isNotEmpty()) 守卫的 GroupDivider", topGuard >= 0)
        assertTrue(
            "if (plugins.isNotEmpty()) 之后两行内应是 GroupDivider()",
            lines.subList(topGuard, (topGuard + 3).coerceAtMost(lines.size))
                .any { it.contains("GroupDivider()") },
        )
        // 行间那条：循环内由 index > 0 守卫，末行后不画。
        val rowGuard = lines.indexOfFirst { it.contains("if (index > 0)") }
        assertTrue("插件行间应有 if (index > 0) 守卫的 GroupDivider", rowGuard >= 0)
        assertTrue(
            "if (index > 0) 之后两行内应是 GroupDivider()",
            lines.subList(rowGuard, (rowGuard + 3).coerceAtMost(lines.size))
                .any { it.contains("GroupDivider()") },
        )
    }
}
