// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime

import com.jobeen.ime.base.speech.cloud.NetworkShim
import com.jobeen.ime.base.speech.cloud.isPrivateIpv4
import com.jobeen.ime.base.update.AppUpdateManager
import com.jobeen.ime.base.util.mirrorAllowed
import com.jobeen.ime.data.ai.MemoryMatch
import com.jobeen.ime.data.ai.buildMemoryContext
import com.jobeen.ime.data.ai.memoryPreviewLines
import com.jobeen.ime.data.ai.truncateMemoryText
import com.jobeen.ime.data.database.JevContact
import com.jobeen.ime.data.database.JevHistory
import com.jobeen.ime.data.database.JevNote
import com.jobeen.ime.input.ClearedTextLedger
import com.jobeen.ime.input.TypedUndoLedger
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** .52 三份审查报告修复的回归测试（.53 批）。 */
class Review53FixesTest {

    @Test
    fun typedUndoContextBinding() {
        assertTrue(TypedUndoLedger.decideContextMatch("abc", "abc"))
        assertFalse(TypedUndoLedger.decideContextMatch("xabc", "abc"))
        assertFalse(TypedUndoLedger.decideContextMatch(null, "abc"))
    }

    @Test
    fun ssrfSpecialRanges() {
        assertTrue(isPrivateIpv4(100, 64, 0, 1))
        assertTrue(isPrivateIpv4(100, 127, 255, 255))
        assertFalse(isPrivateIpv4(100, 128, 0, 1))
        assertTrue(isPrivateIpv4(192, 0, 2, 1))
        assertTrue(isPrivateIpv4(198, 51, 100, 1))
        assertTrue(isPrivateIpv4(203, 0, 113, 1))
        assertTrue(isPrivateIpv4(198, 18, 0, 1))
        assertTrue(isPrivateIpv4(224, 0, 0, 1))
        assertTrue(isPrivateIpv4(255, 255, 255, 255))
        assertFalse(isPrivateIpv4(8, 8, 8, 8))
        assertFalse(isPrivateIpv4(1, 1, 1, 1))
    }

    @Test
    fun base64Precheck() {
        assertTrue(NetworkShim.base64DecodedWithinLimit("aGVsbG8=", 1024))
        assertFalse(NetworkShim.base64DecodedWithinLimit("A".repeat(2000), 1024))
        // 带换行不误拒限内输入
        assertTrue(NetworkShim.base64DecodedWithinLimit("aGVs\nbG8=", 1024))
    }

    @Test
    fun appUpdateDigestRequired() {
        assertFalse(AppUpdateManager.isValidSha256(""))
        assertFalse(AppUpdateManager.isValidSha256("abc"))
        assertTrue(AppUpdateManager.isValidSha256("a".repeat(64)))
        assertTrue(AppUpdateManager.isValidSha256("0123456789abcdef".repeat(4)))
        assertFalse(AppUpdateManager.isValidSha256("g".repeat(64)))
    }

    @Test
    fun mirrorRequiresDigest() {
        assertFalse(mirrorAllowed(""))
        assertFalse(mirrorAllowed("abc"))
        assertTrue(mirrorAllowed("a".repeat(64)))
    }

    @Test
    fun memoryTruncationAndPreview() {
        assertEquals("abc", truncateMemoryText("abc", 10))
        assertEquals(11, truncateMemoryText("a".repeat(100), 10).length)
        val match = MemoryMatch(
            notes = listOf(
                JevNote(
                    id = "1", title = "喜好", content = "x".repeat(2000),
                    tags = "", createdAt = 0, updatedAt = 0,
                ),
            ),
            contacts = listOf(
                JevContact(
                    id = "2", name = "小明", aliases = "", relationship = "朋友",
                    note = "y".repeat(2000), createdAt = 0, updatedAt = 0,
                ),
            ),
            history = listOf(
                JevHistory(id = 1, speaker = "小明", text = "z".repeat(2000), createdAt = 0),
            ),
        )
        val context = buildMemoryContext(match)
        assertFalse(context.contains("x".repeat(600)))
        assertFalse(context.contains("y".repeat(600)))
        assertFalse(context.contains("z".repeat(600)))
        val preview = memoryPreviewLines(match)
        assertEquals(3, preview.size)
        assertTrue(preview.any { it.contains("小明") })
        assertTrue(preview.any { it.contains("喜好") })
    }

    @Test
    fun clearedLedgerBoundary() {
        ClearedTextLedger.clearAll()
        ClearedTextLedger.record("a".repeat(ClearedTextLedger.MAX_RECORDABLE_CHARS), "pre")
        assertEquals(1, ClearedTextLedger.size())
        ClearedTextLedger.record("a".repeat(ClearedTextLedger.MAX_RECORDABLE_CHARS + 1), "pre")
        assertEquals(1, ClearedTextLedger.size())
        ClearedTextLedger.clearAll()
    }

    /**
     * 明文门控回归（.52 审查 P2-1）：主源码 http:// 字面量只许
     * 出现在已审计的门控文件，新增明文路径须先过评审并登记。
     */
    @Test
    fun cleartextLiteralAllowlist() {
        val allowed = setOf(
            "WebDavSync.kt",
            "OpenUrlPolicy.kt",
            "ClipboardSmartExtractor.kt",
            "PrefsXml.kt",
            // AI 接口接入地址展示：局域网 MCP 端点（默认关、Bearer
            // Key 鉴权、只应答局域网来源），明文是局域网接入形态本身。
            "McpSettingsScreen.kt",
        )
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        var root: File? = null
        repeat(6) {
            val current = dir ?: return@repeat
            if (File(current, "app/src/main/java").isDirectory) root = current
            dir = current.parentFile
        }
        val mainRoot = File(root ?: error("找不到仓库根"), "app/src/main/java")
        val offenders = mutableListOf<String>()
        mainRoot.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .forEach { file ->
                if (file.name in allowed) return@forEach
                if (file.readText().contains("\"http://")) {
                    offenders += file.path
                }
            }
        assertTrue(
            "新增 http:// 字面量须登记门控评审：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
