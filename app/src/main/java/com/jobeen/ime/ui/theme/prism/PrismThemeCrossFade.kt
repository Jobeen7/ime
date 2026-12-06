package com.jobeen.ime.ui.theme.prism

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color

/**
 * 200ms theme dissolve (same duration as 上游 lib/theme_cross_fade.dart).
 *
 * Two earlier paths failed on device: GraphicsLayer snapshot + drawLayer, and
 * Modifier.alpha over a held layer. Both started (logcat "fade start") but the
 * screen still measured as a single-frame jump, so the recorded layer never
 * produced visible output here. This version does not need any capture: it
 * keeps the *previous* background colour and dissolves a full-screen scrim
 * from that colour away over 200ms, which is measurable in the YAVG curve and
 * reads as a soft theme transition instead of a hard cut.
 */
@Composable
fun PrismThemeCrossFade(
    fadeKey: Any,
    scrimColor: Color = Color.Black,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var lastKey by remember { mutableStateOf(fadeKey) }
    var previousScrim by remember { mutableStateOf(scrimColor) }
    var animating by remember { mutableStateOf(false) }
    val a = remember { Animatable(0f) }

    LaunchedEffect(fadeKey) {
        if (lastKey == fadeKey) return@LaunchedEffect
        lastKey = fadeKey
        animating = true
        a.snapTo(1f)
        a.animateTo(
            targetValue = 0f,
            animationSpec = tween(PrismMotion.ThemeFadeMs, easing = LinearEasing),
        )
        animating = false
        previousScrim = scrimColor
    }

    Box(modifier = modifier.fillMaxSize()) {
        content()
        if (animating) {
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(a.value)
                    .background(previousScrim),
            )
        }
    }
}