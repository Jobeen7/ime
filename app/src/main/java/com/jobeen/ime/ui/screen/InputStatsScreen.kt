package com.jobeen.ime.ui.screen

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.jobeen.ime.R
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.jobeen.ime.input.stats.InputStats
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 输入统计仪表盘（2026-10-29 22:04 Lee 口述结构，逐项执行）：
 * 顶栏（分享＋⋮）＋渐变 hero 卡＋方案行＋今日／本周／本月／今年
 * ＋分段四项（上屏次数／输入字数／击键次数／误触率）＋输入速度
 * （极速／均速）＋效率诊断（12 项）＋词长分布（三档）＋码长分布
 * （空态）＋键盘热力＋本地统计脚注。
 *
 * 口径说明（数据层与存储语义不动，除新增采集外）：
 * - 段位为五阶（2026-10-29 22:09 Lee 决定，取代图示凡键境／初识
 *   键盘与旧七段位）：炼气期／筑基期／金丹期／元婴期／化神期，
 *   阈值 0／2000／8000／20000／150000（旧七段位表合并边界，
 *   已定口径）；Lv＝段位序＋1；EXP＝段内已获字数 ／ 到下一
 *   段位差距（新鲜用户 0 / 2000，不是图示 0 / 100，已定口径）。
 * - 迅速评级←全局最快速度，精准评级←本年准确率推断值；阈值
 *   与零数据默认值（无数据均→炼气期）均为已定口径（与段位统
 *   一用段位名，2026-10-31 定）。
 * - 词长显示三档：单字／双字词／多字词（多字词＝三字＋四字以上
 *   求和），存储四计数不动；总量 0 时行显 0% 并追加“暂无数据”。
 * - 码长分布：提交路径只有提交文本，引擎不回传码长／预编辑，
 *   无干净采集源，故只留“暂无数据”空态，不建脏近似采集。
 * - 效率诊断（WO16 对齐对端录屏 12 项）：本期全局量，不受方案
 *   过滤影响；有效击键数＝输入＋空格＋选词三类按键数，键准＝
 *   有效击键数 ÷ 总击键数，实际码长＝总击键数 ÷ 输入字数，
 *   次均字数＝输入字数 ÷ 上屏次数，词组字占比＝（输入字数－
 *   单字提交数）÷ 输入字数，首选命中率／选重翻页率来自新增
 *   的候选点选／翻页向前采集；理论码长无数据源，显“—”。
 * - 键盘热力：新增按键身份采集（InputStats.heatKeyOf，向前采
 *   集，历史为 0%）；热力为全局量，不受方案过滤影响；网格跟
 *   随当前布局（九宫格画九宫格，26 键画 26 键，见
 *   InputStats.heatGridForLayout；最近主布局记 lastLayout，
 *   过渡盘不带偏）；色块深浅按本键次数占最高键的比例取主题
 *   强调色透明度，未点击的格为浅底（WO16）。
 * - 方案行：标准导航行（NavRow），点按开方案选择对话框；
 *   仅 period＝DAY 且当日字数为 0 时追加“ · 🐢 今天刚起步～”。
 * - 速度卡第二行“—”在图示中无法识别为何值，故只渲染值＋单位。
 * - 打字时长与按键类别分布不再上屏（数据仍采集）；底部按钮行
 *   移除，功能迁入：导出／导入→⋮菜单的备份与恢复，分享为图→
 *   分享对话框的图片项，清统计→⋮菜单的清空项。
 * - WEEK 聚合仍是滚动 7 天，仅标签按参考写作“本周”。
 * - 误触率＝误触修正数 ÷ 按键总数（删除后 5000ms 内再输入记 1 次，
 *   一次删除事件只记 1 次；0 按键显“—”）；误触新定义本身仍等
 *   Lee 一句话（2026-10-29 19:36 起未答复），不催。
 * - 准确率是推断值（提交字数 ÷（提交字数＋删除数）），界面注明。
 * - 数据仅存本机，不上传；清统计只清除周期数据，段位与累计保留。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(InputStats.Period.DAY) }
    var scheme by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showClearFastestConfirm by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showSchemeDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    // M3：输入统计总开关（默认开＝现行行为）。此前 KEY_STATS_ENABLED
    // 只有读方、生产上统计永远关不掉；开关写同一键（见 InputStats）。
    var statsEnabledUi by remember { mutableStateOf(InputStats.isStatsEnabled(context)) }
    var shareOption by remember { mutableStateOf(ShareOption.SHORT) }
    // S10 一图分享：图片模块多选，记住上次勾选（旋转保留；存枚举名，
    // 与 S2 的旋转保留口径一致）。shareOption 仍是 remember，不动。
    var selectedModules by rememberSaveable(
        stateSaver = Saver<Set<InputStatsImage.StatModule>, List<String>>(
            save = { modules -> modules.map { it.name } },
            restore = { names ->
                names.mapNotNull { runCatching { InputStatsImage.StatModule.valueOf(it) }.getOrNull() }.toSet()
            },
        ),
    ) { mutableStateOf(InputStatsImage.StatModule.entries.toSet()) }

    // refreshTick 变化时重读快照（Compose 内读纯函数，无 IO）。
    @Suppress("UNUSED_VARIABLE")
    val tick = refreshTick
    val stats = InputStats.snapshot(period, scheme)
    val heroStats = InputStats.snapshot(period, null)
    val yearStats = InputStats.snapshot(InputStats.Period.YEAR, null)
    val rank = InputStats.rank()
    val fastest = InputStats.fastestDaySpeed()
    val schemes = InputStats.schemeIds(period)

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.let(::readStatsImportText)
                        ?: return@runCatching false
                    InputStats.importJson(text)
                }.getOrDefault(false)
            }
            Toast.makeText(
                context,
                if (ok) context.getString(R.string.import_success)
                else context.getString(R.string.stats_import_failed_format),
                Toast.LENGTH_SHORT,
            ).show()
            refreshTick++
        }
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun shareFile(file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            this.type = type
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun shareJson() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                File(dir, "input-stats.json").apply {
                    writeText(InputStats.exportJson(), Charsets.UTF_8)
                }
            }
            shareFile(file, "application/json", context.getString(R.string.stats_export_json_title))
        }
    }

    fun shareImage() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                InputStatsImage.renderToFile(context, period, heroStats, rank, fastest, selectedModules)
            }
            if (file == null) {
                toast(context.getString(R.string.stats_share_image_failed))
            } else {
                shareFile(file, "image/png", context.getString(R.string.stats_share_image_title))
            }
        }
    }

    fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.stats_share_image_title)))
    }

    fun copyText(text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (manager == null) {
            toast(context.getString(R.string.stats_copy_failed))
        } else {
            manager.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.input_stats_title), text))
            toast(context.getString(R.string.copied))
        }
    }

    // 2026-12-06 顶栏 ⋯ 菜单：Material DropdownMenu 在独立 Popup 窗口里绘制，
    // 采样不到主窗口的背板图层，只能是一块不透明莫奈色卡片。换成同窗口
    // 玻璃弹层 PrismGlassMenu（它要铺满整页，所以提到 Box 里、页面根节点上）。
    Box(Modifier.fillMaxSize()) {
    SettingsPageLazyScaffold(
        title = stringResource(R.string.input_stats_title),
        onBack = onBack,
        actions = {
            com.jobeen.ime.ui.theme.prism.PrismIconButton(
                icon = Icons.Filled.MoreHoriz,
                contentDescription = stringResource(R.string.more),
                onClick = { showMenu = true },
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            item {
                // M3：总开关行（标题＋一行说明＋右侧 Switch，与设置页
                // 开关行同一口径），包进分组卡。
                ScreenComponent.GroupCard {
                    ScreenComponent.SwitchRow(
                        title = stringResource(R.string.stats_enabled_title),
                        subtitle = stringResource(R.string.stats_enabled_desc),
                        subtitleMaxLines = 2,
                        checked = statsEnabledUi,
                        onCheckedChange = { checked ->
                            InputStats.setStatsEnabled(context, checked)
                            statsEnabledUi = checked
                        },
                    )
                }
            }
            item {
                // Hero 卡：五阶段位 pill＋Lv＋EXP 条＋累计／迅速／精准；
                // 渐变用 Jime 主题色，不用图示暗红。
                // m11：与标准 GroupCard 同一套卡内边距（横向 24dp、纵向 18dp，
                // 与 About hero 卡已修好的值一致），原 16.dp 全向留白不对齐。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.secondaryContainer,
                                ),
                            ),
                            MaterialTheme.shapes.large,
                        )
                        .padding(horizontal = 24.dp, vertical = 18.dp),
                ) {
                    val onHero = MaterialTheme.colorScheme.onPrimaryContainer
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        onHero.copy(alpha = 0.2f),
                                        MaterialTheme.shapes.medium,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    rank.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = onHero,
                                )
                            }
                            Text(
                                "Lv.${rank.level + 1}",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = onHero,
                            )
                        }
                        LinearProgressIndicator(
                            progress = rank.progress.toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                            color = onHero,
                            trackColor = onHero.copy(alpha = 0.25f),
                        )
                        Text(
                            stageExpText(rank),
                            fontSize = 13.sp,
                            color = onHero,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.stats_xp_words, rank.xp),
                                    fontWeight = FontWeight.Bold,
                                    color = onHero,
                                )
                                Text(stringResource(R.string.stats_total_input), fontSize = 12.sp, color = onHero)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.stats_speed_rating, speedRating(fastest)),
                                    fontWeight = FontWeight.Bold,
                                    color = onHero,
                                )
                                Text(
                                    formatSpeed(fastest),
                                    fontSize = 12.sp,
                                    color = onHero,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.stats_accuracy_rating, accuracyRating(yearStats.accuracy)),
                                    fontWeight = FontWeight.Bold,
                                    color = onHero,
                                )
                                Text(
                                    formatAccuracy(yearStats.accuracy),
                                    fontSize = 12.sp,
                                    color = onHero,
                                )
                            }
                        }
                        Text(
                            stringResource(R.string.stats_accuracy_note),
                            fontSize = 12.sp,
                            color = onHero.copy(alpha = 0.8f),
                        )
                    }
                }
            }
            item {
                // 方案行：标准导航行，点按开方案选择对话框。
                ScreenComponent.NavRow(
                    title = stringResource(
                        R.string.stats_scheme_line,
                        scheme?.ifBlank { stringResource(R.string.stats_unknown_scheme) }
                            ?: stringResource(R.string.schema_manage_all),
                        if (period == InputStats.Period.DAY &&
                            stats.total.chars == 0L
                        ) {
                            stringResource(R.string.stats_just_started)
                        } else {
                            ""
                        },
                    ),
                    onClick = { showSchemeDialog = true },
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (p in InputStats.Period.entries) {
                        val label = segmentLabel(p)
                        // 2026-12-06：Material 的 Button + OutlinedButton 分段选择
                        // → 玻璃小胶囊（选中＝强调色实心）。
                        com.jobeen.ime.ui.theme.prism.PrismSmallButton(
                            text = label,
                            onClick = { period = p; scheme = null },
                            selected = p == period,
                        )
                    }
                }
            }
            item {
                // 分段四项：上屏次数／输入字数／击键次数／误触率；
                // 0 值显“—”（与图示零数据态一致）。
                val t = stats.total
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(segmentLabel(period), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatMetric(
                                stringResource(R.string.stats_commits),
                                if (t.commits == 0L) "—" else "${t.commits}",
                                Modifier.weight(1f),
                            )
                            StatMetric(
                                stringResource(R.string.stats_chars),
                                if (t.chars == 0L) "—" else "${t.chars}",
                                Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatMetric(
                                stringResource(R.string.stats_keypresses),
                                if (t.keypresses == 0L) "—" else "${t.keypresses}",
                                Modifier.weight(1f),
                            )
                            StatMetric(
                                stringResource(R.string.stats_mistouch_rate),
                                formatMistouchRate(t.corrections, t.keypresses),
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            item {
                // 速度卡：极速（全局最快单日）／均速（本期全局均速，
                // 不受方案过滤影响，与 hero 同口径）。
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.stats_input_speed), fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatMetric(
                                stringResource(R.string.stats_fastest),
                                formatSpeed(fastest),
                                Modifier.weight(1f),
                            )
                            StatMetric(
                                stringResource(R.string.stats_avg_speed),
                                formatSpeed(heroStats.avgSpeed),
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            item {
                // 效率诊断卡（WO16 对齐对端录屏 12 项）：本期全局量，与
                // 速度卡／热力卡同口径，不受方案过滤影响；理论码长无
                // 数据源，显“—”；0 值显“—”（与分段四项同口径）。
                val diagnosis = InputStats.diagnose(heroStats.total, heroStats.categories)
                val dt = heroStats.total
                val tiles = listOf(
                    stringResource(R.string.stats_commits) to
                        if (dt.commits == 0L) "—" else "${dt.commits}",
                    stringResource(R.string.stats_chars) to
                        if (dt.chars == 0L) "—" else "${dt.chars}",
                    stringResource(R.string.stats_typing_time) to
                        formatTypingMinutes(dt.typingMs),
                    stringResource(R.string.stats_keypresses) to
                        if (dt.keypresses == 0L) "—" else "${dt.keypresses}",
                    stringResource(R.string.stats_effective_keypresses) to
                        if (diagnosis.effectiveKeypresses == 0L) "—" else "${diagnosis.effectiveKeypresses}",
                    stringResource(R.string.stats_key_accuracy) to
                        formatPercent1(diagnosis.keyAccuracy),
                    stringResource(R.string.stats_actual_code_len) to
                        formatDecimal2(diagnosis.actualCodeLength),
                    stringResource(R.string.stats_theoretical_code_len) to "—",
                    stringResource(R.string.stats_chars_per_commit) to
                        formatDecimal2(diagnosis.charsPerCommit),
                    stringResource(R.string.stats_phrase_char_ratio) to
                        formatPercent1(diagnosis.phraseCharRatio),
                    stringResource(R.string.stats_first_choice_rate) to
                        formatPercent1(diagnosis.firstChoiceRate),
                    stringResource(R.string.stats_page_flip_rate) to
                        formatPercent1(diagnosis.pageFlipRate),
                )
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.stats_diagnosis_title), fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.stats_diagnosis_global_note),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        for (row in tiles.chunked(4)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((label, value) in row) {
                                    StatMetric(label, value, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
            item {
                // 词长分布卡：三档显示（多字词＝三字＋四字以上求和）；
                // 总量 0 时行显 0% 并追加“暂无数据”。
                val wl = stats.total
                val single = wl.wordLen1
                val double = wl.wordLen2
                val multi = wl.wordLen3 + wl.wordLen4plus
                val wlTotal = single + double + multi
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.stats_word_len_dist), fontWeight = FontWeight.Bold)
                        for ((label, count) in listOf(
                            stringResource(R.string.stats_word_len_1) to single,
                            stringResource(R.string.stats_word_len_2) to double,
                            stringResource(R.string.stats_word_len_multi) to multi,
                        )) {
                            val fraction =
                                if (wlTotal > 0L) count.toFloat() / wlTotal else 0f
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(label, fontSize = 13.sp, modifier = Modifier.width(76.dp))
                                DistributionBar(fraction, Modifier.weight(1f))
                                Text(
                                    if (wlTotal > 0L) {
                                        "%.0f%%".format(fraction * 100)
                                    } else {
                                        "0%"
                                    },
                                    fontSize = 13.sp,
                                    modifier = Modifier.width(40.dp),
                                    textAlign = TextAlign.End,
                                )
                            }
                        }
                        if (wlTotal <= 0L) {
                            Text(
                                stringResource(R.string.stats_no_data),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                // 码长分布卡：无干净采集源，只留空态（不建脏近似采集）。
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(stringResource(R.string.stats_code_len_dist), fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.stats_no_data),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                // 键盘热力卡：网格跟随当前布局（九宫格／26 键，见
                // heatGridForLayout）＋每键占比＋按最高键归一化的
                // 主题强调色深浅（全局量，不受方案过滤影响；历史
                // 为 0%，向前采集）。色块用 Jime 主题色，不用对端蓝。
                val heat = heroStats.heat
                val heatTotal = heat.values.sum()
                val heatMax = heat.values.maxOrNull() ?: 0L
                val heatGrid = InputStats.heatGridForLayout(heroStats.lastLayout)
                com.jobeen.ime.ui.theme.prism.PrismCard {
                    Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(stringResource(R.string.stats_keyboard_heat), fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(R.string.stats_heat_total, heatTotal),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        for (rowKeys in heatGrid) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                for (key in rowKeys) {
                                    val n = heat[key] ?: 0L
                                    val pct = if (heatTotal > 0L) {
                                        "%.0f%%".format(n * 100.0 / heatTotal)
                                    } else {
                                        "0%"
                                    }
                                    // 深浅＝本键次数占最高键的比例：未点击浅底，
                                    // 有点击按比例加深主题强调色（最高键最深）。
                                    // 下限 0.20f（高于未点击的 0.08f 浅底，低频
                                    // 与未点击在肉眼上可区分，另有色相不同）。
                                    val shade = if (n <= 0L || heatMax <= 0L) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f)
                                    } else {
                                        val f = n.toFloat() / heatMax
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.20f + 0.40f * f)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .background(shade, MaterialTheme.shapes.small)
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(key, fontSize = 13.sp)
                                            Text(
                                                pct,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            for ((label, swatch) in listOf(
                                stringResource(R.string.stats_heat_legend_untouched) to
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.08f),
                                stringResource(R.string.stats_heat_legend_low) to
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.20f),
                                stringResource(R.string.stats_heat_legend_high) to
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.60f),
                            )) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(12.dp)
                                            .height(12.dp)
                                            .background(swatch, MaterialTheme.shapes.extraSmall),
                                    )
                                    Text(
                                        label,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        if (heatTotal <= 0L) {
                            Text(
                                stringResource(R.string.stats_no_data),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.stats_privacy_note),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (showClearConfirm) {
        SettingsConfirmDialog(
            onDismissRequest = { showClearConfirm = false },
            title = stringResource(R.string.stats_clear_title),
            text = stringResource(R.string.stats_clear_message),
            confirmText = stringResource(R.string.stats_clear_confirm),
            onConfirm = {
                InputStats.clearPeriods()
                showClearConfirm = false
                refreshTick++
                toast(context.getString(R.string.stats_cleared))
            },
            dismissText = stringResource(R.string.cancel),
        )
    }

    if (showClearFastestConfirm) {
        SettingsConfirmDialog(
            onDismissRequest = { showClearFastestConfirm = false },
            title = stringResource(R.string.stats_clear_fastest),
            text = stringResource(R.string.stats_clear_fastest_message),
            confirmText = stringResource(R.string.stats_clear_confirm),
            onConfirm = {
                InputStats.clearFastest()
                showClearFastestConfirm = false
                refreshTick++
                toast(context.getString(R.string.stats_fastest_cleared))
            },
            dismissText = stringResource(R.string.cancel),
        )
    }

    if (showSchemeDialog) {
        SettingsDialog(
            onDismissRequest = { showSchemeDialog = false },
            title = stringResource(R.string.stats_choose_scheme),
            body = {
                Column {
                    CheckRow(
                        label = stringResource(R.string.schema_manage_all),
                        selected = scheme == null,
                        onClick = {
                            scheme = null
                            showSchemeDialog = false
                        },
                    )
                    for (id in schemes) {
                        CheckRow(
                            label = id.ifBlank { stringResource(R.string.stats_unknown_scheme) },
                            selected = scheme == id,
                            onClick = {
                                scheme = id
                                showSchemeDialog = false
                            },
                        )
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { showSchemeDialog = false },
                ),
            ),
        )
    }

    if (showBackupDialog) {
        SettingsDialog(
            onDismissRequest = { showBackupDialog = false },
            title = stringResource(R.string.stats_backup_restore),
            body = {
                Text(
                    stringResource(R.string.stats_backup_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.stats_export_json),
                    onClick = {
                        showBackupDialog = false
                        shareJson()
                    },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.stats_import_json),
                    onClick = {
                        showBackupDialog = false
                        importLauncher.launch("*/*")
                    },
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.cancel),
                    onClick = { showBackupDialog = false },
                ),
            ),
        )
    }

    if (showShareDialog) {
        val shortText = shortStatsReport(rank, stats, fastest)
        val longText = longStatsReport(segmentLabel(period), rank, stats, fastest)
        SettingsDialog(
            onDismissRequest = { showShareDialog = false },
            title = stringResource(R.string.stats_share_title),
            body = {
                Column {
                    CheckRow(
                        label = stringResource(R.string.stats_share_short),
                        selected = shareOption == ShareOption.SHORT,
                        onClick = { shareOption = ShareOption.SHORT },
                    )
                    CheckRow(
                        label = stringResource(R.string.stats_share_long),
                        selected = shareOption == ShareOption.LONG,
                        onClick = { shareOption = ShareOption.LONG },
                    )
                    CheckRow(
                        label = stringResource(R.string.stats_share_image),
                        selected = shareOption == ShareOption.IMAGE,
                        onClick = { shareOption = ShareOption.IMAGE },
                    )
                    // S10 一图分享：IMAGE 选项下多选模块清单（复用 CheckRow，
                    // 至少选一项；零选时分享按钮置灰）。图片独有的「类别热力」
                    // 「按方案分」已补回为可选项（默认勾选，2026-11-30 他定）。
                    if (shareOption == ShareOption.IMAGE) {
                        Text(
                            text = stringResource(R.string.stats_share_image_modules),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                        )
                        for (module in InputStatsImage.StatModule.entries) {
                            CheckRow(
                                label = stringResource(moduleLabel(module)),
                                selected = module in selectedModules,
                                onClick = {
                                    selectedModules = if (module in selectedModules) {
                                        selectedModules - module
                                    } else {
                                        selectedModules + module
                                    }
                                },
                            )
                        }
                    }
                }
            },
            actions = listOf(
                SettingsDialogAction(
                    text = stringResource(R.string.copy),
                    onClick = {
                        when (shareOption) {
                            ShareOption.SHORT -> {
                                copyText(shortText)
                                showShareDialog = false
                            }
                            ShareOption.LONG -> {
                                copyText(longText)
                                showShareDialog = false
                            }
                            ShareOption.IMAGE -> {
                                toast(context.getString(R.string.stats_image_share_only))
                            }
                        }
                    },
                    // 图片选项下复制只提示、不关闭，不播退出。
                    dismisses = false,
                ),
                SettingsDialogAction(
                    text = stringResource(R.string.share),
                    enabled = shareOption != ShareOption.IMAGE || selectedModules.isNotEmpty(),
                    onClick = {
                        when (shareOption) {
                            ShareOption.SHORT -> {
                                shareText(shortText)
                                showShareDialog = false
                            }
                            ShareOption.LONG -> {
                                shareText(longText)
                                showShareDialog = false
                            }
                            ShareOption.IMAGE -> {
                                shareImage()
                                showShareDialog = false
                            }
                        }
                    },
                ),
            ),
        )

    }
    }
            com.jobeen.ime.ui.theme.prism.PrismGlassMenu(
                expanded = showMenu,
                onDismiss = { showMenu = false },
                // 右上角对齐到顶栏 ⋯ 按钮的右下角（Material 的标准落点）。
                offset = com.jobeen.ime.ui.theme.prism.topBarMenuOffset(),
                items = listOf(
                    com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem(
                        label = context.getString(R.string.share),
                    ) { showShareDialog = true },
                    com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem(
                        label = context.getString(R.string.stats_clear_data),
                    ) { showClearConfirm = true },
                    com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem(
                        label = context.getString(R.string.stats_clear_fastest),
                    ) { showClearFastestConfirm = true },
                    com.jobeen.ime.ui.theme.prism.PrismGlassMenuItem(
                        label = context.getString(R.string.stats_backup_restore),
                    ) { showBackupDialog = true },
                ),
            )
}

private enum class ShareOption { SHORT, LONG, IMAGE }

/**
 * 导入 JSON 的流读取：读完即关流（m39：此前直接 readText() 不关流，
 * 每次导入漏一个 fd）。关的是底层 InputStream，包着的 reader 随之关。
 */
internal fun readStatsImportText(stream: InputStream): String =
    stream.use { it.bufferedReader().readText() }

/** S10：图片模块在清单里的名字，与屏幕 LazyColumn 的卡标题一致。 */
private fun moduleLabel(module: InputStatsImage.StatModule): Int = when (module) {
    InputStatsImage.StatModule.HERO -> R.string.stats_module_hero
    InputStatsImage.StatModule.TOTALS -> R.string.stats_module_totals
    InputStatsImage.StatModule.CATEGORY_HEAT -> R.string.stats_img_category_heat
    InputStatsImage.StatModule.SPEED -> R.string.stats_input_speed
    InputStatsImage.StatModule.WORD_LEN -> R.string.stats_word_len_dist
    InputStatsImage.StatModule.CODE_LEN -> R.string.stats_code_len_dist
    InputStatsImage.StatModule.KEYBOARD_HEAT -> R.string.stats_keyboard_heat
    InputStatsImage.StatModule.BY_SCHEME -> R.string.stats_img_by_scheme
}

@Composable
private fun CheckRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun StatMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(
            label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DistributionBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(8.dp)
            .background(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
                MaterialTheme.shapes.extraSmall,
            ),
    ) {
        if (fraction > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(8.dp)
                    .background(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.shapes.extraSmall,
                    ),
            )
        }
    }
}
