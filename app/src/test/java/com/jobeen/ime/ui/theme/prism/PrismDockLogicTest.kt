// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M7：prism/ 包约 3969 行零测试。本文件钉死其中 JVM 可测的纯逻辑：
 * 动效常量（[PrismMotion]，数值逐个取自上游、不自己编）、阻尼拖动
 * 的初始同步态（[PrismDockDragAnimation] 的 value／progress／
 * pressProgress／scale／velocity 初值）、跨页记忆的默认值
 * （[PrismDockMemory]）。
 *
 * 例外：TabFadeMs=300（上游 220ms）与两档缓动统一，2026-12-08
 * 用户令“小位移+淡入”改，偏离记在 PrismMotion.kt 注释里，本文件
 * 按新值断言（见 motion_dockAndTabDurations 与
 * tabSwitch_smallSlideFade_values）。
 *
 * 覆盖缺口（无纯函数接缝，JVM 测不了）：
 * - 胶囊落点／pill 几何（tabWidth／pillWidth／pillX）与点按-拖动
 *   判别（dragAcc > tapSlop）都内联在 LiquidPrismDock.kt 的组合
 *   代码里；弹簧（travelSpring spring(0.52, 370) 等）是
 *   PrismDockDragAnimation 的 private val。想测它们须先抽纯函数。
 * - 动画执行（animateTo／press／resetTo）要帧时钟，JUnit-only
 *   套件不跑；此处只断言构造后的同步初值，不启动动画。
 */
class PrismDockLogicTest {

    private val delta = 0.001f

    // ---- PrismMotion：上游数值钉死（PrismMotion.kt 头注释：数值不自己编） ----

    @Test
    fun motion_dockAndTabDurations() {
        // 底栏胶囊平移 300ms easeOutCubic；页签滑动 300ms EaseOutCubic；
        // 页签淡入 300ms EaseOutCubic（上游 220ms easeInOut，2026-12-08
        // 用户令“小位移+淡入”改，偏离记在 PrismMotion.kt）；主题交叉淡 200ms。
        assertEquals(300, PrismMotion.DockMs)
        assertEquals(300, PrismMotion.TabSlideMs)
        assertEquals(300, PrismMotion.TabFadeMs)
        assertEquals(200, PrismMotion.ThemeFadeMs)
    }

    // ---- 页签切换“小位移+淡入”（2026-12-08 用户令改） ----

    @Test
    fun tabSwitch_smallSlideFade_values() {
        // 位移系数 0.12（原 0.34）、滑动起步透明度 0.6、两档时长 300、
        // 共用缓动就是 EaseOutCubic（与底栏胶囊同一条曲线）。
        assertEquals(0.12f, PrismMotion.TabSlideOffsetFraction, delta)
        assertEquals(0.6f, PrismMotion.TabSlideStartAlpha, delta)
        assertEquals(300, PrismMotion.TabSlideMs)
        assertEquals(300, PrismMotion.TabFadeMs)
        assertTrue(PrismMotion.TabEasing === PrismMotion.EaseOutCubic)
        // 滑动档透明度：起步 0.6 → 1，中点 0.8。
        assertEquals(0.6f, PrismMotion.tabSlideAlpha(0f), delta)
        assertEquals(0.8f, PrismMotion.tabSlideAlpha(0.5f), delta)
        assertEquals(1f, PrismMotion.tabSlideAlpha(1f), delta)
        // 滑动档位移：起步 0.12 屏宽，到位 0；方向反向时位移反向。
        assertEquals(48f, PrismMotion.tabSlideOffsetX(0f, 400f, 1), delta)
        assertEquals(24f, PrismMotion.tabSlideOffsetX(0.5f, 400f, 1), delta)
        assertEquals(0f, PrismMotion.tabSlideOffsetX(1f, 400f, 1), delta)
        assertEquals(-48f, PrismMotion.tabSlideOffsetX(0f, 400f, -1), delta)
    }

    @Test
    fun motion_popupAndDialogDurations_matchUpstream() {
        assertEquals(450, PrismMotion.PopupOpenMs)
        assertEquals(500, PrismMotion.PopupDismissMs)
        assertEquals(200, PrismMotion.PopupShrinkMs)
        assertEquals(400, PrismMotion.PopupDwellMs)
        assertEquals(404, PrismMotion.DialogMs)
        assertEquals(275, PrismMotion.DialogSecondaryMs)
        assertEquals(300, PrismMotion.EntryMs)
        assertEquals(300, PrismMotion.VisibilityMs)
        assertEquals(0.3f, PrismMotion.EnterStaggerStart, delta)
    }

    @Test
    fun motion_easings_matchUpstreamCurves() {
        // 控制点是 CubicBezierEasing 的私有构造参数（Compose 1.11.4
        // 的 javap 证实无公开 x1/y1/x2/y2），断言只能走行为：
        // easeOutCubic (0.215, 0.61, 0.355, 1) 在中点约 0.875，
        // easeOut (0, 0, 0.58, 1) 在中点约 0.685，
        // easeInOut (0.42, 0, 0.58, 1) 对称、中点恰为 0.5、
        // 前半段在对角线之下。数值由贝塞尔公式手算，不编造。
        assertTrue(PrismMotion.EaseOutCubic.transform(0.5f) > 0.8f)
        assertTrue(PrismMotion.EaseOutCubic.transform(0.5f) > PrismMotion.EaseOut.transform(0.5f))
        assertTrue(PrismMotion.EaseOut.transform(0.5f) in 0.6f..0.75f)
        assertEquals(0.5f, PrismMotion.EaseInOut.transform(0.5f), 0.01f)
        assertTrue(PrismMotion.EaseInOut.transform(0.25f) < 0.25f)
    }

    @Test
    fun motion_easings_areMonotonicUnitCurves() {
        for (easing in listOf(PrismMotion.EaseOutCubic, PrismMotion.EaseOut, PrismMotion.EaseInOut)) {
            assertEquals(0f, easing.transform(0f), delta)
            assertEquals(1f, easing.transform(1f), delta)
            assertTrue(easing.transform(0.25f) < easing.transform(0.75f))
            assertTrue(easing.transform(0.5f) in 0f..1f)
        }
        // easeOut 在中点已过半（先快后慢），不是线性。
        assertTrue(PrismMotion.EaseOut.transform(0.5f) > 0.5f)
    }

    // ---- PrismDockDragAnimation：构造后同步初值 ----

    private fun dragAnimation(initialValue: Float): PrismDockDragAnimation =
        PrismDockDragAnimation(
            animationScope = CoroutineScope(Dispatchers.Unconfined),
            initialValue = initialValue,
            valueRange = 0f..4f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = {},
            onDragStopped = {},
            onDrag = { _, _ -> },
        )

    @Test
    fun dragAnimation_initialState_matchesConstruction() {
        // 5 tab、停在第 3 格（下标 2）：progress 正好一半，未按压、无速度。
        val anim = dragAnimation(2f)
        assertEquals(2f, anim.value, delta)
        assertEquals(2f, anim.targetValue, delta)
        assertEquals(0.5f, anim.progress, delta)
        assertEquals(0f, anim.pressProgress, delta)
        assertEquals(1f, anim.scaleX, delta)
        assertEquals(1f, anim.scaleY, delta)
        assertEquals(0f, anim.velocity, delta)
    }

    @Test
    fun dragAnimation_progress_spansRangeEnds() {
        assertEquals(0f, dragAnimation(0f).progress, delta)
        assertEquals(1f, dragAnimation(4f).progress, delta)
        assertEquals(0.25f, dragAnimation(1f).progress, delta)
    }

    // ---- PrismDockMemory：跨页记忆默认值 ----

    @Test
    fun dockMemory_defaults_meanNoPendingSlide() {
        // -1 = 没进过任何页签／没有待播滑动；方向默认 +1（往右）；
        // 转场进度默认 1（就位）；resumeTick 默认 0。
        assertEquals(-1, PrismDockMemory.lastIndex)
        assertEquals(1, PrismDockMemory.lastDirection)
        assertEquals(0, PrismDockMemory.resumeTick)
        assertEquals(1f, PrismDockMemory.enterProgress, delta)
        assertEquals(-1, PrismDockMemory.enterFor)
        assertEquals(-1, PrismDockMemory.currentTab)
        assertEquals(-1, PrismDockMemory.slideFrom)
        assertEquals(-1, PrismDockMemory.slideFor)
    }
}
