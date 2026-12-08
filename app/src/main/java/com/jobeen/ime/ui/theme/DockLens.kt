// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme

import android.annotation.SuppressLint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * 底栏选中透镜：移植自对端 FloatingNavigationBar（prism_ui/lib/navigation_dock.dart，2407 行）。
 *
 * 抄单（逐项出处；视频为 Jobeen 发的对端切换视频 video/9a/9a17d8e8….mp4，24.2 秒，
 * 底栏逐帧 /tmp/tab-frames/，24fps）：
 * 1. 透镜位置是连续值，下标当 double，在 dock 内插值：navigation_dock.dart:1116
 *    `_lens = _Spring(this, _selectedIndex.toDouble())`；centerAt/lensAt :217-237。
 * 2. 按下即动：:1384-1397 `_handlePointerDown` → `_press`；:1430-1441 `_press`：
 *    lift→1（_liftSpring 250ms），lens→index（_travelSpring 400ms/bounce 0.15）。
 *    视频 b_014（约 3.74 秒）胶囊在配置上，b_019（约 3.95 秒）已拉长成果冻状横跨配置→工具。
 * 3. 滑动弹簧：:89-92 _travelSpring withDurationAndBounce(400ms, bounce 0.15)。
 *    Flutter 换算（flutter/packages/flutter/lib/src/physics/spring_simulation.dart:129-152，
 *    2026-12-05 从 flutter/main 核实）：stiffness = 4π²·mass/duration²，
 *    dampingRatio = bounce>0 ? 1−bounce : 1/(bounce+1)；Compose spring(dampingRatio, stiffness)
 *    与 Flutter SpringSimulation（mass 1）是同一阻尼谐振子 ODE，参数直接对应。
 * 4. 跟随弹簧（拖动）：:81-85 _followSpring withDampingRatio(mass 1, stiffness 1024, ratio 0.9)；
 *    :1443-1467 `_slide`：超 touchSlop 才拖动，lens→position，换 index 时
 *    HapticFeedback.selectionClick()。
 * 5. 抬起弹簧：:86-88 _liftSpring withDurationAndBounce(250ms)。
 * 6. 果冻弹簧：:93-97 _jellySpring withDampingRatio(mass 1, stiffness 100, ratio 0.4)。
 * 7. 果冻拉伸：:1234-1242 `_wobble`：target = 0.2·_saturate(|v|/3) − 0.15·_saturate(braking/25)；
 *    _saturate :121 = 1−2/(e^{2v}+1)；常量 :58-62。
 * 8. 透镜矩形：:256-269 lensRect：growth = 8·2·lift（:50 _lensGrowth 8）；
 *    width = (lensAt(position)+growth)·(1+stretch)；
 *    height = (height+growth)·(1−stretch·1.4)（:62 _jellyAspect 1.4）；居中于 centerAt(position)。
 * 9. 透镜宽度（4 目标短标题）：:307-316 _fourSpread(shortTitles)：rest 40/3，reach 40，
 *    most 22，loose 28，slack 82；:326-355 `_dockLayout` even 分支：
 *    lens = max((span+rest·3)/4, widest+reach)，4 目标短标题时不低于 _minFourLens 94（:36）。
 * 10. 透镜静止态底色：:1710-1748 `_Lens`：玻璃档 HCT(secondary hue/chroma, tone 4 深/90 浅），
 *     alpha 0.85·(1−lift)；非玻璃档 alphaBlend(onSurface 8%·lift, floating.next：
 *     深 surfaceContainerHighest／浅 surfaceContainer）（surface.dart:16-33）。
 * 11. 玻璃透镜：:1752-1778 `_GlassLens`：lift>0 才出现；LiquidGlassStyle.lens
 *     （liquid_glass.dart:284-301）：tint 透明，blur 0，refraction −4.3，bevel 5.5，
 *     saturation 1，brightness 深 1.33／浅 1，rim 深 0.3／浅 0.6，rimWidth 1.1，
 *     endShade 0.045，dispersion 6.5，rimBlur 1.5，hairline 0.42；scale(lift)；
 *     阴影 :1780-1792：shadow alpha 0.055·strength·lift（strength 深 3／浅 1），
 *     blur 5，offset (0,8)。阴影色对端为 colorScheme.shadow（Flutter 默认黑）；
 *     Jime 的 Material3 1.4.0 ColorScheme 没有 shadow，取 scheme.scrim（同样默认黑）。视频 b_024（约 4.16 秒）到位、b_030（约 4.41 秒）停稳。
 * 12. 透镜内内容：:1797-1850 `_LensContent`；:2295 magnified = 1+0.16·lift
 *     （:51 _lensMagnify 0.16，按目标自身中心缩放）；:2355-2372 `_paintTinted`：
 *     内侧内容全染 primary（ColorFilter.mode(primary, SrcIn)）；标准档内侧 tint
 *     提亮 ×brightness（深 1.33／浅 1）（:1933-1942）。
 * 13. 松手：:1470-1508 `_fling`（100ms 速度投影，±1 格，换格震动）＋`_release`(commit)：
 *     lens→目标（_travelSpring），抬起待 lift≥0.975（:52 _liftSnap）且
 *     |target−value|≤0.04（:53 _liftRelease）才落回 0（:1286-1298 `_dropLift`）；
 *     commit 且 index 变化才 onSelected。
 * 14. 外部切换：:1203-1211 didUpdateWidget：无按压时 lens→rest（_travelSpring），不抬起。
 * 15. 整条 dock 按压膨起：:1660-1669 `_PressTransform`：swell = 1+lift·min(0.25, 16/最长边）
 *     （:674 growthOf，_pressGrowth 1/8 :48，_maxPressGrowth 16 :49）；pull 拉伸
 *     ×(1+|pull|/边·0.5)（:1046-1052，_pullStretch 0.5 :70）；_swell 按压→1
 *     （_pressSpring 311/0.593 :76-80），松手回落。
 * 16. 拖动越界橡皮筋：:1443-1467 `_slide`：overshoot → _rubberBand(overshoot, shortestSide·7/32)
 *     （:70 _pullLimit，:117-120 `_rubberBand`），_trackSpring 120ms（:72-75）；
 *     位置越界 _overdrag 0.35（:69）（:1300-1312 `_positionAt`）。
 * 17. 固定栏无滑动透镜：navigation_bar.dart（136 行）：固定栏选中指示是 64×32 静态 pill
 *     （:69 _indicator），500ms easeInOutCubicEmphasized 原地淡入＋scaleX（:70 _motion，
 *     :86-107），无平移、无果冻。Jime FIXED 档不加透镜。
 *
 * 空着等他定的项（对端有、Jime 无对应项，不自己填）：
 * A. 手指触光（glow）：_shine :1244-1253（reach 28·(1+3·spread)，strength 0.06·glow²，
 *    wash 0.7；glowIn 100ms／glowOut 500ms）——Backdrop 链无 glow 参数。
 * B. 悬停（hover）：_HoverHighlight、_hover/_hoverShow、_hoverMagnet 0.2／_hoverParallax 0.5、
 *    _leanLens——鼠标才有，手机触屏无对应项。
 * C. 透镜内容 pane（lensContent）：LiquidGlassStyle.lensContent（refraction 14，bevel 11.2，
 *    dispersion 3.6，rimBlur 2.5），只 ultra 档 warp=true 时罩在内侧内容上——Backdrop 采的是
 *    共享列表层、不是合成后的内容副本，无法对内容副本本身做折射；内侧内容只做 1+0.16·lift
 *    几何放大，不罩 pane。
 * D. 透镜 refraction／bevel／rim／endShade／rimBlur／hairline 数值：Backdrop lens 无对应参数
 *    （GlassStyle.kt 文件头已定：refraction／bevel／rim 无对应参数，不自创）；玻璃透镜只映射
 *    blur 0、saturation 1、chromaticAberration=true（dispersion 6.5→开）、lens 12/24
 *    （12/24 是 GlassStyle.kt 既定的着色器内值回落口径，不是新编的数）。
 * E. 命中放宽（_HitSlop 8dp，:610-640）：对端底栏外扩 8dp 触区；Jime 底栏已满宽，不加。
 * F. 纵向拖拽拉力（_pullY）：dock 只横向拖动；手指纵向漂移的 scaleY 效果（_pullStretch 0.5）
 *    无视频证据，不做。
 *
 * 本文件只含纯函数（可 JVM 单测）；Compose 接线（Animatable、pointerInput、drawBackdrop）
 * 在 MainScreen.kt 的 MainTabBar 里。
 */
object DockLens {

    // ---- 布局常量（navigation_dock.dart:25-36） ----
    const val BAR_HEIGHT_DP = 62f
    const val BAR_PADDING_DP = 4f
    const val MIN_CELL_DP = 54f
    const val TITLE_ROOM_DP = 12f
    const val CROWDED_OVERLAP_DP = 8.25f
    const val MIN_FOUR_LENS_DP = 94f

    // ---- 透镜常量（navigation_dock.dart:40-70） ----
    const val ICON_SIZE_DP = 28f
    const val LABEL_INSET_DP = 2f
    const val LABEL_SIZE_SP = 10f
    const val MIN_LABEL_SIZE_SP = 9f
    const val LENS_GROWTH_DP = 8f
    const val LENS_MAGNIFY = 0.16f
    const val LIFT_SNAP = 0.975f
    const val LIFT_RELEASE = 0.04f
    const val JELLY_SPEED = 3f
    const val JELLY_STRETCH = 0.2f
    const val JELLY_BRAKE = 25f
    const val JELLY_SQUASH = 0.15f
    const val JELLY_ASPECT = 1.4f
    const val JELLY_REST = 3e-3f
    const val PRESS_GROWTH = 1f / 8f
    const val MAX_PRESS_GROWTH_DP = 16f
    const val PULL_LIMIT = 7f / 32f
    const val PULL_STRETCH = 0.5f
    const val OVERDRAG = 0.35f
    const val FLING_PROJECTION_MS = 100f

    // ---- 透镜底色／玻璃透镜常量（navigation_dock.dart:1710-1792，liquid_glass.dart:284-301） ----
    const val PLATTER_ALPHA = 0.85f
    const val PLATTER_TONE_DARK = 4.0
    const val PLATTER_TONE_LIGHT = 90.0
    const val LENS_CONTENT_BRIGHTNESS_DARK = 1.33f
    const val LENS_CONTENT_BRIGHTNESS_LIGHT = 1f
    const val LENS_SHADOW_ALPHA = 0.055f
    const val LENS_SHADOW_BLUR_DP = 5f
    const val LENS_SHADOW_OFFSET_Y_DP = 8f
    const val LENS_SHADOW_STRENGTH_DARK = 3f
    const val LENS_SHADOW_STRENGTH_LIGHT = 1f

    /**
     * 弹簧：Flutter SpringDescription → Compose spring(dampingRatio, stiffness) 的同一参数。
     *
     * 注意（动画审计 §2 I1／I4）：下面六套是对端原值记录（DockLensTest 钉死），
     * 不是生效规格——生效规格的唯一来源是 PrismDockGlass.kt 的 DockMotionSpecs，
     * 两处数值对不上是已知状态；不要把这里的原值接线到底栏，也不要改这里的值
     * 去“统一”，统一的口径在 DockMotionSpecs 的注释里。
     */
    data class Spring(val stiffness: Float, val dampingRatio: Float)

    /**
     * 弹簧 2% 收敛时间估算（毫秒）：4/(ζω)，ω=√k（mass 1）。估算值，
     * 非实测帧数据；真机核对见审计已知差距（O3）。
     */
    fun settlingMs(spring: Spring): Float =
        4000f / (spring.dampingRatio * kotlin.math.sqrt(spring.stiffness))

    /**
     * _travelSpring：withDurationAndBounce(400ms, bounce 0.15)（navigation_dock.dart:89-92）。
     * stiffness = 4π²/0.4² = 246.74；dampingRatio = 1−0.15 = 0.85
     * （spring_simulation.dart:143-147）。
     *
     * 换算口径（I1）：此处按 `1−bounce`；生效的旅行弹簧按过冲反推
     * （bounce 0.15 = 首次过冲 15% → ζ≈0.52、刚度 370，见 DockMotionSpecs.travel），
     * 两者不能混用——`1−bounce` 得出的 ζ=0.85 只剩约 0.6% 过冲，与“bounce 0.15”
     * 的含义不符。本值只作对端原值记录（DockLensTest 钉死），不接线到底栏。
     */
    val TRAVEL_SPRING = Spring(
        stiffness = ((4.0 * PI * PI) / (0.4 * 0.4)).toFloat(),
        dampingRatio = 1f - 0.15f,
    )

    /**
     * _liftSpring：withDurationAndBounce(250ms)（navigation_dock.dart:86-88）。
     * stiffness = 4π²/0.25² = 631.65；bounce 0 → dampingRatio = 1/(0+1) = 1.0。
     */
    val LIFT_SPRING = Spring(
        stiffness = ((4.0 * PI * PI) / (0.25 * 0.25)).toFloat(),
        dampingRatio = 1f,
    )

    /**
     * _trackSpring：withDurationAndBounce(120ms)（navigation_dock.dart:72-75）。
     * stiffness = 4π²/0.12² = 2741.56；dampingRatio = 1.0。
     */
    val TRACK_SPRING = Spring(
        stiffness = ((4.0 * PI * PI) / (0.12 * 0.12)).toFloat(),
        dampingRatio = 1f,
    )

    /** _jellySpring：withDampingRatio(mass 1, stiffness 100, ratio 0.4)（:93-97）。 */
    val JELLY_SPRING = Spring(stiffness = 100f, dampingRatio = 0.4f)

    /** _followSpring：withDampingRatio(mass 1, stiffness 1024, ratio 0.9)（:81-85）。 */
    val FOLLOW_SPRING = Spring(stiffness = 1024f, dampingRatio = 0.9f)

    /** _pressSpring：withDampingRatio(mass 1, stiffness 311, ratio 0.593)（:76-80）。 */
    val PRESS_SPRING = Spring(stiffness = 311f, dampingRatio = 0.593f)

    /** 玻璃透镜的 Backdrop 链（见文件头空项 D）：blur 0、saturation 1、lens 12/24、色散开。 */
    val LENS_GLASS_CHAIN = GlassChain(
        blurDp = 0f,
        saturation = 1f,
        lensHeightDp = 12f,
        lensAmountDp = 24f,
        chromaticAberration = true,
    )

    // ---- 布局（_DockLayout，navigation_dock.dart:126-281；_dockLayout :318-356） ----

    private data class Spread(
        val rest: Float,
        val reach: Float,
        val most: Float,
        val loose: Float,
        val slack: Float,
    )

    private val FIVE_SPREAD = Spread(rest = 8.25f, reach = 34f, most = 20f, loose = 22f, slack = 78f)

    private fun fourSpread(shortTitles: Boolean) = Spread(
        rest = if (shortTitles) 40f / 3f else 28f / 3f,
        reach = 40f,
        most = 22f,
        loose = 28f,
        slack = 82f,
    )

    data class Layout(
        val spanPx: Float,
        val insetPx: Float,
        val cellsPx: List<Float>,
        val lensesPx: List<Float>,
        val centersPx: List<Float>,
    ) {
        val lastIndex: Int get() = max(0, cellsPx.size - 1)

        /** 两目标中心距（:217-227 pitchAt）。 */
        fun pitchAt(position: Float): Float {
            if (lastIndex < 1) return if (cellsPx.isEmpty()) 1f else cellsPx.first()
            val index = position.toInt().coerceIn(0, lastIndex - 1)
            return centersPx[index + 1] - centersPx[index]
        }

        /** position 处的中心 x（:229-237 centerAt）。 */
        fun centerAt(position: Float): Float {
            if (cellsPx.isEmpty()) return 0f
            if (lastIndex < 1) return centersPx.first() + position * pitchAt(0f)
            val index = position.toInt().coerceIn(0, lastIndex - 1)
            return centersPx[index] + (position - index) * pitchAt(position)
        }

        /** position 处的透镜宽（:239-249 lensAt）。 */
        fun lensAt(position: Float): Float {
            if (cellsPx.isEmpty()) return 0f
            val clamped = position.coerceIn(0f, lastIndex.toFloat())
            val index = clamped.toInt()
            if (index >= lastIndex) return lensesPx[lastIndex]
            return lensesPx[index] + (lensesPx[index + 1] - lensesPx[index]) * (clamped - index)
        }

        /** dx 所在的 cell（:251-261 indexAt）。 */
        fun indexAt(dx: Float): Int {
            var end = insetPx
            for (index in 0 until lastIndex) {
                end += cellsPx[index]
                if (dx < end) return index
            }
            return max(lastIndex, 0)
        }

        /** dx 换算成连续位置（:263-274 positionOf）。 */
        fun positionOf(dx: Float): Float {
            if (cellsPx.isEmpty()) return 0f
            var index = 0
            while (index < lastIndex - 1 && dx > centersPx[index + 1]) index++
            return index + (dx - centersPx[index]) / pitchAt(index.toFloat())
        }

        /** cell 起点（:213 cellStart）。 */
        fun cellStart(index: Int): Float = centersPx[index] - cellsPx[index] / 2f

        /**
         * 透镜矩形（:256-269 lensRect）：width/height/lift 三值决定；left/top 由中心推。
         * heightPx 是内容盒高（对端为 LayoutBuilder 的 constraints.maxHeight）；
         * growthPx 是 _lensGrowth 8dp 换算成的 px（对端与 span 同单位）。
         */
        fun lensRect(position: Float, stretch: Float, heightPx: Float, lift: Float, growthPx: Float): Rect {
            val growth = growthPx * 2f * lift
            val width = (lensAt(position) + growth) * (1f + stretch)
            val lensHeight = (heightPx + growth) * (1f - stretch * JELLY_ASPECT)
            return Rect(
                left = centerAt(position) - width / 2f,
                top = (heightPx - lensHeight) / 2f,
                right = centerAt(position) + width / 2f,
                bottom = (heightPx + lensHeight) / 2f,
            )
        }
    }

    private fun centersOf(insetPx: Float, cellsPx: List<Float>): List<Float> {
        val centers = ArrayList<Float>(cellsPx.size)
        var start = insetPx
        for (cell in cellsPx) {
            centers.add(start + cell / 2f)
            start += cell
        }
        return centers
    }

    private fun evenLayout(spanPx: Float, count: Int, lensPx: Float): Layout {
        if (count <= 1) {
            val cells = if (count == 1) listOf(max(spanPx - BAR_PADDING_DP * 2f, 0f)) else emptyList()
            val lenses = if (count == 1) listOf(spanPx) else emptyList()
            return Layout(spanPx, BAR_PADDING_DP, cells, lenses, centersOf(BAR_PADDING_DP, cells))
        }
        val overlap = (lensPx * count - spanPx) / (count - 1)
        val inset = overlap / 2f
        val cells = List(count) { max(lensPx - overlap, 0f) }
        val lenses = List(count) { lensPx }
        return Layout(spanPx, inset, cells, lenses, centersOf(inset, cells))
    }

    private fun titledLayout(spanPx: Float, roomsPx: List<Float>, overlapPx: Float): Layout {
        val room = max(spanPx - overlapPx, 0f)
        val total = roomsPx.sum()
        val cells = if (total <= room) {
            roomsPx.map { it * room / total }
        } else {
            squeeze(roomsPx, room)
        }
        val inset = overlapPx / 2f
        return Layout(spanPx, inset, cells, cells.map { it + overlapPx }, centersOf(inset, cells))
    }

    /** _squeeze（:178-194）：每间同扣，底线为 min(room/间数, iconSize+labelInset·2)。 */
    private fun squeeze(roomsPx: List<Float>, roomPx: Float): List<Float> {
        val floor = min(roomPx / roomsPx.size, ICON_SIZE_DP + LABEL_INSET_DP * 2f)
        val wide = roomsPx.sortedDescending()
        var cut = 0f
        var taken = 0f
        for (count in 1..wide.size) {
            taken += wide[count - 1]
            cut = (taken - (roomPx - (wide.size - count) * floor)) / count
            if (count == wide.size || wide[count] - cut <= floor) break
        }
        return roomsPx.map { max(it - cut, floor) }
    }

    /** _dockLayout（:318-356）：按 span 与标题宽决定 even／titled。 */
    fun dockLayout(spanPx: Float, labelWidthsPx: List<Float>): Layout {
        val count = labelWidthsPx.size
        if (count <= 3) {
            return evenLayout(
                spanPx,
                count,
                (spanPx + BAR_PADDING_DP * 2f * (count - 1)) / max(count, 1),
            )
        }
        val widest = labelWidthsPx.max()
        val rooms = labelWidthsPx.map { max(MIN_CELL_DP, it + TITLE_ROOM_DP) }
        val shortTitles = widest + TITLE_ROOM_DP <= MIN_CELL_DP
        val spread = if (count == 4) fourSpread(shortTitles) else FIVE_SPREAD
        val wanted = rooms.sum()
        if (spanPx < wanted + spread.slack) {
            return titledLayout(spanPx, rooms, CROWDED_OVERLAP_DP)
        }
        val lens = max(
            (spanPx + spread.rest * (count - 1)) / count,
            widest + spread.reach,
        )
        if ((lens * count - spanPx) / (count - 1) > spread.most) {
            return titledLayout(spanPx, rooms, spread.loose)
        }
        return evenLayout(
            spanPx,
            count,
            if (count == 4 && shortTitles) max(lens, MIN_FOUR_LENS_DP) else lens,
        )
    }

    /** 标签缩放（:1545-1569）：标题超 room 时缩字，下限 9/10。 */
    fun labelScale(labelWidthsPx: List<Float>, layout: Layout): Float {
        var scale = 1f
        for ((index, width) in labelWidthsPx.withIndex()) {
            val room = layout.cellsPx[index] - LABEL_INSET_DP * 2f
            if (width > room) scale = min(scale, room / width)
        }
        return max(scale, MIN_LABEL_SIZE_SP / LABEL_SIZE_SP)
    }

    // ---- 手势换算（_positionAt/_indexAt/_fling，:1300-1322、:1470-1495） ----

    /** _positionAt：dx→连续位置，越界用 _overdrag 橡皮筋。 */
    fun positionAt(dxPx: Float, layout: Layout): Float {
        val position = layout.positionOf(dxPx)
        if (position < 0f) return rubberBand(position, OVERDRAG)
        if (position > layout.lastIndex) {
            return layout.lastIndex + rubberBand(position - layout.lastIndex, OVERDRAG)
        }
        return position
    }

    /** _indexAt：位置→最近目标下标。 */
    fun indexAt(position: Float, layout: Layout): Int =
        layout.indexAt(layout.centerAt(position)).coerceIn(0, layout.lastIndex)

    /**
     * _fling：松手时按速度投影 100ms，四舍五入到最近格，只允许相对 pressed ±1 格。
     * velocityPxPerSec 为手指横向速度（px/秒），pitchPx 为一格中心距。
     */
    fun flingIndex(
        lensTarget: Float,
        velocityPxPerSec: Float,
        pitchPx: Float,
        pressedIndex: Int,
        lastIndex: Int,
    ): Int {
        val lead = velocityPxPerSec / pitchPx * (FLING_PROJECTION_MS / 1000f)
        // Flutter 的 .round() 是四舍五入到最近整数（.5 向 +∞），与 kotlin.math.round 同款。
        return kotlin.math.round(lensTarget + lead).toInt()
            .coerceIn(pressedIndex - 1, pressedIndex + 1).coerceIn(0, lastIndex)
    }

    // ---- 果冻／弹簧数学（_wobble/_saturate/_rubberBand/_Spring.acceleration） ----

    /** _saturate（:121）：1 − 2/(e^{2v}+1)，0→0，大值→1。 */
    fun saturate(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

    /** _rubberBand（:117-120）：limit·(1 − 1/(|o|·0.55/limit + 1))·sign(o)。 */
    fun rubberBand(overshoot: Float, limit: Float): Float {
        val pull = 1f - 1f / (kotlin.math.abs(overshoot) * 0.55f / limit + 1f)
        return limit * pull * sign(overshoot)
    }

    /**
     * _wobble（:1234-1242）：果冻目标拉伸。velocity 单位是“下标/秒”（透镜位置对时间的导数），
     * 与对端 _lens.velocity 一致（_lens 的值就是下标 double）。
     */
    fun jellyTarget(velocity: Float, acceleration: Float): Float {
        val braking = max(0f, -acceleration * sign(velocity))
        return JELLY_STRETCH * saturate(kotlin.math.abs(velocity) / JELLY_SPEED) -
            JELLY_SQUASH * saturate(braking / JELLY_BRAKE)
    }

    /** _Spring.acceleration（:385-393）：(k·(target−value) − c·v)/m，c = ζ·2√(k·m)。 */
    fun lensAcceleration(
        spring: Spring,
        target: Float,
        value: Float,
        velocity: Float,
        mass: Float = 1f,
    ): Float {
        val damping = spring.dampingRatio * 2f * kotlin.math.sqrt(mass * spring.stiffness)
        return (spring.stiffness * (target - value) - damping * velocity) / mass
    }

    /** ElasticPress.growthOf（:674）：整压缩放 = min(0.25, 16/最长边）。 */
    fun pressGrowthOf(sidePx: Float): Float = min(PRESS_GROWTH * 2f, MAX_PRESS_GROWTH_DP / sidePx)

    // ---- 颜色（_Lens/_GlassLens/_LensContent，:1710-1792、:1933-1942） ----

    /**
     * 玻璃透镜底盘色（_Lens :1709-1748）：玻璃时 HCT 取 secondary 的 hue/chroma、
     * tone 深 4／浅 90，alpha 0.85·(1−lift)；非玻璃时 alphaBlend(onSurface 8%·lift, nextSurface)。
     * nextSurface 由调用方按 surface.dart:16-33 传入（深 surfaceContainerHighest／
     * 浅 surfaceContainer）。
     *
     * Hct 在 material 库内标了 @RestrictTo(LIBRARY_GROUP)，故本函数压制
     * RestrictedApi：理由同 ThemeColor.kt（依赖版本已钉死在版本目录，此处是有意
     * 使用其公开的种子取色 API，不是绕过内部实现；升 material 大版本时须复核）。
     */
    @SuppressLint("RestrictedApi")
    fun lensPlatterColor(
        secondary: Color,
        dark: Boolean,
        lift: Float,
        glass: Boolean,
        onSurface: Color,
        nextSurface: Color,
    ): Color {
        if (!glass) {
            val src = onSurface.copy(alpha = 0.08f * lift.coerceIn(0f, 1f))
            return alphaBlend(src, nextSurface)
        }
        val secondaryHct = Hct.fromInt(secondary.toArgb())
        val tone = if (dark) PLATTER_TONE_DARK else PLATTER_TONE_LIGHT
        val platter = Color(Hct.from(secondaryHct.hue, secondaryHct.chroma, tone).toInt())
        return platter.copy(alpha = PLATTER_ALPHA * (1f - lift.coerceIn(0f, 1f)))
    }

    /** src-over 混合（Flutter Color.alphaBlend 的同款算式）。 */
    fun alphaBlend(src: Color, dst: Color): Color {
        val a = src.alpha + dst.alpha * (1f - src.alpha)
        if (a <= 0f) return Color.Transparent
        fun channel(s: Float, d: Float): Float = (s * src.alpha + d * dst.alpha * (1f - src.alpha)) / a
        return Color(channel(src.red, dst.red), channel(src.green, dst.green), channel(src.blue, dst.blue), a)
    }

    /**
     * 标准档内侧内容提亮（:1933-1942）：没有 lensContent pane 时，内侧 tint 的 RGB 各乘
     * brightness（深 1.33／浅 1），钳制到 1；alpha 不变。
     */
    fun brightenForLensContent(color: Color, dark: Boolean): Color {
        val brightness = if (dark) LENS_CONTENT_BRIGHTNESS_DARK else LENS_CONTENT_BRIGHTNESS_LIGHT
        return color.copy(
            red = min(color.red * brightness, 1f),
            green = min(color.green * brightness, 1f),
            blue = min(color.blue * brightness, 1f),
        )
    }

    /** 玻璃透镜阴影 alpha（_lensShadows :1780-1792）：0.055·strength·lift。 */
    fun lensShadowAlpha(dark: Boolean, lift: Float): Float =
        LENS_SHADOW_ALPHA * (if (dark) LENS_SHADOW_STRENGTH_DARK else LENS_SHADOW_STRENGTH_LIGHT) *
            lift.coerceIn(0f, 1f)

    /** 内侧内容放大倍率（:2295 magnified）：1 + 0.16·lift。 */
    fun lensMagnify(lift: Float): Float = 1f + LENS_MAGNIFY * lift

    /**
     * 选中项内容放大倍率（F1）：由胶囊连续位置驱动，与滑动同一时间线。
     * 位置与下标重合时 1 + 0.16 = 1.16；相距 ≥1 格时 1；中间线性插值。
     * 终态与原来按 selectedIndex 的离散值一致（选中 1.16、其余 1）。
     */
    fun selectionMagnify(lensPosition: Float, index: Int): Float {
        val distance = kotlin.math.abs(lensPosition - index).coerceIn(0f, 1f)
        return 1f + LENS_MAGNIFY * (1f - distance)
    }
}
