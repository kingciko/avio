package com.avio.player.ui.player

import com.avio.player.ui.tr
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.avio.player.data.AppLanguage
import com.avio.player.data.AppLog
import com.avio.player.data.TrailerRepository
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay

/**
 * Plays the trailer of a movie or series with the official YouTube player.
 * Candidates come in the app language first (then English); a video that
 * cannot be played here (not embeddable, removed, private) is skipped and the
 * next one starts. OK pauses, left/right jump 10 s, Back closes.
 */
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
    var candidates by remember { mutableStateOf<List<String>?>(null) }
    var captionsSet by remember { mutableStateOf(false) }
    var index by remember { mutableIntStateOf(0) }
    var ytPlayer by remember { mutableStateOf<YouTubePlayer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }
    var overlay by remember { mutableStateOf(true) }
    var overlayTick by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }

    fun setDuration(d: Float) { duration = d }

    var failedIndex by remember { mutableIntStateOf(-1) }

    fun next(reason: String) {
        val list = candidates ?: return
        // One skip per video, even if the player reports several errors for it.
        if (failedIndex == index) return
        failedIndex = index
        AppLog.w("Trailer", "Video ${list.getOrNull(index)} übersprungen: $reason")
        if (index + 1 < list.size) {
            index++
        } else {
            error = tr("Für diesen Titel ist kein abspielbarer Trailer verfügbar.")
        }
    }

    val view = remember {
        YouTubePlayerView(context).apply {
            enableAutomaticInitialization = false
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            val options = IFramePlayerOptions.Builder(context)
                .controls(0)
                .rel(0)
                .ivLoadPolicy(3)
                .langPref(AppLanguage.code())
                .build()
            initialize(object : AbstractYouTubePlayerListener() {
                override fun onReady(youTubePlayer: YouTubePlayer) { ytPlayer = youTubePlayer }
                override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                    if (state == PlayerConstants.PlayerState.PLAYING && !captionsSet) {
                        captionsSet = true
                        applyCaptions(this@apply, candidates?.getOrNull(index))
                    }
                    buffering = state == PlayerConstants.PlayerState.BUFFERING || state == PlayerConstants.PlayerState.UNSTARTED
                    playing = state == PlayerConstants.PlayerState.PLAYING
                    if (state == PlayerConstants.PlayerState.ENDED) onClose()
                }
                override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) = next(error.name)
                override fun onCurrentSecond(youTubePlayer: YouTubePlayer, second: Float) { position = second }
                override fun onVideoDuration(youTubePlayer: YouTubePlayer, duration: Float) { setDuration(duration) }
            }, true, options)
        }
    }
    DisposableEffect(Unit) { onDispose { view.release() } }
    // Trailer stops when the app goes to the background.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) ytPlayer?.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        candidates = TrailerRepository.candidates(title, trailerRef, tmdbId, year, series)
        if (candidates.isNullOrEmpty()) error = tr("Kein Trailer gefunden.")
        runCatching { rootFocus.requestFocus() }
    }
    // Load the current candidate as soon as the player is ready; a candidate
    // that never starts (blocked without an error) is skipped after a while.
    LaunchedEffect(ytPlayer, candidates, index) {
        val p = ytPlayer ?: return@LaunchedEffect
        val id = candidates?.getOrNull(index) ?: return@LaunchedEffect
        buffering = true
        position = 0f
        duration = 0f
        p.loadVideo(id, 0f)
        captionsSet = false
        delay(15_000)
        if (!playing && position <= 0f && error == null) next("startet nicht")
    }
    LaunchedEffect(error) {
        if (error != null) runCatching { errorFocus.requestFocus() }
    }
    LaunchedEffect(overlayTick) {
        overlay = true
        delay(4000)
        if (playing) overlay = false
    }

    BackHandler { onClose() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || error != null) return@onPreviewKeyEvent false
                val p = ytPlayer
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> {
                        if (playing) p?.pause() else p?.play()
                        overlayTick++; true
                    }
                    Key.DirectionRight, Key.MediaFastForward -> { p?.seekTo(position + 10f); overlayTick++; true }
                    Key.DirectionLeft, Key.MediaRewind -> { p?.seekTo((position - 10f).coerceAtLeast(0f)); overlayTick++; true }
                    Key.DirectionUp, Key.DirectionDown -> { overlayTick++; true }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable()
    ) {
        AndroidView(modifier = Modifier.fillMaxSize(), factory = { view })
        if (buffering && error == null) com.avio.player.ui.ExpressiveLoading(color = Az.Cyan, modifier = Modifier.align(Alignment.Center))

        if (overlay && error == null) {
            Column(
                Modifier.align(Alignment.TopStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
                    .padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 40.dp)
            ) {
                Text(tr("TRAILER"), color = Az.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (duration > 0f) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 32.dp, vertical = 28.dp)
                        .height(4.dp).background(Color.White.copy(alpha = 0.25f), RoundedCornerShape(2.dp))
                ) {
                    Box(
                        Modifier.fillMaxWidth((position / duration).coerceIn(0f, 1f)).height(4.dp)
                            .background(Az.Cyan, RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        error?.let { message ->
            Column(
                Modifier.align(Alignment.Center).width(460.dp)
                    .background(Az.ElevatedSolid, RoundedCornerShape(8.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(message, color = Color.White, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                FocusRow(onClick = onClose, modifier = Modifier.focusRequester(errorFocus)) { Text(tr("Schließen"), color = Color.White) }
            }
        }
    }
}

/**
 * Subtitles only when the trailer is in another language than the app/system:
 * then in the app language (translated by YouTube if needed); otherwise off.
 * Unknown language: off.
 */
private fun applyCaptions(view: android.view.View, videoId: String?) {
    val appLang = com.avio.player.data.AppLanguage.code()
    val videoLang = videoId?.let { com.avio.player.data.TmdbClient.videoLanguages[it] }
    val want = videoLang != null && videoLang != appLang
    val js = """
        (function(){try{
          if(!$want){ player.unloadModule('captions'); player.unloadModule('cc'); return; }
          player.loadModule('captions');
          setTimeout(function(){ try{
            var list = player.getOption('captions','tracklist') || [];
            var own = list.filter(function(t){ return t.languageCode && t.languageCode.indexOf('$appLang') === 0; })[0];
            if (own) { player.setOption('captions','track',{languageCode: own.languageCode}); }
            else if (list.length) { player.setOption('captions','track',{languageCode: list[0].languageCode, translationLanguage: {languageCode: '$appLang'}}); }
          }catch(e){} }, 900);
        }catch(e){}})();
    """.trimIndent()
    findWebView(view)?.evaluateJavascript(js, null)
}

private fun findWebView(view: android.view.View): android.webkit.WebView? {
    if (view is android.webkit.WebView) return view
    if (view is android.view.ViewGroup) for (i in 0 until view.childCount) findWebView(view.getChildAt(i))?.let { return it }
    return null
}
