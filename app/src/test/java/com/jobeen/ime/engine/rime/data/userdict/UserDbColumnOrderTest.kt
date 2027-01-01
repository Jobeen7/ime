// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.engine.rime.data.userdict

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * decideUserDbColumnOrder 全量采样（E-L3）：.userdb.txt 的列序判定
 * 必须全文件特征行投票、多数为准。旧实现 200 票即停采，文件前部
 * 特征行不足或前后列序不一致时，整文件按错误列序转置导入。
 * 平票或无特征行时默认 Rime 原生「码在前」，与之前行为一致。
 */
class UserDbColumnOrderTest {

    private fun codeFirstRow(i: Int) = "shi\t是\t$i\n"
    private fun phraseFirstRow(i: Int) = "是\tshi\t$i\n"

    @Test
    fun majorityCodeFirstWins() {
        val text = buildString {
            repeat(3) { append(codeFirstRow(it)) }
            repeat(2) { append(phraseFirstRow(it)) }
        }
        assertTrue(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun majorityPhraseFirstWins() {
        val text = buildString {
            repeat(2) { append(codeFirstRow(it)) }
            repeat(3) { append(phraseFirstRow(it)) }
        }
        assertFalse(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun lateMajorityBeatsEarlyMinority() {
        // 回归：旧实现 200 票即停采，前 200 行词在前会直接判错。
        val text = buildString {
            repeat(200) { append(phraseFirstRow(it)) }
            repeat(300) { append(codeFirstRow(it)) }
        }
        assertTrue(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun tieDefaultsToCodeFirst() {
        val text = buildString {
            repeat(5) { append(codeFirstRow(it)) }
            repeat(5) { append(phraseFirstRow(it)) }
        }
        assertTrue(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun noFeatureRowsDefaultsToCodeFirst() {
        val text = "# comment\n\nabc\n123\t456\n"
        assertTrue(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun tonedCodesCountAsCodeFirst() {
        // 电脑端编码可能带声调（"chén yào"），投票前先去声调
        val text = "chén yào\t陈\t5\nchén\t陈\t3\n"
        assertTrue(WebDavSync.decideUserDbColumnOrder(text))
    }

    @Test
    fun headerAndBlankLinesDoNotVote() {
        val text = "# userdb\n\n" + codeFirstRow(0) + phraseFirstRow(0) + phraseFirstRow(1)
        assertFalse(WebDavSync.decideUserDbColumnOrder(text))
    }

    // ---- 转置：快照权重必须变成整数，否则合并校验整行跳过 ----

    private fun transposed(text: String): String {
        val input = File.createTempFile("userdb-in", ".txt")
        val output = File.createTempFile("userdb-out", ".txt")
        try {
            input.writeText(text, Charsets.UTF_8)
            WebDavSync.convertUserDbSnapshotFile(input, output)
            return output.readText(Charsets.UTF_8)
        } finally {
            input.delete()
            output.delete()
        }
    }

    @Test
    fun snapshotWeightsConvertToCounts() {
        // 诊断 jime-diag-20261118-162554 的原样：c= 次数作整数权重。
        // 流式版不产旧整段版末尾的空行（导入侧空行本就跳过）。
        val text = "shi\t是\tc=723 d=6.14592 t=79121\n" +
            "chen\t陈\tc=14 d=0.00138093 t=79121\n" +
            "hao\t好\tc=1 d=1.67191e-47 t=79121\n"
        assertEquals(
            "是\tshi\t723\n陈\tchen\t14\n好\thao\t1\n",
            transposed(text),
        )
    }

    @Test
    fun integerWeightsAreKept() {
        assertEquals("是\tshi\t5\n", transposed("shi\t是\t5\n"))
    }

    @Test
    fun unparseableWeightIsDroppedNotCopied() {
        // 既无 c= 又不是整数：去掉权重列，不让整行被 BAD_WEIGHT 跳过。
        assertEquals("是\tshi\n", transposed("shi\t是\txyz\n"))
    }

    @Test
    fun phraseFirstFileIsNotTransposed() {
        assertEquals("是\tshi\t5\n", transposed("是\tshi\t5\n"))
    }

    @Test
    fun mixedFileTransposesPerLine() {
        // 复现诊断 jime-diag-20261118-190538：远端 wanxiang_lite.userdict.txt
        // 混合了码在前行（快照格式）与词在前行（userdict 格式）。旧实现整文件
        // 一票定列序（这里码在前 6 票 > 词在前 4 票），词在前的行被错转置成
        // 码在前，校验按 BAD_CODE 整批跳过 → 停 PUT 守卫中止上传。
        // 每行按自己的列序解析：码在前行转置，词在前行原样保留。
        val text = "ya\t吖\tc=723 d=6.14592 t=79121\n" +
            "shi\t是\t5\n" +
            "a\t啊\t2\n" +
            "chen\t陈\t3\n" +
            "hao\t好\t1\n" +
            "chén yào\t陈\t5\n" +
            "吖\tya\n" +
            "啊\ta\n" +
            "锕\ta\n" +
            "阿\ta\n"
        assertEquals(
            "吖\tya\t723\n是\tshi\t5\n啊\ta\t2\n陈\tchen\t3\n好\thao\t1\n" +
                "陈\tchén yào\t5\n吖\tya\n啊\ta\n锕\ta\n阿\ta\n",
            transposed(text),
        )
    }

    // ---- 快照内容判定：只有实打实的码在前多数才算 ----

    @Test
    fun snapshotContentNeedsPositiveCodeFirstMajority() {
        val snapshot = "shi\t是\t1\nchen\t陈\t2\nhao\t好\t3\n是\tshi\t1\n"
        assertTrue(WebDavSync.isSnapshotContent(snapshot))
        val phraseFirst = "是\tshi\t1\n陈\tchen\t2\n好\thao\t3\nshi\t是\t1\n"
        assertFalse(WebDavSync.isSnapshotContent(phraseFirst))
    }

    @Test
    fun manifestHasNoLargeHeap() {
        // WebDAV 快照转置已流式化（峰值单行量级），largeHeap
        // 删除后不许加回——加回说明又有整段入内存的路径混进来。
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("AndroidManifest.xml not found (tried $candidates)")
        assertFalse(manifest.readText().contains("largeHeap"))
    }

    @Test
    fun snapshotContentTieOrNoFeatureRowsIsFalse() {
        // 平票与无特征行不算：不能把无法判定的词在前文件误转置。
        val tie = "shi\t是\t1\n是\tshi\t1\n"
        assertFalse(WebDavSync.isSnapshotContent(tie))
        assertFalse(WebDavSync.isSnapshotContent("# comment\n\nabc\n123\t456\n"))
    }

    @Test
    fun phraseFirstSnapshotWeightsNormalizeWithoutSwap() {
        // 2027-01-01 诊断：en.userdict.txt 词在前带快照权重，
        // 不走转置时权重不归一化，80/83 行全被 BAD_WEIGHT 跳过。
        assertEquals(
            "GitHub\tGitHub\t5",
            WebDavSync.convertSnapshotWeightLine("GitHub\tGitHub\tc=5 d=4.25 t=130"),
        )
        assertEquals(
            "New York\tnewyork\t2",
            WebDavSync.convertSnapshotWeightLine("New York\tnewyork\tc=2 d=1 t=130"),
        )
        assertEquals(
            "AI\tAI\t3",
            WebDavSync.convertSnapshotWeightLine("AI\tAI\t3"),
        )
    }
}
