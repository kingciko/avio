package com.azeyn.player.ui.player

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.azeyn.player.data.Trailer
import com.azeyn.player.data.TrailerRepository
import com.azeyn.player.data.TrailerSource
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import kotlinx.coroutines.delay

/**
 * Plays the YouTube trailer of a movie or series inside the app.
 * OK pauses, left/right jump 10 s, Back closes. If no stream works, the
 * trailer can still be opened in the YouTube app.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun TrailerPlayerScreen(
    title: String,
    trailerRef: String?,
    tmdbId: String? = null,
    year: String? = null,
    series: Boolean = false,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context.applicationContext).build() }
    var trailer by remember { mutableStateOf<Trailer?>(null) }
    var sourceIndex by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var overlay by remember { mutableStateOf(true) }
    var overlayTick by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }

    fun mediaSource(source: TrailerSource): MediaSource {
        val factory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(source.headers)
        source.headers["User-Agent"]?.let { factory.setUserAgent(it) }
        return when (source) {
            is TrailerSource.Hls -> HlsMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(source.url))
            is TrailerSource.Progressive -> ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(source.url))
            is TrailerSource.Merged -> MergingMediaSource(
                ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(source.videoUrl)),
                ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri(source.audioUrl))
            )
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) onClose()
            }

            override fun onPlayerError(e: PlaybackException) {
                com.azeyn.player.data.AppLog.w("Trailer", "Quelle ${sourceIndex + 1} fehlgeschlagen: ${e.errorCodeName}")
                val count = trailer?.sources?.size ?: 0
                if (sourceIndex + 1 < count) sourceIndex++ else error = "Der Trailer lässt sich hier nicht abspielen."
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(Unit) {
        runCatching { TrailerRepository.find(title, trailerRef, tmdbId, year, series) }
            .onSuccess { trailer = it }
            .onFailure {
                com.azeyn.player.data.AppLog.w("Trailer", "Nicht gefunden: $title", it)
                error = it.message ?: "Kein Trailer gefunden."
            }
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(trailer, sourceIndex) {
        val t = trailer ?: return@LaunchedEffect
        val source = t.sources.getOrNull(sourceIndex) ?: return@LaunchedEffect
        player.setMediaSource(mediaSource(source))
        player.prepare()
        player.playWhenReady = true
    }
    LaunchedEffect(error) {
        if (error != null) runCatching { errorFocus.requestFocus() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            position = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
        }
    }
    LaunchedEffect(overlayTick) {
        overlay = true
        delay(4000)
        if (player.isPlaying) overlay = false
    }

    BackHandler { onClose() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || error != null) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> {
                        if (player.isPlaying) player.pause() else player.play()
                        overlayTick++; true
                    }
                    Key.DirectionRight, Key.MediaFastForward -> { player.seekTo(player.currentPosition + 10_000); overlayTick++; true }
                    Key.DirectionLeft, Key.MediaRewind -> { player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); overlayTick++; true }
                    Key.DirectionUp, Key.DirectionDown -> { overlayTick++; true }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    this.player = player
                    keepScreenOn = true
                    isFocusable = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            }
        )
        if (buffering && error == null) CircularProgressIndicator(color = Az.Cyan, modifier = Modifier.align(Alignment.Center))

        if (overlay && error == null) {
            Column(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                    .padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 40.dp)
            ) {
                Text("TRAILER", color = Az.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(trailer?.title ?: title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (duration > 0) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp)
                        .height(4.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(2.dp))
                ) {
                    Box(
                        Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).height(4.dp)
                            .background(Az.Cyan, RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        error?.let { message ->
            Column(
                Modifier.align(Alignment.Center).width(460.dp)
                    .background(Az.ElevatedSolid, RoundedCornerShape(18.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(message, color = Color.White, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                val watch = trailer?.watchUrl
                    ?: "https://www.youtube.com/results?search_query=" + Uri.encode("$title Trailer")
                FocusRow(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(watch)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }, modifier = Modifier.focusRequester(errorFocus)) {
                    Text("In YouTube öffnen", color = Color.White)
                }
                FocusRow(onClick = onClose) { Text("Schließen", color = Az.Muted) }
            }
        }
    }
}
