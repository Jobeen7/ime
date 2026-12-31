// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.component

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import androidx.core.view.isVisible
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jobeen.ime.R
import com.jobeen.ime.data.ai.AiStreamEvent
import com.jobeen.ime.data.ai.ScenarioReplyResult
import com.jobeen.ime.data.ai.ScenarioTone
import com.jobeen.ime.data.database.AIInstruction
import com.jobeen.ime.data.keyboard.theme.KeyboardColors

/**
 * 键盘命令面板（工具栏“命令面板”入口，View 体系；与性能面板同构）：
 * 顶部标题「命令面板」＋关闭（红色 ×）＋运行中状态行；下方滚动列
 * 出 AiRepository 里的全部指令（名＋说明），点一条即走确认再跑。
 *
 * - 指令列表不在此取数：KawaiiPanel 进态时加载并调 [setInstructions]；
 *   列表随命令面板设置页走——新加的自定义指令下次打开自动出现，
 *   不写死四条。
 * - 本面板不直接碰服务层／网络：点行只调 [onInstructionClick]，
 *   运行、确认、回填都在 KawaiiPanel；关闭只调 [onClose]。
 * - 运行中行不可点（[setRunning]），防重复提交同一指令。
 */
@SuppressLint("ViewConstructor")
class CommandPanelView(
    context: Context,
    colors: KeyboardColors.ColorScheme,
) : ComponentView(context, colors) {

    /** 点某条指令：KawaiiPanel 接线——快照输入、弹确认、跑指令。 */
    var onInstructionClick: ((AIInstruction) -> Unit)? = null

    /** 关闭回调：KawaiiPanel 接线为 returnToKeyboard()。 */
    var onClose: (() -> Unit)? = null

    /** 取消回调：KawaiiPanel 接线为 cancelCommandRun()（取消在途请求）。 */
    var onCancel: (() -> Unit)? = null

    private var running: Boolean = false

    /** 当前跑的指令名（状态行计时显示用；空表示未具名）。 */
    private var runningInstructionName: String = ""

    /** 运行开始时刻（elapsedRealtime，单调时钟，计时用）。 */
    private var runStartMs: Long = 0L

    /** 本轮已收到的思考字数（状态行显示；正文开始后保留，让等待构成可见）。 */
    private var thinkingChars: Int = 0

    /** 首个正文字到达的耗时毫秒（未到为 null；状态行显示「首字 X.Xs」）。 */
    private var firstTokenMs: Long? = null

    /** 每秒刷新一次状态行已过时间（上游式：3 秒后显示 m:ss＋取消）。 */
    private val elapsedTicker: Runnable = Runnable {
        if (!running) return@Runnable
        updateStatusText()
        postDelayed(elapsedTicker, 1000)
    }

    /** 状态行文本（纯 UI）：3 秒内只显示“正在…”，3 秒后追加已过时间 m:ss；思考字数／首字耗时有值即附在后面。 */
    private fun updateStatusText() {
        val elapsedSeconds = (android.os.SystemClock.elapsedRealtime() - runStartMs) / 1000
        val elapsed = formatElapsed(elapsedSeconds)
        val base = if (shouldShowElapsed(elapsedSeconds)) {
            if (runningInstructionName.isNotBlank()) {
                context.getString(R.string.ai_running_named_elapsed, runningInstructionName, elapsed)
            } else {
                context.getString(R.string.ai_running_elapsed, elapsed)
            }
        } else {
            if (runningInstructionName.isNotBlank()) {
                context.getString(R.string.ai_running_named, runningInstructionName)
            } else {
                context.getString(R.string.ai_running)
            }
        }
        val extras = buildList {
            if (thinkingChars > 0) {
                add(context.getString(R.string.ai_thinking_chars, thinkingChars))
            }
            firstTokenMs?.let {
                add(context.getString(R.string.ai_first_token, formatFirstToken(it)))
            }
        }
        statusView.text = if (extras.isEmpty()) base else base + " · " + extras.joinToString(" · ")
    }

    /** 思考字数更新（调用方累计后传入；只在变化时重刷状态行）。 */
    fun setThinkingChars(chars: Int) {
        if (!running || chars == thinkingChars) return
        thinkingChars = chars
        updateStatusText()
    }

    /** 首个正文字到达：记耗时并刷状态行（只记第一次）。 */
    fun noteFirstToken() {
        if (!running || firstTokenMs != null) return
        firstTokenMs = android.os.SystemClock.elapsedRealtime() - runStartMs
        updateStatusText()
    }

    /** 关闭 × 用主题 error 语义色（跟随主题，不硬编码红色值）。 */
    private fun errorColor(): Int =
        com.google.android.material.color.MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorError,
            colors.panel.candidateText,
        )

    private val titleView = TextView(context).apply {
        text = context.getString(R.string.ai_title)
        setTextSize(18f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(colors.panel.candidateText)
    }

    private val closeView = TextView(context).apply {
        text = "✕"
        setTextSize(20f)
        setTextColor(errorColor())
        contentDescription = context.getString(R.string.close)
        gravity = Gravity.CENTER
        // 关闭热区扩到 48dp（原 padding 只有约 36dp 高）。
        val minTouch = (48 * context.resources.displayMetrics.density).toInt()
        minimumWidth = minTouch
        minimumHeight = minTouch
        setOnClickListener { onClose?.invoke() }
    }

    /** 运行中状态行：平时隐藏，跑指令时显示「正在润色…」（带指令名）并禁点各行。 */
    private val statusView = TextView(context).apply {
        text = context.getString(R.string.ai_running)
        setTextSize(14f)
        setTextColor(colors.panel.candidateComment ?: colors.panel.candidateIndex)
        val hPad = (16 * context.resources.displayMetrics.density).toInt()
        val vPad = (4 * context.resources.displayMetrics.density).toInt()
        setPadding(hPad, vPad, hPad, vPad)
    }

    /** 运行中取消按钮：只在跑指令时显示，点按中止本次请求（上游式等待态）。 */
    private val cancelView = TextView(context).apply {
        text = context.getString(R.string.ai_cancel)
        setTextSize(14f)
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(errorColor())
        gravity = Gravity.CENTER
        visibility = View.GONE
        contentDescription = context.getString(R.string.ai_cancel)
        val minTouch = (48 * context.resources.displayMetrics.density).toInt()
        minimumWidth = minTouch
        minimumHeight = minTouch
        val hPad = (12 * context.resources.displayMetrics.density).toInt()
        setPadding(hPad, 0, hPad, 0)
        setOnClickListener { onCancel?.invoke() }
    }

    /** 状态行：状态文本（占满）＋取消按钮（右）。平时整行隐藏。 */
    private val statusRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        addView(
            statusView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        addView(
            cancelView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    /**
     * 流式进度行：跑指令时每来一个 Delta 就把累计文字写进来
     * （与设置页 runResult 同款：整段重赋，不是只追尾巴）；
     * 有字才显示，超 6 行可在行内上下滑、自动跟到尾部。
     */
    private val progressView = TextView(context).apply {
        setTextSize(14f)
        setTextColor(colors.panel.candidateText)
        visibility = View.GONE
        maxLines = 6
        movementMethod = ScrollingMovementMethod.getInstance()
        val hPad = (16 * context.resources.displayMetrics.density).toInt()
        val vPad = (4 * context.resources.displayMetrics.density).toInt()
        setPadding(hPad, vPad, hPad, vPad)
    }

    /** 场景结果容器（滚动列）：解析成功后显示意图／风险／建议＋各语气候选。 */
    private val scenarioContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 2)
    }

    /** 场景结果滚动区：平时隐藏，有结果才显示（与指令列表互斥）。 */
    private val scenarioScrollView = ScrollView(context).apply {
        visibility = View.GONE
        addView(
            scenarioContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    /** 上次场景结果＋点按回调（换肤时重建视图用；无结果时为 null）。 */
    private var lastScenarioResult: ScenarioReplyResult? = null
    private var lastScenarioCallback: ((String) -> Unit)? = null

    /** 各行右侧的「运行」按钮：运行中一并禁点（setRunning 里切）。 */
    private val runButtons = mutableListOf<View>()

    /** 「运行」按钮的圆角背景：换肤时与按钮文字一起重着色。 */
    private val runButtonBackgrounds = mutableListOf<GradientDrawable>()

    /** 「运行」真按钮背景：活动色填充＋全圆角（不用裸文字冒充按钮）。 */
    private fun runButtonBackground(): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * context.resources.displayMetrics.density
            setColor(this@CommandPanelView.colors.panel.toolbarActived)
        }.also { runButtonBackgrounds.add(it) }

    private val rowsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        // 容器不占纵向内边距：行自带上下边距，容器再加 8dp 会三层叠加
        // （标题底 8dp＋容器顶 8dp＋首行顶 8dp＝24dp 空档），
        // 行间也只留行自身的边距。
        setPadding(pad, 0, pad, 0)
    }

    /** 指令列表滚动区（与场景结果区互斥：显示场景结果时隐藏）。 */
    private val instructionsScrollView = ScrollView(context).apply {
        // 五条可滚动：竖向滚动条显式开启，滑到第五条时有视觉提示。
        isVerticalScrollBarEnabled = true
        addView(
            rowsContainer,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val hPad = (16 * context.resources.displayMetrics.density).toInt()
            // 标题纵向边距 0：标题高由关闭钮 48dp 定（64dp→48dp），
            // 省 16dp 给四行。标题 18sp、关闭 × 20sp 本身不撑高。
            setPadding(hPad, 0, hPad, 0)
        }
        header.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        header.addView(closeView)
        root.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            statusRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            progressView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            scenarioScrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        root.addView(
            instructionsScrollView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(
            root,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    override fun refreshTheme(newColors: KeyboardColors.ColorScheme) {
        super.refreshTheme(newColors)
        titleView.setTextColor(newColors.panel.candidateText)
        closeView.setTextColor(errorColor())
        statusView.setTextColor(
            newColors.panel.candidateComment ?: newColors.panel.candidateIndex,
        )
        cancelView.setTextColor(errorColor())
        progressView.setTextColor(newColors.panel.candidateText)
        for (background in runButtonBackgrounds) {
            background.setColor(newColors.panel.toolbarActived)
        }
        for (button in runButtons) {
            (button as? TextView)?.setTextColor(newColors.accentKeyText)
        }
        val scenario = lastScenarioResult
        val callback = lastScenarioCallback
        if (scenario != null && callback != null && scenarioScrollView.isVisible) {
            showScenarioResult(scenario, callback)
        }
    }

    /** 重建指令行：空表显示一行「暂无指令」（不可点）；行点按走回调。 */
    fun setInstructions(instructions: List<AIInstruction>) {
        clearScenarioResult()
        runButtons.clear()
        runButtonBackgrounds.clear()
        rowsContainer.removeAllViews()
        if (instructions.isEmpty()) {
            rowsContainer.addView(emptyRowView())
            return
        }
        // 五条全显示（Jobeen 2026-12-09：恢复第五条场景回复，面板改成可滚动）。
        // 滚动区初态只露四行：高 = 首行实测高 × 4，第五条不露边、滑到底才看得见。
        // 行高由两行文字定（约 41dp），实测为准、不写死 dp，字号变了也不怕。
        for (instruction in instructions) {
            rowsContainer.addView(instructionRowView(instruction))
        }
        // 换数据先回顶：不然上次滑到底的偏移会留下来，新列表初态直接露第五条。
        instructionsScrollView.scrollTo(0, 0)
        if (instructions.size > VISIBLE_ROWS) {
            // 同步量高并定高，不 post 到下一帧：post 会让第一帧先满高
            // 渲染、下一帧再缩到四行，高度跳变一帧。宽取滚动区实测宽，
            // 未 layout 时取屏宽（行内边距在容器上，行宽近似足够定高）。
            val firstRow = rowsContainer.getChildAt(0)
            if (firstRow != null) {
                val w = instructionsScrollView.width.takeIf { it > 0 }
                    ?: context.resources.displayMetrics.widthPixels
                firstRow.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                val rowH = firstRow.measuredHeight
                if (rowH > 0) {
                    val targetH = rowH * VISIBLE_ROWS
                    val params = instructionsScrollView.layoutParams
                    if (params.height != targetH) {
                        params.height = targetH
                        instructionsScrollView.layoutParams = params
                    }
                }
            }
        } else {
            // 四条及以下：内容塞得下，滚动区恢复自适应高，不留空。
            val params = instructionsScrollView.layoutParams
            if (params.height != LinearLayout.LayoutParams.MATCH_PARENT) {
                params.height = LinearLayout.LayoutParams.MATCH_PARENT
                instructionsScrollView.layoutParams = params
            }
        }
    }

    /**
     * 运行中：状态行显示带指令名的进度（「正在润色…」）、各行与
     * 「运行」按钮禁点；跑完／取消恢复，进度行隐藏并清空。
     * 上游式等待态：开始计时，3 秒后状态行追加已过时间（m:ss，
     * 每秒刷新）＋取消按钮；点取消由调用方中止本次请求。
     */
    override fun onDetachedFromWindow() {
        removeCallbacks(elapsedTicker)
        super.onDetachedFromWindow()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (running) {
            removeCallbacks(elapsedTicker)
            postDelayed(elapsedTicker, 1000)
        }
    }

    fun setRunning(isRunning: Boolean, instructionName: String = "") {
        running = isRunning
        removeCallbacks(elapsedTicker)
        if (isRunning) {
            runningInstructionName = instructionName
            runStartMs = android.os.SystemClock.elapsedRealtime()
            thinkingChars = 0
            firstTokenMs = null
            updateStatusText()
            statusRow.visibility = View.VISIBLE
            cancelView.visibility = View.VISIBLE
            progressView.text = ""
            progressView.visibility = View.GONE
            postDelayed(elapsedTicker, 1000)
        } else {
            runningInstructionName = ""
            statusRow.visibility = View.GONE
            cancelView.visibility = View.GONE
            progressView.text = ""
            progressView.visibility = View.GONE
            clearScenarioResult()
        }
        for (i in 0 until rowsContainer.childCount) {
            rowsContainer.getChildAt(i).isClickable = !isRunning
        }
        for (button in runButtons) button.isEnabled = !isRunning
    }

    /**
     * 流式进度：每来一个 Delta 调用方把累计全文写进来（与设置页
     * runResult 同款）；有字才显示，自动跟到尾部看最新出的字。
     * 只能在主线程调（调用方在 appScope 里 collect，流本身带
     * flowOn(IO)，网络不在主线程）。
     */
    fun setProgressText(text: String) {
        if (text.isEmpty()) return
        progressView.text = text
        if (progressView.visibility != View.VISIBLE) {
            progressView.visibility = View.VISIBLE
        }
        progressView.post {
            val layout = progressView.layout ?: return@post
            val bottom = layout.getLineTop(progressView.lineCount) -
                progressView.height + progressView.paddingTop + progressView.paddingBottom
            if (bottom > 0) progressView.scrollTo(0, bottom)
        }
    }

    /**
     * 显示场景回复结果：意图／风险／建议＋各语气候选（6 种语气按
     * ScenarioTone 顺序，只显示有候选的语气）。点一条候选即调回调
     * （调用方填进输入框、回键盘）；本面板绝不自动发送。
     * 调用前须先解析成功（parseScenarioReply 非 null）；同时隐藏
     * 进度行与指令列表，场景结果独占面板。
     */
    fun showScenarioResult(result: ScenarioReplyResult, onCandidateClick: (String) -> Unit) {
        lastScenarioResult = result
        lastScenarioCallback = onCandidateClick
        scenarioContainer.removeAllViews()
        val density = context.resources.displayMetrics.density
        val vPad = (8 * density).toInt()
        scenarioContainer.addView(
            TextView(context).apply {
                text = context.getString(R.string.ai_scenario_hint)
                setTextSize(14f)
                setTextColor(colors.panel.candidateComment ?: colors.panel.candidateIndex)
                setPadding(0, vPad, 0, vPad)
            },
        )
        if (result.intent.isNotBlank()) {
            scenarioContainer.addView(
                TextView(context).apply {
                    text = context.getString(R.string.ai_scenario_intent, result.intent)
                    setTextSize(16f)
                    setTextColor(colors.panel.candidateText)
                    setPadding(0, vPad, 0, vPad)
                },
            )
        }
        scenarioContainer.addView(
            TextView(context).apply {
                val riskText = result.risk?.let { "$it/9" }
                    ?: context.getString(R.string.ai_scenario_risk_unrated)
                text = context.getString(R.string.ai_scenario_risk, riskText)
                setTextSize(16f)
                setTextColor(colors.panel.candidateText)
                setPadding(0, vPad, 0, vPad)
            },
        )
        if (result.advice.isNotBlank()) {
            scenarioContainer.addView(
                TextView(context).apply {
                    text = context.getString(R.string.ai_scenario_advice, result.advice)
                    setTextSize(16f)
                    setTextColor(colors.panel.candidateText)
                    setPadding(0, vPad, 0, vPad)
                },
            )
        }
        for (tone in ScenarioTone.entries) {
            val list = result.candidates.filter { it.tone == tone }
            if (list.isEmpty()) continue
            scenarioContainer.addView(
                TextView(context).apply {
                    text = tone.label
                    setTextSize(15f)
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(colors.panel.candidateText)
                    setPadding(0, (12 * density).toInt(), 0, vPad / 2)
                },
            )
            for (candidate in list) {
                scenarioContainer.addView(
                    TextView(context).apply {
                        text = candidate.text
                        setTextSize(16f)
                        setTextColor(colors.panel.candidateText)
                        // 候选行整行可点：48dp 最小触高（与关闭／取消同口径）。
                        minimumHeight = (48 * density).toInt()
                        gravity = Gravity.CENTER_VERTICAL
                        contentDescription = context.getString(
                            R.string.ai_scenario_candidate_fill,
                            candidate.text,
                        )
                        setPadding(0, vPad, 0, vPad)
                        setOnClickListener { onCandidateClick(candidate.text) }
                    },
                )
            }
        }
        progressView.visibility = View.GONE
        instructionsScrollView.visibility = View.GONE
        scenarioScrollView.visibility = View.VISIBLE
    }

    /** 清场景结果（新开面板／跑完复位／离态取消时调）。 */
    fun clearScenarioResult() {
        lastScenarioResult = null
        lastScenarioCallback = null
        scenarioContainer.removeAllViews()
        scenarioScrollView.visibility = View.GONE
        instructionsScrollView.visibility = View.VISIBLE
    }

    private fun emptyRowView(): TextView =
        TextView(context).apply {
            text = context.getString(R.string.ai_no_instructions)
            setTextSize(14f)
            setTextColor(colors.panel.candidateComment ?: colors.panel.candidateIndex)
            val vPad = (10 * context.resources.displayMetrics.density).toInt()
            setPadding(0, vPad, 0, vPad)
        }

    /**
     * 指令行：左名＋说明、右「运行」按钮（与设置页每行那个「运行」
     * 同款入口，不写死指令）；点行任意处或点「运行」都走同一回调。
     * 子项可点时父行点按不触发，不会一次点出两次。
     */
    private fun instructionRowView(instruction: AIInstruction): ViewGroup {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = !running
            // 行上下边距 0：四行全显示。真机面板可视高约 224dp，标题
            // 64dp＋四行 180dp＝244dp 超出约 20dp，第四行运行钮被裁。
            // 行高由两行文字定（约 41dp），行不再自带上下边距；
            // 行间只剩文字行距，整行可点、触摸高够。
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                if (!running) onInstructionClick?.invoke(instruction)
            }
        }
        val textBlock = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        textBlock.addView(
            TextView(context).apply {
                text = instruction.name
                setTextSize(16f)
                setTextColor(colors.panel.candidateText)
            },
        )
        if (instruction.detail.isNotBlank()) {
            textBlock.addView(
                TextView(context).apply {
                    text = instruction.detail
                    setTextSize(14f)
                    setTextColor(colors.panel.candidateComment ?: colors.panel.candidateIndex)
                },
            )
        }
        row.addView(
            textBlock,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        // 「运行」是真按钮：活动色圆角背景＋最小高 32dp。行本身可点（整行
        // onClick 与按钮同动作），按钮不必占满 48dp 触摸高；行高由两行
        // 文字定（约 41dp），32dp 按钮不撑高，四行能全显示。
        val runButton = TextView(context).apply {
            text = context.getString(R.string.ai_run)
            setTextSize(15f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colors.accentKeyText)
            background = runButtonBackground()
            gravity = Gravity.CENTER
            isEnabled = !running
            val hPad = (16 * context.resources.displayMetrics.density).toInt()
            val minH = (32 * context.resources.displayMetrics.density).toInt()
            minimumHeight = minH
            setPadding(hPad, 0, hPad, 0)
            setOnClickListener {
                if (!running) onInstructionClick?.invoke(instruction)
            }
        }
        runButtons.add(runButton)
        row.addView(
            runButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        return row
    }

    companion object {
        /** 指令列表滚动区初态可见行数（Jobeen 2026-12-09：恢复第五条，面板可滚动；只露四行，第五条滑到底才见）。 */
        const val VISIBLE_ROWS = 4

        /** 3 秒后状态行开始显示已过时间（上游 ToolPanelView 同值）。 */
        const val ELAPSED_SHOWN_AFTER_SECONDS = 3L

        /** 已过时间格式 m:ss（纯函数，可单测；上游 "%d:%02d" 同款）。 */
        fun formatElapsed(seconds: Long): String =
            String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

        /** 是否已到显示已过时间的时刻（纯函数，可单测）。 */
        fun shouldShowElapsed(elapsedSeconds: Long): Boolean =
            elapsedSeconds >= ELAPSED_SHOWN_AFTER_SECONDS

        /** 首字耗时格式（纯函数，可单测）：秒，一位小数，如 2.3s。 */
        fun formatFirstToken(ms: Long): String =
            String.format(java.util.Locale.ROOT, "%.1fs", ms / 1000.0)

        /**
         * 输入取数口径（纯函数，可单测）：优先输入框选中文字，
         * 没选中才取剪贴板；两边都空返回空串（调用方弹“没有可发送的文字”，不跑）。
         */
        fun resolveInput(selectedText: String, clipboardText: String): String =
            if (selectedText.isNotBlank()) selectedText else clipboardText

        /**
         * 流错误文案口径（纯函数，可单测；与设置页 AiSettingsScreen
         * 同款）：messageRes 优先，其次 missing_token 用缺 token
         * 文案，其余用事件自带 message。
         */
        fun resolveErrorText(
            error: AiStreamEvent.Error,
            missingTokenText: String,
            resolveRes: (Int) -> String,
        ): String = error.messageRes?.let { resolveRes(it) }
            ?: if (error.code == "missing_token") missingTokenText else error.message

        /** 跑完是否值得回填（纯函数，可单测）：空白结果不回填。 */
        fun shouldCommit(result: String): Boolean = result.isNotBlank()

        /**
         * 回填是否先删光标前原文（纯函数，可单测）：命令面板跑完回填
         * 结果时，无选区且光标前正好是刚跑的那段原文（粘贴进输入框
         * 没选中就润色的走法），先删原文再放结果，输入框里只剩润色
         * 结果；有选区（提交会替换选区）／光标前不是原文（从别处复制
         * 来、输入框里没有这段）／原文为空时不删，保持直接插入。
         * 比较先做空白归一化：光标前与原文只差首尾空白（如尾部换行）
         * 也判替换；判替换后删的仍是原文长度那段（调用方按原文长度删）。
         */
        fun shouldReplaceSourceBeforeCursor(
            selectedText: String?,
            beforeCursor: String?,
            source: String,
        ): Boolean = source.isNotEmpty() &&
            selectedText.isNullOrEmpty() &&
            beforeCursor?.trim() == source.trim()
    }
}
