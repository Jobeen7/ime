// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

import com.jobeen.ime.ui.theme.DockLens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * 底栏与透镜动画修复守卫（动画审计 §2，F1–F5／I1–I5／O1／O3／O4）。
 *
 * 只断言 JVM 可测的纯逻辑：DockLens 的选中放大纯函数、收敛时间估算公式、
 * 以及唯一生效弹簧表 DockMotionSpecs 的数值与数值间关系。
 * 动画执行（animateTo／press／resetTo）要帧时钟，JUnit-only 套件不跑；
 * 补间／弹簧接线（哪处调哪个规格）是结构性的，见各生产点的注释。
 *
 * 收敛时间口径：2% 带内估算 4/(ζω)，ω=√刚度（DockLens.settlingMs），
 * 非实测帧数据；真机核对见审计已知差距。
 */
class DockAnimationFixTest {

    private val delta = 0.01f

    private fun overshoot(dampingRatio: Float): Float {
        val z = dampingRatio.toDouble()
        return exp(-PI * z / sqrt(1.0 - z * z)).toFloat()
    }

    // ---- F1：选中放大由胶囊连续位置驱动，终态不变 ----

    @Test
    fun selectionMagnify_atIndexIs116() {
        assertEquals(1.16f, DockLens.selectionMagnify(2f, 2), delta)
        assertEquals(1.16f, DockLens.selectionMagnify(0f, 0), delta)
    }

    @Test
    fun selectionMagnify_oneCellAwayIsOne() {
        assertEquals(1f, DockLens.selectionMagnify(1f, 2), delta)
        assertEquals(1f, DockLens.selectionMagnify(3f, 2), delta)
        // 超出一格也钳在 1，不反弹。
        assertEquals(1f, DockLens.selectionMagnify(0f, 2), delta)
        assertEquals(1f, DockLens.selectionMagnify(4f, 2), delta)
    }

    @Test
    fun selectionMagnify_midFlightInterpolates() {
        // 滑到两格正中：两边各放大一半。
        assertEquals(1.08f, DockLens.selectionMagnify(2.5f, 2), delta)
        assertEquals(1.08f, DockLens.selectionMagnify(2.5f, 3), delta)
        // 越近越大，单调。
        assertTrue(DockLens.selectionMagnify(2.2f, 2) > DockLens.selectionMagnify(2.5f, 2))
        assertTrue(DockLens.selectionMagnify(2.5f, 2) > DockLens.selectionMagnify(2.8f, 2))
    }

    @Test
    fun selectionMagnify_restStateMatchesLensMagnify() {
        // 静止时（位置=下标）与原来的离散值一致：选中 1.16、其余 1。
        assertEquals(DockLens.lensMagnify(1f), DockLens.selectionMagnify(2f, 2), delta)
        assertEquals(DockLens.lensMagnify(0f), DockLens.selectionMagnify(2f, 1), delta)
    }

    // ---- O3：收敛时间估算公式本身 ----

    @Test
    fun settlingMs_formulaMatchesAuditEstimates() {
        // 审计逐项表的“约 Xms”就是这个公式：临界阻尼 1000 → 约 127ms；
        // 旅行 370／0.52 → 约 400ms；旧按压缩放 250／0.6 → 约 421ms。
        assertEquals(126.5f, DockLens.settlingMs(DockLens.Spring(1000f, 1f)), 0.5f)
        assertEquals(400f, DockLens.settlingMs(DockLens.Spring(370f, 0.52f)), 1f)
        assertEquals(421.6f, DockLens.settlingMs(DockLens.Spring(250f, 0.6f)), 0.5f)
    }

    // ---- F2：按压三路同收敛（以按压进度 127ms 为锚） ----

    @Test
    fun pressPaths_convergeTogether() {
        val press = DockLens.settlingMs(DockMotionSpecs.pressProgress)
        val scale = DockLens.settlingMs(DockMotionSpecs.pressScale)
        assertEquals(127f, press, 2f)
        assertEquals(127f, scale, 2f)
        // 两路收敛时间差不超过 1ms：淡出与胀形同起同落。
        assertTrue(kotlin.math.abs(press - scale) < 1f)
    }

    // ---- F3：X／Y 按压缩放同一规格 ----

    @Test
    fun pressScale_singleSpecForBothAxes() {
        // X／Y 不再各用各的阻尼比（原来 X 0.6／Y 0.7，收敛差约 60ms）：
        // 表里只有一套按压缩放规格，scaleX／scaleY 都引它。
        assertEquals(2750f, DockMotionSpecs.pressScale.stiffness, delta)
        assertEquals(0.6f, DockMotionSpecs.pressScale.dampingRatio, delta)
        // 过冲比不变（ζ=0.6，约 9.5%）：只提刚度对齐收敛，不动果冻性格。
        assertEquals(0.095f, overshoot(DockMotionSpecs.pressScale.dampingRatio), 0.005f)
    }

    // ---- F4：速度平滑临界阻尼、快收敛 ----

    @Test
    fun velocitySmoothing_isCriticallyDamped() {
        // 原来 ζ=0.5／刚度 300，约 462ms 且有过冲；现在临界阻尼、约 127ms。
        assertEquals(1f, DockMotionSpecs.velocity.dampingRatio, delta)
        assertEquals(1000f, DockMotionSpecs.velocity.stiffness, delta)
        assertEquals(127f, DockLens.settlingMs(DockMotionSpecs.velocity), 2f)
        assertEquals(0f, overshoot(DockMotionSpecs.velocity.dampingRatio), delta)
    }

    // ---- F5／O1：高光与胶囊同一时间线，透明度走补间 ----

    @Test
    fun highlightAlpha_durationsMatchPressSettling() {
        // 透明度补间时长与形变收敛对齐：按下 127ms／松手 85ms。
        assertEquals(127, DockMotionSpecs.PRESS_ALPHA_MS)
        assertEquals(85, DockMotionSpecs.RELEASE_ALPHA_MS)
        assertTrue(DockMotionSpecs.RELEASE_ALPHA_MS < DockMotionSpecs.PRESS_ALPHA_MS)
        assertEquals(
            DockLens.settlingMs(DockMotionSpecs.pressProgress),
            DockMotionSpecs.PRESS_ALPHA_MS.toFloat(),
            2f,
        )
    }

    // ---- I1：旅行弹簧唯一来源取过冲反推 ----

    @Test
    fun travelSpring_liveSourceIsOvershootConversion() {
        // 生效值：ζ=0.52、刚度 370，约 400ms，首次过冲约 15%。
        assertEquals(370f, DockMotionSpecs.travel.stiffness, delta)
        assertEquals(0.52f, DockMotionSpecs.travel.dampingRatio, delta)
        assertEquals(400f, DockLens.settlingMs(DockMotionSpecs.travel), 2f)
        assertEquals(0.15f, overshoot(DockMotionSpecs.travel.dampingRatio), 0.01f)
        // 对端原值记录（DockLens.TRAVEL_SPRING，`1−bounce` 换算）与生效值不同：
        // ζ=0.85 只剩约 0.6% 过冲，与 bounce 0.15 不符，所以它只作记录、不接线。
        assertTrue(DockLens.TRAVEL_SPRING.stiffness != DockMotionSpecs.travel.stiffness)
        assertTrue(DockLens.TRAVEL_SPRING.dampingRatio != DockMotionSpecs.travel.dampingRatio)
        assertEquals(0.006f, overshoot(DockLens.TRAVEL_SPRING.dampingRatio), 0.002f)
    }

    // ---- I2：点按与拖动落点共用旅行弹簧，跟手仍临界阻尼 ----

    @Test
    fun travelAndFollow_haveDistinctSettling() {
        // 落点（点按／拖动结束）：旅行弹簧，约 400ms、有过冲；
        // 跟手（手指在）：临界阻尼，约 127ms、贴手不晃。两段各一根弹簧。
        assertEquals(400f, DockLens.settlingMs(DockMotionSpecs.travel), 2f)
        assertEquals(127f, DockLens.settlingMs(DockMotionSpecs.value), 2f)
        assertEquals(1f, DockMotionSpecs.value.dampingRatio, delta)
    }

    // ---- I3：松手／退出比按下短 ----

    @Test
    fun releaseSettlesFasterThanPress() {
        val press = DockLens.settlingMs(DockMotionSpecs.pressProgress)
        val release = DockLens.settlingMs(DockMotionSpecs.release)
        assertEquals(85f, release, 2f)
        assertTrue(release < press)
        // 退出无过冲（临界阻尼）。
        assertEquals(1f, DockMotionSpecs.release.dampingRatio, delta)
        assertEquals(0f, overshoot(DockMotionSpecs.release.dampingRatio), delta)
    }

    // ---- I5：阈值口径 ----

    @Test
    fun thresholds_velocitySettlesOnlyWhenVisuallyStill() {
        // 速度阈值 0.01 下标/秒：停稳时残留拉伸 0.01/10×0.75 < 0.001，视觉已归零。
        // 原来 5 下标/秒会在拉伸还夹满 0.2 的位置提前判停稳。
        assertEquals(0.01f, DockMotionSpecs.VELOCITY_THRESHOLD, 0.0001f)
        val residualStretch = DockMotionSpecs.VELOCITY_THRESHOLD / 10f * 0.75f
        assertTrue(residualStretch < 0.001f)
        // 其余阈值：0.001（进度的千分之一）。
        assertEquals(0.001f, DockMotionSpecs.PRESS_THRESHOLD, 0.0001f)
        assertEquals(0.001f, DockMotionSpecs.SCALE_THRESHOLD, 0.0001f)
    }

    // ---- 拖动动画初值：透明度进度初始为 0 ----

    @Test
    fun dragAnimation_pressAlphaStartsAtZero() {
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
        assertEquals(0f, anim.pressAlpha, 0.001f)
        assertEquals(0f, anim.pressProgress, 0.001f)
    }
}
