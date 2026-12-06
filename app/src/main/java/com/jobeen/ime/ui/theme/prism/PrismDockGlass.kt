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
 */

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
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
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asComposeShader
import com.kyant.backdrop.isRuntimeShaderSupported
import kotlinx.coroutines.CoroutineScope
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
) {

    private val valueAnimationSpec = spring(1f, 1000f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    /**
     * 页签切换时胶囊「滑过去」用的弹簧 —— 不是 Kyant0 的 valueAnimationSpec。
     *
     * prism_ui/lib/navigation_dock.dart:101 的 `_travelSpring`：
     *   SpringDescription.withDurationAndBounce(duration: 400ms, bounce: 0.15)
     * 它只用在两处（`_lens.springTo(..., _travelSpring)`，1502 行与 didUpdateWidget），
     * 也就是「选中项变了，胶囊滑到新格子」——正是本文件 [resetTo] 的场景。
     *
     * 换算成 Compose：bounce 0.15 = 首次过冲 15%，对应阻尼比
     *   ζ = -ln(0.15)/√(π² + ln²0.15) ≈ 0.52
     * 400ms 收敛（2% 带内）→ ζω = 4/0.4 = 10 → ω = 10/0.52 ≈ 19.2 → 刚度 ≈ 370。
     * 取 spring(0.52, 370)：过冲 15%、约 400ms 停稳。
     *
     * 为什么不能继续用 valueAnimationSpec（spring(1f, 1000f)）：那是临界阻尼、
     * ω≈31.6，实测 100ms 就到位，比 300ms 的页面滑动还快一截，
     * 看上去就是「页面还在滑，胶囊已经跳到终点」——这正是用户说的
     * 「切换动画有时候不是一致的」。上游 是胶囊略慢于页面（400 > 300），
     * 两者叠在一起才是一体的。
     */
    private val travelAnimationSpec = spring(0.52f, 370f, visibilityThreshold)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = valueAnimation.value
    val progress: Float
        get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)
    val targetValue: Float get() = valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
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
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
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
                press()
                val targetValue = value.coerceIn(valueRange)
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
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
                scaleXAnimation.snapTo(initialScale)
                scaleYAnimation.snapTo(initialScale)
                if (start != target) {
                    press()
                    // 用 _travelSpring 而不是 valueAnimationSpec：见 travelAnimationSpec 注释。
                    launch { valueAnimation.animateTo(target, travelAnimationSpec) }
                    release()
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
    }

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

    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero
    val pressProgress: Float get() = pressProgressAnimation.value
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
            val progress = pressProgressAnimation.value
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
                        launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
                onDragCancel = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
            ) { change, _ ->
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
