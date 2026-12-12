package com.avio.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.CatalogPreload
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PreloadStep

/** Shown once after a playlist is added, while catalogs are filled. */
@Composable
fun CatalogPreloadScreen(playlist: PlaylistConfig, onDone: () -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var step by remember { mutableStateOf(PreloadStep("Sender", "Sender werden geladen …", 0.02f)) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var finished by remember { mutableStateOf(false) }
    val retryFocus = remember { FocusRequester() }
    val skipFocus = remember { FocusRequester() }

    LaunchedEffect(playlist.id, attempt) {
        finished = false
        errors = emptyList()
        val problems = CatalogPreload.run(context, playlist) { step = it }
        errors = problems
        finished = true
        if (problems.isEmpty()) onDone()
        else runCatching { retryFocus.requestFocus() }
    }

    Box(Modifier.fillMaxSize().background(Az.Bg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 560.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AvioLogo(size = 28.sp)
            Text(tr("Playlist wird vorbereitet"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(playlist.name, color = Az.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { step.fraction.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = Az.AccentText,
                trackColor = Az.Secondary,
                drawStopIndicator = {}
            )
            Text(tr(step.title), color = Az.AccentText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            Text(step.detail, color = Az.Text, fontSize = 16.sp, textAlign = TextAlign.Center)
            if (finished && errors.isNotEmpty()) {
                Text(errors.joinToString("\n"), color = Az.Error, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                TvPill("Erneut versuchen", modifier = Modifier.focusRequester(retryFocus)) { attempt++ }
                TvPill("Trotzdem weiter", modifier = Modifier.focusRequester(skipFocus)) { onDone() }
            }
        }
    }
}
