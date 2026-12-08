// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.input.keyboard.key

import android.animation.ValueAnimator
import com.jobeen.ime.input.panel.TOOLBAR_PRESS_DURATION_MS
import com.jobeen.ime.skin.model.KeyAnimationSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 按压与按键动画修复守卫（动画审计 §7／§10）：
 * 钉住新口径的数值与纯函数——按压淡入 150ms、抬起单段淡出 120ms、
 * 涟漪 200ms、工具栏按压 150ms、transform 循环钳制与复原短一档、
 * 拉伸回弹临界阻尼弹簧。View 实例化在纯 JUnit 下测不了，本文件钉
 * 纯函数与共享常量层；动画器接线（插值器、起止值）需真机验收。
 */
class KeyPressAnimationFixTest {

    private val delta = 0.001f

    // ---- A1 / A2 / M3 / M6b：按压淡入与抬起淡出 ----

    @Test
    fun pressFadeIs150ms() {
        assertEquals(150L, KEY_PRESS_FADE_MS)
    }

    @Test
    fun releaseFadeIs120msAndShorterThanPress() {
        assertEquals(120L, KEY_RELEASE_FADE_MS)
        assertTrue(KEY_RELEASE_FADE_MS < KEY_PRESS_FADE_MS)
    }

    @Test
    fun pressFadeWithinHighFrequencyLimit() {
        assertTrue(KEY_PRESS_FADE_MS <= 150L)
        assertTrue(KEY_RELEASE_FADE_MS <= 150L)
    }

    // ---- M1：按键涟漪 ----

    @Test
    fun rippleDurationWithin150To250ms() {
        assertEquals(200L, KEYBOARD_RIPPLE_DURATION_MS)
        assertTrue(KEYBOARD_RIPPLE_DURATION_MS in 150L..250L)
    }

    // ---- M4：工具栏按压 ----

    @Test
    fun toolbarPressIs150ms() {
        assertEquals(150L, TOOLBAR_PRESS_DURATION_MS)
    }

    // ---- C15：transform 循环钳制 ----

    @Test
    fun infiniteRepeatIsBanned() {
        assertEquals(0, clampTransformRepeatCount(ValueAnimator.INFINITE))
    }

    @Test
    fun negativeRepeatIsBanned() {
        assertEquals(0, clampTransformRepeatCount(-100))
    }

    @Test
    fun repeatCountCappedAtTen() {
        assertEquals(10, clampTransformRepeatCount(100))
        assertEquals(10, clampTransformRepeatCount(10))
        assertEquals(5, clampTransformRepeatCount(5))
        assertEquals(0, clampTransformRepeatCount(0))
    }

    // ---- B10：transform 复原比进入短一档 ----

    @Test
    fun restoreIsTwoThirdsOfEnter() {
        assertEquals(200L, transformRestoreDurationMs(300, 300))
        assertEquals(80L, transformRestoreDurationMs(120, 120))
    }

    @Test
    fun restoreNeverExceedsSkinReleaseDuration() {
        assertEquals(100L, transformRestoreDurationMs(300, 100))
    }

    @Test
    fun restoreHas50msFloor() {
        assertEquals(50L, transformRestoreDurationMs(60, 60))
        assertEquals(50L, transformRestoreDurationMs(0, 0))
    }

    // ---- A5 / M6a：拉伸回弹临界阻尼弹簧 ----

    @Test
    fun stretchBackSettlesIn260ms() {
        assertEquals(260L, StretchBackSpring.DURATION_MS)
    }

    @Test
    fun stretchSpringStartsAtZeroAndNearlySettlesAtEnd() {
        assertEquals(0f, StretchBackSpring.progressAt(0f), delta)
        val end = StretchBackSpring.progressAt(1f)
        assertTrue(end in 0.97f..0.99f)
    }

    @Test
    fun stretchSpringNeverOvershoots() {
        var previous = 0f
        var step = 0f
        while (step <= 1.0001f) {
            val current = StretchBackSpring.progressAt(step)
            assertTrue(current <= 1f)
            assertTrue(current >= previous)
            previous = current
            step += 0.05f
        }
    }

    @Test
    fun stretchSpringInterpolatorMatchesProgress() {
        val interpolator = StretchBackSpring.interpolator()
        assertEquals(
            StretchBackSpring.progressAt(0.5f),
            interpolator.getInterpolation(0.5f),
            delta,
        )
    }

    // ---- C16b：按压下沉缺省关闭 ----

    @Test
    fun pressedSinkDefaultsToZero() {
        assertEquals(0f, KeyAnimationSpec().pressedSinkDp, delta)
        assertEquals(8f, KeyAnimationSpec.MAX_PRESSED_SINK_DP, delta)
    }
}
