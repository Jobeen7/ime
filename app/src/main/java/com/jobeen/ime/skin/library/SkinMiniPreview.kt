package com.jobeen.ime.skin.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.jobeen.ime.data.keyboard.theme.KeyboardColors
import com.jobeen.ime.input.keyboard.impl.NumberKeyboard
import com.jobeen.ime.input.keyboard.impl.QwertyKeyboard
import com.jobeen.ime.input.keyboard.impl.T14Keyboard
import com.jobeen.ime.input.keyboard.impl.T15Keyboard
import com.jobeen.ime.input.keyboard.impl.T18Keyboard
import com.jobeen.ime.input.keyboard.impl.T9Keyboard
import com.jobeen.ime.input.keyboard.key.KeyDef
import com.jobeen.ime.input.keyboard.key.KeyDef.Appearance.Variant

/** 迷你预览的键种类：只取配色，不复用真实键盘几何（键数/宽度为示意）。 */
enum class MiniKeyKind { KEY, SPECIAL, ACCENT }

/**
 * 迷你预览行结构（纯数据，可单测）：首行是候选条，其后 3 行 × 4 键，
 * 每行含 1 个特殊键与 1 个强调键，位置轮换，避免预览看起来全同色。
 */
val MINI_PREVIEW_ROWS: List<List<MiniKeyKind>> = listOf(
    listOf(MiniKeyKind.SPECIAL, MiniKeyKind.KEY, MiniKeyKind.KEY, MiniKeyKind.ACCENT),
    listOf(MiniKeyKind.KEY, MiniKeyKind.ACCENT, MiniKeyKind.KEY, MiniKeyKind.SPECIAL),
    listOf(MiniKeyKind.KEY, MiniKeyKind.KEY, MiniKeyKind.SPECIAL, MiniKeyKind.ACCENT),
)

/**
 * 布局感知预览的一键：行内权重（已归一化，和为 1）＋颜色种类。
 * [rowSpan]>1 为跨行整格键（如九宫格左栏/回车），只在首行画一次、
 * 高度跨满所占行；[placeholder] 为跨行键在后续行的占位（只占宽、
 * 不画键面，整格由首行那颗画完）；[subLabel] 为副标（九宫格数字在
 * 下、26 键符号在上，[subAbove] 定上下）。
 */
data class MiniPreviewKey(
    val weight: Float,
    val kind: MiniKeyKind,
    val label: String = "",
    val rowSpan: Int = 1,
    val placeholder: Boolean = false,
    val subLabel: String = "",
    val subAbove: Boolean = false,
)

/**
 * 从已解析布局（快照 resolvedLayout.baseLayout）派生迷你预览行
 * （纯函数，可单测；覆盖全部布局矩阵的自定义布局侧）：
 *
 * - 行/键结构与宽度取 KeyDef.appearance.percentWidth（自创布局构建期
 *   已按行内权重算出，含 11/14/17/18 键等任意键数与跨键宽度）；
 * - 权重非法（≤0/非有限）时该行退化为等分，绝不除零、不崩；
 * - 颜色种类只按 variant 与侧栏角色定（Accent→强调，Alternative/
 *   SidePannel→特殊，其余→普通），不猜标签含义；
 * - 跨行键（rowSpan>1，如九宫格左栏/回车）整格画一次跨满行高，
 *   后续行只占位不画（2026-12-27 真机纠正：拆两格是错的）；
 * - 空布局/全空行 → null，调用方退化为通用示意行。
 *
 * 内置布局（九宫格/26 键/十五键/数字）不走此路：卡片与开发屏的
 * 内置预览由 [builtinPreviewRows] 直接取各键盘出厂 buildLayout
 * 的真实几何；未选内置布局且皮肤未绑自定义布局时，卡片用通用
 * 示意行只呈现配色（配色与布局无关，同一皮肤在四种内置键盘上
 * 颜色相同，故此降级不构成错绘）。
 */
fun layoutPreviewRows(baseLayout: List<List<KeyDef>>, spaceLabel: String = ""): List<List<MiniPreviewKey>>? {
    // 跨行键（九宫格侧栏 rowSpan=3、回车 rowSpan=2）后续行没有
    // 对应键定义：不占位后续行键位整体左移、与首行对不齐（真机
    // 「我的键盘」预览错位根因）。按列位置记录跨行占位，后续行在
    // 同列插入等宽占位键，列网格与真实键盘一致。
    val spans = mutableListOf<SpanPlaceholder>()
    val rows = baseLayout.mapIndexedNotNull { rowIndex, row ->
        if (row.isEmpty()) return@mapIndexedNotNull null
        val cells = mutableListOf<Pair<Int, KeyDef?>>()
        var col = 0
        for (def in row) {
            while (spans.any { it.col == col && rowIndex in it.rows }) {
                cells += col to null
                col++
            }
            cells += col to def
            val span = def.appearance.rowSpan
            if (span > 1) {
                spans += SpanPlaceholder(
                    col = col,
                    rows = (rowIndex + 1) until (rowIndex + span),
                    weight = def.appearance.percentWidth,
                    kind = previewKind(def),
                )
            }
            col++
        }
        while (spans.any { it.col == col && rowIndex in it.rows }) {
            cells += col to null
            col++
        }
        val rawWeights = cells.map { (c, def) ->
            val w = def?.appearance?.percentWidth
                ?: spans.first { it.col == c && rowIndex in it.rows }.weight
            if (w.isFinite() && w > 0f) w else 0f
        }
        val total = rawWeights.sum()
        val weights = if (total > 0f) {
            rawWeights.map { it / total }
        } else {
            List(cells.size) { 1f / cells.size }
        }
        cells.mapIndexed { index, (c, def) ->
            if (def != null) {
                val alt = def.appearance as? KeyDef.Appearance.AltText
                MiniPreviewKey(
                    weight = weights[index],
                    kind = previewKind(def),
                    label = previewLabel(def, spaceLabel),
                    rowSpan = def.appearance.rowSpan.coerceAtLeast(1),
                    subLabel = if (def.appearance.viewId == com.jobeen.ime.R.id.button_period) {
                        "!?#"
                    } else {
                        alt?.altText.orEmpty()
                    },
                    subAbove = def.appearance.viewId == com.jobeen.ime.R.id.button_period ||
                        alt?.altAbove == true,
                )
            } else {
                // 跨行整格键的后续行占位：只占宽不画，键面由首行整格画。
                val span = spans.first { it.col == c && rowIndex in it.rows }
                MiniPreviewKey(weights[index], span.kind, placeholder = true)
            }
        }
    }
    return rows.ifEmpty { null }
}

private data class SpanPlaceholder(
    val col: Int,
    val rows: IntRange,
    val weight: Float,
    val kind: MiniKeyKind,
)

private fun previewKind(def: KeyDef): MiniKeyKind = when {
    def.appearance.variant == KeyDef.Appearance.Variant.Accent -> MiniKeyKind.ACCENT
    def.appearance.variant == KeyDef.Appearance.Variant.Alternative -> MiniKeyKind.SPECIAL
    def.appearance is KeyDef.Appearance.SidePannel -> MiniKeyKind.SPECIAL
    else -> MiniKeyKind.KEY
}

/** 图标键无文字标签时按 viewId 给字形，预览不留空白键。 */
private fun previewLabel(def: KeyDef, spaceLabel: String): String {
    // 左栏整格：真机无候选时竖排用户符号，前四格 ，。？！。
    if (def.appearance is KeyDef.Appearance.SidePannel) return "，\n。\n？\n！"
    val text = when (val a = def.appearance) {
        is KeyDef.Appearance.Text -> a.displayText
        is KeyDef.Appearance.AltText -> a.displayText
        is KeyDef.Appearance.ImageText -> a.displayText
        else -> ""
    }
    if (text.isNotEmpty()) {
        // 句号键真机面：!?# 在上、 。 在下（副标在 layoutPreviewRows 补）。
        return if (def.appearance.viewId == com.jobeen.ime.R.id.button_period) "。" else text
    }
    return when (def.appearance.viewId) {
        com.jobeen.ime.R.id.button_backspace -> "⌫"
        com.jobeen.ime.R.id.button_return -> "⏎"
        com.jobeen.ime.R.id.button_lang -> "文A"
        // 空格面真机显当前方案名（如万象九键），由调用方传入。
        com.jobeen.ime.R.id.button_space -> spaceLabel
        else -> ""
    }
}

/** 通用示意行转带权行（等分，供无绑定布局的卡片用）。 */
fun genericPreviewRows(): List<List<MiniPreviewKey>> =
    MINI_PREVIEW_ROWS.map { row ->
        row.map { kind -> MiniPreviewKey(1f / row.size, kind) }
    }

/**
 * 内置布局的迷你预览行（纯函数，可单测；覆盖九宫格/26 键/十五键/
 * 数字键盘——直接复用各键盘出厂 buildLayout 的真实行/键结构与宽度，
 * 不是手抄几何：buildLayout 只取回车变体一个参数，与主题颜色无关，
 * 此处传 Normal（回车在预览中按普通键着色，不影响行/键结构）。
 *
 * 跨行键整格跨行高画一次；行内无宽度信息
 * 的键（如 26 键字母键 percentWidth 缺省）由 layoutPreviewRows
 * 归一化为等分，不崩；侧栏键按 SidePannel 计特殊色。
 */
enum class BuiltinPreviewLayout(val label: String) {
    T9("九宫格"),
    QWERTY("26键"),
    T15("十五键"),
    T14("十四键"),
    T18("十八键"),
    NUMBER("数字"),
}

fun builtinPreviewRows(layout: BuiltinPreviewLayout, spaceLabel: String = ""): List<List<MiniPreviewKey>>? {
    val base = when (layout) {
        BuiltinPreviewLayout.T9 -> T9Keyboard.buildLayout(Variant.Normal)
        BuiltinPreviewLayout.QWERTY -> QwertyKeyboard.buildLayout(Variant.Normal)
        BuiltinPreviewLayout.T15 -> T15Keyboard.buildLayout(Variant.Normal)
        BuiltinPreviewLayout.T14 -> T14Keyboard.buildLayout(Variant.Normal)
        BuiltinPreviewLayout.T18 -> T18Keyboard.buildLayout(Variant.Normal)
        BuiltinPreviewLayout.NUMBER -> NumberKeyboard.buildLayout(Variant.Normal)
    }
    return layoutPreviewRows(base, spaceLabel)
}

/** 从已解析快照配色取迷你预览调色（纯函数，可单测）。 */
data class MiniPreviewPalette(
    val background: Color,
    val candidateBackground: Color,
    val candidateText: Color,
    val key: Color,
    val keyText: Color,
    val special: Color,
    val specialText: Color,
    val accent: Color,
    val accentText: Color,
)

fun miniPreviewPalette(scheme: KeyboardColors.ColorScheme): MiniPreviewPalette =
    MiniPreviewPalette(
        background = Color(scheme.background),
        candidateBackground = Color(scheme.panel.candidateBackground),
        candidateText = Color(scheme.panel.candidateText),
        key = Color(scheme.keyBackground),
        keyText = Color(scheme.keyText),
        special = Color(scheme.specialKeyBackground),
        specialText = Color(scheme.specialKeyText),
        accent = Color(scheme.accentKeyBackground),
        accentText = Color(scheme.accentKeyText),
    )

/**
 * 基于皮肤快照的迷你预览渲染（第三组预览图方案）：
 *
 * 库里此前没有快照预览机制（只有配色二维码用的快照构建），故本实现
 * 不复用旧机制，而是直接以快照配色画 Canvas 真实键盘：候选条＋带标签键行。
 * 绑定了自定义布局的皮肤画其真实行/键结构与宽度（[layoutRows]）；
 * 未绑定布局的皮肤画通用示意行（只呈现配色，不伪造内置布局几何）。
 * 刻意不画背景图——快照只记背景预处理产物引用、不持位图，卡片内
 * 解码背景图会打破“当前皮肤 1 份位图”上限；有背景图的皮肤在卡片
 * 上只呈现其底色，此限制如实记入报告与真机验证项。快照构建失败
 * 时调用方退化为纯色占位卡（不崩）。
 */
@Composable
fun SkinMiniPreview(
    palette: MiniPreviewPalette,
    layoutRows: List<List<MiniPreviewKey>>? = null,
    modifier: Modifier = Modifier,
) {
    val rows = layoutRows ?: genericPreviewRows()
    val textMeasurer = rememberTextMeasurer()
    // 标签测量缓存：同一预览重组不重复测（键为标签+字号档）。
    val measureCache = remember { mutableMapOf<Triple<String, Int, ULong>, androidx.compose.ui.text.TextLayoutResult>() }
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
    ) {
        val w = size.width
        val h = size.height
        drawRect(color = palette.background, size = size)
        val gap = 3.dp.toPx()
        val stripH = h * 0.16f
        drawRect(
            color = palette.candidateBackground,
            topLeft = Offset(gap, gap),
            size = Size(w - gap * 2, stripH - gap),
        )
        // 候选条不留空条：首选强调色＋其余候选字色（真机候选态）。
        run {
            val candFont = (stripH - gap) * 0.62f
            var cx = gap * 2
            for ((i, word) in listOf("好", "会", "和", "后").withIndex()) {
                val color = if (i == 0) palette.accent else palette.candidateText
                val layout = textMeasurer.measure(
                    word,
                    TextStyle(color = color, fontSize = with(density) { candFont.toSp() }),
                )
                drawText(
                    layout,
                    topLeft = Offset(cx, gap + ((stripH - gap) - layout.size.height) / 2f),
                )
                cx += layout.size.width + gap * 3
            }
        }
        val rowsTop = stripH + gap
        val rowH = (h - rowsTop - gap) / rows.size
        for ((rowIndex, row) in rows.withIndex()) {
            val top = rowsTop + rowIndex * rowH + gap / 2
            val usableW = w - gap * (row.size + 1)
            var left = gap
            for (key in row) {
                val keyW = (usableW * key.weight).coerceAtLeast(1f)
                if (key.placeholder) {
                    left += keyW + gap
                    continue
                }
                // 跨行整格：高度跨满所占行（含行间隙），只画一次。
                val keyH = rowH * key.rowSpan.coerceAtMost(rows.size - rowIndex) - gap
                val fill = when (key.kind) {
                    MiniKeyKind.KEY -> palette.key
                    MiniKeyKind.SPECIAL -> palette.special
                    MiniKeyKind.ACCENT -> palette.accent
                }
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(left, top),
                    size = Size(keyW, keyH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )
                // 真实键面标签（字母/符号/功能字形），按种类取字色，
                // 字号随键高、超宽自动缩到键宽内居中。
                val label = key.label
                if (label.isNotEmpty()) {
                    val lines = label.split("\n")
                    val textColor = when (key.kind) {
                        MiniKeyKind.KEY -> palette.keyText
                        MiniKeyKind.SPECIAL -> palette.specialText
                        MiniKeyKind.ACCENT -> palette.accentText
                    }
                    var fontPx = if (lines.size > 1) (keyH / lines.size) * 0.62f else (rowH - gap) * 0.46f
                    var layout = measureCache.getOrPut(Triple(label, fontPx.toInt(), textColor.value)) {
                        textMeasurer.measure(
                            label,
                            TextStyle(color = textColor, fontSize = with(density) { fontPx.toSp() }, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        )
                    }
                    if (layout.size.width > keyW * 0.92f && layout.size.width > 0) {
                        fontPx *= (keyW * 0.92f) / layout.size.width
                        layout = textMeasurer.measure(
                            label,
                            TextStyle(color = textColor, fontSize = with(density) { fontPx.toSp() }, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        )
                    }
                    val subShift = if (key.subLabel.isEmpty()) 0f else (rowH - gap) * 0.16f
                    drawText(
                        layout,
                        topLeft = Offset(
                            left + (keyW - layout.size.width) / 2f,
                            top + (keyH - layout.size.height) / 2f +
                                if (key.subAbove) subShift else -subShift,
                        ),
                    )
                    if (key.subLabel.isNotEmpty()) {
                        val subFont = (rowH - gap) * 0.30f
                        val subLayout = textMeasurer.measure(
                            key.subLabel,
                            TextStyle(
                                color = textColor.copy(alpha = 0.75f),
                                fontSize = with(density) { subFont.toSp() },
                            ),
                        )
                        drawText(
                            subLayout,
                            topLeft = Offset(
                                left + (keyW - subLayout.size.width) / 2f,
                                if (key.subAbove) {
                                    top + gap
                                } else {
                                    top + keyH - subLayout.size.height - gap / 2
                                },
                            ),
                        )
                    }
                }
                left += keyW + gap
            }
        }
    }
}

/**
 * 方案 layout 字段 → 预览布局：空值是全键盘（方案文件未写 layout
 * 的口径，见 SchemeDisk）；null（尚不知当前方案）回落九宫格。
 */
fun previewLayoutForName(name: String?): BuiltinPreviewLayout = when (name) {
    null, "T9" -> BuiltinPreviewLayout.T9
    "T14" -> BuiltinPreviewLayout.T14
    "T15" -> BuiltinPreviewLayout.T15
    "T18" -> BuiltinPreviewLayout.T18
    "Number" -> BuiltinPreviewLayout.NUMBER
    else -> BuiltinPreviewLayout.QWERTY
}
