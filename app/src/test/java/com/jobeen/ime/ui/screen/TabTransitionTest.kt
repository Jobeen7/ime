// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * tab 切换过渡抄对端的值（不许自定）：滑动 300ms＋easeOut、
 * 淡入 220ms＋easeInOut、淡入层不透明页底色深 #000000／浅 #FCF8F9。
 */
class TabTransitionTest {

    @Test
    fun slideDuration_is300() {
        assertEquals(300, TAB_SLIDE_DURATION_MS)
    }

    @Test
    fun fadeDuration_is220() {
        assertEquals(220, TAB_FADE_DURATION_MS)
    }

    // CubicBezierEasing 的 a/b/c/d 是私有的，测行为不读字段：用独立
    // 的三次贝塞尔求值（控制点按对端字面值写死）对照 transform()。
    private fun bezierY(a: Float, b: Float, c: Float, d: Float, x: Float): Float {
        // x(t) 单调递增，二分找 t 再算 y(t)。
        var lo = 0f
        var hi = 1f
        repeat(40) {
            val mid = (lo + hi) / 2f
            val xt = 3f * (1f - mid) * (1f - mid) * mid * a +
                3f * (1f - mid) * mid * mid * c + mid * mid * mid
            if (xt < x) lo = mid else hi = mid
        }
        val t = (lo + hi) / 2f
        return 3f * (1f - t) * (1f - t) * t * b +
            3f * (1f - t) * t * t * d + t * t * t
    }

    @Test
    fun slideEasing_isEaseOut() {
        // easeOut＝Cubic(0.0, 0.0, 0.58, 1.0)，Flutter curves.dart:1630。
        for (x in listOf(0.25f, 0.5f, 0.75f)) {
            assertEquals(bezierY(0f, 0f, 0.58f, 1f, x), TabSlideEasing.transform(x), 0.01f)
        }
        assertEquals(0f, TabSlideEasing.transform(0f), 0.001f)
        assertEquals(1f, TabSlideEasing.transform(1f), 0.001f)
    }

    @Test
    fun fadeEasing_isEaseInOut() {
        // easeInOut＝Cubic(0.42, 0.0, 0.58, 1.0)，Flutter curves.dart:1733。
        for (x in listOf(0.25f, 0.5f, 0.75f)) {
            assertEquals(bezierY(0.42f, 0f, 0.58f, 1f, x), TabFadeEasing.transform(x), 0.01f)
        }
        assertEquals(0f, TabFadeEasing.transform(0f), 0.001f)
        assertEquals(1f, TabFadeEasing.transform(1f), 0.001f)
    }

    @Test
    fun fadePageBackground_isOpaquePageBackground() {
        assertEquals(Color(0xFF000000), fadePageBackgroundColor(true))
        assertEquals(Color(0xFFFCF8F9), fadePageBackgroundColor(false))
    }
}
