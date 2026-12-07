// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5：tint 隔离修复（c9209cf5）无复现测试。本文件钉死现网 Prism
 * tint 路径可 JVM 验证的那一半——[glassTint] 求出的 tint 本身：
 * 它必须是盖在透镜拷贝上的一层半透明 veil，而不是把整个矩形
 * 涂死的实色（旧 bug：tint 画在共享画布上，整条底栏被染）。
 *
 * 覆盖缺口（JVM-only 套件测不了，需 Compose UI / 截图测试）：
 * saveLayer 隔离、KyantGlass.kt 的 colorFilter、PrismDockGlass.kt
 * 的 BlendMode.Plus drawRect——绘制落点在 draw scope 里，无纯函数
 * 接缝；此处只钉死 tint 值的隔离前提（半透明、源自卡色、与档位无关
 * 的固定浅色 veil），绘制隔离本身仍待 UI 层验证。
 */
class PrismTintIsolationTest {

    private fun hue(argb: Int): Double = Hct.fromInt(argb).hue
    private fun chroma(argb: Int): Double = Hct.fromInt(argb).chroma

    @Test
    fun tint_isTranslucentForEveryKindAndMode() {
        // 隔离前提：tint 永远是半透明 veil。alpha == 1 会把透镜拷贝
        // 下面的内容盖死（整块涂死＝旧 bug 的可见形态）；alpha == 0
        // 则 tint 不存在。两档（深／浅）× 四种 tint 全须落在此区间。
        val card = Color(0xFF19191C)
        for (kind in GlassTintKind.entries) {
            for (dark in listOf(true, false)) {
                val alpha = glassTint(kind, card, dark).alpha
                assertTrue("$kind dark=$dark 的 tint 必须是半透明 veil，实际 alpha=$alpha", alpha > 0f && alpha < 1f)
            }
        }
    }

    @Test
    fun tint_darkPreservesCardHueAndChroma() {
        // 深色 tint 是卡色的同 hue／同 chroma、仅 tone 上移（+7／+18），
        // 不是一块与卡色无关的平板色：色相一变，整条底栏就染偏。
        val card = Color(0xFF22406B)
        for (kind in GlassTintKind.entries) {
            val tint = glassTint(kind, card, true)
            assertEquals(
                "深色 $kind tint 须与卡色同 hue",
                hue(card.toArgb()), hue(tint.toArgb()), 1.0,
            )
            assertEquals(
                "深色 $kind tint 须与卡色同 chroma",
                chroma(card.toArgb()), chroma(tint.toArgb()), 1.0,
            )
        }
    }

    @Test
    fun tint_lightFixedKindsDoNotDependOnCard() {
        // 浅色 regular／banner／pill 是固定 veil 值，与底下的卡色无关：
        // 换一张卡，tint 必须一字不动——否则 tint 就是在往矩形上涂卡色。
        // menu 例外（设计上就是卡色 @0.55，见 glassTint），不在此列。
        val cardA = Color(0xFFF0EDEE)
        val cardB = Color(0xFFDDE8F5)
        for (kind in listOf(GlassTintKind.REGULAR, GlassTintKind.BANNER, GlassTintKind.PILL)) {
            assertEquals(
                "浅色 $kind tint 须与卡色无关",
                glassTint(kind, cardA, false),
                glassTint(kind, cardB, false),
            )
        }
    }
}
