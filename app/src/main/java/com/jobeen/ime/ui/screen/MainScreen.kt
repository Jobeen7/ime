// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.screen

/**
 * FAB 主钮的纯逻辑（原 MainScreen 组合已随「主页改为概览页」下线，
 * 这里只保留被单元测试钉住的状态函数与定稿常量）。
 *
 * 定稿（2026-11-12）：主钮 56dp 实心蓝绿 #54A0B8、米白 #DBD9C5 八臂
 * 星芒（32dp 画布、dotR 12.2dp、圆点半径 2.3dp、臂宽 2.5dp，每臂 45°），
 * 平时静止，点按转一圈（600ms tween）。
 */

/** 一次点按转过的角度。 */
internal const val FAB_SPIN_STEP_DEGREES = 360f

/** 旋转动画时长。 */
internal const val FAB_SPIN_DURATION_MS = 600

/** 星芒臂数。 */
internal const val FAB_ASTERISK_ARM_COUNT = 8

/** 点按主钮后的状态：累计角度 + 是否展开。 */
internal data class FabMainClickResult(
    val spinDegrees: Float,
    val expanded: Boolean,
)

/** 点按主钮：角度照常累加；运行态下不改展开态。 */
internal fun nextFabMainState(
    spinDegrees: Float,
    expanded: Boolean,
    anyRunning: Boolean,
): FabMainClickResult = FabMainClickResult(
    spinDegrees = spinDegrees + FAB_SPIN_STEP_DEGREES,
    expanded = if (anyRunning) expanded else !expanded,
)

/** 星芒第 i 臂的角度（度）：首臂朝上（-90°），每臂 45°，共 8 臂。 */
internal fun fabAsteriskArmAngleDegrees(index: Int): Double = index * 45.0 - 90.0

/** 星芒第 i 臂末端相对圆心的偏移。 */
internal fun fabAsteriskArmEnd(index: Int, dotR: Float): Pair<Float, Float> {
    val angle = Math.toRadians(fabAsteriskArmAngleDegrees(index))
    return (dotR * kotlin.math.cos(angle)).toFloat() to
        (dotR * kotlin.math.sin(angle)).toFloat()
}
