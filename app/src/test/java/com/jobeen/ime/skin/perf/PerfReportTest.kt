package com.jobeen.ime.skin.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 键盘性能报告纯函数（PerfReport）：分区、差值格式、发送文本与显示一致。 */
class PerfReportTest {

private fun snapshot(
openedAtMs: Long = 1_000_000L,
totalPssKb: Long = 204_800L,
availMemKb: Long = 3_145_728L,
cpuPercent: Double? = 12.5,
viewCount: Int = 120,
graphicsKb: Long? = 51_200L,
nativeHeapKb: Long? = 30_720L,
javaHeapKb: Long? = 12_800L,
stackKb: Long? = 1024L,
codeKb: Long? = 20_480L,
otherKb: Long? = 10_240L,
mallocAllocatedKb: Long = 40_960L,
rimeMappedCount: Int = 2,
rimeMappedBytes: Long = 5L * 1024 * 1024,
leveldbNames: List<String> = listOf("wanxiang.userdb", "luna_pinyin.userdb"),
uptimeMs: Long = 2L * 3600 * 1000 + 15L * 60 * 1000,
reportPath: String = "/files/Logs/performance/memory-20261106-003000-123-command.log",
) = PerfSnapshot(
openedAtMs = openedAtMs,
totalPssKb = totalPssKb,
availMemKb = availMemKb,
cpuPercent = cpuPercent,
viewCount = viewCount,
graphicsKb = graphicsKb,
nativeHeapKb = nativeHeapKb,
javaHeapKb = javaHeapKb,
stackKb = stackKb,
codeKb = codeKb,
otherKb = otherKb,
mallocAllocatedKb = mallocAllocatedKb,
rimeMappedCount = rimeMappedCount,
rimeMappedBytes = rimeMappedBytes,
leveldbNames = leveldbNames,
uptimeMs = uptimeMs,
reportPath = reportPath,
)

private val timingRows = listOf(
"冷启动" to "1 次，均值 300.0 ms，最大 300 ms",
"内存" to "2 次，均值 100.0 KB，最大 120 KB",
)

@Test
fun sections_orderAndTitles() {
val sections = buildPerfSections(snapshot(), null, timingRows)
assertEquals(
listOf("耗时", "总览", "按归属（估算）", "按内存类型", "malloc", "进程", "存储位置"),
sections.map { it.title},
)
// 耗时分区在内存分区之前，只加不减。
assertEquals(
listOf("冷启动", "内存"),
sections[0].rows.map { it.label},
)
}

@Test
fun sections_emptyTimingShowsPlaceholder() {
val sections = buildPerfSections(snapshot(), null, emptyList())
assertEquals(listOf("暂无数据"), sections[0].rows.map { it.label})
}

@Test
fun sections_notesAttachedToFiveSections() {
val sections = buildPerfSections(snapshot(), null, timingRows)
val byTitle = sections.associateBy { it.title}
assertNull(byTitle.getValue("耗时").note)
assertEquals(PerfReportLabels.DEFAULT.noteOverview, byTitle.getValue("总览").note)
assertEquals(PerfReportLabels.DEFAULT.noteAttribution, byTitle.getValue("按归属（估算）").note)
assertEquals(PerfReportLabels.DEFAULT.noteMemtype, byTitle.getValue("按内存类型").note)
assertEquals(PerfReportLabels.DEFAULT.noteMalloc, byTitle.getValue("malloc").note)
assertEquals(PerfReportLabels.DEFAULT.noteProcess, byTitle.getValue("进程").note)
assertNull(byTitle.getValue("存储位置").note)
}

@Test
fun deltaFormat_plusAndMinusMb() {
val prev = snapshot(openedAtMs = 990_000L, totalPssKb = 200_704L, availMemKb = 3_150_000L)
val cur = snapshot(openedAtMs = 1_000_000L, totalPssKb = 204_800L, availMemKb = 3_145_728L)
val sections = buildPerfSections(cur, prev, timingRows)
val overview = sections[1].rows.associateBy { it.label}
assertEquals("200.0 MB", overview.getValue("总内存").value)
assertEquals("+4.0 MB", overview.getValue("总内存").delta)
// 系统可用内存行不带差值（系统级波动是噪声）；CPU 行也不带差值（采样值波动）。
assertNull(overview.getValue("系统可用内存").delta)
assertNull(overview.getValue("CPU").delta)
// 距上次采集 = 两次打开的时间差（10 秒）。
assertEquals("10.0 秒", overview.getValue("距上次采集").value)
}

@Test
fun deltaFormat_exactZeroIsPlusMinusZero() {
assertEquals("±0", formatDeltaMb(0L))
assertEquals("+1.0 MB", formatDeltaMb(1024L))
assertEquals("-1.0 MB", formatDeltaMb(-1024L))
// 四舍五入到 0.0 的非零差值保留符号与单位，与精确为零区分。
assertEquals("+0.0 MB", formatDeltaMb(30L))
assertEquals("-0.0 MB", formatDeltaMb(-30L))
assertEquals("±0", formatDeltaCount(0))
assertEquals("+3", formatDeltaCount(3))
assertEquals("-2", formatDeltaCount(-2))
}

@Test
fun firstSample_hasNoDeltas() {
val sections = buildPerfSections(snapshot(), null, timingRows)
assertTrue(sections.flatMap { it.rows}.none { it.delta!= null})
assertEquals("首次打开", sections[1].rows.first { it.label == "距上次采集"}.value)
val report = formatPerfReport(sections, firstSample = true)
assertTrue(report.contains("首次采集（无差值）"))
assertFalse(report.contains("（+"))
assertFalse(report.contains("（-"))
}

@Test
fun attribution_remainderCanBeNegative() {
// 其余 = 总内存 − 图形，可为负，照实显示（皮肤缓存行已删，不再参与减项）。
val small = snapshot(totalPssKb = 10_240L, graphicsKb = 51_200L)
val sections = buildPerfSections(small, null, timingRows)
val attribution = sections[2].rows.associateBy { it.label}
assertEquals("-40.0 MB", attribution.getValue("其余").value)
// 键盘界面行值只留 MB；视图数量降为子行，不再塞进主行值里。
assertEquals("50.0 MB", attribution.getValue("键盘界面").value)
val viewRow = attribution.getValue("视图数量")
assertTrue(viewRow.isSubRow)
assertEquals("120", viewRow.value)
assertFalse(attribution.keys.any { it.contains("皮肤图片缓存") })
}

@Test
fun memoryTypes_hasJavaHeapRowAndOtherHasNoDelta() {
val prev = snapshot(openedAtMs = 990_000L, otherKb = 9_216L)
val cur = snapshot(openedAtMs = 1_000_000L)
val sections = buildPerfSections(cur, prev, timingRows)
val labels = sections[3].rows.map { it.label}
assertEquals(listOf("malloc 堆", "图形", "Java 堆", "栈", "代码与映射文件", "其他"), labels)
assertFalse(labels.any { it.contains("ImageIO", ignoreCase = true)})
val byLabel = sections[3].rows.associateBy { it.label}
assertEquals("12.5 MB", byLabel.getValue("Java 堆").value)
// 其他行不带差值（残差波动是噪声）。
assertNull(byLabel.getValue("其他").delta)
}

@Test
fun malloc_onlyAllocatedRow() {
val sections = buildPerfSections(snapshot(), null, timingRows)
assertEquals(1, sections[4].rows.size)
val row = sections[4].rows[0]
assertEquals("已分配", row.label)
assertTrue(row.value.contains("40.0 MB"))
}

@Test
fun processSection_rimeMappedAndLeveldbSubRows() {
val sections = buildPerfSections(snapshot(), null, timingRows)
val process = sections[5].rows
val byLabel = process.associateBy { it.label}
val rime = byLabel.getValue("RIME 打开的数据文件")
assertTrue(rime.value.contains("2 个"))
assertTrue(rime.value.contains("5.0 MB"))
assertFalse(rime.value.contains("目录统计口径"))
// LevelDB 主行只留个数，各库名单列为子行。
assertEquals("2 个", byLabel.getValue("打开的 LevelDB").value)
val subRows = process.filter { it.isSubRow}
assertEquals(listOf("wanxiang.userdb", "luna_pinyin.userdb"), subRows.map { it.label})
assertTrue(subRows.all { it.value.isEmpty() })
assertEquals("2小时15分", byLabel.getValue("运行时长").value)
}

@Test
fun reportText_matchesDisplayedRows() {
val prev = snapshot(openedAtMs = 990_000L, totalPssKb = 200_704L)
val cur = snapshot(openedAtMs = 1_000_000L)
val sections = buildPerfSections(cur, prev, timingRows)
val summary = formatSummaryLine(cur.totalPssKb, cur.cpuPercent)
val report = formatPerfReport(sections, firstSample = false, summaryLine = summary)
assertTrue(report.startsWith("MEM: 200.0 MB | CPU: 12.5%\n键盘性能\n"))
for (section in sections) {
assertTrue(report.contains(""))
for (row in section.rows) {
val expected = when {
row.value.isEmpty() -> row.label
row.delta!= null -> "${row.label} ${row.value}（${row.delta}）"
else -> "${row.label} ${row.value}"
}
assertTrue("报告缺行：$expected", report.contains(expected))
}
}
// 五段说明文字跟进分享文本（与面板同一份分区列表）。
for (section in sections) {
section.note?.let { assertTrue("报告缺说明：$it", report.contains(it)) }
}
// 存储位置末行是报告落盘路径。
assertTrue(report.contains("/files/Logs/performance/memory-20261106-003000-123-command.log"))
}

@Test
fun storageRow_isVertical() {
val sections = buildPerfSections(snapshot(), null, timingRows)
val storage = sections[6]
assertEquals(1, storage.rows.size)
assertTrue(storage.rows[0].isVertical)
// 只有存储位置的路径行是上下排布，其余行全是横排。
assertTrue(
sections.flatMap { it.rows }
.filter { it.label != "报告文件" }
.none { it.isVertical },
)
}

@Test
fun reportText_withoutSummaryLineStartsWithTitle() {
val sections = buildPerfSections(snapshot(), null, timingRows)
val report = formatPerfReport(sections, firstSample = false)
assertTrue(report.startsWith("键盘性能\n"))
}

@Test
fun formatSummaryLine_cases() {
assertEquals("MEM: 200.0 MB | CPU: 12.5%", formatSummaryLine(204_800L, 12.5))
assertEquals("MEM: 200.0 MB | CPU: —", formatSummaryLine(204_800L, null))
}

@Test
fun formatDuration_cases() {
assertEquals("0秒", formatDuration(500L))
assertEquals("45分32秒", formatDuration((45L * 60 + 32) * 1000))
assertEquals("2小时15分", formatDuration((2L * 3600 + 15 * 60) * 1000))
}
}
