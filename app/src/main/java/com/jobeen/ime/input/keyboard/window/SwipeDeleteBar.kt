// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.keyboard.window

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.jobeen.ime.data.keyboard.theme.KeyboardColors

/**
 * 退格左拖候选栏覆盖层：与条区同矩形，拖删期间盖住候选／工具栏。
 * 主行显示剩余文字预览＋待删段（粉红＋删除线，待删段紧邻光标、
 * 在剩余之后），副行显示提示（触发／全恢复）或「松手删除 N 字」。
 * 文本过长时从剩余段头部省略，待删段优先完整显示。
 */
internal class SwipeDeleteBar(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 17f * density
    }
    private val pendingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 17f * density
        color = PENDING_PINK
        flags = flags or Paint.STRIKE_THRU_TEXT_FLAG
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * density
        textAlign = Paint.Align.CENTER
    }

    private var backgroundColor: Int = 0
    private var remaining: String = ""
    private var pending: String = ""
    private var hint: String = ""

    init {
        visibility = GONE
        isClickable = false
        isFocusable = false
    }

    /**
     * 更新覆盖层内容并显示。[hintText] 为空时副行按待删字数显示
     * 「松手删除 N 字」。
     */
    fun show(
        colors: KeyboardColors.ColorScheme,
        remainingText: String,
        pendingText: String,
        pendingCount: Int,
        hintText: String?,
    ) {
        backgroundColor = colors.background
        mainPaint.color = colors.panel.candidateText
        hintPaint.color = colors.panel.candidateIndex
        remaining = displayText(remainingText)
        pending = displayText(pendingText)
        hint = hintText ?: "松手删除 $pendingCount 字"
        visibility = VISIBLE
        invalidate()
    }

    fun hide() {
        visibility = GONE
        remaining = ""
        pending = ""
        hint = ""
    }

    /** 预览文本单行化：换行以符号占位，不把覆盖层撑成多行。 */
    private fun displayText(text: String): String =
        text.replace('\n', '↵').replace('\r', '↵')

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(backgroundColor)
        val pad = 16f * density
        val avail = width - pad * 2f
        if (avail <= 0f) return
        // 主行：剩余＋待删居中成串；过长先省略剩余头部，
        // 待删本身仍过长时再省略待删头部（保留紧邻光标的尾部）。
        var rem = remaining
        var pen = pending
        val penWidth = pendingPaint.measureText(pen)
        if (penWidth > avail) {
            pen = ellipsizeStart(pen, pendingPaint, avail)
        }
        val remAvail = avail - pendingPaint.measureText(pen)
        if (mainPaint.measureText(rem) > remAvail) {
            rem = ellipsizeStart(rem, mainPaint, remAvail)
        }
        val totalWidth = mainPaint.measureText(rem) + pendingPaint.measureText(pen)
        var x = (width - totalWidth) / 2f
        val mainBaseline = height * 0.42f + mainPaint.textSize * 0.35f
        if (rem.isNotEmpty()) {
            canvas.drawText(rem, x, mainBaseline, mainPaint)
            x += mainPaint.measureText(rem)
        }
        if (pen.isNotEmpty()) {
            canvas.drawText(pen, x, mainBaseline, pendingPaint)
        }
        val hintBaseline = height * 0.78f + hintPaint.textSize * 0.35f
        canvas.drawText(hint, width / 2f, hintBaseline, hintPaint)
    }

    /** 从头部省略到 [maxWidth] 内，省略号占位在最前。 */
    private fun ellipsizeStart(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        val ellipsis = "…"
        if (paint.measureText(ellipsis) > maxWidth) return ""
        var start = 0
        while (start < text.length &&
            paint.measureText(ellipsis + text.substring(start)) > maxWidth
        ) {
            // 按码点步进，不劈代理对。
            start += Character.charCount(text.codePointAt(start))
        }
        return if (start == 0) text else ellipsis + text.substring(start)
    }

    private companion object {
        /** 待删段粉红。 */
        const val PENDING_PINK: Int = 0xFFFF2D55.toInt()
    }
}
