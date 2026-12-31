package com.jobeen.ime.input.stats

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import com.jobeen.ime.data.manager.KeyboardManager
import com.jobeen.ime.input.keyboard.key.KeyDef
import com.jobeen.ime.input.keyboard.key.KeyboardAction
import com.jobeen.ime.skin.diag.DiagLog
import com.jobeen.ime.skin.layout.CompactLayoutGenerator
import com.jobeen.ime.skin.store.AtomicFiles
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 输入统计（2026-10-29 item-1 C）：本地仪表盘的数据层。
 *
 * - 只记数量与耗时，绝不记输入内容、候选词、剪贴板、词典：
 *   计数维度是提交次数／字数（提交文本长度）／按键次数／删除
 *   次数／打字时长／小时分布／动作类别／词长分布（提交串长度
 *   分档：1字／2字／3字／4字以上）／误触修正（删除后5秒内再
 *   输入记1次）／键盘热力（仅按键身份计数，见 heatKeyOf；
 *   只记网格集内的按键标签，不记提交文本、候选词、剪贴板、
 *   词典内容；非网格键不映射；网格跟随当前布局：九宫格按键
 *   按九宫格网格归集，26 键按 QWERTY 网格，见 heatGridForLayout）。
 * - 周期：日（当日）／周（近 7 天滚动）／月（自然月）／年
 *   （自然年），均由按日存储聚合；另按方案分（方案 id 来自
 *   状态管理器的 setScheme，未知方案记 "" 桶）。
 * - 速度：字数 ÷ 打字时长（按键间隔≤5s 的累计，空闲不计）；
 *   平均＝周期字数 ÷ 周期打字时长；最快＝单日速度最大值
 *   （当日字数≥50 才参与，避免小样本失真）。
 * - 准确率是推断值：提交字数 ÷（提交字数＋删除数），并在界面
 *   注明是推断（删除不一定都是纠错）。
 * - 误触率口径：误触修正数 ÷ 按键总数；0 按键时屏上显“—”。
 *   误触修正＝删除按键后 5000ms 内（与打字时长空闲上限同口径）
 *   又有文字输入按键（输入／空格／选词），一次删除事件只记 1 次；
 *   删除后先出现回车／切换／功能键不消耗该次删除，超窗自动过期。
 * - 词长按提交串 String.length 分档（非字素簇；表情等代理对占 2）。
 *   词长与误触均为向前采集：旧 stats.json 缺字段按 0 读入，不编
 *   历史数据。
 * - 最近一次主布局（lastLayout）：只跟主布局键盘（MAIN_LAYOUTS）
 *   的按键，数字／符号等过渡盘不带偏；清统计不清除，随
 *   stats.json 顶层落盘，旧文件缺失按未知读入（默认画 26 键网格）。
 * - 第 3 项（2026-12-10 施工单 16 第 3 项，对齐对端录屏）：
 *   近 30 天／累计双卡、个人巅峰纪录、活跃日历（52 周）、
 *   历史速度趋势（近 50 次）、速度区间分布——
 *   全部是已存逐日数据的纯函数聚合（summaryLast30Days 等），
 *   外加最小向前采集：爆发峰值（提交事件 60s 队列，15s／60s
 *   窗）、逐日
 *   布局按键数（主布局，热力网格跟多数布局走，见
 *   dominantLayout）。旧文件缺新字段按空／0／无读入，不编历史。
 * - 候选点选／翻页向前采集（noteCandidateSelect／
 *   noteCandidatePageFlip）：只计 Rime 常规候选点选（type 为空），
 *   首选＝点选时 index==0（native 分页模式下当页首项也计首选，
 *   因点选入口拿不到可靠页码）；数字键选词走引擎内部，不计。
 *   效率诊断 diagnose 为纯函数，由本期全局量算出（类别计数
 *   只存全局桶，故诊断也不分方案；理论码长无数据源，不含）。
 * - 段位来自终身字数（lifetimeChars）：清统计只清周期数据，
 *   终身字数与段位保留。段位为五阶（2026-10-29 Lee 决定）：
 *   炼气期／筑基期／金丹期／元婴期／化神期，阈值取旧七段位
 *   表的合并边界（0／2000／8000／20000／150000），已定口径（2026-10-31）。
 * - 最快速度为派生最大值，无独立存储；“清除极速记录”用基线
 *   日实现：fastestBaseline 之后（含当日之后）的新单日才参评，
 *   其余数据不动；导出／导入连同基线日一起走。
 * - 存储：filesDir/input_stats/stats.json（AtomicFiles 原子写，
 *   5s 防抖落盘＋窗口 detach 时 flush）；本地存储，不上传；
 *   JSON 导出／导入整份状态（导入校验 version＝1，非法拒绝
 *   且不改动现有数据）。启动加载遇损坏文件时隔离改名
 *   （stats.json.corrupt-<时间戳>，保留证据）＋内存重置为空。
 * - 总开关：偏好 input_stats.enabled（默认开），关时
 *   noteKeyPress/noteCommit 不记录，已有数据仍可看／导出／清除。
 */
object InputStats {

    /** 动作类别（热力维度，按动作类型，不按字符值）。 */
    enum class Category(val label: String) {
        INPUT("输入"),
        SPACE("空格"),
        DELETE("删除"),
        ENTER("回车"),
        CANDIDATE("选词"),
        SWITCH("切换"),
        FUNCTION("功能"),
    }

    data class Counters(
        val commits: Long = 0,
        val chars: Long = 0,
        val keypresses: Long = 0,
        val deletes: Long = 0,
        val typingMs: Long = 0,
        /** 提交串长度分档：1字／2字／3字／4字以上（向前采集）。 */
        val wordLen1: Long = 0,
        val wordLen2: Long = 0,
        val wordLen3: Long = 0,
        val wordLen4plus: Long = 0,
        /** 误触修正数（删除后 5000ms 内再输入记 1 次，向前采集）。 */
        val corrections: Long = 0,
        /** 候选点选次数（仅 Rime 常规候选，见 noteCandidateSelect，向前采集）。 */
        val candidateSelects: Long = 0,
        /** 首选点选次数（点选时 index==0，向前采集）。 */
        val firstChoiceSelects: Long = 0,
        /** 候选翻页次数（pageCandidates 统一入口，向前采集）。 */
        val candidatePageFlips: Long = 0,
        /** 码长分布：每次上屏前有效击键数分档 1..9／10+（下标 0..9，向前采集）。 */
        val codeLen: List<Long> = List(CODE_LEN_BUCKETS) { 0L },
    ) {
        operator fun plus(other: Counters) = Counters(
            commits + other.commits,
            chars + other.chars,
            keypresses + other.keypresses,
            deletes + other.deletes,
            typingMs + other.typingMs,
            wordLen1 + other.wordLen1,
            wordLen2 + other.wordLen2,
            wordLen3 + other.wordLen3,
            wordLen4plus + other.wordLen4plus,
            corrections + other.corrections,
            candidateSelects + other.candidateSelects,
            firstChoiceSelects + other.firstChoiceSelects,
            candidatePageFlips + other.candidatePageFlips,
            List(CODE_LEN_BUCKETS) { i ->
                (codeLen.getOrNull(i) ?: 0L) + (other.codeLen.getOrNull(i) ?: 0L)
            },
        )
    }

    data class DayRecord(
        val total: Counters = Counters(),
        val schemes: Map<String, Counters> = emptyMap(),
        val hours: List<Long> = List(24) { 0L },
        val categories: Map<String, Long> = emptyMap(),
        /** 键盘热力：按键身份 → 次数（仅总量桶，不分方案桶）。 */
        val heat: Map<String, Long> = emptyMap(),
        /** 逐日主布局按键数：键盘名 → 次数（向前采集，热力网格跟多数布局走）。 */
        val layoutPresses: Map<String, Long> = emptyMap(),
    )

    data class PeriodStats(
        val total: Counters,
        val schemes: Map<String, Counters>,
        val hours: List<Long>,
        val categories: Map<String, Long>,
        /** 平均速度（字／分钟），无打字时长时为 null。 */
        val avgSpeed: Double?,
        /** 准确率推断值，无数据时为 null。 */
        val accuracy: Double?,
        /** 键盘热力聚合（全局量；方案过滤快照返回空表，不误归属）。 */
        val heat: Map<String, Long> = emptyMap(),
        /** 最近一次主布局按键的键盘名（未知为 null；只作热力网格选择提示）。 */
        val lastLayout: String? = null,
        /** 主布局按键数聚合（全局量；方案过滤快照返回空表，与热力同口径）。 */
        val layoutPresses: Map<String, Long> = emptyMap(),
    )

    /** 近 30 天汇总（对端录屏上卡）：窗口 today-29..today（含两端）。 */
    data class Summary30d(
        val chars: Long,
        val activeDays: Int,
        val avgCharsPerDay: Double,
        val typingMs: Long,
        /** 键准推断值，无数据时为 null。 */
        val accuracy: Double?,
        val corrections: Long,
    )

    /** 累计汇总（对端录屏下卡）：全部逐日记录。 */
    data class SummaryTotal(
        val chars: Long,
        val totalDays: Int,
        val avgCharsPerDay: Double,
        val typingMs: Long,
        /** 最长连续活跃天数（chars>0 的日连续）。 */
        val longestStreakDays: Int,
    )

    /** 活跃日历一格：日期（yyyyMMdd）、当日字数、深浅档（0 无，1–4 由浅入深）。 */
    data class ActivityDay(
        val dateKey: String,
        val chars: Long,
        val level: Int,
    )

    /** 速度样本：日期（yyyyMMdd）、当日速度（字／分钟）。 */
    data class SpeedSample(
        val dateKey: String,
        val speed: Double,
    )

    /** 第 3 项一次取全（展示层入口，单次加锁内算完）。 */
    data class GlobalStats(
        val summary30d: Summary30d,
        val summaryTotal: SummaryTotal,
        val peakDay: Pair<String, Long>?,
        val burstPeak15Chars: Long,
        val burstPeak15Date: String?,
        val burstPeak60Chars: Long,
        val burstPeak60Date: String?,
        val calendar: List<List<ActivityDay>>,
        val speedSamples: List<SpeedSample>,
        /** 累计诊断总量（全部逐日聚合，对端录屏「累计」口径）。 */
        val cumulativeTotal: Counters = Counters(),
        /** 累计类别计数（有效击键数来源，与 cumulativeTotal 同窗）。 */
        val cumulativeCategories: Map<String, Long> = emptyMap(),
        /** 累计字数最多的方案 id（诊断卡标题「累计·方案」；无数据为空串）。 */
        val cumulativeScheme: String = "",
        /** 全量热力（全部逐日聚合，布局切换两套网格共用）。 */
        val heat: Map<String, Long> = emptyMap(),
        /** 全量布局按键数（主布局，热力选择器标注各自累计）。 */
        val layoutPresses: Map<String, Long> = emptyMap(),
    )

    /**
     * 输入方案效率诊断（WO16 对齐对端录屏 12 项；均为本期全局量，与热力卡同口径，
     * 不受方案过滤影响——类别计数只存全局桶，见 diagnose）。
     * - 有效击键数＝输入＋空格＋选词三类按键数（产生输入的按键；删除／回车／
     *   切换／功能键不算。候选栏点选不走 noteKeyPress，不计入）。
     * - 键准＝有效击键数 ÷ 总击键数。
     * - 实际码长＝总击键数 ÷ 输入字数。
     * - 理论码长：无数据源（需方案侧理论平均码长，统计层拿不到），本类不含
     *   该项，界面显“—”，见施工单 16 差距。
     * - 次均字数＝输入字数 ÷ 上屏次数。
     * - 词组字占比＝（输入字数－单字提交数）÷ 输入字数。
     * - 首选命中率＝首选点选 ÷ 全部点选（点选时 index==0；native 分页模式
     *   下当页首项也计为首选，见 noteCandidateSelect）。
     * - 选重翻页率＝翻页次数 ÷ 全部点选。
     * 分母为 0 时对应比率为 null（界面显“—”）。
     */
    data class Diagnosis(
        val commits: Long,
        val chars: Long,
        val typingMs: Long,
        val keypresses: Long,
        val effectiveKeypresses: Long,
        val keyAccuracy: Double?,
        val actualCodeLength: Double?,
        val charsPerCommit: Double?,
        val phraseCharRatio: Double?,
        val firstChoiceRate: Double?,
        val pageFlipRate: Double?,
    )

    data class Rank(
        val name: String,
        val level: Int,
        /** 到下一段位的进度（0..1；已满级为 1）。 */
        val progress: Double,
        val xp: Long,
        val nextThreshold: Long?,
    )

    enum class Period { DAY, WEEK, MONTH, YEAR }

    /**
     * 段位阈值（终身字数）与名称：五阶（2026-10-29 Lee 决定，
     * 取代图示凡键境／初识键盘与旧七段位）。阈值取旧七段位表
     * 的合并边界：炼气＝萌新＋入门段（0–1999），筑基＝熟练段，
     * 金丹＝精通段，元婴＝专家＋大师段，化神＝传奇段（150000＋）。
     * 本映射为已定口径（2026-10-31）；不得编造用户数据。
     */
    private val RANK_TABLE = listOf(
        0L to "炼气期",
        2000L to "筑基期",
        8000L to "金丹期",
        20000L to "元婴期",
        150000L to "化神期",
    )

    /**
     * 键盘热力网格集（与屏上 QWERTY 网格完全对应，有界存储）：
     * 26 字母（小写归一化）＋中文／符号占位外的功能键标签。
     * 标点折叠：全角“，”→“，”，全角“。”→“.”；“/”本身。
     * 符号键无唯一动作身份（LayoutSwitch 目标不定），不映射；
     * T9 数字键等非网格键在 26 键布局下不映射（九宫格布局下
     * 另按 HEAT_GRID_T9 归集，见 heatKeyOf）。
     */
    val HEAT_GRID: List<List<String>> = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("shift", "z", "x", "c", "v", "b", "n", "m", "退格"),
        listOf("中文", "符号", "，", "空格", ".", "/", "回车"),
    )
    private val HEAT_KEYS: Set<String> = HEAT_GRID.flatten().toSet()

    /**
     * 九宫格热力网格（4 行 × 4 列；按 T9Keyboard 实际排布，侧栏不入格）。
     * Jime 九宫格没有 1／0 主键：行 0 以“分词”代替对端录屏里的 @/．键，
     * 行 3 以“123”代替对端录屏里的 123 键（切换数字盘），“。”、“中/英”
     * 取自对应键的实际标签；“换行”与“回车”是两个键（前者提交换行符，
     * 后者回车动作）。标签即 heatKeyOf 在九宫格布局下的返回值（大写
     * 字母组不做小写折叠，与 26 键网格的小写归一化不同）。
     */
    val HEAT_GRID_T9: List<List<String>> = listOf(
        listOf("分词", "ABC", "DEF", "退格"),
        listOf("GHI", "JKL", "MNO", "换行"),
        listOf("PQRS", "TUV", "WXYZ", "回车"),
        listOf("123", "。", "空格", "中/英"),
    )
    private val HEAT_KEYS_T9: Set<String> = HEAT_GRID_T9.flatten().toSet()

    /** 九宫格键盘名（T9Keyboard.NAME）。 */
    const val LAYOUT_T9 = "T9"

    /** 26 键键盘名（QwertyKeyboard.NAME）。 */
    const val LAYOUT_QWERTY = "Qwerty"

    /** 14 键键盘名（T14Keyboard.NAME）。 */
    const val LAYOUT_T14 = "T14"

    /** 15 键键盘名（T15Keyboard.NAME）。 */
    const val LAYOUT_T15 = "T15"

    /** 18 键键盘名（T18Keyboard.NAME）。 */
    const val LAYOUT_T18 = "T18"

    /** 主布局集：热力网格与布局按键数只跟这些键盘，数字／符号等过渡盘不带偏。 */
    val MAIN_LAYOUTS: List<String> =
        listOf(LAYOUT_QWERTY, LAYOUT_T9, LAYOUT_T14, LAYOUT_T15, LAYOUT_T18)

    /**
     * 紧凑布局热力身份：字母组标签带布局前缀（"T14:qw"），免得与
     * 26 键单字母、其他紧凑布局的同名组串计数；展示时经
     * [heatDisplayLabel] 去前缀。功能键（退格／空格／回车等）与
     * 九宫格同口径跨布局共用身份。
     */
    private fun compactHeatId(layout: String, label: String): String = "$layout:$label"

    /** 热力身份 → 展示标签（紧凑布局去前缀，其余原样）。 */
    fun heatDisplayLabel(heatKey: String): String =
        if (heatKey.startsWith("T14:") || heatKey.startsWith("T15:") ||
            heatKey.startsWith("T18:")
        ) {
            heatKey.substring(4)
        } else {
            heatKey
        }

    /**
     * 14／18 键字母组行：分组取 CompactLayoutGenerator（与
     * T14Keyboard／T18Keyboard.buildLayout 同源），行内键数与
     * buildLayout 的行切片一致（侧栏不入格）。
     */
    private fun compactHeatRows(
        layout: String,
        keyCount: Int,
        rowSizes: List<Int>,
    ): List<List<String>> {
        val groups = CompactLayoutGenerator.groupingFor(keyCount)?.groups.orEmpty()
        var index = 0
        return rowSizes.map { size ->
            List(size) { compactHeatId(layout, groups[index++].letters) }
        }
    }

    /** 14 键热力网格（行切片 4／5／5＋功能键，底行与 buildLayout 同序）。 */
    val HEAT_GRID_T14: List<List<String>> = compactHeatRows(LAYOUT_T14, 14, listOf(4, 5, 5))
        .let { rows ->
            listOf(
                rows[0] + "退格",
                rows[1] + "换行",
                rows[2] + "回车",
                listOf("123", ".", "空格", "中/英"),
            )
        }

    /** 18 键热力网格（行切片 5／6／7＋功能键，底行与 buildLayout 同序）。 */
    val HEAT_GRID_T18: List<List<String>> = compactHeatRows(LAYOUT_T18, 18, listOf(5, 6, 7))
        .let { rows ->
            listOf(
                rows[0] + "退格",
                rows[1] + "换行",
                rows[2] + "回车",
                listOf("123", ".", "空格", "中/英"),
            )
        }

    /**
     * 15 键热力网格：标签取 T15Keyboard.buildLayout 的键面文字
     * （mixedAlphabetKey 的 letters），行序与 buildLayout 一致
     * （侧栏不入格；清空／@／123／中英／空格／.／回车为功能键）。
     */
    val HEAT_GRID_T15: List<List<String>> = listOf(
        listOf("b", "p", "m", "rf", "ẑz").map { compactHeatId(LAYOUT_T15, it) } + "退格",
        listOf("d", "t", "n", "l", "ĉc").map { compactHeatId(LAYOUT_T15, it) } + "清空",
        listOf("gj", "kq", "hx", "yw", "ŝs").map { compactHeatId(LAYOUT_T15, it) } + "@",
        listOf("123", "中/英", "空格", ".", "回车"),
    )

    private val HEAT_KEYS_T14: Set<String> = HEAT_GRID_T14.flatten().toSet()
    private val HEAT_KEYS_T15: Set<String> = HEAT_GRID_T15.flatten().toSet()
    private val HEAT_KEYS_T18: Set<String> = HEAT_GRID_T18.flatten().toSet()

    /** 14／18 键：字母（点按首字母／长按次字母）→ 所属组热力身份。 */
    private fun compactLetterHeatIds(
        layout: String,
        keyCount: Int,
    ): Map<String, String> = buildMap {
        for (group in CompactLayoutGenerator.groupingFor(keyCount)?.groups.orEmpty()) {
            for (letter in group.letters) {
                put(letter.toString(), compactHeatId(layout, group.letters))
            }
        }
    }

    private val HEAT_LETTER_T14: Map<String, String> = compactLetterHeatIds(LAYOUT_T14, 14)
    private val HEAT_LETTER_T18: Map<String, String> = compactLetterHeatIds(LAYOUT_T18, 18)

    /**
     * 15 键：发送字母（mixedAlphabetKey 的 send）与长按提交字符
     * （digit）→ 键面标签热力身份，与 buildLayout 逐键对应。
     */
    private val HEAT_SEND_T15: Map<String, String> = mapOf(
        "q" to "b", "w" to "p", "e" to "m", "r" to "rf", "t" to "ẑz",
        "a" to "d", "s" to "t", "d" to "n", "f" to "l", "g" to "ĉc",
        "z" to "gj", "x" to "kq", "c" to "hx", "v" to "yw", "b" to "ŝs",
        "1" to "b", "2" to "p", "3" to "m", "4" to "rf", "5" to "ẑz",
        "6" to "d", "7" to "t", "8" to "n", "9" to "l",
        "&" to "gj", "*" to "kq", "^" to "hx", "#" to "yw", ";" to "ŝs",
    ).mapValues { compactHeatId(LAYOUT_T15, it.value) }

    /**
     * 按键盘名选热力网格：主布局各画自有网格，其余（含 null、
     * 数字／符号盘等过渡盘）回落 26 键网格。
     */
    fun heatGridForLayout(layout: String?): List<List<String>> = when (layout) {
        LAYOUT_T9 -> HEAT_GRID_T9
        LAYOUT_T14 -> HEAT_GRID_T14
        LAYOUT_T15 -> HEAT_GRID_T15
        LAYOUT_T18 -> HEAT_GRID_T18
        else -> HEAT_GRID
    }

    /**
     * 按键动作 → 热力身份（null＝不在网格集内，不记）。
     * layout 为按键时的键盘名（BaseKeyboard.name()）：T9 时按九宫格
     * 网格归集，否则按 26 键网格。九宫格分支只认九宫格网格内的标签：
     * 数字 2–9 归字母组（无 1／0 主键，1 不映射），“.”／“。”归“。”，
     * 换行键（CommitAction("\n")）归“换行”，分词键（短按发
     * KEYCODE_APOSTROPHE）归“分词”，?123 键归“123”，方案切换键
     * （RotateSchema）归“中/英”；其余动作（如符号盘切换、长按 1）
     * 不映射。26 键分支沿用旧口径（小写归一化；“。”折叠为“.”）。
     */
    fun heatKeyOf(action: KeyboardAction, layout: String? = null): String? {
        if (layout == LAYOUT_T9) return heatKeyOfT9(action)
        if (layout == LAYOUT_T14 || layout == LAYOUT_T15 || layout == LAYOUT_T18) {
            return heatKeyOfCompact(action, layout)
        }
        val raw: String = when (action) {
            is KeyboardAction.KeySequenceAction -> action.sequence
            is KeyboardAction.SpaceAction -> "空格"
            is KeyboardAction.BackspaceAction,
            is KeyboardAction.DeleteForwardAction -> "退格"
            is KeyboardAction.ReturnAction,
            is KeyboardAction.MultiReturnAction -> "回车"
            is KeyboardAction.CapsAction -> "shift"
            is KeyboardAction.LangSwitchAction -> "中文"
            is KeyboardAction.ToggleAsciiModeAction -> "中/英"
            else -> null
        } ?: return null
        val folded = when (raw) {
            "，" -> "，"
            "。" -> "."
            else -> raw.lowercase()
        }
        return folded.takeIf { it in HEAT_KEYS }
    }

    /** 九宫格布局的按键动作 → 热力身份（只认九宫格网格内的标签）。 */
    private fun heatKeyOfT9(action: KeyboardAction): String? {
        val key: String = when (action) {
            is KeyboardAction.KeySequenceAction -> when (action.sequence) {
                "2" -> "ABC"
                "3" -> "DEF"
                "4" -> "GHI"
                "5" -> "JKL"
                "6" -> "MNO"
                "7" -> "PQRS"
                "8" -> "TUV"
                "9" -> "WXYZ"
                ".", "。" -> "。"
                else -> return null
            }
            is KeyboardAction.SpaceAction -> "空格"
            is KeyboardAction.BackspaceAction,
            is KeyboardAction.DeleteForwardAction -> "退格"
            is KeyboardAction.ReturnAction,
            is KeyboardAction.MultiReturnAction -> "回车"
            is KeyboardAction.CommitAction ->
                if (action.text == "\n") "换行" else return null
            is KeyboardAction.KeyCodeAction ->
                if (action.keyCode == android.view.KeyEvent.KEYCODE_APOSTROPHE) {
                    "分词"
                } else {
                    return null
                }
            is KeyboardAction.LayoutSwitchAction ->
                if (action.target == "Number") "123" else return null
            is KeyboardAction.RotateSchema -> "中/英"
            else -> return null
        }
        return key.takeIf { it in HEAT_KEYS_T9 }
    }

    /**
     * 紧凑布局（14／15／18 键）的按键动作 → 热力身份（只认各自
     * 网格内的标签）：字母键按组／键面归集（点按与长按同键同格），
     * 句号键发 "." 归 "."，换行键（CommitAction("\n")）归"换行"，
     * 15 键清空键归"清空"、@ 键点按归"@"（长按 "0" 与 ĉc 键长按同发、动作不可区分，不归集），
     * ?123 键归"123"，方案切换键（RotateSchema）归"中/英"；
     * 其余动作不映射。
     */
    private fun heatKeyOfCompact(action: KeyboardAction, layout: String): String? {
        val keys = when (layout) {
            LAYOUT_T14 -> HEAT_KEYS_T14
            LAYOUT_T15 -> HEAT_KEYS_T15
            else -> HEAT_KEYS_T18
        }
        val key: String = when (action) {
            is KeyboardAction.KeySequenceAction -> when (layout) {
                LAYOUT_T14 -> HEAT_LETTER_T14[action.sequence]
                LAYOUT_T15 -> HEAT_SEND_T15[action.sequence]
                else -> HEAT_LETTER_T18[action.sequence]
            } ?: if (action.sequence == ".") "." else return null
            is KeyboardAction.CommitAction -> when {
                action.text == "\n" -> "换行"
                layout == LAYOUT_T15 && action.text == "@" -> "@"
                layout == LAYOUT_T15 -> HEAT_SEND_T15[action.text] ?: return null
                else -> return null
            }
            is KeyboardAction.ClearAction -> "清空"
            is KeyboardAction.SpaceAction -> "空格"
            is KeyboardAction.BackspaceAction,
            is KeyboardAction.DeleteForwardAction -> "退格"
            is KeyboardAction.ReturnAction,
            is KeyboardAction.MultiReturnAction -> "回车"
            is KeyboardAction.LayoutSwitchAction ->
                if (action.target == "Number") "123" else return null
            is KeyboardAction.RotateSchema -> "中/英"
            else -> return null
        }
        return key.takeIf { it in keys }
    }

    /** 打字时长累计：单次按键间隔超过它视为空闲，不计入。 */
    const val TYPING_GAP_CAP_MS = 5000L

    /** 最快速度参评门槛：单日字数低于它不参与最快统计。 */
    const val FASTEST_MIN_CHARS = 50L

    /** 码长分布档数：1..9 码与 10 码以上。 */
    const val CODE_LEN_BUCKETS = 10

    /** 爆发峰值窗口：15 秒爆发／60 秒持续（左开右闭）。 */
    const val BURST_WINDOW_15S_MS = 15_000L
    const val BURST_WINDOW_60S_MS = 60_000L

    const val STATS_FILE = "stats.json"
    const val FLUSH_DEBOUNCE_MS = 5000L

    /** 输入统计总开关偏好键（与键盘设置同文件，键名自带 input_stats 前缀隔离）。 */
    internal const val KEY_STATS_ENABLED = "input_stats.enabled"

    /**
     * 总开关缓存（默认开＝现行行为；关时 noteKeyPress/noteCommit
     * 直接返回，不记不落盘，已有数据仍可看／导出／清除）。
     */
    @Volatile
    internal var statsEnabled = true

    /**
     * 密码框门（安全审计 F-6b6a1305f8／F-3e2ee319e7）：当前字段为
     * 密码框时一切统计入口直接返回——按键热力会留下密码字母多重集，
     * 提交计数会留下密码长度。由服务在 onStartInput／onStartInputView
     * 按 InputFieldPolicy 喂入；结束输入时不清零，只由下一字段的
     * start 覆盖，免得排队中的密码提交在清零后被记上。
     */
    @Volatile
    internal var passwordFieldActive = false

    fun setPasswordFieldActive(active: Boolean) {
        passwordFieldActive = active
    }

    /** 门控监听强持有（SharedPreferences 弱持有监听，不持有会被 GC 掉）。 */
    private var gateListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** 仅测试用：直接置缓存（不写偏好）。 */
    fun setStatsEnabled(enabled: Boolean) {
        statsEnabled = enabled
    }

    /**
     * 生产用总开关写入（M3：设置页开关唯一写入方；此前只有读方，
     * 生产上统计永远关不掉）。写偏好并刷新缓存；默认开，调用方
     * 传 true 即现行行为。偏好变化时 [bindStatsGate] 的监听也会
     * 刷新缓存，两者写同一键。
     */
    fun setStatsEnabled(context: Context, enabled: Boolean) {
        setStatsEnabled(prefs(context), enabled)
    }

    /** JVM 可测的写入口径：写偏好并刷新缓存（与 [bindStatsGate] 监听同一键）。 */
    fun setStatsEnabled(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit { putBoolean(KEY_STATS_ENABLED, enabled) }
        statsEnabled = enabled
    }

    /** 读总开关现值（默认开＝现行行为；设置页开关初始态用）。 */
    fun isStatsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STATS_ENABLED, true)

    /** 绑定总开关到偏好：启动时读一次现值，之后键变化经监听刷新缓存。 */
    fun bindStatsGate(context: Context) {
        val prefs = prefs(context)
        statsEnabled = prefs.getBoolean(KEY_STATS_ENABLED, true)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == KEY_STATS_ENABLED) {
                statsEnabled = changed.getBoolean(KEY_STATS_ENABLED, true)
            }
        }
        gateListener = listener
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(KeyboardManager.PREFS_NAME, Context.MODE_PRIVATE)

    internal var clockMs: () -> Long = { SystemClock.elapsedRealtime() }
    internal var wallMs: () -> Long = { System.currentTimeMillis() }

    private val lock = Any()
    private var statsDir: File? = null
    private var days: MutableMap<String, DayRecord> = mutableMapOf()
    private var lifetimeChars: Long = 0L
    /** 清除极速记录的基线日（yyyyMMdd，可空＝无基线）；该日及之前不参评。 */
    private var fastestBaseline: String? = null
    private var currentScheme: String = ""
    /** 最近一次主布局按键的键盘名（只跟 MAIN_LAYOUTS；过渡盘不带偏）。 */
    private var lastLayout: String? = null
    /** 爆发峰值：提交事件队列（墙钟，字数），只留 60s 窗内。 */
    private var burstEvents: ArrayDeque<Pair<Long, Long>> = ArrayDeque()
    private var burstPeak15Chars: Long = 0L
    private var burstPeak15Date: String? = null
    private var burstPeak60Chars: Long = 0L
    private var burstPeak60Date: String? = null
    /** 本次上屏前已敲的有效击键数（码长分布采集，上屏后清零）。 */
    private var keysSinceCommit: Long = 0L
    private var lastKeyMs: Long = 0L

    /** 未消耗的删除事件时刻（elapsedRealtime 毫秒；0＝无待消耗删除）。 */
    private var pendingDeleteMs: Long = 0L

    /** 文字输入类别：误触修正只认这类按键（回车／切换／功能不算输入）。 */
    private val INPUT_TEXT_CATEGORIES = setOf(
        Category.INPUT, Category.SPACE, Category.CANDIDATE,
    )

    private val schedulerLazy = lazy {
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "input-stats-writer").apply { isDaemon = true }
        }
    }
    private var pendingFlush: ScheduledFuture<*>? = null
    private var lastFlushRequestMs: Long = 0L

    /** 应用启动时调用一次（filesDir 锚定存储目录，并读回已有数据）。 */
    fun configure(filesDir: File) {
        synchronized(lock) {
            statsDir = File(filesDir, "input_stats")
            loadLocked()
        }
    }

    /** 当前方案（状态管理器在方案变化时调用；未知时传 ""）。 */
    fun setScheme(schemeId: String) {
        synchronized(lock) { currentScheme = schemeId }
    }

    /**
     * 按键计数（BaseKeyboard.onAction 入口）：每次分发记 1 次
     * 按键；语音拖动探针不算按键；删除类动作另记删除数。
     * layout 为按键时的键盘名（BaseKeyboard.name()）：主布局
     * 时更新 lastLayout（热力网格选择提示），数字／符号等过渡盘
     * 不带偏；热力按该布局的网格归集（见 heatKeyOf）。
     */
    fun noteKeyPress(action: KeyboardAction, layout: String? = null) {
        if (!statsEnabled || passwordFieldActive) return
        if (action is KeyboardAction.VoiceDragPosition ||
            action is KeyboardAction.VoiceDragUp ||
            // 退格左拖分相动作不记按键统计（一段拖删只是一次删除，
            // 逐档 UPDATE 记账会把删除次数与热力刷爆）。
            action is KeyboardAction.SwipeDeleteCharsAction
        ) {
            return
        }
        val now = clockMs()
        val hour = hourOfDay()
        synchronized(lock) {
            val gap = if (lastKeyMs > 0L) now - lastKeyMs else -1L
            lastKeyMs = now
            val typingAdd = if (gap in 1..TYPING_GAP_CAP_MS) gap else 0L
            val isDelete = action is KeyboardAction.BackspaceAction ||
                action is KeyboardAction.DeleteForwardAction
            val cat = categoryOf(action)
            // 误触修正：删除事件只记一次——删除刷新待消耗时刻；
            // 其后 5000ms 内的首个文字输入按键记 1 次并消耗；
            // 超窗自动过期；回车／切换／功能键不消耗。
            var correctionsAdd = 0L
            if (isDelete) {
                pendingDeleteMs = now
            } else {
                if (pendingDeleteMs > 0L && now - pendingDeleteMs > TYPING_GAP_CAP_MS) {
                    pendingDeleteMs = 0L
                }
                if (pendingDeleteMs > 0L && cat in INPUT_TEXT_CATEGORIES) {
                    correctionsAdd = 1
                    pendingDeleteMs = 0L
                }
            }
            if (layout in MAIN_LAYOUTS) {
                lastLayout = layout
            }
            if (gap > TYPING_GAP_CAP_MS) keysSinceCommit = 0L
            if (cat in INPUT_TEXT_CATEGORIES) keysSinceCommit += 1
            updateLocked(
                commitsAdd = 0,
                charsAdd = 0,
                keypressesAdd = 1,
                deletesAdd = if (isDelete) 1 else 0,
                typingAdd = typingAdd,
                hour = hour,
                category = cat,
                correctionsAdd = correctionsAdd,
                heatKey = heatKeyOf(action, layout),
                layoutPress = if (layout in MAIN_LAYOUTS) layout else null,
            )
        }
        scheduleFlush()
    }

    /**
     * 候选点选计数（RimeEngine.selectCandidate 入口）：只计 Rime 常规
     * 候选（type 为空；imePrediction 等合成候选不计）；isFirstChoice
     * 为点选时 index==0。native 分页模式下 index 是当页内的序号，
     * 当页首项也会被计为首选（点选入口拿不到可靠页码，见施工单 16
     * 差距）；数字键选词走引擎内部，不经此入口，不计。
     */
    fun noteCandidateSelect(isFirstChoice: Boolean) {
        if (!statsEnabled || passwordFieldActive) return
        synchronized(lock) {
            keysSinceCommit += 1
            updateLocked(
                commitsAdd = 0,
                charsAdd = 0,
                keypressesAdd = 0,
                deletesAdd = 0,
                typingAdd = 0,
                hour = hourOfDay(),
                category = null,
                candidateSelectsAdd = 1,
                firstChoiceSelectsAdd = if (isFirstChoice) 1 else 0,
            )
        }
        scheduleFlush()
    }

    /** 候选翻页计数（RimeEngine.pageCandidates 统一入口，用户翻页记 1 次）。 */
    fun noteCandidatePageFlip() {
        if (!statsEnabled || passwordFieldActive) return
        synchronized(lock) {
            updateLocked(
                commitsAdd = 0,
                charsAdd = 0,
                keypressesAdd = 0,
                deletesAdd = 0,
                typingAdd = 0,
                hour = hourOfDay(),
                category = null,
                candidatePageFlipsAdd = 1,
            )
        }
        scheduleFlush()
    }

    /**
     * 输入方案效率诊断（纯函数；WO16 对齐对端录屏 12 项，见 Diagnosis）。
     * 入参为本期全局量：total 为周期总计数，categories 为周期类别
     * 计数（键名为 Category.name）。理论码长无数据源，本函数不算，
     * 界面显“—”。
     */
    fun diagnose(total: Counters, categories: Map<String, Long>): Diagnosis {
        val effective = (categories[Category.INPUT.name] ?: 0L) +
            (categories[Category.SPACE.name] ?: 0L) +
            (categories[Category.CANDIDATE.name] ?: 0L)
        return Diagnosis(
            commits = total.commits,
            chars = total.chars,
            typingMs = total.typingMs,
            keypresses = total.keypresses,
            effectiveKeypresses = effective,
            keyAccuracy = if (total.keypresses > 0L) {
                (effective.toDouble() / total.keypresses).coerceIn(0.0, 1.0)
            } else {
                null
            },
            actualCodeLength = if (total.chars > 0L) {
                total.keypresses.toDouble() / total.chars
            } else {
                null
            },
            charsPerCommit = if (total.commits > 0L) {
                total.chars.toDouble() / total.commits
            } else {
                null
            },
            phraseCharRatio = if (total.chars > 0L) {
                // 脏数据（如外部导入 wordLen1 > chars）时比值会出 [0,1]，
                // 钳到 [0,1]，不在界面上显示负百分比。
                ((total.chars - total.wordLen1).toDouble() / total.chars).coerceIn(0.0, 1.0)
            } else {
                null
            },
            firstChoiceRate = if (total.candidateSelects > 0L) {
                (total.firstChoiceSelects.toDouble() / total.candidateSelects).coerceIn(0.0, 1.0)
            } else {
                null
            },
            pageFlipRate = if (total.candidateSelects > 0L) {
                total.candidatePageFlips.toDouble() / total.candidateSelects
            } else {
                null
            },
        )
    }

    /**
     * 提交计数（MessageHandler 的 Commit 处理）：提交次数＋字数＋
     * 词长分档（提交串长度：1／2／3／4以上；空串不记）。
     */
    fun noteCommit(text: String) {
        if (!statsEnabled || passwordFieldActive) return
        if (text.isEmpty()) return
        val hour = hourOfDay()
        val wordLenBucket = when (text.length) {
            1 -> 0
            2 -> 1
            3 -> 2
            else -> 3
        }
        synchronized(lock) {
            val codeLenBucket = if (keysSinceCommit > 0L) {
                (keysSinceCommit - 1).coerceAtMost((CODE_LEN_BUCKETS - 1).toLong()).toInt()
            } else {
                -1
            }
            keysSinceCommit = 0L
            updateLocked(
                codeLenBucket = codeLenBucket,
                commitsAdd = 1,
                charsAdd = text.length.toLong(),
                keypressesAdd = 0,
                deletesAdd = 0,
                typingAdd = 0,
                hour = hour,
                category = null,
                wordLenBucket = wordLenBucket,
            )
            // 爆发峰值：记提交事件（墙钟，60s 队列），窗内字数刷新峰值。
            val nowWall = wallMs()
            burstEvents.addLast(nowWall to text.length.toLong())
            while (burstEvents.isNotEmpty() &&
                burstEvents.first().first <= nowWall - BURST_WINDOW_60S_MS
            ) {
                burstEvents.removeFirst()
            }
            val (w15, w60) = burstWindowSums(burstEvents, nowWall)
            if (w15 > burstPeak15Chars) {
                burstPeak15Chars = w15
                burstPeak15Date = dayKeyOf(nowWall)
            }
            if (w60 > burstPeak60Chars) {
                burstPeak60Chars = w60
                burstPeak60Date = dayKeyOf(nowWall)
            }
            lifetimeChars += text.length
        }
        scheduleFlush()
    }

    /** 退格左拖整段删除记一次删除（不逐档记）；门控同 noteKeyPress。 */
    fun noteSwipeDelete() {
        if (!statsEnabled || passwordFieldActive) return
        synchronized(lock) {
            pendingDeleteMs = clockMs()
            updateLocked(
                commitsAdd = 0,
                charsAdd = 0,
                keypressesAdd = 1,
                deletesAdd = 1,
                typingAdd = 0,
                hour = hourOfDay(),
                category = Category.DELETE,
            )
        }
        scheduleFlush()
    }

    /** 立即落盘（窗口 detach 与关机路径用）。 */
    fun flush() {
        // 锁内只取快照（复制 days 表引用集＋标量），全量 JSON
        // 序列化移到锁外：原先 serializeLocked 在锁内拼完整份
        // 逐日 JSON，防抖落盘撞上恢复打字时按键在 noteKeyPress
        // 同锁上排队。DayRecord 写入时整份替换、内部集合写前
        // 复制，快照在锁外只读安全。
        val (dir, snapshot) = synchronized(lock) {
            pendingFlush?.cancel(false)
            pendingFlush = null
            statsDir to serializeSnapshotLocked()
        }
        if (dir == null) return
        val text = serialize(snapshot)
        runCatching {
            AtomicFiles.writeAtomically(dir, STATS_FILE, text)
        }.onFailure {
            DiagLog.w(
                "stats", "stats_save_failed",
                mapOf("error" to it.javaClass.simpleName),
            )
        }
    }

    /** 周期聚合（scheme 为 null = 全部方案，否则只取该方案桶）。 */
    fun snapshot(period: Period, scheme: String? = null): PeriodStats {
        val keys = periodDayKeys(period)
        var total = Counters()
        val schemeTotals = mutableMapOf<String, Counters>()
        val hours = MutableList(24) { 0L }
        val categories = mutableMapOf<String, Long>()
        val heat = mutableMapOf<String, Long>()
        val layoutPresses = mutableMapOf<String, Long>()
        var layoutSnapshot: String? = null
        synchronized(lock) {
            layoutSnapshot = lastLayout
            for (key in keys) {
                val day = days[key] ?: continue
                if (scheme == null) {
                    total += day.total
                    for ((id, c) in day.schemes) {
                        schemeTotals[id] = (schemeTotals[id] ?: Counters()) + c
                    }
                    for (i in 0 until 24) hours[i] += day.hours[i]
                    for ((cat, n) in day.categories) {
                        categories[cat] = (categories[cat] ?: 0L) + n
                    }
                    for ((hk, n) in day.heat) {
                        heat[hk] = (heat[hk] ?: 0L) + n
                    }
                    for ((lp, n) in day.layoutPresses) {
                        layoutPresses[lp] = (layoutPresses[lp] ?: 0L) + n
                    }
                } else {
                    val c = day.schemes[scheme] ?: continue
                    total += c
                    schemeTotals[scheme] = (schemeTotals[scheme] ?: Counters()) + c
                }
            }
        }
        val avgSpeed = if (total.typingMs > 0L) {
            total.chars * 60_000.0 / total.typingMs
        } else {
            null
        }
        val accuracy = if (total.chars + total.deletes > 0L) {
            total.chars.toDouble() / (total.chars + total.deletes)
        } else {
            null
        }
        return PeriodStats(
            total, schemeTotals, hours, categories, avgSpeed, accuracy, heat, layoutSnapshot,
            layoutPresses,
        )
    }

    /** 本周期内各方案 id（仪表盘方案筛选器用）。 */
    fun schemeIds(period: Period): List<String> {
        val keys = periodDayKeys(period)
        val ids = mutableSetOf<String>()
        synchronized(lock) {
            for (key in keys) {
                days[key]?.schemes?.keys?.let { ids += it }
            }
        }
        return ids.sorted()
    }

    /** 最快单日速度（字／分钟），无合格单日时为 null。 */
    fun fastestDaySpeed(): Double? {
        var best: Double? = null
        synchronized(lock) {
            val baseline = fastestBaseline
            for ((key, day) in days) {
                if (baseline != null && key <= baseline) continue
                if (day.total.chars < FASTEST_MIN_CHARS || day.total.typingMs <= 0L) continue
                val speed = day.total.chars * 60_000.0 / day.total.typingMs
                if (best == null || speed > best!!) best = speed
            }
        }
        return best
    }

    // ---- 第 3 项纯函数（days 传入，方便单测手算夹具） ----

    /** 近 30 天汇总：窗口 today-29..today（含两端）；活跃天＝chars>0 的日。 */
    fun summaryLast30Days(days: Map<String, DayRecord>, todayKey: String): Summary30d {
        var chars = 0L
        var typingMs = 0L
        var deletes = 0L
        var corrections = 0L
        var activeDays = 0
        for (key in lastNDayKeys(todayKey, 30)) {
            val c = days[key]?.total ?: continue
            if (c.chars > 0L) activeDays++
            chars += c.chars
            typingMs += c.typingMs
            deletes += c.deletes
            corrections += c.corrections
        }
        return Summary30d(
            chars = chars,
            activeDays = activeDays,
            avgCharsPerDay = if (activeDays > 0) chars.toDouble() / activeDays else 0.0,
            typingMs = typingMs,
            accuracy = if (chars + deletes > 0L) chars.toDouble() / (chars + deletes) else null,
            corrections = corrections,
        )
    }

    /** 累计汇总：全部逐日记录；总天数＝活跃天；最长连续按日历相邻算。 */
    fun summaryTotal(days: Map<String, DayRecord>): SummaryTotal {
        var chars = 0L
        var typingMs = 0L
        val activeKeys = days.entries
            .filter { it.value.total.chars > 0L }
            .map { it.key }
            .sorted()
        for ((_, day) in days) {
            chars += day.total.chars
            typingMs += day.total.typingMs
        }
        var longest = 0
        var run = 0
        var prev: Calendar? = null
        for (key in activeKeys) {
            val cal = parseDateKey(key)
            run = if (prev != null && isNextDay(prev, cal)) run + 1 else 1
            longest = maxOf(longest, run)
            prev = cal
        }
        return SummaryTotal(
            chars = chars,
            totalDays = activeKeys.size,
            avgCharsPerDay = if (activeKeys.isNotEmpty()) chars.toDouble() / activeKeys.size else 0.0,
            typingMs = typingMs,
            longestStreakDays = longest,
        )
    }

    /** 主页徽标连续天数：含今天（今天未打字则自昨天起）向前连续 chars>0 的天数。 */
    fun homeStreakDays(days: Map<String, DayRecord>, todayKey: String): Int {
        var streak = 0
        val cal = parseDateKey(todayKey)
        if ((days[todayKey]?.total?.chars ?: 0L) <= 0L) cal.add(Calendar.DAY_OF_MONTH, -1)
        while (true) {
            val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.time)
            if ((days[key]?.total?.chars ?: 0L) <= 0L) break
            streak++
            cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return streak
    }

    /** 主页连续天数（实例入口，锁内取快照）。 */
    fun homeStreakDays(): Int = synchronized(lock) {
        homeStreakDays(days, dayKeyOf(wallMs()))
    }

    /** 单日最高字数（日期，字数）；平局取最早一日；无字返回 null。 */
    fun peakDayChars(days: Map<String, DayRecord>): Pair<String, Long>? {
        var bestKey: String? = null
        var bestChars = 0L
        for ((key, day) in days) {
            val chars = day.total.chars
            if (chars > bestChars ||
                (chars == bestChars && chars > 0L && (bestKey == null || key < bestKey))
            ) {
                bestKey = key
                bestChars = chars
            }
        }
        return bestKey?.to(bestChars)
    }

    /**
     * 活跃日历：52 周×7 天（周一开头），末周含 today；5 档按窗口内
     * 日最大字数的四分位（0 无，1–4 由浅入深）。
     */
    fun activityCalendar(days: Map<String, DayRecord>, todayKey: String): List<List<ActivityDay>> {
        val today = parseDateKey(todayKey)
        val end = today.clone() as Calendar
        end.add(Calendar.DAY_OF_YEAR, (Calendar.SUNDAY + 7 - end.get(Calendar.DAY_OF_WEEK)) % 7)
        val start = end.clone() as Calendar
        start.add(Calendar.DAY_OF_YEAR, -363)
        val window = mutableListOf<Pair<String, Long>>()
        var maxChars = 0L
        val cal = start.clone() as Calendar
        repeat(364) {
            val key = formatDateKey(cal)
            val chars = days[key]?.total?.chars ?: 0L
            window.add(key to chars)
            if (chars > maxChars) maxChars = chars
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        fun level(chars: Long): Int {
            if (chars <= 0L || maxChars <= 0L) return 0
            return when {
                chars <= maxChars * 0.25 -> 1
                chars <= maxChars * 0.5 -> 2
                chars <= maxChars * 0.75 -> 3
                else -> 4
            }
        }
        return window.chunked(7).map { week ->
            week.map { (key, chars) -> ActivityDay(key, chars, level(chars)) }
        }
    }

    /** 速度样本：chars≥50 且 typingMs>0 的日，按日期升序，取最近 50 个。 */
    fun speedSamples(days: Map<String, DayRecord>): List<SpeedSample> =
        days.entries
            .filter { it.value.total.chars >= FASTEST_MIN_CHARS && it.value.total.typingMs > 0L }
            .sortedBy { it.key }
            .takeLast(50)
            .map { (key, day) ->
                SpeedSample(key, day.total.chars * 60_000.0 / day.total.typingMs)
            }

    /** 速度趋势均值：（近 10 次均值，近 50 次均值）；无样本时均为 null。 */
    fun speedTrendAverages(samples: List<SpeedSample>): Pair<Double?, Double?> {
        if (samples.isEmpty()) return null to null
        val last10 = samples.takeLast(10)
        val avg10 = last10.sumOf { it.speed } / last10.size
        val avg50 = samples.sumOf { it.speed } / samples.size
        return avg10 to avg50
    }

    /** 速度区间分布：9 档计数 [<50, 50, 60, 70, 80, 90, 100, 110, 120+）。 */
    fun speedDistribution(samples: List<SpeedSample>): List<Int> {
        val counts = MutableList(9) { 0 }
        for (s in samples) {
            val bucket = when {
                s.speed < 50.0 -> 0
                s.speed < 60.0 -> 1
                s.speed < 70.0 -> 2
                s.speed < 80.0 -> 3
                s.speed < 90.0 -> 4
                s.speed < 100.0 -> 5
                s.speed < 110.0 -> 6
                s.speed < 120.0 -> 7
                else -> 8
            }
            counts[bucket]++
        }
        return counts
    }

    /** 爆发窗内字数：（15s 窗，60s 窗）；窗口左开右闭。 */
    fun burstWindowSums(events: List<Pair<Long, Long>>, nowMs: Long): Pair<Long, Long> {
        var w15 = 0L
        var w60 = 0L
        for ((ms, chars) in events) {
            if (ms > nowMs - BURST_WINDOW_60S_MS && ms <= nowMs) w60 += chars
            if (ms > nowMs - BURST_WINDOW_15S_MS && ms <= nowMs) w15 += chars
        }
        return w15 to w60
    }

    /**
     * 当期主布局：布局按键数多者胜；平票用 lastLayout；皆无则 null
     * （展示层按 26 键网格画，与 heatGridForLayout 的默认一致）。
     */
    fun dominantLayout(layoutPresses: Map<String, Long>, lastLayout: String?): String? {
        val max = MAIN_LAYOUTS.maxOf { layoutPresses[it] ?: 0L }
        if (max <= 0L) return lastLayout?.takeIf { it in MAIN_LAYOUTS }
        val winners = MAIN_LAYOUTS.filter { (layoutPresses[it] ?: 0L) == max }
        if (winners.size == 1) return winners[0]
        return lastLayout?.takeIf { it in winners }
    }

    /**
     * 热力格键面变体（皮肤上色用）：按键盘代码里的实际变体定——
     * 九宫格字母组与分词是 Normal（segmentKey 的 AltText 无 variant
     * 参数，取默认 Normal），退格／换行／123／。／空格／中英是
     * Alternative；26 键字母是 Normal，shift（capsLockKey）／退格／
     * 中文（schemaSwitchKey）／符号／行内标点“，”“.”／空格是
     * Alternative，“/”是字母键 alt 标点（Normal）；回车跟
     * returnVariant；布局未知按 26 键。
     */
    fun heatKeyVariant(
        label: String,
        layout: String?,
        returnVariant: KeyDef.Appearance.Variant,
    ): KeyDef.Appearance.Variant {
        if (label == "回车") return returnVariant
        if (layout == LAYOUT_T9) {
            return when (label) {
                "退格", "换行", "123", "。", "空格", "中/英" ->
                    KeyDef.Appearance.Variant.Alternative
                else -> KeyDef.Appearance.Variant.Normal
            }
        }
        if (layout == LAYOUT_T14 || layout == LAYOUT_T15 || layout == LAYOUT_T18) {
            // 紧凑布局字母组（compactAlphabetKey／mixedAlphabetKey 的
            // AltText 无 variant 参数）是 Normal；功能键预设均为
            // Alternative（backspaceKey／newlineKey／layoutSwitchKey／
            // peroidKey／spaceKey／schemaSwitchKey／clearKey／zeroKey）。
            return when (label) {
                "退格", "换行", "123", ".", "空格", "中/英", "清空", "@" ->
                    KeyDef.Appearance.Variant.Alternative
                else -> KeyDef.Appearance.Variant.Normal
            }
        }
        return when (label) {
            "shift", "退格", "中文", "符号", "，", ".", "空格" ->
                KeyDef.Appearance.Variant.Alternative
            else -> KeyDef.Appearance.Variant.Normal
        }
    }

    /** 15 秒爆发峰值（字数）。 */
    fun burstPeak15Chars(): Long = synchronized(lock) { burstPeak15Chars }

    /** 15 秒爆发峰值日期（yyyyMMdd）。 */
    fun burstPeak15Date(): String? = synchronized(lock) { burstPeak15Date }

    /** 60 秒持续峰值（字数）。 */
    fun burstPeak60Chars(): Long = synchronized(lock) { burstPeak60Chars }

    /** 60 秒持续峰值日期（yyyyMMdd）。 */
    fun burstPeak60Date(): String? = synchronized(lock) { burstPeak60Date }

    /** 第 3 项一次取全（展示层入口，单次加锁内算完）。 */
    fun globalStats(): GlobalStats = synchronized(lock) {
        val todayKey = dayKeyOf(wallMs())
        var cumulative = Counters()
        val cumulativeCategories = mutableMapOf<String, Long>()
        val schemeChars = mutableMapOf<String, Long>()
        val heatAll = mutableMapOf<String, Long>()
        val layoutAll = mutableMapOf<String, Long>()
        for (day in days.values) {
            cumulative += day.total
            for ((cat, n) in day.categories) {
                cumulativeCategories[cat] = (cumulativeCategories[cat] ?: 0L) + n
            }
            for ((id, c) in day.schemes) {
                schemeChars[id] = (schemeChars[id] ?: 0L) + c.chars
            }
            for ((k, n) in day.heat) heatAll[k] = (heatAll[k] ?: 0L) + n
            for ((k, n) in day.layoutPresses) layoutAll[k] = (layoutAll[k] ?: 0L) + n
        }
        GlobalStats(
            summaryLast30Days(days, todayKey),
            summaryTotal(days),
            peakDayChars(days),
            burstPeak15Chars,
            burstPeak15Date,
            burstPeak60Chars,
            burstPeak60Date,
            activityCalendar(days, todayKey),
            speedSamples(days),
            cumulativeTotal = cumulative,
            cumulativeCategories = cumulativeCategories,
            cumulativeScheme = schemeChars.maxByOrNull { it.value }?.key ?: "",
            heat = heatAll,
            layoutPresses = layoutAll,
        )
    }

    /** 趋势双曲线：近 [window] 次滚动均值序列（不足窗时用已有样本均值）。 */
    fun speedRollingAverages(samples: List<SpeedSample>, window: Int): List<Double> =
        samples.indices.map { i ->
            val from = maxOf(0, i - window + 1)
            val slice = samples.subList(from, i + 1)
            slice.sumOf { it.speed } / slice.size
        }

    /** 清除极速记录：仅把基线日推进到当日，其余数据不动。 */
    fun clearFastest() {
        synchronized(lock) {
            fastestBaseline = dayKeyOf(wallMs())
        }
        flush()
    }

    /** 展示层用：某段位的下限阈值（防展示层另抄一份阈值表漂移）。 */
    internal fun stageFloor(level: Int): Long =
        RANK_TABLE.getOrNull(level)?.first ?: 0L

    /** 生涯段位（终身字数驱动，清统计不影响）。 */
    fun rank(): Rank {
        val xp = synchronized(lock) { lifetimeChars }
        var level = 0
        for (i in RANK_TABLE.indices) {
            if (xp >= RANK_TABLE[i].first) level = i
        }
        val cur = RANK_TABLE[level].first
        val next = RANK_TABLE.getOrNull(level + 1)?.first
        val progress = if (next == null) {
            1.0
        } else {
            (xp - cur).toDouble() / (next - cur)
        }
        return Rank(RANK_TABLE[level].second, level, progress, xp, next)
    }

    /** 清统计：只清周期数据，终身字数与段位保留；爆发峰值是活动记录，同清。 */
    fun clearPeriods() {
        synchronized(lock) {
            days.clear()
            lastKeyMs = 0L
            pendingDeleteMs = 0L
            burstEvents.clear()
            burstPeak15Chars = 0L
            burstPeak15Date = null
            burstPeak60Chars = 0L
            burstPeak60Date = null
            keysSinceCommit = 0L
        }
        flush()
    }

    /**
     * 应用重置用全清（F-272c3c9ef9）：与 [clearPeriods] 不同，
     * 终身字数、基线、最近布局一并清，回到默认安装状态；内存
     * 清空并取消待落盘任务，磁盘 stats.json 及损坏隔离文件一并
     * 删除。总开关随偏好清空回默认开，缓存同步回 true。
     * @return 磁盘文件已删或本不存在为 true；删失败为 false，
     * 调用方据此把重置判失败，不报假成功。
     */
    fun clearAllForReset(filesDir: File): Boolean {
        val dir = synchronized(lock) {
            days.clear()
            lifetimeChars = 0L
            fastestBaseline = null
            lastLayout = null
            currentScheme = ""
            lastKeyMs = 0L
            pendingDeleteMs = 0L
            pendingFlush?.cancel(false)
            pendingFlush = null
            burstEvents.clear()
            burstPeak15Chars = 0L
            burstPeak15Date = null
            burstPeak60Chars = 0L
            burstPeak60Date = null
            keysSinceCommit = 0L
            statsDir ?: File(filesDir, "input_stats")
        }
        statsEnabled = true
        val files = dir.listFiles { f ->
            f.name == STATS_FILE || f.name.startsWith("$STATS_FILE.corrupt-")
        } ?: return !dir.exists()
        return files.all { !it.exists() || it.delete() }
    }

    /** 统计信息校验：现状态序列化后回读解析，结构合法且终身字数一致为 true。 */
    fun verifyIntegrity(): Boolean = synchronized(lock) {
        // 优先校验磁盘文件本身；无文件时校验内存序列化往返。
        val file = statsDir?.let { File(it, STATS_FILE) }
        val text = if (file != null && file.isFile) {
            runCatching { file.readText() }.getOrNull() ?: return@synchronized false
        } else {
            serializeLocked()
        }
        val parsed = parseLocked(text) ?: return@synchronized false
        parsed.lifetimeChars == lifetimeChars && parsed.days.size == days.size
    }

    /** 导出整份状态 JSON（分享／备份用，不含任何输入内容）。 */
    fun exportJson(): String = synchronized(lock) { serializeLocked() }

    /**
     * 导入整份状态 JSON：version＝1 且结构合法时替换现有数据
     * 并落盘，返回 true；非法时拒绝且不改动现有数据，返回 false。
     */
    fun importJson(text: String): Boolean {
        val parsed = parseLocked(text) ?: return false
        synchronized(lock) {
            days = parsed.days
            lifetimeChars = parsed.lifetimeChars
            fastestBaseline = parsed.fastestBaseline
            lastLayout = parsed.lastLayout
            burstPeak15Chars = parsed.burstPeak15Chars
            burstPeak15Date = parsed.burstPeak15Date
            burstPeak60Chars = parsed.burstPeak60Chars
            burstPeak60Date = parsed.burstPeak60Date
            keysSinceCommit = 0L
            // 导入的爆发事件队列不重建（峰值已落盘，队列只作 60s 窗内增量）。
            burstEvents.clear()
        }
        flush()
        return true
    }

    /** 仅测试用：清全部内存状态（含统计目录指针与总开关缓存，不碰磁盘文件）。 */
    internal fun resetForTest() {
        synchronized(lock) {
            days.clear()
            lifetimeChars = 0L
            fastestBaseline = null
            lastLayout = null
            currentScheme = ""
            lastKeyMs = 0L
            pendingDeleteMs = 0L
            pendingFlush?.cancel(false)
            pendingFlush = null
            statsDir = null
            burstEvents.clear()
            burstPeak15Chars = 0L
            burstPeak15Date = null
            burstPeak60Chars = 0L
            burstPeak60Date = null
            keysSinceCommit = 0L
        }
        statsEnabled = true
        passwordFieldActive = false
        minuteCache = null
    }

    // ---- 内部 ----

    private fun categoryOf(action: KeyboardAction): Category = when (action) {
        is KeyboardAction.SpaceAction -> Category.SPACE
        is KeyboardAction.BackspaceAction,
        is KeyboardAction.DeleteForwardAction -> Category.DELETE
        is KeyboardAction.ReturnAction,
        is KeyboardAction.MultiReturnAction -> Category.ENTER
        is KeyboardAction.SelectCandidatePinYin -> Category.CANDIDATE
        is KeyboardAction.LayoutSwitchAction,
        is KeyboardAction.RotateSchema,
        is KeyboardAction.SwitchSchemaByValue,
        is KeyboardAction.SelectSchema,
        is KeyboardAction.LangSwitchAction,
        is KeyboardAction.ToggleAsciiModeAction -> Category.SWITCH
        is KeyboardAction.KeySequenceAction,
        is KeyboardAction.CommitAction,
        is KeyboardAction.LiteralCommitAction -> Category.INPUT
        else -> Category.FUNCTION
    }

    /**
     * 分钟级日期缓存（按键热路径）：每键原先各建一个 Calendar
     * （hourOfDay）与一个 SimpleDateFormat（dayKeyOf），两者构造
     * 都不便宜；同一分钟内日期键与小时恒定，按分钟桶缓存。
     * 时区在同一分钟内变更时至多滞后一分钟，与落盘防抖同量级。
     */
    @Volatile
    private var minuteCache: Triple<Long, String, Int>? = null

    private fun dayKeyAndHour(timeMs: Long): Pair<String, Int> {
        val bucket = Math.floorDiv(timeMs, 60_000L)
        minuteCache?.let { (cachedBucket, dayKey, hour) ->
            if (cachedBucket == bucket) return dayKey to hour
        }
        val cal = Calendar.getInstance()
        cal.timeInMillis = timeMs
        val dayKey = "%04d%02d%02d".format(
            Locale.US,
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH),
        )
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        minuteCache = Triple(bucket, dayKey, hour)
        return dayKey to hour
    }

    private fun hourOfDay(): Int = dayKeyAndHour(wallMs()).second

    private fun dayKeyOf(timeMs: Long): String = dayKeyAndHour(timeMs).first

    private fun parseDateKey(key: String): Calendar {
        val cal = Calendar.getInstance()
        cal.time = SimpleDateFormat("yyyyMMdd", Locale.US).parse(key) ?: Date(0L)
        return cal
    }

    private fun formatDateKey(cal: Calendar): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(cal.time)

    /** todayKey 往前 n 天（含 todayKey 当天），按日期升序。 */
    private fun lastNDayKeys(todayKey: String, n: Int): List<String> {
        val cal = parseDateKey(todayKey)
        cal.add(Calendar.DAY_OF_YEAR, -(n - 1))
        return (0 until n).map {
            val key = formatDateKey(cal)
            cal.add(Calendar.DAY_OF_YEAR, 1)
            key
        }
    }

    /** next 是否恰为 prev 的下一天（按日历，不按毫秒，防夏令时）。 */
    private fun isNextDay(prev: Calendar, next: Calendar): Boolean {
        val c = prev.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, 1)
        return c.get(Calendar.YEAR) == next.get(Calendar.YEAR) &&
            c.get(Calendar.DAY_OF_YEAR) == next.get(Calendar.DAY_OF_YEAR)
    }

    private fun periodDayKeys(period: Period): List<String> {
        val now = wallMs()
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        return when (period) {
            Period.DAY -> listOf(dayKeyOf(now))
            Period.WEEK -> (0 until 7).map { offset ->
                val c = Calendar.getInstance()
                c.timeInMillis = now
                c.add(Calendar.DAY_OF_YEAR, -offset)
                dayKeyOf(c.timeInMillis)
            }
            Period.MONTH -> {
                val prefix = SimpleDateFormat("yyyyMM", Locale.US).format(Date(now))
                (1..31).map { day -> prefix + "%02d".format(day) }
            }
            Period.YEAR -> {
                val prefix = SimpleDateFormat("yyyy", Locale.US).format(Date(now))
                (1..12).flatMap { month ->
                    (1..31).map { day ->
                        prefix + "%02d".format(month) + "%02d".format(day)
                    }
                }
            }
        }
    }

    private fun updateLocked(
        commitsAdd: Long,
        charsAdd: Long,
        keypressesAdd: Long,
        deletesAdd: Long,
        typingAdd: Long,
        hour: Int,
        category: Category?,
        /** 词长分档：-1＝不记，0＝1字，1＝2字，2＝3字，3＝4字以上。 */
        wordLenBucket: Int = -1,
        correctionsAdd: Long = 0,
        heatKey: String? = null,
        /** 候选点选／翻页增量：只入总量桶（与类别／热力同口径，不分方案）。 */
        candidateSelectsAdd: Long = 0,
        firstChoiceSelectsAdd: Long = 0,
        candidatePageFlipsAdd: Long = 0,
        /** 主布局按键：只认 MAIN_LAYOUTS，入当日布局按键数（不分方案）。 */
        layoutPress: String? = null,
        /** 码长分档：-1＝不记，0..9＝1..9 码／10 码以上。 */
        codeLenBucket: Int = -1,
    ) {
        val key = dayKeyOf(wallMs())
        val day = days[key] ?: DayRecord()
        val total = day.total.copy(
            commits = day.total.commits + commitsAdd,
            chars = day.total.chars + charsAdd,
            keypresses = day.total.keypresses + keypressesAdd,
            deletes = day.total.deletes + deletesAdd,
            typingMs = day.total.typingMs + typingAdd,
            wordLen1 = day.total.wordLen1 + if (wordLenBucket == 0) 1 else 0,
            wordLen2 = day.total.wordLen2 + if (wordLenBucket == 1) 1 else 0,
            wordLen3 = day.total.wordLen3 + if (wordLenBucket == 2) 1 else 0,
            wordLen4plus = day.total.wordLen4plus + if (wordLenBucket == 3) 1 else 0,
            corrections = day.total.corrections + correctionsAdd,
            candidateSelects = day.total.candidateSelects + candidateSelectsAdd,
            firstChoiceSelects = day.total.firstChoiceSelects + firstChoiceSelectsAdd,
            candidatePageFlips = day.total.candidatePageFlips + candidatePageFlipsAdd,
            // 未入档时复用原表（不可变，只读共享；每键新建十元表是纯分配）。
            codeLen = if (codeLenBucket < 0 && day.total.codeLen.size == CODE_LEN_BUCKETS) {
                day.total.codeLen
            } else {
                List(CODE_LEN_BUCKETS) { i ->
                    (day.total.codeLen.getOrNull(i) ?: 0L) + if (codeLenBucket == i) 1 else 0
                }
            },
        )
        @Suppress("UNCHECKED_CAST")
        val schemes = (day.schemes as? MutableMap<String, Counters>)
            ?: day.schemes.toMutableMap()
        val prev = schemes[currentScheme] ?: Counters()
        schemes[currentScheme] = prev.copy(
            commits = prev.commits + commitsAdd,
            chars = prev.chars + charsAdd,
            keypresses = prev.keypresses + keypressesAdd,
            deletes = prev.deletes + deletesAdd,
            typingMs = prev.typingMs + typingAdd,
            wordLen1 = prev.wordLen1 + if (wordLenBucket == 0) 1 else 0,
            wordLen2 = prev.wordLen2 + if (wordLenBucket == 1) 1 else 0,
            wordLen3 = prev.wordLen3 + if (wordLenBucket == 2) 1 else 0,
            wordLen4plus = prev.wordLen4plus + if (wordLenBucket == 3) 1 else 0,
            corrections = prev.corrections + correctionsAdd,
            codeLen = if (codeLenBucket < 0 && prev.codeLen.size == CODE_LEN_BUCKETS) {
                prev.codeLen
            } else {
                List(CODE_LEN_BUCKETS) { i ->
                    (prev.codeLen.getOrNull(i) ?: 0L) + if (codeLenBucket == i) 1 else 0
                }
            },
        )
        // 未改动的集合直接复用旧实例（写入前才复制，旧 DayRecord
        // 永不原地改）：每键全量复制小时表／类别／热力／布局表
        // 是按键热路径上的纯分配。
        val hours = if (commitsAdd > 0 && hour in 0 until 24) {
            @Suppress("UNCHECKED_CAST")
            ((day.hours as? MutableList<Long>) ?: day.hours.toMutableList())
                .also { it[hour] += commitsAdd }
        } else {
            day.hours
        }
        val categories = if (category != null) {
            @Suppress("UNCHECKED_CAST")
            ((day.categories as? MutableMap<String, Long>)
                ?: day.categories.toMutableMap()).also {
                it[category.name] = (it[category.name] ?: 0L) + keypressesAdd
            }
        } else {
            day.categories
        }
        val heat = if (heatKey != null && keypressesAdd > 0L) {
            @Suppress("UNCHECKED_CAST")
            ((day.heat as? MutableMap<String, Long>) ?: day.heat.toMutableMap()).also {
                it[heatKey] = (it[heatKey] ?: 0L) + keypressesAdd
            }
        } else {
            day.heat
        }
        val layoutPresses = if (layoutPress != null && keypressesAdd > 0L) {
            @Suppress("UNCHECKED_CAST")
            ((day.layoutPresses as? MutableMap<String, Long>)
                ?: day.layoutPresses.toMutableMap()).also {
                it[layoutPress] = (it[layoutPress] ?: 0L) + keypressesAdd
            }
        } else {
            day.layoutPresses
        }
        // 保留最近 365 天，防止文件无限增长
        if (days.size >= 365 && key !in days) {
            days.keys.minOrNull()?.let { days.remove(it) }
        }
        days[key] = DayRecord(total, schemes, hours, categories, heat, layoutPresses)
    }

    /**
     * 防抖落盘（.52 审查热路径）：已有待刷任务时不再每键取消重建；
     * 任务到期时若距最后按键未满防抖窗，顺延剩余时间再刷，
     * 语义与旧「每键重置 5 秒」一致，任务对象每窗只建一个。
     */
    private fun scheduleFlush() {
        if (statsDir == null) return
        synchronized(lock) {
            lastFlushRequestMs = clockMs()
            if (pendingFlush != null) return
            pendingFlush = schedulerLazy.value.schedule(
                { flushWhenIdle() },
                FLUSH_DEBOUNCE_MS, TimeUnit.MILLISECONDS,
            )
        }
    }

    private fun flushWhenIdle() {
        val remaining = synchronized(lock) {
            val idle = clockMs() - lastFlushRequestMs
            if (lastFlushRequestMs > 0L && idle < FLUSH_DEBOUNCE_MS) {
                FLUSH_DEBOUNCE_MS - idle
            } else {
                0L
            }
        }
        if (remaining > 0L) {
            synchronized(lock) {
                pendingFlush = schedulerLazy.value.schedule(
                    { flushWhenIdle() }, remaining, TimeUnit.MILLISECONDS,
                )
            }
            return
        }
        flush()
    }

    private fun loadLocked() {
        val dir = statsDir ?: return
        val file = File(dir, STATS_FILE)
        if (!file.isFile) return
        val parsed = runCatching { parseLocked(file.readText()) }.getOrNull()
        if (parsed == null) {
            // 损坏文件隔离改名（保留证据）＋内存重置为空；下次启动
            // 不再反复读坏文件。改名失败时也只记日志、不堵启动。
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(Date(wallMs()))
            val quarantine = File(dir, "$STATS_FILE.corrupt-$stamp")
            val moved = runCatching { file.renameTo(quarantine) }.getOrDefault(false)
            days.clear()
            lifetimeChars = 0L
            fastestBaseline = null
            DiagLog.w(
                "stats", "stats_corrupt_fallback_empty",
                mapOf("quarantine" to if (moved) quarantine.name else "rename_failed"),
            )
            return
        }
        days = parsed.days
        lifetimeChars = parsed.lifetimeChars
        fastestBaseline = parsed.fastestBaseline
        lastLayout = parsed.lastLayout
        burstPeak15Chars = parsed.burstPeak15Chars
        burstPeak15Date = parsed.burstPeak15Date
        burstPeak60Chars = parsed.burstPeak60Chars
        burstPeak60Date = parsed.burstPeak60Date
        keysSinceCommit = 0L
        burstEvents.clear()
    }

    /** 序列化快照：标量现值＋days 表的浅复制（DayRecord 只读共享）。 */
    private data class SerializeSnapshot(
        val lifetimeChars: Long,
        val fastestBaseline: String?,
        val lastLayout: String?,
        val burstPeak15Chars: Long,
        val burstPeak15Date: String?,
        val burstPeak60Chars: Long,
        val burstPeak60Date: String?,
        val days: Map<String, DayRecord>,
    )

    /** 须在 lock 内调用。 */
    private fun serializeSnapshotLocked(): SerializeSnapshot = SerializeSnapshot(
        lifetimeChars = lifetimeChars,
        fastestBaseline = fastestBaseline,
        lastLayout = lastLayout,
        burstPeak15Chars = burstPeak15Chars,
        burstPeak15Date = burstPeak15Date,
        burstPeak60Chars = burstPeak60Chars,
        burstPeak60Date = burstPeak60Date,
        days = days.mapValues { (_, day) ->
            DayRecord(
                total = day.total,
                schemes = HashMap(day.schemes),
                hours = day.hours.toList(),
                categories = HashMap(day.categories),
                heat = HashMap(day.heat),
                layoutPresses = HashMap(day.layoutPresses),
            )
        },
    )

    /** 须在 lock 内调用（导出／校验路径；落盘走 flush 的锁外序列化）。 */
    private fun serializeLocked(): String = serialize(serializeSnapshotLocked())

    private fun serialize(snapshot: SerializeSnapshot): String = buildJsonObject {
        put("version", 1)
        put("lifetimeChars", snapshot.lifetimeChars)
        val baseline = snapshot.fastestBaseline
        if (baseline != null) put("fastestBaseline", baseline)
        val layout = snapshot.lastLayout
        if (layout != null) put("lastLayout", layout)
        put("burstPeak15Chars", snapshot.burstPeak15Chars)
        val peak15Date = snapshot.burstPeak15Date
        if (peak15Date != null) put("burstPeak15Date", peak15Date)
        put("burstPeak60Chars", snapshot.burstPeak60Chars)
        val peak60Date = snapshot.burstPeak60Date
        if (peak60Date != null) put("burstPeak60Date", peak60Date)
        put("days", buildJsonObject {
            for ((key, day) in snapshot.days) {
                put(key, buildJsonObject {
                    put("commits", day.total.commits)
                    put("chars", day.total.chars)
                    put("keypresses", day.total.keypresses)
                    put("deletes", day.total.deletes)
                    put("typingMs", day.total.typingMs)
                    put("wordLen1", day.total.wordLen1)
                    put("wordLen2", day.total.wordLen2)
                    put("wordLen3", day.total.wordLen3)
                    put("wordLen4plus", day.total.wordLen4plus)
                    put("corrections", day.total.corrections)
                    put("candidateSelects", day.total.candidateSelects)
                    put("firstChoiceSelects", day.total.firstChoiceSelects)
                    put("candidatePageFlips", day.total.candidatePageFlips)
                    put("codeLen", buildJsonArray {
                        for (i in 0 until CODE_LEN_BUCKETS) {
                            add(kotlinx.serialization.json.JsonPrimitive(day.total.codeLen.getOrNull(i) ?: 0L))
                        }
                    })
                    put("schemes", buildJsonObject {
                        for ((id, c) in day.schemes) {
                            put(id, countersJson(c))
                        }
                    })
                    put("hours", buildJsonObject {
                        for (i in 0 until 24) put(i.toString(), day.hours[i])
                    })
                    put("categories", buildJsonObject {
                        for ((cat, n) in day.categories) put(cat, n)
                    })
                    put("heat", buildJsonObject {
                        for ((hk, n) in day.heat) put(hk, n)
                    })
                    put("layoutPresses", buildJsonObject {
                        for ((lp, n) in day.layoutPresses) put(lp, n)
                    })
                })
            }
        })
    }.toString()

    private fun countersJson(c: Counters): JsonObject = buildJsonObject {
        put("commits", c.commits)
        put("chars", c.chars)
        put("keypresses", c.keypresses)
        put("deletes", c.deletes)
        put("typingMs", c.typingMs)
        put("wordLen1", c.wordLen1)
        put("wordLen2", c.wordLen2)
        put("wordLen3", c.wordLen3)
        put("wordLen4plus", c.wordLen4plus)
        put("corrections", c.corrections)
        put("candidateSelects", c.candidateSelects)
        put("firstChoiceSelects", c.firstChoiceSelects)
        put("candidatePageFlips", c.candidatePageFlips)
        put("codeLen", buildJsonArray {
            for (i in 0 until CODE_LEN_BUCKETS) {
                add(kotlinx.serialization.json.JsonPrimitive(c.codeLen.getOrNull(i) ?: 0L))
            }
        })
    }

    /** 解析结果：天数据＋终身字数＋极速基线日＋最近主布局＋爆发峰值。 */
    private data class ParsedStats(
        val days: MutableMap<String, DayRecord>,
        val lifetimeChars: Long,
        val fastestBaseline: String?,
        val lastLayout: String?,
        val burstPeak15Chars: Long = 0L,
        val burstPeak15Date: String? = null,
        val burstPeak60Chars: Long = 0L,
        val burstPeak60Date: String? = null,
    )

    /** 码长分布解析：缺失／非法＝旧文件，全 0 读入。 */
    private fun parseCodeLen(el: kotlinx.serialization.json.JsonElement?): List<Long> {
        val arr = runCatching { el?.jsonArray }.getOrNull()
            ?: return List(CODE_LEN_BUCKETS) { 0L }
        return List(CODE_LEN_BUCKETS) { i ->
            arr.getOrNull(i)?.jsonPrimitive?.longOrNull ?: 0L
        }
    }

    private fun parseLocked(
        text: String,
    ): ParsedStats? {
        val tree = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject
        }.getOrNull() ?: return null
        if (tree["version"]?.jsonPrimitive?.intOrNull != 1) return null
        val lifetime = tree["lifetimeChars"]?.jsonPrimitive?.longOrNull ?: return null
        val baseline = runCatching {
            tree["fastestBaseline"]?.jsonPrimitive?.content
        }.getOrNull()
        // 最近主布局为新字段：缺失＝旧文件，按未知读入。
        val layout = runCatching {
            tree["lastLayout"]?.jsonPrimitive?.content
        }.getOrNull()
        // 爆发峰值为新字段：缺失＝旧文件，按 0 读入。
        val burst15 = tree["burstPeak15Chars"]?.jsonPrimitive?.longOrNull ?: 0L
        val burst15Date = runCatching {
            tree["burstPeak15Date"]?.jsonPrimitive?.content
        }.getOrNull()
        val burst60 = tree["burstPeak60Chars"]?.jsonPrimitive?.longOrNull ?: 0L
        val burst60Date = runCatching {
            tree["burstPeak60Date"]?.jsonPrimitive?.content
        }.getOrNull()
        val daysObj = tree["days"]?.jsonObject ?: return null
        val parsed = mutableMapOf<String, DayRecord>()
        for ((key, dayEl) in daysObj) {
            if (!key.matches(Regex("\\d{8}"))) return null
            val dayObj = dayEl.jsonObject
            fun longField(name: String): Long? =
                dayObj[name]?.jsonPrimitive?.longOrNull
            // 旧字段缺失＝文件非法（沿用严格口径）；新字段缺失＝旧文件，
            // 按 0 读入（向前兼容，历史无法重建，不编数据）。
            val total = Counters(
                commits = longField("commits") ?: return null,
                chars = longField("chars") ?: return null,
                keypresses = longField("keypresses") ?: return null,
                deletes = longField("deletes") ?: return null,
                typingMs = longField("typingMs") ?: return null,
                wordLen1 = longField("wordLen1") ?: 0L,
                wordLen2 = longField("wordLen2") ?: 0L,
                wordLen3 = longField("wordLen3") ?: 0L,
                wordLen4plus = longField("wordLen4plus") ?: 0L,
                corrections = longField("corrections") ?: 0L,
                candidateSelects = longField("candidateSelects") ?: 0L,
                firstChoiceSelects = longField("firstChoiceSelects") ?: 0L,
                candidatePageFlips = longField("candidatePageFlips") ?: 0L,
                codeLen = parseCodeLen(dayObj["codeLen"]),
            )
            val schemes = mutableMapOf<String, Counters>()
            val schemesObj = dayObj["schemes"]?.jsonObject ?: return null
            for ((id, cEl) in schemesObj) {
                val cObj = cEl.jsonObject
                fun cf(name: String): Long? = cObj[name]?.jsonPrimitive?.longOrNull
                schemes[id] = Counters(
                    commits = cf("commits") ?: return null,
                    chars = cf("chars") ?: return null,
                    keypresses = cf("keypresses") ?: return null,
                    deletes = cf("deletes") ?: return null,
                    typingMs = cf("typingMs") ?: return null,
                    wordLen1 = cf("wordLen1") ?: 0L,
                    wordLen2 = cf("wordLen2") ?: 0L,
                    wordLen3 = cf("wordLen3") ?: 0L,
                    wordLen4plus = cf("wordLen4plus") ?: 0L,
                    corrections = cf("corrections") ?: 0L,
                    candidateSelects = cf("candidateSelects") ?: 0L,
                    firstChoiceSelects = cf("firstChoiceSelects") ?: 0L,
                    candidatePageFlips = cf("candidatePageFlips") ?: 0L,
                    codeLen = parseCodeLen(cObj["codeLen"]),
                )
            }
            val hoursObj = dayObj["hours"]?.jsonObject ?: return null
            val hours = (0 until 24).map { i ->
                hoursObj[i.toString()]?.jsonPrimitive?.longOrNull ?: return null
            }
            val categories = mutableMapOf<String, Long>()
            val catsObj = dayObj["categories"]?.jsonObject ?: return null
            for ((cat, nEl) in catsObj) {
                categories[cat] = nEl.jsonPrimitive.longOrNull ?: return null
            }
            // 热力为新字段：缺失＝旧文件，按空读入（向前采集，不编历史）。
            val heat = mutableMapOf<String, Long>()
            val heatObj = dayObj["heat"]?.jsonObject
            if (heatObj != null) {
                for ((hk, nEl) in heatObj) {
                    heat[hk] = nEl.jsonPrimitive.longOrNull ?: return null
                }
            }
            // 布局按键数为新字段：缺失＝旧文件，按空读入（向前采集，不编历史）。
            val layoutPresses = mutableMapOf<String, Long>()
            val layoutObj = dayObj["layoutPresses"]?.jsonObject
            if (layoutObj != null) {
                for ((lp, nEl) in layoutObj) {
                    layoutPresses[lp] = nEl.jsonPrimitive.longOrNull ?: return null
                }
            }
            parsed[key] = DayRecord(total, schemes, hours, categories, heat, layoutPresses)
        }
        return ParsedStats(parsed, lifetime, baseline, layout, burst15, burst15Date, burst60, burst60Date)
    }
}
