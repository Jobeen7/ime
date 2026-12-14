package com.jobeen.ime.skin.model

/**
 * 按键样式几何（审计 A 项）：对端背景样式的几何面。
 *
 * - 颜色口径与既有皮肤字段不同：对端 8 位十六进制为 RRGGBBAA
 *  （alpha 在末尾）；6 位为不透明。
 *   既有皮肤字段仍走 [SkinJson.parseColor]（AARRGGBB），两者
 *   不可混用——本文件所有颜色解析只认对端口径。
 * - 字段级回退：非法字段逐项丢弃并记警告，绝不拒整包。
 *
 * 纯解析，可直接单测；渲染见 input/keyboard/key/KeyDrawable。
 */

/** 渐变类型：axial=线性，radial=径向，conic=锥形（扫掠）。 */
enum class KeyGradientType {
    LINEAR,
    RADIAL,
    CONIC,
}

/** 渐变端点（0..1 相对坐标：x 横向，y 纵向）。 */
data class KeyGradientPoint(
    val x: Float,
    val y: Float,
)

/** 单支渐变：颜色数组 + 可选位置数组 + 类型 + 可选起止点。 */
data class KeyGradient(
    val colors: List<Int>,
    /** 与 colors 等长的位置数组；null = 均匀分布。 */
    val locations: List<Float>? = null,
    val type: KeyGradientType = KeyGradientType.LINEAR,
    val startPoint: KeyGradientPoint? = null,
    val endPoint: KeyGradientPoint? = null,
) {
}

/** 单支阴影层：颜色（对端口径）× 不透明度 × 模糊半径 × 偏移。 */
data class KeyShadowLayer(
    val color: Int,
    val opacity: Float,
    val radiusDp: Float,
    val offsetXDp: Float,
    val offsetYDp: Float,
) {
    /**
     * 生效阴影色：颜色自带 alpha 再乘不透明度（对端 shadowOpacity
     * 与颜色 alpha 相乘口径）；结果 alpha 钳制 0..255。
     */
    fun effectiveColor(): Int {
        val alpha = (color ushr 24) and 0xFF
        val effective = (alpha * opacity).toInt().coerceIn(0, 255)
        return (color and 0x00FFFFFF) or (effective shl 24)
    }
}

/** 逐样式阴影：常态层与按压层各一支；任一缺失时渲染层回落另一支。 */
data class KeyPerStyleShadow(
    val normal: KeyShadowLayer?,
    val pressed: KeyShadowLayer?,
)

/** 圆角曲线：rounded=圆弧（既有行为），continuous=连续曲线。 */
enum class KeyCornerCurve {
    ROUNDED,
    CONTINUOUS,
}

/** 可视区域水平对齐（对端 bounds alignment 横向）。 */
enum class KeyBoundsHorizontal {
    LEFT,
    CENTER,
    RIGHT,
}

/** 可视区域纵向对齐（对端 bounds alignment 纵向）。 */
enum class KeyBoundsVertical {
    TOP,
    CENTER,
    BOTTOM,
}

/**
 * 可视区域（对端 bounds）：键面在单元格内的可见宽／高占比与九向对齐。
 * widthFraction／heightFraction 为 null = 该向不限（只取对齐）；
 * 对齐缺省均为居中。
 */
data class KeyVisibleBounds(
    val widthFraction: Float?,
    val horizontal: KeyBoundsHorizontal = KeyBoundsHorizontal.CENTER,
    val vertical: KeyBoundsVertical = KeyBoundsVertical.CENTER,
    val heightFraction: Float? = null,
)
