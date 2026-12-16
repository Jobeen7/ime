// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

/**
 * 一面玻璃的链参数（纯数据，可 JVM 单测）：
 * blur／brightness／contrast／saturation（colorControls 三值，
 * useVibrancy 为真时改调 vibrancy()，即 saturation 1.5 的固定式）、
 * lens（height／amount，depthEffect 只对话框／sheet 开）。
 *
 * 生产现用处：DockLens 的透镜链（LENS_GLASS_CHAIN）。
 * 旧 glassChainFor／glassTintFor 按面选链的生产零调用
 * （2026-12-16 核查 C3），已删；各面玻璃参数在各自组件内
 * 就地定，不经本文件分发。
 */
data class GlassChain(
    val blurDp: Float,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1.5f,
    val useVibrancy: Boolean = false,
    val lensHeightDp: Float,
    val lensAmountDp: Float,
    val depthEffect: Boolean = false,
    val chromaticAberration: Boolean = false,
)
