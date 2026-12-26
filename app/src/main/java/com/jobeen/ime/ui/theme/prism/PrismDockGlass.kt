// SPDX-License-Identifier: Apache-2.0

package com.jobeen.ime.ui.theme.prism

/*
 * 本文件是 Kyant0/AndroidLiquidGlass（分支 kmp）的**原样移植**，不要在这里“优化”参数。
 *
 * 来源（Apache-2.0）：
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DampedDragAnimation.kt
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/DragGestureInspector.kt
 *   app/src/commonMain/kotlin/com/kyant/backdrop/catalog/utils/InteractiveHighlight.kt
 *
 * 之前底栏做不出 上游 的手感，是因为我用 tween + Animatable 自己拼了一套位移，
 * 缺少三样东西：
 *   1. spring(1f, 1000f) 的过冲（tween 永远不会越过目标，看起来是“滑过去”而不是“弹过去”）；
 *   2. 按下时按 78/56 放大、松手回弹的 pressProgress（胶囊的“果冻”来自这里）；
 *   3. 手指位置跟随的高光（InteractiveHighlight），按下时高光会落在按下的那一点上。
 * 这三样都在下面原样保留。
 *
 * 2026-12-08 动画审计 §2：弹簧表（DockMotionSpecs）按审计改向重调，
 * 透明度改 ease-out 补间；玻璃渲染（shader／Backdrop 链）与手势结构未动。
 */

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastFirstOrNull
import com.jobeen.ime.ui.theme.DockLens
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

// ---------------------------------------------------------------- 手势

/**
 * 原样移植自 DragGestureInspector.kt。
 *
 * 关键点：`onDragStart` 在**按下瞬间**就回调（没有 touch slop），所以胶囊按下即浮起；
 * 松手时 `onDragEnd` 带回抬手位置。用它替代 detectDragGestures 才能拿到“按下—跟手—抬手”三段。
 */
internal suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit,
) {
    awaitEachGesture {
        val initialDown = awaitFirstDown(false, PointerEventPass.Initial)

        val down = awaitFirstDown(false)
        val drag = initialDown

        onDragStart(down)
        onDrag(drag, Offset.Zero)
        val upEvent =
            drag(
                pointerId = drag.id,
                onDrag = { onDrag(it, it.positionChange()) },
            )
        if (upEvent == null) {
            onDragCancel()
        } else {
            onDragEnd(upEvent)
        }
    }
}

private suspend inline fun AwaitPointerEventScope.drag(
    pointerId: PointerId,
    onDrag: (PointerInputChange) -> Unit,
): PointerInputChange? {
    val isPointerUp = currentEvent.changes.fastFirstOrNull { it.id == pointerId }?.pressed != true
    if (isPointerUp) {
        return null
    }
    var pointer = pointerId
    while (true) {
        val change = awaitDragOrUp(pointer) ?: return null
        if (change.isConsumed) {
            return null
        }
        if (change.changedToUpIgnoreConsumed()) {
            return change
        }
        onDrag(change)
        pointer = change.id
    }
}

private suspend inline fun AwaitPointerEventScope.awaitDragOrUp(
    pointerId: PointerId,
): PointerInputChange? {
    var pointer = pointerId
    while (true) {
        val event = awaitPointerEvent()
        val dragEvent = event.changes.fastFirstOrNull { it.id == pointer } ?: return null
        if (dragEvent.changedToUpIgnoreConsumed()) {
            val otherDown = event.changes.fastFirstOrNull { it.pressed }
            if (otherDown == null) {
                return dragEvent
            } else {
                pointer = otherDown.id
            }
        } else {
            val hasDragged = dragEvent.previousPosition != dragEvent.position
            if (hasDragged) {
                return dragEvent
            }
        }
    }
}

private suspend fun awaitFrame() = withFrameNanos { }

// ---------------------------------------------------------------- 阻尼拖动

/**
 * 底栏唯一生效弹簧表（动画审计 §2 I4）。
 *
 * 生效规格只在这里定义；PrismDockDragAnimation 与 PrismInteractiveHighlight
 * 只引用，不另写数值。DockLens 里的六套弹簧是对端原值记录
 * （DockLensTest 钉死），不是生效规格，不要接线到这里。
 *
 * 收敛时间均为 4/(ζω) 估算（2% 带内，ω=√刚度，见 DockLens.settlingMs），
 * 非实测帧数据；真机核对见审计已知差距（O3）。
 */
internal object DockMotionSpecs {
    /**
     * 旅行弹簧（I1／I2 定稿手感）：ζ=0.52、刚度 370，约 400ms，首次过冲约 15%。
     * 换算口径取过冲反推（bounce 0.15 = 首次过冲 15% → ζ=-ln(0.15)/√(π²+ln²0.15)≈0.52；
     * 400ms 收敛 → ζω=10 → ω≈19.2 → 刚度≈370），不用 DockLens.TRAVEL_SPRING
     * 的 `1−bounce` 换算（那套得 ζ=0.85、只剩约 0.6% 过冲，与 bounce 0.15 不符）。
     * 点按切页与拖动结束落点共用它；拖动跟手仍用临界阻尼的 value 规格。
     */
    val travel = DockLens.Spring(stiffness = 370f, dampingRatio = 0.52f)

    /** 拖动跟随（G1）：临界阻尼、刚度 1000，约 127ms；手指在时胶囊贴手、不晃。 */
    val value = DockLens.Spring(stiffness = 1000f, dampingRatio = 1f)

    /**
     * 速度平滑（F4）：临界阻尼、刚度 1000，约 127ms；原来 ζ=0.5／刚度 300，
     * 约 462ms 且有过冲，停手后拉伸还会摆一下。形变不由欠阻尼弹簧驱动。
     */
    val velocity = DockLens.Spring(stiffness = 1000f, dampingRatio = 1f)

    /**
     * 按压进度（F2 锚点）：临界阻尼、刚度 1000，约 127ms。
     * 按压三路以它为准：调快缩放来对齐它，不调慢它——按压反馈超过 150ms
     * 手指会觉得滞后（F2 方向选择，见 pressScale）。
     */
    val pressProgress = DockLens.Spring(stiffness = 1000f, dampingRatio = 1f)

    /**
     * 按压缩放 X／Y 共用（F2／F3）：ζ=0.6、刚度 2750，约 127ms，
     * 与按压进度同收敛，淡出与胀形同起同落。原来刚度 250，X 约 421ms、
     * Y 约 361ms；只提刚度、不动阻尼比，果冻的过冲比（ζ=0.6，约 9.5%）不变。
     * X／Y 不再各用各的阻尼比；非对称拉伸只由速度拉伸一处表达。
     */
    val pressScale = DockLens.Spring(stiffness = 2750f, dampingRatio = 0.6f)

    /**
     * 松手／退出共用（I3）：临界阻尼、刚度 2200，约 85ms，比按下 127ms 短；
     * 退出无过冲。按压进度、按压缩放、高光位置回落都走它。
     */
    val release = DockLens.Spring(stiffness = 2200f, dampingRatio = 1f)

    /** 按压进度／透明度的停稳阈值（I5）：0.001，0..1 进度的千分之一。 */
    const val PRESS_THRESHOLD = 0.001f

    /** 按压缩放的停稳阈值（I5）：0.001，缩放倍率的千分之一。 */
    const val SCALE_THRESHOLD = 0.001f

    /**
     * 速度动画的停稳阈值（I5）：0.01，单位下标/秒。停稳时残留拉伸
     * 0.01/10×0.75 < 0.001，视觉已归零。原来 Animatable 阈值是 5 下标/秒，
     * 动画会在拉伸还夹满 0.2 的位置提前判停稳。
     */
    const val VELOCITY_THRESHOLD = 0.01f

    /**
     * 透明度补间时长（O1）：透明度不走弹簧，走 ease-out 补间；
     * 按下 127ms／松手 85ms，与形变收敛时间对齐（F5：高光与胶囊同一时间线）。
     */
    const val PRESS_ALPHA_MS = 127
    const val RELEASE_ALPHA_MS = 85
}

/**
 * 原样移植自 DampedDragAnimation.kt。
 *
 * 一个浮点 value（当前页签下标，可以是 2.37 这种中间值）驱动胶囊位置，
 * 配合 pressProgress / scaleX / scaleY / velocity 四个附属动画做出果冻感。
 */
internal class PrismDockDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: PrismDockDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: PrismDockDragAnimation.() -> Unit,
    val onDrag: PrismDockDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
    /**
     * 减弱动效（G-RM）：胶囊是指示器本身，不消失、只换位，减弱时直接落到
     * 目标格，跳过旅行弹簧与按压放大（位移／缩放只在无偏好时出现）。
     * 默认 false：调用方不传时保持原有行为，生产调用方传
     * PrismMotion.isReducedMotion() 的 live 值。拖动跟手（[updateValue]）
     * 与手势按压反馈（[press]／[release] 的手势路径）不受影响。
     */
    val reducedMotion: Boolean = false,
) {

    // 弹簧规格只引 DockMotionSpecs（I4）；收敛时间均为 4/(ζω) 估算（O3）。
    private val valueAnimationSpec = spring(
        DockMotionSpecs.value.dampingRatio, DockMotionSpecs.value.stiffness, visibilityThreshold,
    )
    private val velocityAnimationSpec = spring(
        DockMotionSpecs.velocity.dampingRatio, DockMotionSpecs.velocity.stiffness,
        DockMotionSpecs.VELOCITY_THRESHOLD,
    )
    private val pressProgressAnimationSpec = spring(
        DockMotionSpecs.pressProgress.dampingRatio, DockMotionSpecs.pressProgress.stiffness,
        DockMotionSpecs.PRESS_THRESHOLD,
    )
    // X／Y 共用同一规格（F3）。
    private val scaleXAnimationSpec = spring(
        DockMotionSpecs.pressScale.dampingRatio, DockMotionSpecs.pressScale.stiffness,
        DockMotionSpecs.SCALE_THRESHOLD,
    )
    private val scaleYAnimationSpec = spring(
        DockMotionSpecs.pressScale.dampingRatio, DockMotionSpecs.pressScale.stiffness,
        DockMotionSpecs.SCALE_THRESHOLD,
    )
    // 松手／退出单独规格（I3），约 85ms，比按下短。
    private val releaseProgressAnimationSpec = spring(
        DockMotionSpecs.release.dampingRatio, DockMotionSpecs.release.stiffness,
        DockMotionSpecs.PRESS_THRESHOLD,
    )
    private val releaseScaleAnimationSpec = spring(
        DockMotionSpecs.release.dampingRatio, DockMotionSpecs.release.stiffness,
        DockMotionSpecs.SCALE_THRESHOLD,
    )
    // 透明度不走弹簧（O1）：井的淡出由 ease-out 补间驱动，时长与形变收敛对齐。
    private val pressAlphaAnimationSpec =
        tween<Float>(DockMotionSpecs.PRESS_ALPHA_MS, easing = EaseOut)
    private val releaseAlphaAnimationSpec =
        tween<Float>(DockMotionSpecs.RELEASE_ALPHA_MS, easing = EaseOut)

    /**
     * 页签切换时胶囊「滑过去」用的弹簧 —— 不是 Kyant0 的 valueAnimationSpec。
     *
     * prism_ui/lib/navigation_dock.dart:101 的 `_travelSpring`：
     *   SpringDescription.withDurationAndBounce(duration: 400ms, bounce: 0.15)
     * 它只用在两处（`_lens.springTo(..., _travelSpring)`，1502 行与 didUpdateWidget），
     * 也就是「选中项变了，胶囊滑到新格子」——正是本文件 [resetTo] 的场景，
     * 以及拖动结束的落点（[animateToValue]，I2：与点按共用同一旅行弹簧）。
     *
     * 换算口径与数值见 DockMotionSpecs.travel（过冲反推，ζ=0.52、刚度 370，
     * 过冲 15%、约 400ms 停稳）。
     *
     * 为什么不能继续用 valueAnimationSpec（spring(1f, 1000f)）：那是临界阻尼、
     * ω≈31.6，实测 100ms 就到位，比 300ms 的页面滑动还快一截，
     * 看上去就是「页面还在滑，胶囊已经跳到终点」——这正是用户说的
     * 「切换动画有时候不是一致的」。上游 是胶囊略慢于页面（400 > 300），
     * 两者叠在一起才是一体的。
     */
    private val travelAnimationSpec = spring(
        DockMotionSpecs.travel.dampingRatio, DockMotionSpecs.travel.stiffness, visibilityThreshold,
    )

    /**
     * 各 Animatable 的停稳阈值（I5；单位与依据）：
     * - value：visibilityThreshold 入参（0.001f），单位格，一格的千分之一。
     * - velocity：0.01f，单位下标/秒（见 DockMotionSpecs.VELOCITY_THRESHOLD）。
     * - pressProgress／pressAlpha：0.001f，0..1 进度的千分之一。
     * - scaleX／scaleY：0.001f，缩放倍率的千分之一。
     * spring() 的第三个参数是同一量纲的动画规格阈值，与 Animatable 阈值取同一值。
     */
    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, DockMotionSpecs.VELOCITY_THRESHOLD)
    private val pressProgressAnimation = Animatable(0f, DockMotionSpecs.PRESS_THRESHOLD)
    private val pressAlphaAnimation = Animatable(0f, DockMotionSpecs.PRESS_THRESHOLD)
    private val scaleXAnimation = Animatable(initialScale, DockMotionSpecs.SCALE_THRESHOLD)
    private val scaleYAnimation = Animatable(initialScale, DockMotionSpecs.SCALE_THRESHOLD)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val progress: Float
        get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value

    /** 井淡出用的透明度进度（O1）：ease-out 补间驱动，不走弹簧。 */
    val pressAlpha: Float get() = pressAlphaAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            },
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { pressAlphaAnimation.animateTo(1f, pressAlphaAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            awaitFrame()
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotValue()
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, releaseProgressAnimationSpec) }
            launch { pressAlphaAnimation.animateTo(0f, releaseAlphaAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, releaseScaleAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, releaseScaleAnimationSpec) }
        }
    }

    fun updateValue(value: Float) {
        val targetValue = value.coerceIn(valueRange)
        animationScope.launch {
            launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) { updateVelocity() } }
        }
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                val targetValue = value.coerceIn(valueRange)
                if (reducedMotion) {
                    // G-RM：直接落位，不滑、不放大。
                    valueAnimation.snapTo(targetValue)
                    velocityAnimation.snapTo(0f)
                    return@mutate
                }
                press()
                // I2：拖动结束落点与点按共用旅行弹簧（过冲果冻），不用跟手的
                // 临界阻尼规格——同是“胶囊到新格子”，手感只有一种。
                launch { valueAnimation.animateTo(targetValue, travelAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }

    /**
     * 把胶囊**硬摆到** [startValue]，再弹到 [targetValue]。
     *
     * 专供「页面被复用、重新可见」时对齐用：`animateToValue` 只会从**当前值**开始动画，
     * 而被复用的页面当前值可能停在任意格子（上一次点击时被 animateToValue 推过去的位置），
     * 必须先用 snapTo 把位置、速度、按压缩放全部复位，滑行动画才是从正确起点出发的。
     */
    fun resetTo(startValue: Float, targetValue: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                val start = startValue.coerceIn(valueRange)
                val target = targetValue.coerceIn(valueRange)
                valueAnimation.snapTo(start)
                velocityAnimation.snapTo(0f)
                pressProgressAnimation.snapTo(0f)
                pressAlphaAnimation.snapTo(0f)
                scaleXAnimation.snapTo(initialScale)
                scaleYAnimation.snapTo(initialScale)
                if (start != target) {
                    if (reducedMotion) {
                        // G-RM：直接落到目标格，不滑、不放大。
                        valueAnimation.snapTo(target)
                    } else {
                        press()
                        // 用 _travelSpring 而不是 valueAnimationSpec：见 travelAnimationSpec 注释。
                        launch { valueAnimation.animateTo(target, travelAnimationSpec) }
                        release()
                    }
                }
            }
        }
    }

    /** 原版是 `snapshotFlow { valueAnimation.value }`，这里用等价的 flow 避免额外导入。 */
    private fun snapshotValue() = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(valueAnimation.value)
            withFrameNanos { }
        }
    }.distinctUntilChanged()

    private fun updateVelocity() {
        velocityTracker.addPosition(
            System.nanoTime() / 1_000_000L,
            Offset(value, 0f),
        )
        val targetVelocity =
            velocityTracker.calculateVelocity().x / (valueRange.endInclusive - valueRange.start)
        animationScope.launch { velocityAnimation.animateTo(targetVelocity, velocityAnimationSpec) }
    }
}

// ---------------------------------------------------------------- 跟手高光

/**
 * 原样移植自 InteractiveHighlight.kt。
 *
 * 按下时在**手指落点**画一圈径向渐变白光（RuntimeShader 的 smoothstep），
 * 再叠一层 8% 的白色 Plus 混合。这就是“按下去那一块会亮”的来源。
 */
internal class PrismInteractiveHighlight(
    val animationScope: CoroutineScope,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset },
) {

    // 亮度不走弹簧（O1）：白光 alpha 由 ease-out 补间驱动，时长与胶囊按压对齐
    // （F5：高光与胶囊同一时间线，按下 127ms／松手 85ms）；高光不再另有一套
    // 按压进度弹簧。位置回落走松手规格（I3），约 85ms、无过冲。
    private val pressAlphaAnimationSpec =
        tween<Float>(DockMotionSpecs.PRESS_ALPHA_MS, easing = EaseOut)
    private val releaseAlphaAnimationSpec =
        tween<Float>(DockMotionSpecs.RELEASE_ALPHA_MS, easing = EaseOut)
    private val positionAnimationSpec = spring(
        DockMotionSpecs.release.dampingRatio, DockMotionSpecs.release.stiffness,
        Offset.VisibilityThreshold,
    )

    private val pressAlphaAnimation = Animatable(0f, DockMotionSpecs.PRESS_THRESHOLD)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    val pressAlpha: Float get() = pressAlphaAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    private val shader =
        if (isRuntimeShaderSupported()) {
            RuntimeShader(
                """
uniform float2 size;
layout(color) uniform half4 color;
uniform float radius;
uniform float2 position;

half4 main(float2 coord) {
    float dist = distance(coord, position);
    float intensity = smoothstep(radius, radius * 0.5, dist);
    return color * intensity;
}""",
            )
        } else {
            null
        }

    val modifier: Modifier =
        Modifier.drawWithContent {
            val progress = pressAlphaAnimation.value
            if (progress > 0f) {
                if (shader != null) {
                    drawRect(
                        Color.White.copy(0.08f * progress),
                        blendMode = BlendMode.Plus,
                    )
                    shader.apply {
                        val position = position(size, positionAnimation.value)
                        setFloatUniform("size", size.width, size.height)
                        setColorUniform("color", Color.White.copy(0.15f * progress))
                        setFloatUniform("radius", size.minDimension * 1.5f)
                        setFloatUniform(
                            "position",
                            position.x.fastCoerceIn(0f, size.width),
                            position.y.fastCoerceIn(0f, size.height),
                        )
                    }
                    drawRect(
                        ShaderBrush(shader.asComposeShader()),
                        blendMode = BlendMode.Plus,
                    )
                } else {
                    drawRect(
                        Color.White.copy(0.25f * progress),
                        blendMode = BlendMode.Plus,
                    )
                }
            }

            drawContent()
        }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            inspectDragGestures(
                onDragStart = { down ->
                    startPosition = down.position
                    animationScope.launch {
                        launch { pressAlphaAnimation.animateTo(1f, pressAlphaAnimationSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = {
                    animationScope.launch {
                        launch { pressAlphaAnimation.animateTo(0f, releaseAlphaAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
                onDragCancel = {
                    animationScope.launch {
                        launch { pressAlphaAnimation.animateTo(0f, releaseAlphaAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
            ) { change, _ ->
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
