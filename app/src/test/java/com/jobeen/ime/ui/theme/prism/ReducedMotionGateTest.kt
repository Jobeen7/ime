// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import com.jobeen.ime.ui.screen.dialogGrowScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * G-RM：全 app 减弱动效门。钉死门控的纯函数部分（JVM 可测）：
 * - 系统信号换算（[PrismMotion.isReducedMotion] 带参重载）：动画缩放为 0
 *   即减弱动效；无参生产入口读 ValueAnimator.areAnimatorsEnabled()，
 *   JVM 测试跑不了 android stub，故只测换算。
 * - 页签切换位移（[PrismMotion.tabSlideOffsetX]）：减弱时位移为 0，
 *   只留透明度淡入；不减弱时与原来一致。
 * - 对话框综合缩放（[dialogGrowScale]）：减弱时不缩放，只留透明度；
 *   不减弱时与原来一致（进场缩放 × 退出缩放）。
 * - 底栏胶囊门控开关（[PrismDockDragAnimation.reducedMotion]）：
 *   只钉死开关本身的存取；滑动／落位要帧时钟，JUnit-only 套件不跑。
 *
 * 覆盖缺口（无纯函数接缝，JVM 测不了）：各组合点的分支本身
 * （ImeActivity 页签 offset、SettingsDialog graphicsLayer、
 * SettingsGroup／PrismFabOverlay 的 AnimatedVisibility、
 * PrismSwitch 旋钮）——分支条件就是上面钉死的纯函数，行为须真机核
 * （开启动画缩放 0 的设备上看一遍）。
 */
class ReducedMotionGateTest {

    private val delta = 0.0001f

    // ---- 系统信号换算 ----

    @Test
    fun isReducedMotion_animatorsEnabled_meansFullMotion() {
        assertFalse(PrismMotion.isReducedMotion(animatorsEnabled = true))
    }

    @Test
    fun isReducedMotion_animatorsDisabled_meansReducedMotion() {
        assertTrue(PrismMotion.isReducedMotion(animatorsEnabled = false))
    }

    @Test
    fun isReducedMotion_noArgDefaultsToFullMotionOnJvm() {
        // JVM 单元测试里 Build.VERSION.SDK_INT 为 0，走 API 26 以下默认分支，
        // 不触 android stub；钉死该默认行为（生产设备上 SDK_INT >= 26 才读系统值）。
        assertFalse(PrismMotion.isReducedMotion())
    }

    // ---- 页签切换位移 ----

    @Test
    fun tabSlideOffsetX_reducedMotion_isZeroAtAnyProgress() {
        for (progress in floatArrayOf(0f, 0.5f, 1f)) {
            for (direction in intArrayOf(1, -1)) {
                assertEquals(
                    0f,
                    PrismMotion.tabSlideOffsetX(progress, 400f, direction, reducedMotion = true),
                    delta,
                )
            }
        }
    }

    @Test
    fun tabSlideOffsetX_fullMotion_unchanged() {
        assertEquals(
            48f,
            PrismMotion.tabSlideOffsetX(0f, 400f, 1, reducedMotion = false),
            delta,
        )
        assertEquals(
            24f,
            PrismMotion.tabSlideOffsetX(0.5f, 400f, 1, reducedMotion = false),
            delta,
        )
        assertEquals(
            0f,
            PrismMotion.tabSlideOffsetX(1f, 400f, 1, reducedMotion = false),
            delta,
        )
        assertEquals(
            -48f,
            PrismMotion.tabSlideOffsetX(0f, 400f, -1, reducedMotion = false),
            delta,
        )
    }

    @Test
    fun tabSlideAlpha_fadeKeptUnderReducedMotion() {
        // 减弱时只去位移，透明度淡入（0.6 → 1）保留。
        assertEquals(0.6f, PrismMotion.tabSlideAlpha(0f), delta)
        assertEquals(0.8f, PrismMotion.tabSlideAlpha(0.5f), delta)
        assertEquals(1f, PrismMotion.tabSlideAlpha(1f), delta)
    }

    // ---- 对话框综合缩放 ----

    @Test
    fun dialogGrowScale_reducedMotion_isOneAtAnyProgress() {
        for (enter in floatArrayOf(0f, 0.5f, 1f)) {
            for (exit in floatArrayOf(0f, 0.5f, 1f)) {
                assertEquals(1f, dialogGrowScale(enter, exit, reducedMotion = true), delta)
            }
        }
    }

    @Test
    fun dialogGrowScale_fullMotion_isEnterTimesExit() {
        assertEquals(0.98f, dialogGrowScale(0f, 1f, reducedMotion = false), delta)
        assertEquals(1f, dialogGrowScale(1f, 1f, reducedMotion = false), delta)
        assertEquals(0.995f, dialogGrowScale(1f, 0.5f, reducedMotion = false), delta)
        // 进场 0（0.98）× 退出 0（0.99）。
        assertEquals(0.9702f, dialogGrowScale(0f, 0f, reducedMotion = false), delta)
    }

    // ---- 底栏胶囊门控开关 ----

    private fun dragAnimation(reducedMotion: Boolean): PrismDockDragAnimation =
        PrismDockDragAnimation(
            animationScope = CoroutineScope(Dispatchers.Unconfined),
            initialValue = 2f,
            valueRange = 0f..4f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> },
            reducedMotion = reducedMotion,
        )

    @Test
    fun dockDragAnimation_reducedMotionFlag_stored() {
        assertTrue(dragAnimation(reducedMotion = true).reducedMotion)
        assertFalse(dragAnimation(reducedMotion = false).reducedMotion)
    }

    @Test
    fun dockDragAnimation_reducedMotionFlag_defaultsToFalse() {
        val anim = PrismDockDragAnimation(
            animationScope = CoroutineScope(Dispatchers.Unconfined),
            initialValue = 2f,
            valueRange = 0f..4f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> },
        )
        assertFalse(anim.reducedMotion)
    }
}
