// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.speech

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 语音悬浮层进出场动效守卫（动画审计 §11）：
 * 主机无 Robolectric，View 动效断言不到，守卫读源码是现有做法
 * （见 CardHorizontalPaddingGuardTest）。
 *
 * - 进场：波形不做缩放，只留淡入（旧实现从 1.3 缩回，30% 的变化，
 *   每次显示都先放大再缩回）。
 * - 退场：与进场一致用 ease-out（DecelerateInterpolator），100ms
 *   保留（已短于进场的 300ms）。
 */
class SpeechOverlayAnimationFixTest {

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir"))
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate
            dir = current.parentFile
        }
        fail("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
        error("unreachable")
    }

    private fun sourceText(): String =
        sourceFile("app/src/main/java/com/jobeen/ime/input/speech/SpeechOverlayView.kt")
            .readText()

    /** 从 "fun name() {" 起按花括号配对截出整个函数体。 */
    private fun functionBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("找不到 $signature", start >= 0)
        var depth = 0
        var started = false
        var end = start
        while (end < source.length) {
            when (source[end]) {
                '{' -> {
                    depth++
                    started = true
                }
                '}' -> depth--
            }
            if (started && depth == 0) break
            end++
        }
        return source.substring(start, end + 1)
    }

    @Test
    fun show_hasNoWaveScale_onlyFadeIn() {
        val show = functionBody(sourceText(), "fun show() {")
        assertFalse(
            "语音进场不许缩放波形：show() 里不许出现 scaleX/scaleY（旧值 1.3→1 是 30% 变化）",
            show.contains("scaleX") || show.contains("scaleY"),
        )
        assertTrue(
            "语音进场必须保留淡入：alpha 0→1、300ms、DecelerateInterpolator",
            show.contains("alpha = 0f") &&
                show.contains("animate().alpha(1f).setDuration(300)") &&
                show.contains("DecelerateInterpolator()"),
        )
        assertTrue(
            "语音进场仍须启动波形动画",
            show.contains("waveView.startAnim()"),
        )
    }

    @Test
    fun hide_usesDecelerateInterpolator_100ms() {
        val hide = functionBody(sourceText(), "fun hide() {")
        assertTrue(
            "语音退场必须用 DecelerateInterpolator（ease-out），不许用 AccelerateInterpolator",
            hide.contains("DecelerateInterpolator()"),
        )
        assertFalse(
            "语音退场不许用 AccelerateInterpolator",
            hide.contains("AccelerateInterpolator"),
        )
        assertTrue(
            "语音退场时长保持 100ms（短于进场 300ms）",
            hide.contains("animate().alpha(0f).setDuration(100)"),
        )
        assertTrue(
            "语音退场结束仍须置 GONE 并停波形",
            hide.contains("visibility = GONE") && hide.contains("waveView.stopAnim()"),
        )
    }

    @Test
    fun file_hasNoAccelerateInterpolatorOrWaveScaleStart() {
        val source = sourceText()
        assertFalse(
            "SpeechOverlayView.kt 全文件不许再出现 AccelerateInterpolator",
            source.contains("AccelerateInterpolator"),
        )
        assertFalse(
            "SpeechOverlayView.kt 全文件不许再出现 1.3 的缩放起步值",
            source.contains("1.3f"),
        )
    }
}
