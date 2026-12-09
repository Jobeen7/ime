// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin.perf

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.jobeen.ime.ui.theme.GlassTintKind
import com.jobeen.ime.ui.theme.glassTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 性能面板玻璃／路径／maps 口径纯函数（PerfPanelSupport）：与仓库既有公式逐项对齐。 */
class PerfPanelSupportTest {

    @Test
    fun menuTintArgb_matchesGlassTintForDefaultCards() {
        // 深色：与仓库既有 glassTint(MENU, card, dark) 同值（Hct tone+7 @ 0.63）。
        val darkCard = 0xFF19191C.toInt()
        val expectedDark = glassTint(GlassTintKind.MENU, Color(darkCard), true).toArgb()
        assertEquals(expectedDark, menuTintArgb(darkCard, true))
        // 深色 tint 必须比卡色亮（tone+7），且 alpha 字节为 0.63*255 取整。
        assertEquals(0xA1, (menuTintArgb(darkCard, true) ushr 24) and 0xFF)
        assertTrue(menuTintArgb(darkCard, true) and 0x00FFFFFF > darkCard and 0x00FFFFFF)

        // 浅色：与仓库既有 glassTint(MENU, card, light) 同值（卡色 @ 0.55）。
        val lightCard = 0xFFF0EDEE.toInt()
        val expectedLight = glassTint(GlassTintKind.MENU, Color(lightCard), false).toArgb()
        assertEquals(expectedLight, menuTintArgb(lightCard, false))
        // 浅色 tint 就是卡色本身压 0.55：RGB 不动，alpha 字节 0.55*255 取整。
        assertEquals(0x8CF0EDEE.toInt(), menuTintArgb(lightCard, false))
    }

    @Test
    fun glassFallbackArgb_matchesHandComputedLerpComposite() {
        // 深色：页 #19191C、tint #2C2C30 @ 0xA1（设计图值）→ 预合成不透明 #222226。
        assertEquals(0xFF222226.toInt(), glassFallbackArgb(0xFF19191C.toInt(), 0xA12C2C30.toInt()))
        // 浅色：页 #FCF8F9、tint #F0EDEE @ 0x8C → 预合成不透明 #F7F3F4。
        assertEquals(0xFFF7F3F4.toInt(), glassFallbackArgb(0xFFFCF8F9.toInt(), 0x8CF0EDEE.toInt()))
        // 不透明 tint 原样通过；全透明 tint 返回页色。
        assertEquals(0xFF112233.toInt(), glassFallbackArgb(0xFF445566.toInt(), 0xFF112233.toInt()))
        assertEquals(0xFF445566.toInt(), glassFallbackArgb(0xFF445566.toInt(), 0x00112233))
    }

    @Test
    fun relativeReportPath_stripsFilesDir() {
        assertEquals(
            "files/Logs/performance/memory-20261209-121636-660-command.log",
            relativeReportPath(
                "/data/user/0/com.jobeen.ime",
                "/data/user/0/com.jobeen.ime/files/Logs/performance/memory-20261209-121636-660-command.log",
            ),
        )
        // 不在应用数据目录下的路径原样返回，不硬裁。
        assertEquals(
            "/elsewhere/report.log",
            relativeReportPath("/data/user/0/com.jobeen.ime", "/elsewhere/report.log"),
        )
    }

    @Test
    fun parseRimeMappedFiles_countsMappedRangesAndLeveldbDirs() {
        val maps = """
            7f0000000000-7f0000001000 r--p 00000000 08:01 111 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/build/wanxiang.table.bin
            7f0000001000-7f0000003000 r--p 00001000 08:01 111 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/build/wanxiang.table.bin
            7f0000003000-7f0000004000 r--p 00000000 08:01 222 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/wanxiang_lite.userdb/000123.ldb
            7f0000004000-7f0000005000 r--p 00000000 08:01 333 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/wanxiang_lite.userdb/000124.sst
            7f0000005000-7f0000006000 r--p 00000000 08:01 444 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/wanxiang_lite.userdb/000123.ldb (deleted)
            7f0000006000-7f0000007000 r--p 00000000 08:01 555 /system/lib64/libc.so
            7f0000007000-7f0000008000 r--p 00000000 08:01 666 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite/build/luna_pinyin.prism.bin
            7f0000008000-7f0000009000 r--p 00000000 08:01 777 /data/user/0/com.jobeen.ime/files/rime/wanxiang_lite2/build/other.bin
        """.trimIndent()
        val stats = parseRimeMappedFiles(
            maps,
            listOf("/data/user/0/com.jobeen.ime/files/rime/wanxiang_lite"),
        )
        // 4 个不同文件：table.bin（两段 0x1000＋0x2000）、123.ldb、124.sst、prism.bin；
        // 已删除映射不计、系统库不计、同名前缀目录（wanxiang_lite2）不计。
        assertEquals(4, stats.count)
        assertEquals(0x1000L + 0x2000L + 0x1000L + 0x1000L + 0x1000L, stats.bytes)
        assertEquals(listOf("wanxiang_lite.userdb"), stats.leveldbNames)
    }

    @Test
    fun parseRimeMappedFiles_emptyMaps() {
        val stats = parseRimeMappedFiles("", listOf("/data/user/0/com.jobeen.ime/files/rime"))
        assertEquals(0, stats.count)
        assertEquals(0L, stats.bytes)
        assertTrue(stats.leveldbNames.isEmpty())
    }

    @Test
    fun excludePanelViews_subtractsPanelSubtree() {
        // 旧 332 含面板自身约 100 个 TextView；排除后面板只剩键盘本体 232。
        assertEquals(232, excludePanelViews(332, 100))
        // 面板比总数大时不返回负数。
        assertEquals(0, excludePanelViews(50, 100))
        assertEquals(0, excludePanelViews(0, 0))
    }
}
