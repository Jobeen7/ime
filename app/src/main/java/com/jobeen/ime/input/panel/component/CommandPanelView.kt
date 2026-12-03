// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.panel.component

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.method.ScrollingMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jobeen.ime.R
import com.jobeen.ime.data.ai.AiStreamEvent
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

    private var running: Boolean = false

    /** 关闭 × 用主题 error 语义色（跟随主题，不硬编码红色值）。 */
    private fun errorColor(): Int =
        com.google.android.material.color.MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorError,
            colors.panel.candidateText,
        )

    private val titleView = TextView(context).apply {
        text = context.getString(R.string.ai_title)
        setTextSize(22f)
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
        visibility = View.GONE
        val hPad = (16 * context.resources.displayMetrics.density).toInt()
        val vPad = (4 * context.resources.displayMetrics.density).toInt()
        setPadding(hPad, vPad, hPad, vPad)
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

    /** 各行右侧的「运行」按钮：运行中一并禁点（setRunning 里切）。 */
    private val runButtons = mutableListOf<View>()

    /** 「运行」按钮的圆角背景：换肤时与按钮文字一起重着色。 */
    private val runButtonBackgrounds = mutableListOf<GradientDrawable>()

    /** 「运行」真按钮背景：强调色填充＋全圆角（不用裸文字冒充按钮）。 */
    private fun runButtonBackground(): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f * context.resources.displayMetrics.density
            setColor(this@CommandPanelView.colors.accentKeyBackground)
        }.also { runButtonBackgrounds.add(it) }

    private val rowsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = (16 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 2)
    }

    init {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val hPad = (16 * context.resources.displayMetrics.density).toInt()
            val vPad = (8 * context.resources.displayMetrics.density).toInt()
            setPadding(hPad, vPad, hPad, vPad)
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
            statusView,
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
    }

    override fun refreshTheme(newColors: KeyboardColors.ColorScheme) {
        super.refreshTheme(newColors)
        titleView.setTextColor(newColors.panel.candidateText)
        closeView.setTextColor(errorColor())
        statusView.setTextColor(
            newColors.panel.candidateComment ?: newColors.panel.candidateIndex,
        )
        progressView.setTextColor(newColors.panel.candidateText)
        for (background in runButtonBackgrounds) {
            background.setColor(newColors.accentKeyBackground)
        }
        for (button in runButtons) {
            (button as? TextView)?.setTextColor(newColors.accentKeyText)
        }
    }

    /** 重建指令行：空表显示一行「暂无指令」（不可点）；行点按走回调。 */
    fun setInstructions(instructions: List<AIInstruction>) {
        runButtons.clear()
        runButtonBackgrounds.clear()
        rowsContainer.removeAllViews()
        if (instructions.isEmpty()) {
            rowsContainer.addView(emptyRowView())
            return
        }
        for (instruction in instructions) {
            rowsContainer.addView(instructionRowView(instruction))
        }
    }

    /**
     * 运行中：状态行显示带指令名的进度（「正在润色…」）、各行与
     * 「运行」按钮禁点；跑完／取消恢复，进度行隐藏并清空。
     */
    fun setRunning(isRunning: Boolean, instructionName: String = "") {
        running = isRunning
        if (isRunning) {
            statusView.text =
                if (instructionName.isNotBlank()) {
                    context.getString(R.string.ai_running_named, instructionName)
                } else {
                    context.getString(R.string.ai_running)
                }
            statusView.visibility = View.VISIBLE
            progressView.text = ""
            progressView.visibility = View.GONE
        } else {
            statusView.visibility = View.GONE
            progressView.text = ""
            progressView.visibility = View.GONE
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
            val vPad = (8 * context.resources.displayMetrics.density).toInt()
            setPadding(0, vPad, 0, vPad)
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
        // 「运行」是真按钮：强调色圆角背景＋最小高 48dp（原裸文字约 23dp 高）。
        val runButton = TextView(context).apply {
            text = context.getString(R.string.ai_run)
            setTextSize(15f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colors.accentKeyText)
            background = runButtonBackground()
            gravity = Gravity.CENTER
            isEnabled = !running
            val hPad = (16 * context.resources.displayMetrics.density).toInt()
            val minH = (48 * context.resources.displayMetrics.density).toInt()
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
