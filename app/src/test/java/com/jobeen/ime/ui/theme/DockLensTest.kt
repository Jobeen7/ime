// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 底栏选中透镜纯函数：弹簧参数与透镜插值位置钉死（对照 prism_ui/lib/navigation_dock.dart）。
 * 数值单位在单测里取 dp（与 px 同构，公式与单位无关）。
 */
class DockLensTest {

    private val delta = 0.01f

    // ---- 弹簧（Flutter withDurationAndBounce 换算，见 DockLens.kt） ----

    @Test
    fun travelSpring_is400msBounce015() {
        // stiffness = 4π²/0.4² = 246.74；dampingRatio = 1−0.15 = 0.85。
        assertEquals(246.74f, DockLens.TRAVEL_SPRING.stiffness, 0.05f)
        assertEquals(0.85f, DockLens.TRAVEL_SPRING.dampingRatio, delta)
    }

    @Test
    fun liftSpring_is250msCriticallyDamped() {
        // stiffness = 4π²/0.25² = 631.65；bounce 0 → dampingRatio = 1。
        assertEquals(631.65f, DockLens.LIFT_SPRING.stiffness, 0.05f)
        assertEquals(1f, DockLens.LIFT_SPRING.dampingRatio, delta)
    }

    @Test
    fun trackSpring_is120msCriticallyDamped() {
        assertEquals(2741.56f, DockLens.TRACK_SPRING.stiffness, 0.05f)
        assertEquals(1f, DockLens.TRACK_SPRING.dampingRatio, delta)
    }

    @Test
    fun directSprings_matchSource() {
        assertEquals(100f, DockLens.JELLY_SPRING.stiffness, delta)
        assertEquals(0.4f, DockLens.JELLY_SPRING.dampingRatio, delta)
        assertEquals(1024f, DockLens.FOLLOW_SPRING.stiffness, delta)
        assertEquals(0.9f, DockLens.FOLLOW_SPRING.dampingRatio, delta)
        assertEquals(311f, DockLens.PRESS_SPRING.stiffness, delta)
        assertEquals(0.593f, DockLens.PRESS_SPRING.dampingRatio, delta)
    }

    // ---- 布局（4 目标短标题，span 368） ----

    private fun fourShortLayout(span: Float = 368f) =
        DockLens.dockLayout(span, listOf(20f, 20f, 20f, 20f))

    @Test
    fun fourShortTitles_evenLayout_lens102() {
        // lens = max((368+40/3·3)/4, 20+40) = max(102, 60) = 102；不低于 94。
        val layout = fourShortLayout()
        assertEquals(listOf(102f, 102f, 102f, 102f), layout.lensesPx)
        // overlap = (102·4−368)/3 = 13.33；cell = 102−13.33 = 88.67；inset = 6.67。
        layout.cellsPx.forEach { assertEquals(88.67f, it, 0.01f) }
        assertEquals(6.67f, layout.insetPx, 0.01f)
        // 中心：51、139.67、228.33、317。
        assertEquals(51f, layout.centersPx[0], 0.01f)
        assertEquals(139.67f, layout.centersPx[1], 0.01f)
        assertEquals(228.33f, layout.centersPx[2], 0.01f)
        assertEquals(317f, layout.centersPx[3], 0.01f)
    }

    @Test
    fun fourShortTitles_minFourLensFloor() {
        // span 320：lens = max(90, 60) = 90 → 抬到 94；overlap 18.67 ≤ 22，仍走 even。
        val layout = fourShortLayout(320f)
        assertEquals(listOf(94f, 94f, 94f, 94f), layout.lensesPx)
        layout.cellsPx.forEach { assertEquals(75.33f, it, 0.01f) }
    }

    @Test
    fun narrowSpan_titledLayout() {
        // span 276（320dp 屏）：276 < 216+82，走 titled（crowded 8.25）：
        // cells = 54·267.75/216 = 66.94，lens = cell+8.25 = 75.19。
        val layout = fourShortLayout(276f)
        layout.cellsPx.forEach { assertEquals(66.94f, it, 0.01f) }
        layout.lensesPx.forEach { assertEquals(75.19f, it, 0.01f) }
        assertEquals(4.125f, layout.insetPx, 0.01f)
    }

    // ---- 插值 ----

    @Test
    fun centerAt_interpolatesBetweenCenters() {
        val layout = fourShortLayout()
        assertEquals(51f, layout.centerAt(0f), delta)
        assertEquals(228.33f, layout.centerAt(2f), 0.01f)
        // 2.5 在 228.33 与 317 之间正中：272.67。
        assertEquals(272.67f, layout.centerAt(2.5f), 0.01f)
        assertEquals(317f, layout.centerAt(3f), 0.01f)
    }

    @Test
    fun lensAt_interpolatesLensWidths() {
        val layout = fourShortLayout()
        assertEquals(102f, layout.lensAt(0f), delta)
        assertEquals(102f, layout.lensAt(2.5f), delta)
    }

    @Test
    fun positionOf_roundTripsWithCenterAt() {
        val layout = fourShortLayout()
        assertEquals(0f, layout.positionOf(51f), delta)
        assertEquals(1f, layout.positionOf(139.67f), 0.01f)
        assertEquals(2.5f, layout.positionOf(272.67f), 0.01f)
    }

    @Test
    fun indexAt_midpointGoesToLaterCell() {
        val layout = fourShortLayout()
        assertEquals(0, DockLens.indexAt(0f, layout))
        assertEquals(2, DockLens.indexAt(2f, layout))
        // 2.4 的中心 263.8 在 cell2 内 → 2；2.6 的中心 281.5 已过分界 → 3。
        assertEquals(2, DockLens.indexAt(2.4f, layout))
        assertEquals(3, DockLens.indexAt(2.6f, layout))
    }

    @Test
    fun positionAt_clampsWithOverdragRubberBand() {
        val layout = fourShortLayout()
        assertEquals(0f, DockLens.positionAt(51f, layout), delta)
        // 越左界：positionOf(−10) = −0.688 → rubberBand(−0.688, 0.35) ≈ −0.182。
        assertEquals(-0.182f, DockLens.positionAt(-10f, layout), 0.01f)
        // 越右界：positionOf(400) = 3.936 → 3 + rubberBand(0.936, 0.35) ≈ 3.208。
        assertEquals(3.208f, DockLens.positionAt(400f, layout), 0.01f)
    }

    @Test
    fun lensRect_restState() {
        val layout = fourShortLayout()
        // 位置 2、拉伸 0、盒高 54、抬起 0、growth 8：102×54，左 177.33、上 0。
        val rect = layout.lensRect(2f, 0f, 54f, 0f, 8f)
        assertEquals(177.33f, rect.left, 0.01f)
        assertEquals(0f, rect.top, delta)
        assertEquals(102f, rect.width, delta)
        assertEquals(54f, rect.height, delta)
    }

    @Test
    fun lensRect_midFlightJelly() {
        val layout = fourShortLayout()
        // 位置 2.5、拉伸 0.2、盒高 54、抬起 1、growth 8：growth 16；
        // 宽 (102+16)·1.2 = 141.6，高 (54+16)·(1−0.28) = 50.4；
        // 中心 272.67，左 201.87、上 1.8。
        val rect = layout.lensRect(2.5f, 0.2f, 54f, 1f, 8f)
        assertEquals(141.6f, rect.width, 0.01f)
        assertEquals(50.4f, rect.height, 0.01f)
        assertEquals(201.87f, rect.left, 0.01f)
        assertEquals(1.8f, rect.top, 0.01f)
    }

    @Test
    fun flingIndex_projects100msAndClampsToNeighbor() {
        val layout = fourShortLayout()
        val pitch = layout.pitchAt(2f)
        // 静止：2。
        assertEquals(2, DockLens.flingIndex(2f, 0f, pitch, 2, 3))
        // 向右一格/秒·0.1 秒：+1 → 3。
        assertEquals(3, DockLens.flingIndex(2f, pitch * 10f, pitch, 2, 3))
        // 向左：1。
        assertEquals(1, DockLens.flingIndex(2f, -pitch * 10f, pitch, 2, 3))
        // 再快也只许 ±1 格：5 格速度仍只到 3。
        assertEquals(3, DockLens.flingIndex(2f, pitch * 50f, pitch, 2, 3))
    }

    // ---- 果冻数学 ----

    @Test
    fun saturate_zeroToOne() {
        assertEquals(0f, DockLens.saturate(0f), delta)
        assertEquals(0.7616f, DockLens.saturate(1f), 0.001f)
        assertTrue(DockLens.saturate(10f) > 0.999f)
        assertEquals(-0.7616f, DockLens.saturate(-1f), 0.001f)
    }

    @Test
    fun rubberBand_capsAtLimit() {
        assertEquals(0f, DockLens.rubberBand(0f, 10f), delta)
        assertEquals(3.55f, DockLens.rubberBand(10f, 10f), 0.01f)
        assertEquals(-3.55f, DockLens.rubberBand(-10f, 10f), 0.01f)
        assertTrue(DockLens.rubberBand(1000f, 10f) < 10f)
    }

    @Test
    fun jellyTarget_velocityStretchesBrakingSquashes() {
        // 静止：0。
        assertEquals(0f, DockLens.jellyTarget(0f, 0f), delta)
        // 速度 3（下标/秒）、无制动：0.2·saturate(1) = 0.152。
        assertEquals(0.152f, DockLens.jellyTarget(3f, 0f), 0.001f)
        // 速度 3、制动 75：0.152 − 0.15·saturate(3) ≈ 0.003。
        assertEquals(0.003f, DockLens.jellyTarget(3f, -75f), 0.001f)
    }

    @Test
    fun lensAcceleration_matchesSpringFormula() {
        // k=100、ζ=0.4、target 1、value 0、v 0 → (100·1−0)/1 = 100。
        assertEquals(100f, DockLens.lensAcceleration(DockLens.JELLY_SPRING, 1f, 0f, 0f), delta)
        // v=1 时阻尼 c = 0.4·2·√100 = 8 → 92。
        assertEquals(92f, DockLens.lensAcceleration(DockLens.JELLY_SPRING, 1f, 0f, 1f), delta)
    }

    @Test
    fun pressGrowthOf_capsAtQuarter() {
        assertEquals(0.0435f, DockLens.pressGrowthOf(368f), 0.001f)
        assertEquals(0.25f, DockLens.pressGrowthOf(64f), delta)
        assertEquals(0.25f, DockLens.pressGrowthOf(40f), delta)
    }

    @Test
    fun labelScale_shrinksOnlyOnOverflow() {
        val layout = fourShortLayout()
        assertEquals(1f, DockLens.labelScale(listOf(20f, 20f, 20f, 20f), layout), delta)
        // room = 88.67−4 = 84.67；100 宽 → 0.847，但下限 0.9。
        assertEquals(0.9f, DockLens.labelScale(listOf(100f, 20f, 20f, 20f), layout), delta)
    }

    // ---- 颜色 ----

    @Test
    fun platterColor_glassDark_isTone4Alpha085() {
        val color = DockLens.lensPlatterColor(
            secondary = Color(0xFF007AFF),
            dark = true,
            lift = 0f,
            glass = true,
            onSurface = Color.White,
            nextSurface = Color.Black,
        )
        assertEquals(0.85f, color.alpha, 0.001f)
        assertEquals(4.0, Hct.fromInt(color.toArgb()).tone, 1.0)
    }

    @Test
    fun platterColor_glassLight_isTone90() {
        val color = DockLens.lensPlatterColor(
            secondary = Color(0xFF007AFF),
            dark = false,
            lift = 0f,
            glass = true,
            onSurface = Color.Black,
            nextSurface = Color.White,
        )
        assertEquals(0.85f, color.alpha, 0.001f)
        assertEquals(90.0, Hct.fromInt(color.toArgb()).tone, 1.0)
    }

    @Test
    fun platterColor_glassFadesWithLift() {
        val color = DockLens.lensPlatterColor(
            secondary = Color(0xFF007AFF),
            dark = true,
            lift = 1f,
            glass = true,
            onSurface = Color.White,
            nextSurface = Color.Black,
        )
        assertEquals(0f, color.alpha, 0.001f)
    }

    @Test
    fun platterColor_noGlass_isNextSurfaceAtRest() {
        val next = Color(0xFF19191C)
        val color = DockLens.lensPlatterColor(
            secondary = Color(0xFF007AFF),
            dark = true,
            lift = 0f,
            glass = false,
            onSurface = Color.White,
            nextSurface = next,
        )
        assertEquals(next.toArgb(), color.toArgb())
    }

    @Test
    fun brightenForLensContent_darkMultiplies133() {
        // Compose 1.11.4 的 Color 把 sRGB 存成每通道 8 位（getRed-impl：(bits>>48 & 255)/255），
        // 一步是 1/255 ≈ 0.0039：0.5×1.33 = 0.665 → ×255 = 169.6 → 170 → 0xAA，
        // 所以断言 toArgb，不直接断言 float 通道（float 断言的 0.001 容差装不下量化步长）。
        val color = DockLens.brightenForLensContent(Color(0.5f, 0.5f, 0.5f, 1f), dark = true)
        assertEquals(0xFFAAAAAA.toInt(), color.toArgb())
        assertEquals(1f, color.alpha, delta)
        // 钳制到 1。
        val clamped = DockLens.brightenForLensContent(Color(0.9f, 0.9f, 0.9f, 1f), dark = true)
        assertEquals(0xFFFFFFFF.toInt(), clamped.toArgb())
        // 浅色不变。
        val light = DockLens.brightenForLensContent(Color(0.5f, 0.5f, 0.5f, 1f), dark = false)
        assertEquals(0xFF808080.toInt(), light.toArgb())
    }

    @Test
    fun lensShadowAlpha_darkLift1() {
        assertEquals(0.165f, DockLens.lensShadowAlpha(dark = true, lift = 1f), 0.001f)
        assertEquals(0.0275f, DockLens.lensShadowAlpha(dark = false, lift = 0.5f), 0.001f)
        assertEquals(0f, DockLens.lensShadowAlpha(dark = true, lift = 0f), delta)
    }

    @Test
    fun lensMagnify_lift1Is116() {
        assertEquals(1f, DockLens.lensMagnify(0f), delta)
        assertEquals(1.16f, DockLens.lensMagnify(1f), delta)
    }
}
