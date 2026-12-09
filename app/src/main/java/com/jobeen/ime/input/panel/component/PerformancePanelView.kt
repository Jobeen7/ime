// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.component

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jobeen.ime.R
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.engine.rime.data.DataManager
import com.jobeen.ime.skin.perf.PerfMonitor
import com.jobeen.ime.skin.perf.PerfPanelLabels
import com.jobeen.ime.skin.perf.PerfReportLabels
import com.jobeen.ime.skin.perf.PerfRow
import com.jobeen.ime.skin.perf.PerfSnapshot
import com.jobeen.ime.skin.perf.buildPerfSections
import com.jobeen.ime.skin.perf.excludePanelViews
import com.jobeen.ime.skin.perf.formatPerfReport
import com.jobeen.ime.skin.perf.formatSummaryLine
import com.jobeen.ime.skin.perf.glassFallbackArgb
import com.jobeen.ime.skin.perf.menuTintArgb
import com.jobeen.ime.skin.perf.parseRimeMappedFiles
import com.jobeen.ime.skin.perf.relativeReportPath
import com.jobeen.ime.skin.runtime.SkinColorMode
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 键盘性能面板（P2-10，View 体系；v1.1.16.19 按对端 iOS 面板样式重做；
 * v1.1.21.14 按 Jime 玻璃设计图重做：MENU tint 回落面＋顶线＋圆角、
 * 对端式圆形三钮、五段说明文字、子行结构）：
 * 顶部标题「键盘性能」＋复制（灰底白文档：报告文本进系统剪贴板）
 * ＋发送（蓝色纸飞机：报告文本上屏到宿主并关闭面板回键盘，
 * 对端 0.1.0(39) 同款口径）＋关闭（红色 ×）。
 *
 * - 内容分区：耗时（既有 5 项＋诊断探针，只加不减）／总览／
 *   按归属（估算）／按内存类型／malloc／进程／存储位置；
 *   每行带与上次采集的差值（上次快照只放进程内内存，跨进程不保留），
 *   系统可用内存／CPU／其他三行不带差值；精确为零写 (±0)。
 * - 报告文本与面板显示同一份分区列表拼出（见 PerfReport），
 *   发送文本开头加 `MEM: … | CPU: …` 摘要行；说明文字不跟进
 *   发送文本（待 Jobeen 定）。
 * - 每次打开采集一次并写一份报告文件到
 *   Logs/performance/memory-<yyyyMMdd-HHmmss>-<毫秒三位>-command.log
 *   （对端命名格式），面板末行显示相对路径。
 * - 数据口径见 PerfReport.kt 注释：脚本行 Rhino 堆不可计量、
 *   ImageIO 是 iOS 专属不列、RIME 行是 fd/maps 口径、Java 堆单列、
 *   视图数只数键盘本体（不含面板自身）。
 * - 玻璃（诚实项）：Backdrop 是 Compose 专属，本面板是 View 体系，
 *   IME 窗口画实色底，面板身后没有可采的实时内容；View 侧没有
 *   blur-behind 通路——面板玻璃只落 MENU tint 回落面（见
 *   PerfPanelSupport.glassFallbackArgb，仓库 GlassSurface 无背板
 *   分支同式）＋顶线＋圆角顶；blur 16／饱和／lens 在此面板上
 *   没有采样源、不生效，不自绘渐变冒充。
 * - 内存单位 KB，其余单位 ms；只记元数据与耗时（与 PerfMonitor
 *   同口径，绝不记输入内容、候选词、剪贴板）。
 */
@SuppressLint("ViewConstructor")
class PerformancePanelView(
    context: Context,
    colors: KeyboardColors.ColorScheme,
) : ComponentView(context, colors) {

    /**
     * 发送回调：KawaiiPanel 接线——经 PanelListener.onCopyTextCommit
     * 把报告文本上屏到宿主，再 returnToKeyboard() 关闭面板回键盘。
     * 本面板是 ComponentView、没有 listener，不直接碰服务层。
     */
    var onSendReport: ((String) -> Unit)? = null

    /** 复制回调：KawaiiPanel 接线——报告文本进系统剪贴板，面板不关闭。 */
    var onCopyReport: ((String) -> Unit)? = null

    /** 关闭回调：KawaiiPanel 接线为 returnToKeyboard()。 */
    var onClose: (() -> Unit)? = null

    /** 本次显示的报告文本（与面板同一份分区列表拼出）；发送／复制按钮即发它。 */
    private var currentReportText: String = ""

    private val titleView = TextView(context).apply {
        text = context.getString(R.string.perf_panel_title)
        setTextSize(17f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(colors.panel.candidateText)
    }

    private val copyView = roundButton(
        R.drawable.ic_perf_copy,
        COPY_GRAY,
        context.getString(R.string.perf_copy),
    ) { onCopyReport?.invoke(currentReportText) }

    private val sendView = roundButton(
        R.drawable.ic_perf_send,
        SEND_BLUE,
        context.getString(R.string.perf_send),
    ) { onSendReport?.invoke(currentReportText) }

    private val closeView = roundButton(
        R.drawable.ic_keyboard_close,
        CLOSE_RED,
        context.getString(R.string.close),
    ) { onClose?.invoke() }

    private val rowsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val density = context.resources.displayMetrics.density
        val hPad = (16 * density).toInt()
        setPadding(hPad, (8 * density).toInt(), hPad, (12 * density).toInt())
    }

    /** 顶线：1dp 发丝线（面板上缘）＋2dp 透镜亮线（横向渐变）。 */
    private val hairlineView = View(context)
    private val lensView = View(context)

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val density = context.resources.displayMetrics.density
        root.addView(
            hairlineView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * density).toInt().coerceAtLeast(1),
            ),
        )
        root.addView(
            lensView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (2 * density).toInt(),
            ),
        )
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val hPad = (16 * density).toInt()
            val vPad = (4 * density).toInt()
            setPadding(hPad, vPad, hPad, vPad)
        }
        header.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(copyView)
        header.addView(sendView)
        header.addView(closeView)
        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            ScrollView(context).apply {
                addView(
                    rowsContainer,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(
            root,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        applyGlassChrome()
        refresh()
    }

    override fun refreshTheme(newColors: KeyboardColors.ColorScheme) {
        super.refreshTheme(newColors)
        titleView.setTextColor(newColors.panel.candidateText)
        applyGlassChrome()
        refresh()
    }

    override fun show() {
        refresh()
        super.show()
    }

    /**
     * 玻璃面（无背板回落）：面板底＝MENU tint 盖到页色上的预合成不透明色
     * （与 Compose GlassSurface 无背板分支同式）；发丝线＋透镜亮线按
     * 深浅取设计图值；圆角顶 24dp，子视图裁到圆角内。
     */
    private fun applyGlassChrome() {
        val dark = SkinColorMode.isDark(context)
        val density = context.resources.displayMetrics.density
        val page = colors.panel.background
        val solid = glassFallbackArgb(page, menuTintArgb(page, dark))
        val corner = (PANEL_CORNER_DP * density)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(corner, corner, corner, corner, 0f, 0f, 0f, 0f)
            setColor(solid)
        }
        clipToOutline = true
        hairlineView.setBackgroundColor(if (dark) HAIRLINE_DARK else HAIRLINE_LIGHT)
        val lensAlpha = if (dark) LENS_DARK_ALPHA else LENS_LIGHT_ALPHA
        lensView.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb((lensAlpha * 255).toInt(), 255, 255, 255),
                Color.TRANSPARENT,
            ),
        )
    }

    /** 重采快照、重建分区行、写报告文件（空耗时聚合时耗时分区显“暂无数据”）。 */
    fun refresh() {
        val prev = lastSnapshot
        val snapshot = collectSnapshot()
        lastSnapshot = snapshot
        // WO36：报告文案走 strings.xml（PerfReportLabels.resolve），
        // 不再用 PerfReportLabels.DEFAULT 常量。
        val reportLabels = PerfReportLabels.resolve(context)
        // 面板显示用相对路径（相对应用数据目录，files/Logs/…）；落盘仍用绝对路径。
        val appDataDir = context.filesDir.parentFile?.absolutePath ?: context.filesDir.absolutePath
        val displaySnapshot = snapshot.copy(
            reportPath = relativeReportPath(appDataDir, snapshot.reportPath),
        )
        val sections = buildPerfSections(
            displaySnapshot,
            prev,
            rowsFor(
                PerfMonitor.aggregates(),
                PerfPanelLabels.resolve(context),
                PerfPanelLabels.aggregateTemplate(context),
            ),
            reportLabels,
        )
        currentReportText = formatPerfReport(
            sections,
            prev == null,
            reportLabels,
            summaryLine = formatSummaryLine(snapshot.totalPssKb, snapshot.cpuPercent, reportLabels),
        )
        writeReportFile(snapshot.reportPath, currentReportText)
        val dark = SkinColorMode.isDark(context)
        rowsContainer.removeAllViews()
        for (section in sections) {
            rowsContainer.addView(sectionHeaderView(section.title, dark))
            section.rows.forEachIndexed { index, row ->
                // 行间分隔线：从标题 x 起、右留 16（容器左右各 16dp 内边距），
                // 分区首行与子行前不画（子行附在主行下）。
                if (index > 0 && !row.isSubRow) rowsContainer.addView(dividerView(dark))
                rowsContainer.addView(buildRowView(row, dark))
            }
            section.note?.let { rowsContainer.addView(noteView(it, dark)) }
        }
    }

    // InlinedApi：LineBreaker.BREAK_STRATEGY_SIMPLE 是编译期内联常量（值 0，
    // 与 API 23 起的 Layout.BREAK_STRATEGY_SIMPLE 同值），minSdk 24 上运行安全。
    @SuppressLint("InlinedApi")
    private fun buildRowView(row: PerfRow, dark: Boolean): LinearLayout {
        val density = context.resources.displayMetrics.density
        // 路径行上下排布：标签一行、路径一行左对齐（换行后各行左缘都在 16）。
        if (row.isVertical) {
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val vPad = (6 * density).toInt()
                setPadding(0, vPad, 0, vPad)
            }
            column.addView(rowTextView(row.label, 15f, colors.panel.candidateText))
            if (row.value.isNotEmpty()) {
                val pathView = rowTextView(row.displayValue(), 13f, colors.panel.candidateText)
                pathView.setPadding(0, (2 * density).toInt(), 0, 0)
                // 路径无空格长段须中段断行（设计图 word-break: break-all 对位）。
                pathView.breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE
                column.addView(pathView)
            }
            return column
        }
        val rowLayout = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val vPad = (6 * density).toInt()
            val startPad = if (row.isSubRow) (16 * density).toInt() else 0
            setPadding(startPad, vPad, 0, vPad)
        }
        // 子行灰色缩进，标签与值均为 13sp（设计图 .sub2）；主行标签 15sp、值 13sp。
        val textColor = if (row.isSubRow) {
            if (dark) SUBROW_TEXT_DARK else SUBROW_TEXT_LIGHT
        } else {
            colors.panel.candidateText
        }
        val labelSize = if (row.isSubRow) SUBROW_LABEL_SP else MAIN_LABEL_SP
        rowLayout.addView(
            rowTextView(row.label, labelSize, textColor),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        if (row.value.isNotEmpty()) {
            rowLayout.addView(rowTextView(row.displayValue(), 13f, textColor))
        }
        return rowLayout
    }

    private fun rowTextView(text: String, sizeSp: Float = 14f, color: Int = colors.panel.candidateText): TextView =
        TextView(context).apply {
            this.text = text
            setTextSize(sizeSp)
            setTextColor(color)
        }

    private fun sectionHeaderView(title: String, dark: Boolean): TextView =
        TextView(context).apply {
            text = title
            setTextSize(15f)
            typeface = Typeface.DEFAULT_BOLD
            // 组头灰白，不用蓝（已核实）。
            setTextColor(if (dark) HEADER_TEXT_DARK else HEADER_TEXT_LIGHT)
            val density = context.resources.displayMetrics.density
            val vPad = (10 * density).toInt()
            setPadding(0, vPad, 0, vPad / 2)
        }

    private fun noteView(text: String, dark: Boolean): TextView =
        TextView(context).apply {
            this.text = text
            setTextSize(12f)
            setTextColor(if (dark) NOTE_TEXT_DARK else NOTE_TEXT_LIGHT)
            val density = context.resources.displayMetrics.density
            setPadding(0, (4 * density).toInt(), 0, (8 * density).toInt())
        }

    private fun dividerView(dark: Boolean): View =
        View(context).apply {
            val density = context.resources.displayMetrics.density
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (1 * density).toInt().coerceAtLeast(1),
            )
            setBackgroundColor(if (dark) DIVIDER_DARK else DIVIDER_LIGHT)
        }

    /**
     * 对端式圆形钮：48dp 命中区内居中 32dp 实色圆，图标 24dp 白字形。
     * 三钮相邻时中心距 48dp、图标间净距 16dp 自然得出。
     */
    private fun roundButton(iconRes: Int, bgColor: Int, description: String, onClick: () -> Unit): FrameLayout {
        val density = context.resources.displayMetrics.density
        val hitPx = (HIT_DP * density).toInt()
        val dotPx = (DOT_DP * density).toInt()
        val padPx = ((DOT_DP - ICON_DP) * density / 2).toInt()
        val dot = ImageView(context).apply {
            setImageResource(iconRes)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
            }
            setPadding(padPx, padPx, padPx, padPx)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        return FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(hitPx, hitPx)
            addView(dot, FrameLayout.LayoutParams(dotPx, dotPx, Gravity.CENTER))
            contentDescription = description
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    companion object {
        /**
         * 三钮底色（对端面板帧实测采样，浅／深两张同色，不跟皮肤走）：
         * 复制灰／发送蓝／关闭红；图标 Material Icons 填充版白色填充。
         */
        internal val COPY_GRAY = 0xFF8C8D94.toInt()
        internal val SEND_BLUE = 0xFF007DFF.toInt()
        internal val CLOSE_RED = 0xFFFF2F36.toInt()

        /** 圆钮直径 32dp、图标本体 24dp、命中区 48dp、面板顶圆角 24dp。 */
        internal const val DOT_DP = 32
        internal const val ICON_DP = 24
        internal const val HIT_DP = 48
        internal const val PANEL_CORNER_DP = 24

        /** 行标签字号：主行 15sp、子行 13sp（设计图 .sub2）。 */
        internal const val MAIN_LABEL_SP = 15f
        internal const val SUBROW_LABEL_SP = 13f

        /** 行间分隔线：深色白 10%／浅色黑 8%（设计图值）。 */
        internal val DIVIDER_DARK = 0x1AFFFFFF.toInt()
        internal val DIVIDER_LIGHT = 0x14000000

        /** 组头灰白：深 #AEAEB2／浅 #6E6E73（设计图值）。 */
        internal val HEADER_TEXT_DARK = 0xFFAEAEB2.toInt()
        internal val HEADER_TEXT_LIGHT = 0xFF6E6E73.toInt()

        /** 说明文字灰：深 #8E8E93／浅 #8A8A8E（设计图值）。 */
        internal val NOTE_TEXT_DARK = 0xFF8E8E93.toInt()
        internal val NOTE_TEXT_LIGHT = 0xFF8A8A8E.toInt()

        /** 子行灰：深 #9C9CA1／浅 #8A8A8E（设计图值）。 */
        internal val SUBROW_TEXT_DARK = 0xFF9C9CA1.toInt()
        internal val SUBROW_TEXT_LIGHT = 0xFF8A8A8E.toInt()

        /** 顶发丝线：深白 20%／浅黑 12%（设计图值）。 */
        internal val HAIRLINE_DARK = 0x33FFFFFF.toInt()
        internal val HAIRLINE_LIGHT = 0x1F000000

        /** 透镜亮线中心白 alpha：深 0.22／浅 0.85（设计图值）。 */
        internal const val LENS_DARK_ALPHA = 0.22f
        internal const val LENS_LIGHT_ALPHA = 0.85f

        /** Linux USER_HZ：/proc/self/stat 的 utime/stime 单位是 1/100 秒。 */
        private const val CLK_TCK = 100L

        /** 上次快照（进程内保留一份；跨进程不保留）＋ CPU 采样基准。 */
        private var lastSnapshot: PerfSnapshot? = null
        private var lastCpuTicks: Long = -1L
        private var lastCpuWallMs: Long = -1L

        /** 基础 5 项固定顺序（与开发页文案一致）。 */
        val BASE_ORDER = listOf(
            PerfMonitor.Event.COLD_START,
            PerfMonitor.Event.KEY_TO_COMMIT,
            PerfMonitor.Event.SKIN_APPLY,
            PerfMonitor.Event.SLOW_FRAME,
            PerfMonitor.Event.MEMORY,
        )

        /** P4 分段探针顺序（仅已有项显示）。 */
        val PROBE_ORDER = listOf(
            PerfMonitor.Event.STARTUP_STEP,
            PerfMonitor.Event.KEY_DISPATCH,
            PerfMonitor.Event.KEY_ENGINE,
            PerfMonitor.Event.KEY_COMMIT,
            PerfMonitor.Event.MAIN_LAG,
            PerfMonitor.Event.KEY_QUEUE,
            PerfMonitor.Event.KEY_RIME_QUEUE,
            PerfMonitor.Event.CANDIDATE_RESTORE,
            PerfMonitor.Event.CANDIDATE_PANEL,
            PerfMonitor.Event.FRAME_LAG,
            PerfMonitor.Event.FRAME_SUSPEND,
        )

        /**
         * 事件标签（WO33 第 4(a) 项已抽串）：运行时标签由调用方从
         * [PerfPanelLabels.resolve]（strings.xml `perf_event_*`）传入；
         * 纯函数缺省值 [PerfPanelLabels.DEFAULT_LABELS] 与资源同值；
         * 映射缺项时回落事件名，不抛错。
         */
        private fun labelFor(
            event: PerfMonitor.Event,
            labels: Map<PerfMonitor.Event, String> = PerfPanelLabels.DEFAULT_LABELS,
        ): String = labels[event] ?: event.name

        /**
         * 单项文案（纯函数，可单测）：内存 KB，其余 ms；均值 1 位小数。
         * 模板由调用方从 [PerfPanelLabels.aggregateTemplate]
         * （strings.xml `perf_aggregate_format`）传入；缺省值
         * [PerfPanelLabels.DEFAULT_AGGREGATE_TEMPLATE] 与资源同值。
         */
        fun formatAggregate(
            event: PerfMonitor.Event,
            agg: PerfMonitor.Aggregate,
            template: String = PerfPanelLabels.DEFAULT_AGGREGATE_TEMPLATE,
        ): String {
            val unit = if (event == PerfMonitor.Event.MEMORY) "KB" else "ms"
            return String.format(template, agg.count, agg.avg, unit, agg.max)
        }

        /**
         * 行顺序（纯函数，可单测）：基础 5 项固定顺序在前（缺失项
         * 跳过），探针项在后（仅已有项显示）；空聚合返回空列表
         * （调用方显示“暂无数据”）。标签与聚合模板由调用方注入
         * （运行时走资源，单测走 [PerfPanelLabels] 同值常量）。
         */
        fun rowsFor(
            aggregates: Map<PerfMonitor.Event, PerfMonitor.Aggregate>,
            labels: Map<PerfMonitor.Event, String> = PerfPanelLabels.DEFAULT_LABELS,
            aggregateTemplate: String = PerfPanelLabels.DEFAULT_AGGREGATE_TEMPLATE,
        ): List<Pair<String, String>> {
            val rows = ArrayList<Pair<String, String>>()
            for (event in BASE_ORDER + PROBE_ORDER) {
                val agg = aggregates[event] ?: continue
                rows += labelFor(event, labels) to formatAggregate(event, agg, aggregateTemplate)
            }
            return rows
        }

        /** 报告文件名（对端命名格式）：memory-<yyyyMMdd-HHmmss>-<毫秒三位>-command.log。 */
        internal fun reportFileName(openedAtMs: Long): String {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(openedAtMs))
            return "memory-$stamp-" + "%03d".format(openedAtMs % 1000) + "-command.log"
        }

        /** /proc/self/stat 的 utime+stime（时钟滴答数）；读不到为 -1。 */
        private fun readCpuTicks(): Long = runCatching {
            val stat = File("/proc/self/stat").readText()
            // comm 可能含空格／括号：取最后一个 ')' 之后，utime 是第 14 字段、
            // stime 第 15 字段，即 ')' 后第 12、13 个 token（下标 11、12）。
            val rest = stat.substringAfterLast(')').trim().split(' ')
            rest[11].toLong() + rest[12].toLong()
        }.getOrDefault(-1L)

        /** 视图总数（递归计入全部子视图）。 */
        private fun countViews(view: View): Int {
            if (view !is ViewGroup) return 1
            var total = 1
            for (i in 0 until view.childCount) total += countViews(view.getChildAt(i))
            return total
        }

        /**
         * RIME 映射统计（fd/maps 口径）：/proc/self/maps 里 RIME 数据
         * 目录（用户目录＋共享目录）下的映射文件数与区间合计；LevelDB
         * 名仍取用户目录清单（maps 只含已映射的表文件，未映射的库
         * 不露面，名录以目录清单为准才完整）。
         */
        private fun rimeMappedStats(): Triple<Int, Long, List<String>> {
            val roots = listOf(
                DataManager.userDataDir.absolutePath,
                DataManager.sharedDataDir.absolutePath,
            )
            val mapsText = runCatching { File("/proc/self/maps").readText() }.getOrDefault("")
            val stats = parseRimeMappedFiles(mapsText, roots)
            val names = runCatching {
                DataManager.userDataDir.listFiles { f -> f.name.endsWith(".userdb") }
                    ?.map { it.name }?.sorted() ?: emptyList()
            }.getOrDefault(emptyList())
            return Triple(stats.count, stats.bytes, names)
        }

        /** 报告落盘（后台线程写，不阻塞面板打开；失败静默，面板照常显示）。 */
        private fun writeReportFile(path: String, text: String) {
            Thread {
                runCatching {
                    val file = File(path)
                    file.parentFile?.mkdirs()
                    file.writeText(text, Charsets.UTF_8)
                }
            }.apply { isDaemon = true }.start()
        }
    }

    /**
     * 一次面板打开的采样（全部取数容错：单项读不到记 null/0，不让
     * 一项异常拖垮整面；CPU 是采样值，见 PerfReport 注释）。
     */
    private fun collectSnapshot(): PerfSnapshot {
        val openedAtMs = System.currentTimeMillis()
        val wallMs = SystemClock.elapsedRealtime()
        val processStart = Process.getStartElapsedRealtime()
        val uptimeMs = if (processStart > 0L) wallMs - processStart else wallMs

        var totalPssKb = 0L
        var availMemKb = 0L
        var memStats: Map<String, String> = emptyMap()
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = am.getProcessMemoryInfo(intArrayOf(Process.myPid())).firstOrNull()
            totalPssKb = info?.totalPss?.toLong() ?: 0L
            memStats = info?.getMemoryStats() ?: emptyMap()
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            availMemKb = memInfo.availMem / 1024
        }
        fun summary(key: String): Long? = memStats["summary.$key"]?.toLongOrNull()

        // CPU：两次采样间的 utime+stime 增量／墙钟增量；首次采样用
        // 进程启动至今的累计平均（仍是采样值，非精确占用）。
        val ticks = readCpuTicks()
        val cpuPercent: Double? = when {
            ticks < 0L -> null
            lastCpuTicks >= 0L && wallMs > lastCpuWallMs -> {
                val cpuMs = (ticks - lastCpuTicks) * 1000.0 / CLK_TCK
                cpuMs / (wallMs - lastCpuWallMs) * 100.0
            }
            uptimeMs > 0L -> ticks * 1000.0 / CLK_TCK / uptimeMs * 100.0
            else -> null
        }
        if (ticks >= 0L) {
            lastCpuTicks = ticks
            lastCpuWallMs = wallMs
        }

        val (rimeMappedCount, rimeMappedBytes, leveldbNames) = rimeMappedStats()
        // 视图数只数键盘本体：窗口根减面板自身子树；未挂接时记 0。
        val root = rootView
        val viewCount = if (root === this) {
            0
        } else {
            excludePanelViews(
                runCatching { countViews(root) }.getOrDefault(0),
                runCatching { countViews(this) }.getOrDefault(0),
            )
        }

        val reportPath = File(
            context.filesDir,
            "Logs/performance/" + reportFileName(openedAtMs),
        ).absolutePath
        // “其他”= private-other + system；两键都缺时记 null（行显“—”），不硬凑 0。
        val privateOther = summary("private-other")
        val systemMem = summary("system")
        val otherKb = if (privateOther == null && systemMem == null) {
            null
        } else {
            (privateOther ?: 0L) + (systemMem ?: 0L)
        }

        return PerfSnapshot(
            openedAtMs = openedAtMs,
            totalPssKb = totalPssKb,
            availMemKb = availMemKb,
            cpuPercent = cpuPercent,
            viewCount = viewCount,
            graphicsKb = summary("graphics"),
            nativeHeapKb = summary("native-heap"),
            javaHeapKb = summary("java-heap"),
            stackKb = summary("stack"),
            codeKb = summary("code"),
            otherKb = otherKb,
            mallocAllocatedKb = runCatching { Debug.getNativeHeapAllocatedSize() / 1024 }
                .getOrDefault(0L),
            rimeMappedCount = rimeMappedCount,
            rimeMappedBytes = rimeMappedBytes,
            leveldbNames = leveldbNames,
            uptimeMs = uptimeMs,
            reportPath = reportPath,
        )
    }
}

/** 行显示值：有差值时拼成「值（差值）」，与发送的报告文本同一格式。 */
private fun PerfRow.displayValue(): String =
    if (delta != null) "$value（$delta）" else value
