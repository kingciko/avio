package com.azeyn.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * AVIO intro at app start: the five stripes of the play mark appear from the
 * outside in, then the wordmark and claim fade in, and everything fades out.
 * Any key, a tap or Back skips it. The app loads underneath in the meantime.
 */
@Composable
fun IntroScreen(onFinished: () -> Unit) {
    var ending by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (ending) 0f else 1f, tween(450), label = "intro",
        finishedListener = { if (ending) onFinished() })
    val focus = remember { FocusRequester() }
    val stripes = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val accent = Az.Cyan

    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        launch { glow.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
        stripes.animateTo(5f, tween(1300, easing = LinearEasing))
        words.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        delay(1100)
        ending = true
    }
    BackHandler { ending = true }

    Box(
        Modifier
            .fillMaxSize()
            .alpha(alpha)
            .background(Color(0xFF24272D))
            // Soft accent light behind the mark.
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.22f * glow.value), Color.Transparent),
                        center = Offset(size.width / 2, size.height / 2),
                        radius = size.minDimension * 0.55f
                    )
                )
            }
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) ending = true
                true
            }
            .pointerInput(Unit) { detectTapGestures { ending = true } },
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AvioSymbol(
                size = 150.dp,
                visible = stripes.value,
                modifier = Modifier.graphicsLayer {
                    val s = 0.85f + 0.15f * (stripes.value / 5f)
                    scaleX = s; scaleY = s
                }
            )
            Spacer(Modifier.width(36.dp * words.value))
            Column(
                Modifier.alpha(words.value).graphicsLayer { translationX = (1f - words.value) * 40f },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AvioWordmark(size = 84.sp)
                Spacer(Modifier.height(2.dp))
                AvioClaim(size = 15.sp)
            }
        }
    }
}
