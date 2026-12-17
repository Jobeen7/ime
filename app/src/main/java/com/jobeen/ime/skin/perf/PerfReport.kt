// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.skin.perf

import android.content.Context
import com.jobeen.ime.R

/**
* 键盘性能报告：一次面板打开的采样快照 → 分区行 → 发送上屏用的纯文本报告。
*
* 口径（诚实项，勿“补”数字）：
* - 「其余」= 总内存 − 键盘界面图形（估算），照实显示。
* - 「按内存类型」不用 ImageIO：那是 iOS 专属，Android 没有，
* 该行直接不列，不硬凑；Java 堆单列（summary.java-heap）。
* - 「其余」与各内存行差值以前次快照为基准；上次快照只放进程
* 内内存（PerformancePanelView 伴生对象），跨进程不保留。
* - CPU 是 /proc/self/stat 采样值（两次采样间的 utime+stime
* 增量／墙钟增量；首次采样用进程启动至今的累计平均）。
* - RIME 行是 fd/maps 口径（/proc/self/maps 里 RIME 数据目录
* 下的映射文件数与区间合计），不是目录统计；LevelDB 各库单列
* 为子行；视图数只数键盘本体、不含面板自身。
* - 差值取舍：系统可用内存、CPU、「其他」三行不带差值（系统级
* 波动／采样值波动／残差波动是噪声）；精确为零写 (±0)，四舍
* 五入到零保留 (+0.0)/(-0.0)。
*
* 文案来源（WO36 抽串，与 PerfPanelLabels 同款做法）：
* 用户可见的分区标题／行标签／值模板一律走 [PerfReportLabels]——
* 运行时由调用方从 strings.xml（`perf_report_*`）解析后注入，
* 纯函数缺省值 [PerfReportLabels.DEFAULT] 与资源同值，供无 Context
* 的纯函数与单测使用；两处同值由 Wo36SkinPerfReportTest 逐项比对
* strings.xml 源码钉住，改串时两边必须一起改。本文件除
* [PerfReportLabels.resolve] 外仍是纯 Kotlin，不碰 Android 框架。
*/
data class PerfRow(val label: String, val value: String, val delta: String? = null, val isSubRow: Boolean = false, val isVertical: Boolean = false)

data class PerfSection(val title: String, val rows: List<PerfRow>, val note: String? = null)

/**
 * 性能报告文案（WO36）：全部用户可见串的唯一来源。
 *
 * - [DEFAULT]：与 strings.xml `perf_report_*` 同值的 canonical 文案，
 *   纯函数缺省值与单测期望的唯一来源；单测不再硬编码中文，改串不改测试。
 * - [resolve]：运行时从资源解析（面板显示与发送文本共用同一份）。
 */
data class PerfReportLabels(
    val sectionTiming: String,
    val sectionOverview: String,
    val sectionAttribution: String,
    val sectionMemtype: String,
    val sectionMalloc: String,
    val sectionProcess: String,
    val sectionStorage: String,
    val rowNoData: String,
    val rowTotalMemory: String,
    val rowAvailMemory: String,
    val rowCpu: String,
    val rowSinceLast: String,
    val rowKeyboardUi: String,
    val rowViewCount: String,
    val rowOther: String,
    val rowMallocHeap: String,
    val rowGraphics: String,
    val rowJavaHeap: String,
    val rowStack: String,
    val rowCode: String,
    val rowOtherMem: String,
    val rowMallocAllocated: String,
    val rowRimeFiles: String,
    val rowLeveldb: String,
    val rowUptime: String,
    val rowReportFile: String,
    val noDataValue: String,
    val cpuSampled: String,
    val firstCollection: String,
    val keyboardUiValue: String,
    val mallocAllocatedValue: String,
    val rimeFilesValue: String,
    val leveldbEmpty: String,
    val leveldbValue: String,
    val durationHoursMinutes: String,
    val durationMinutesSeconds: String,
    val durationSeconds: String,
    val seconds: String,
    val reportTitle: String,
    val firstSampleNote: String,
    val noteOverview: String,
    val noteAttribution: String,
    val noteMemtype: String,
    val noteMalloc: String,
    val noteProcess: String,
    val reportSummaryFormat: String,
) {
    companion object {
        /** 与 strings.xml `perf_report_*` 同值的 canonical 文案。 */
        val DEFAULT = PerfReportLabels(
            sectionTiming = "耗时",
            sectionOverview = "总览",
            sectionAttribution = "按归属（估算）",
            sectionMemtype = "按内存类型",
            sectionMalloc = "malloc",
            sectionProcess = "进程",
            sectionStorage = "存储位置",
            rowNoData = "暂无数据",
            rowTotalMemory = "总内存",
            rowAvailMemory = "系统可用内存",
            rowCpu = "CPU",
            rowSinceLast = "距上次采集",
            rowKeyboardUi = "键盘界面",
            rowViewCount = "视图数量",
            rowOther = "其余",
            rowMallocHeap = "malloc 堆",
            rowGraphics = "图形",
            rowJavaHeap = "Java 堆",
            rowStack = "栈",
            rowCode = "代码与映射文件",
            rowOtherMem = "其他",
            rowMallocAllocated = "已分配",
            rowRimeFiles = "RIME 打开的数据文件",
            rowLeveldb = "打开的 LevelDB",
            rowUptime = "运行时长",
            rowReportFile = "报告文件",
            noDataValue = "冷启动／按键提交／皮肤应用／掉帧／内存五项随使用累计",
            cpuSampled = "%1\$.1f%%（采样值）",
            firstCollection = "首次打开",
            keyboardUiValue = "%1\$s",
            mallocAllocatedValue = "%1\$s",
            rimeFilesValue = "%1\$d 个 · 共 %2\$s",
            leveldbEmpty = "0 个",
            leveldbValue = "%1\$d 个",
            durationHoursMinutes = "%1\$d小时%2\$d分",
            durationMinutesSeconds = "%1\$d分%2\$d秒",
            durationSeconds = "%1\$d秒",
            seconds = "%1\$.1f 秒",
            reportTitle = "键盘性能",
            firstSampleNote = "首次采集（无差值）",
            noteOverview = "括号内为较上次采集的变化（MB）。排查泄漏时重复同样的操作并多次采集，只涨不降的项就是嫌疑。",
            noteAttribution = "图形与「其余」两项相加等于总内存（PSS）。键盘界面为图形内存，其下的视图数量是参考值，不参与相加。其余包含 RIME 引擎（词典、方案、语法模型等）与系统库。",
            noteMemtype = "按内存区域统计计入总内存的脏页与压缩页；与其他进程共享的内存不计入。其他包含未能按区域归类的部分（总内存减去各类之和）；区域统计是估算值，可能出现少量负数。Java 堆为应用 Java 对象占用的堆。",
            noteMalloc = "已分配为 malloc 内存活对象的字节数，不是总内存口径：分配了但尚未写入的页不计入总内存，因此它可能大于上方「malloc 堆」。排查泄漏看它是否持续增长：持续增长说明有对象未释放；只有 malloc 堆增长而它已分配不变，通常是释放后未归还系统的碎片。",
            noteProcess = "RIME 打开的数据文件（词典、LevelDB 等）多为只读映射，未修改的页不计入总内存。",
            reportSummaryFormat = "MEM: %1\$s | CPU: %2\$s",
        )

        /** 运行时从资源解析全部报告文案（面板显示与发送文本共用同一份）。 */
        fun resolve(context: Context): PerfReportLabels = PerfReportLabels(
            sectionTiming = context.getString(R.string.perf_report_section_timing),
            sectionOverview = context.getString(R.string.perf_report_section_overview),
            sectionAttribution = context.getString(R.string.perf_report_section_attribution),
            sectionMemtype = context.getString(R.string.perf_report_section_memtype),
            sectionMalloc = context.getString(R.string.perf_report_section_malloc),
            sectionProcess = context.getString(R.string.perf_report_section_process),
            sectionStorage = context.getString(R.string.perf_report_section_storage),
            rowNoData = context.getString(R.string.perf_report_row_no_data),
            rowTotalMemory = context.getString(R.string.perf_report_row_total_memory),
            rowAvailMemory = context.getString(R.string.perf_report_row_avail_memory),
            rowCpu = context.getString(R.string.perf_report_row_cpu),
            rowSinceLast = context.getString(R.string.perf_report_row_since_last),
            rowKeyboardUi = context.getString(R.string.perf_report_row_keyboard_ui),
            rowViewCount = context.getString(R.string.perf_report_row_view_count),
            rowOther = context.getString(R.string.perf_report_row_other),
            rowMallocHeap = context.getString(R.string.perf_report_row_malloc_heap),
            rowGraphics = context.getString(R.string.perf_report_row_graphics),
            rowJavaHeap = context.getString(R.string.perf_report_row_java_heap),
            rowStack = context.getString(R.string.perf_report_row_stack),
            rowCode = context.getString(R.string.perf_report_row_code),
            rowOtherMem = context.getString(R.string.perf_report_row_other_mem),
            rowMallocAllocated = context.getString(R.string.perf_report_row_malloc_allocated),
            rowRimeFiles = context.getString(R.string.perf_report_row_rime_files),
            rowLeveldb = context.getString(R.string.perf_report_row_leveldb),
            rowUptime = context.getString(R.string.perf_report_row_uptime),
            rowReportFile = context.getString(R.string.perf_report_row_report_file),
            noDataValue = context.getString(R.string.perf_report_no_data_value),
            cpuSampled = context.getString(R.string.perf_report_cpu_sampled),
            firstCollection = context.getString(R.string.perf_report_first_collection),
            keyboardUiValue = context.getString(R.string.perf_report_keyboard_ui_value),
            mallocAllocatedValue = context.getString(R.string.perf_report_malloc_allocated_value),
            rimeFilesValue = context.getString(R.string.perf_report_rime_files_value),
            leveldbEmpty = context.getString(R.string.perf_report_leveldb_empty),
            leveldbValue = context.getString(R.string.perf_report_leveldb_value),
            durationHoursMinutes = context.getString(R.string.perf_report_duration_hours_minutes),
            durationMinutesSeconds = context.getString(R.string.perf_report_duration_minutes_seconds),
            durationSeconds = context.getString(R.string.perf_report_duration_seconds),
            seconds = context.getString(R.string.perf_report_seconds),
            reportTitle = context.getString(R.string.perf_report_title),
            firstSampleNote = context.getString(R.string.perf_report_first_sample_note),
            noteOverview = context.getString(R.string.perf_report_note_overview),
            noteAttribution = context.getString(R.string.perf_report_note_attribution),
            noteMemtype = context.getString(R.string.perf_report_note_memtype),
            noteMalloc = context.getString(R.string.perf_report_note_malloc),
            noteProcess = context.getString(R.string.perf_report_note_process),
            reportSummaryFormat = context.getString(R.string.perf_report_summary_format),
        )
    }
}

/**
* 一次面板采样的全部原始数（采集逻辑在 PerformancePanelView，
* 本文件只做分区与格式化；内存一律 KB，时长一律 ms）。
*/
data class PerfSnapshot(
/** 打开面板的墙钟（ms），用于“距上次采集”与报告文件名。 */
val openedAtMs: Long,
/** 进程 PSS（KB）。 */
val totalPssKb: Long,
/** 系统可用内存（KB，ActivityManager.MemoryInfo.availMem）。 */
val availMemKb: Long,
/** 进程 CPU 占用百分比（采样值）；采不到为 null。 */
val cpuPercent: Double?,
/** 键盘窗口层级视图总数（键盘本体，不含面板自身）。 */
val viewCount: Int,
/** 图形内存（KB，summary.graphics）。 */
val graphicsKb: Long?,
/** 按内存类型（KB，Debug.MemoryInfo summary.*；缺键为 null）。 */
val nativeHeapKb: Long?,
val javaHeapKb: Long? = null,
val stackKb: Long?,
val codeKb: Long?,
val otherKb: Long?,
/** malloc 已分配（KB，Debug.getNativeHeapAllocatedSize）。 */
val mallocAllocatedKb: Long,
/** RIME 打开的数据文件：/proc/self/maps 里 RIME 数据目录下的映射文件数与区间合计（字节）。 */
val rimeMappedCount: Int,
val rimeMappedBytes: Long,
/** 打开的 LevelDB 名（即 *.userdb 条目名）。 */
val leveldbNames: List<String>,
/** 进程运行时长（ms，进程启动至今）。 */
val uptimeMs: Long,
/** 本次报告落盘路径（Logs/performance/memory-<时间>-command.log）。 */
val reportPath: String,
)

/** KB → "123.4 MB"（1 位小数）。 */
fun formatMb(kb: Long): String = "%.1f MB".format(kb / 1024.0)

/** 字节 → "123.4 MB"（1 位小数）。 */
fun formatBytesMb(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))

/** KB 差值 → "+1.2 MB" / "-1.2 MB"；精确为零显 "±0"，四舍五入到零保留 "+0.0 MB"/"-0.0 MB"。 */
fun formatDeltaMb(diffKb: Long): String {
    if (diffKb == 0L) return "±0"
    val sign = if (diffKb < 0) "-" else "+"
    return "$sign%.1f MB".format(kotlin.math.abs(diffKb) / 1024.0)
}

/** 个数差值 → "+3" / "-2"；精确为零显 "±0"。 */
fun formatDeltaCount(diff: Int): String = when {
    diff > 0 -> "+$diff"
    diff < 0 -> "$diff"
    else -> "±0"
}

/** ms → "2小时15分" / "45分32秒" / "12秒"（不足 1 秒显 "0秒"）。 */
fun formatDuration(ms: Long, labels: PerfReportLabels = PerfReportLabels.DEFAULT): String {
val totalSeconds = ms / 1000
val hours = totalSeconds / 3600
val minutes = (totalSeconds % 3600) / 60
val seconds = totalSeconds % 60
return when {
hours > 0 -> labels.durationHoursMinutes.format(hours, minutes)
minutes > 0 -> labels.durationMinutesSeconds.format(minutes, seconds)
else -> labels.durationSeconds.format(seconds)
}
}

/** 秒（1 位小数）→ "12.3 秒"。 */
fun formatSeconds(seconds: Double, labels: PerfReportLabels = PerfReportLabels.DEFAULT): String =
    labels.seconds.format(seconds)

/**
* 分区行（纯函数）：[timingRows] 为已有的耗时聚合行
* （PerformancePanelView.rowsFor 的输出，标签＋文案），放
* 「耗时」分区；其余分区由本次与上次快照算出，差值只在有上次
* 快照时出现。
*/
fun buildPerfSections(
snapshot: PerfSnapshot,
prev: PerfSnapshot?,
timingRows: List<Pair<String, String>>,
labels: PerfReportLabels = PerfReportLabels.DEFAULT,
): List<PerfSection> {
val sections = ArrayList<PerfSection>()

// 耗时：只加不减，现有 5 项＋诊断探针原样保留，无差值
// （累计聚合，单次差值无意义）。
val timing = if (timingRows.isEmpty()) {
listOf(PerfRow(labels.rowNoData, labels.noDataValue))
} else {
timingRows.map { (label, value) -> PerfRow(label, value)}
}
sections += PerfSection(labels.sectionTiming, timing)

// 总览：系统可用内存与 CPU 两行不带差值（系统级波动／采样值波动是噪声）。
val sinceLast = prev?.let { (snapshot.openedAtMs - it.openedAtMs) / 1000.0}
sections += PerfSection(
labels.sectionOverview,
listOf(
PerfRow(labels.rowTotalMemory, formatMb(snapshot.totalPssKb), prev?.let { formatDeltaMb(snapshot.totalPssKb - it.totalPssKb)}),
PerfRow(labels.rowAvailMemory, formatMb(snapshot.availMemKb)),
PerfRow(
labels.rowCpu,
snapshot.cpuPercent?.let { labels.cpuSampled.format(it)}?: "—",
),
PerfRow(labels.rowSinceLast, sinceLast?.let { formatSeconds(it, labels)}?: labels.firstCollection),
),
note = labels.noteOverview,
)

// 按归属（估算）：键盘界面行值只留 MB，视图数量降为灰色缩进子行；
// 皮肤图片缓存行已删（恒 0 的死数据），其余＝总内存 − 图形。
val graphicsKb = snapshot.graphicsKb?: 0L
val otherKb = snapshot.totalPssKb - graphicsKb
val prevOtherKb = prev?.let { it.totalPssKb - (it.graphicsKb?: 0L)}
sections += PerfSection(
labels.sectionAttribution,
listOf(
PerfRow(
labels.rowKeyboardUi,
labels.keyboardUiValue.format(
snapshot.graphicsKb?.let { formatMb(it)}?: "—",
),
prev?.let {
if (snapshot.graphicsKb!= null && it.graphicsKb!= null) {
formatDeltaMb(snapshot.graphicsKb - it.graphicsKb)
} else {
null
}
},
),
PerfRow(
labels.rowViewCount,
"${snapshot.viewCount}",
prev?.let { formatDeltaCount(snapshot.viewCount - it.viewCount)},
isSubRow = true,
),
PerfRow(
labels.rowOther,
formatMb(otherKb),
prevOtherKb?.let { formatDeltaMb(otherKb - it)},
),
),
note = labels.noteAttribution,
)

// 按内存类型：ImageIO 是 iOS 专属，Android 没有，不列；Java 堆单列；
// 其他行不带差值（残差波动是噪声）。
fun memRow(label: String, cur: Long?, old: Long?, withDelta: Boolean = true): PerfRow = PerfRow(
label,
cur?.let { formatMb(it)}?: "—",
if (withDelta && cur!= null && old!= null) formatDeltaMb(cur - old) else null,
)
sections += PerfSection(
labels.sectionMemtype,
listOf(
memRow(labels.rowMallocHeap, snapshot.nativeHeapKb, prev?.nativeHeapKb),
memRow(labels.rowGraphics, snapshot.graphicsKb, prev?.graphicsKb),
memRow(labels.rowJavaHeap, snapshot.javaHeapKb, prev?.javaHeapKb),
memRow(labels.rowStack, snapshot.stackKb, prev?.stackKb),
memRow(labels.rowCode, snapshot.codeKb, prev?.codeKb),
memRow(labels.rowOtherMem, snapshot.otherKb, prev?.otherKb, withDelta = false),
),
note = labels.noteMemtype,
)

// malloc（已分配口径）：只写已分配一行。
sections += PerfSection(
labels.sectionMalloc,
listOf(
PerfRow(labels.rowMallocAllocated, labels.mallocAllocatedValue.format(formatMb(snapshot.mallocAllocatedKb))),
),
note = labels.noteMalloc,
)

// 进程：RIME 行是 fd/maps 口径（映射文件数与区间合计）；LevelDB 各库单列为子行。
val leveldbRows = ArrayList<PerfRow>()
leveldbRows += PerfRow(
labels.rowRimeFiles,
labels.rimeFilesValue.format(snapshot.rimeMappedCount, formatBytesMb(snapshot.rimeMappedBytes)),
prev?.let { formatDeltaCount(snapshot.rimeMappedCount - it.rimeMappedCount)},
)
leveldbRows += PerfRow(
labels.rowLeveldb,
if (snapshot.leveldbNames.isEmpty()) labels.leveldbEmpty
else labels.leveldbValue.format(snapshot.leveldbNames.size),
)
for (name in snapshot.leveldbNames) {
leveldbRows += PerfRow(name, "", isSubRow = true)
}
leveldbRows += PerfRow(labels.rowUptime, formatDuration(snapshot.uptimeMs, labels))
sections += PerfSection(
labels.sectionProcess,
leveldbRows,
note = labels.noteProcess,
)

// 存储位置：路径行改上下两行排布（标签一行、路径一行左对齐，
// 换行后各行左缘都在 16；横排＋值右对齐会让长路径换行后左缘参差）。
sections += PerfSection(
labels.sectionStorage,
listOf(PerfRow(labels.rowReportFile, snapshot.reportPath, isVertical = true)),
)

return sections
}

/**
* 发送上屏用的纯文本报告（纯函数）：与面板显示同一份
* [PerfSection] 列表逐行拼出，分区标题＋每行「标签 值（差值）」；
* 首次采集（无上次快照）时标题下加一行说明；[summaryLine] 非空时
* 放在全文第一行（`MEM: … | CPU: …` 摘要，面板上不显示）；
* 五段说明文字（[PerfSection.note]）跟进发送文本，排在各分区行后；
* 子行在文本里平铺（值为空时只写标签，不留尾随空格）。
*/
fun formatPerfReport(
sections: List<PerfSection>,
firstSample: Boolean,
labels: PerfReportLabels = PerfReportLabels.DEFAULT,
summaryLine: String? = null,
): String {
val out = StringBuilder()
if (summaryLine!= null) out.append(summaryLine).append("\n")
out.append(labels.reportTitle).append("\n")
if (firstSample) out.append(labels.firstSampleNote).append("\n")
for (section in sections) {
out.append("\n\n")
for (row in section.rows) {
if (row.value.isEmpty()) {
out.append(row.label)
} else {
out.append(row.label).append(' ').append(row.value)
if (row.delta!= null) out.append("（").append(row.delta).append('）')
}
out.append('\n')
}
section.note?.let { out.append(it).append('\n') }
}
return out.toString().trimEnd() + "\n"
}

/** 分享文本摘要行：`MEM: <总内存> | CPU: <CPU>`（CPU 采不到为 —）。 */
fun formatSummaryLine(
totalPssKb: Long,
cpuPercent: Double?,
labels: PerfReportLabels = PerfReportLabels.DEFAULT,
): String = labels.reportSummaryFormat.format(
formatMb(totalPssKb),
cpuPercent?.let { "%.1f%%".format(it)}?: "—",
)
