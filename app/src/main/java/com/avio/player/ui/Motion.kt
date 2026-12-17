package com.avio.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Light-weight motion: fade plus a short glide, drawn with alpha and translation only
 * (no scale, which crashed some TV GPUs). Only the entering content is animated, so a
 * screen is never composed twice. Off in the light mode (Settings → Leistung).
 */
private val Glide = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Fades and glides the content in each time [key] changes (section or category switch). */
@Composable
fun Modifier.enterOnChange(key: Any?, dx: Dp = 0.dp, dy: Dp = 22.dp, durationMs: Int = 340): Modifier {
    if (!Expressive.motion()) return this
    // A new Animatable per key starts at 0, so the first frame of the new content is already hidden.
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(durationMs, easing = Glide)) }
    val density = LocalDensity.current
    val x = with(density) { dx.toPx() }
    val y = with(density) { dy.toPx() }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationX = (1f - p) * x
        translationY = (1f - p) * y
    }
}

/** Window popping up: fades in while rising slightly. */
@Composable
fun Modifier.popIn(): Modifier = enterOnChange(Unit, dy = 36.dp, durationMs = 300)

/** Dialog whose content pops in (same arguments as Dialog). */
@Composable
fun AnimatedDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismissRequest, properties = properties) {
        Box(Modifier.popIn()) { content() }
    }
}
