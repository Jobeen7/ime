// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 白圈全 app 去除（2026-12-10 施工单 17，他定全 app）守卫：
 * 白圈在共用玻璃链 flGlassChain 的两道白 .border()（rim 1dp 白渐变
 * alpha 0.28、hairline 0.67dp 白渐变 alpha 0.35）；改共用链，
 * 全 app 玻璃面（卡片、对话框、菜单、按钮、顶栏钮）一起去白圈。
 * 其后同口径补齐三处：卡片高亮关（flGlassChain 的 highlight alpha 归零）、
 * 开关轨道白圈删、底栏条与胶囊的 shader rim 归零（玻璃底色／模糊／
 * 折射／hairline 暗线保留）。
 * 主机无 Robolectric，守卫读源码是现有做法（见 DialogExitActionTest）。
 */
class GlassWhiteRingGuardTest {

    private fun sourceText(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(6) {
            val current = dir ?: return@repeat
            val candidate = File(current, relative)
            if (candidate.isFile) return candidate.readText()
            dir = current.parentFile
        }
        throw AssertionError("找不到 $relative（user.dir=${System.getProperty("user.dir")}）")
    }

    private fun flGlassChainBody(): String {
        val text = sourceText("app/src/main/java/com/jobeen/ime/ui/theme/prism/KyantGlass.kt")
        val start = text.indexOf("fun Modifier.flGlassChain(")
        assertTrue(start >= 0)
        return text.substring(start)
    }

    @Test
    fun flGlassChain_hasNoWhiteBorder() {
        val body = flGlassChainBody()
        assertFalse(body.contains(".border("))
        assertFalse(body.contains("Color.White"))
        assertFalse(body.contains("rimAlpha"))
        assertFalse(body.contains("hairlineAlpha"))
    }

    @Test
    fun glassStyle_hasNoRimOrHairlineConfig() {
        val text = sourceText("app/src/main/java/com/jobeen/ime/ui/theme/prism/LiquidGlass.kt")
        // 仅断言代码（KDoc 里对端参照值的文字 rim/hairline 不管）。
        assertFalse(text.contains("val rim"))
        assertFalse(text.contains("val hairline"))
        assertFalse(text.contains("rim ="))
        assertFalse(text.contains("hairline ="))
        assertFalse(text.contains("rimAlpha"))
        assertFalse(text.contains("hairlineAlpha"))
        assertFalse(text.contains(".rim"))
        assertFalse(text.contains(".hairline"))
    }

    @Test
    fun flGlassChain_keepsTintBlurLensSaturation() {
        // 只去白描边：玻璃本身（底色／模糊／折射／饱和）不动。
        val body = flGlassChainBody()
        assertTrue(body.contains("drawBackdrop"))
        assertTrue(body.contains("blur("))
        assertTrue(body.contains("lens("))
        assertTrue(body.contains("drawRect(tint)"))
    }

    @Test
    fun flGlassChain_highlightOff() {
        val body = flGlassChainBody()
        assertTrue(body.contains("highlight = { Highlight(alpha = 0f) }"))
        assertFalse(body.contains("Highlight.Default"))
    }

    @Test
    fun prismSwitch_hasNoTrackWhiteStroke() {
        val text = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/theme/prism/PrismComponents.kt",
        )
        val start = text.indexOf("fun PrismSwitch(")
        val end = text.indexOf("/** 玻璃胶囊按钮", start)
        assertTrue(start >= 0 && end > start)
        val body = text.substring(start, end)
        // 轨道白描边删；旋钮白渐变与形态保留。
        assertFalse(body.contains("drawRoundRect("))
        assertTrue(body.contains("Brush.radialGradient("))
        assertTrue(body.contains("trackWidth - knob - 2.dp"))
    }

    @Test
    fun dockRim_zeroGlassKept() {
        val text = sourceText(
            "app/src/main/java/com/jobeen/ime/ui/theme/prism/LiquidPrismDock.kt",
        )
        // 条与胶囊两处 rim 归零。
        assertTrue(text.split("rim = 0f,").size - 1 == 2)
        assertFalse(text.contains("rim = 0.35f"))
        assertFalse(text.contains("rim = if"))
        // 玻璃保留：底色／模糊／折射／hairline 暗线不动。
        assertTrue(text.contains("tint = containerColor"))
        assertTrue(text.contains("haze = 0.72f"))
        assertTrue(text.contains("hazeBlurDp = 15.6f"))
        assertTrue(text.contains("refractionDp = 60f"))
        assertTrue(text.contains("hairline = 0.42f"))
        assertTrue(text.contains("highlight = { Highlight(alpha = 0f) }"))
        assertFalse(text.contains("Highlight.Default"))
    }
}
