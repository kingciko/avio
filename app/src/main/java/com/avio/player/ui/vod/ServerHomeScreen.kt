package com.avio.player.ui.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.AppLog
import com.avio.player.data.Catalogs
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.MediaServerType
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.ServerHome
import com.avio.player.data.ServerHomeItem
import com.avio.player.data.ServerHomeLoader
import com.avio.player.data.ServerProgress
import com.avio.player.data.VodItem
import com.avio.player.data.VodKind
import com.avio.player.ui.Az
import com.avio.player.ui.player.PlayerEntry
import com.avio.player.ui.player.VodPlayerScreen
import com.avio.player.ui.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * First tab of a media server: "Weiterschauen" (started titles, from where
 * they stopped) and "Nächste Folge" (the next episode of series being
 * watched). OK plays right away; episodes keep running into the next one.
 */
@Composable
fun ServerHomeScreen(
    type: MediaServerType,
    server: PlaylistConfig,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var home by remember(server.id) { mutableStateOf<ServerHome?>(null) }
    var error by remember(server.id) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(server.id, server.username, reload) {
        if (reload > 0) delay(1500) // the stop position has to reach the server first
        runCatching { ServerHomeLoader.load(context, type, server) }
            .onSuccess { home = it; error = null }
            .onFailure {
                AppLog.w(type.label, "Startseite nicht lesbar", it)
                if (home == null) error = it.message ?: tr("Server nicht erreichbar.")
            }
    }
    // Library playlists of this server share the connection; any one serves for details.
    val source = remember(server.id) { server.copy(id = type.id + "/home") }

    fun play(item: ServerHomeItem) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching {
                val onClose: () -> Unit = { openFullscreen(null); reload++ }
                val seriesId = item.seriesId
                if (seriesId == null) {
                    val catalog = Catalogs.vod(context, source, VodKind.MOVIES)
                    val prefix = if (type == MediaServerType.PLEX) "px:" else "jf:"
                    val vod = VodItem(prefix + item.id, item.title, item.posterUrl, null, 0L, null, null, null, null)
                    val (meta, url) = catalog.movieDetails(vod)
                    val entry = PlayerEntry(
                        title = item.title,
                        subtitle = listOfNotNull(meta.year, meta.genre).joinToString(" · ").ifBlank { null },
                        streamUrl = url,
                        favoriteKey = FavoritesRepository.key(source.id, "movie:" + vod.key),
                        meta = listOfNotNull(meta.year, meta.genre, meta.duration).joinToString(" · ").ifBlank { null },
                        year = meta.year,
                        logoTmdbId = meta.tmdbId,
                        startMs = item.positionMs,
                        serverKey = ServerProgress.key(type.kind, item.id),
                        plot = meta.plot
                    )
                    openFullscreen { VodPlayerScreen(listOf(entry), 0, source.id, onClose) }
                } else {
                    val catalog = Catalogs.vod(context, source, VodKind.SERIES)
                    val prefix = if (type == MediaServerType.PLEX) "px:" else "jf:"
                    val vod = VodItem(prefix + seriesId, item.title, item.posterUrl, null, 0L, null, null, null, null)
                    val (meta, seasons) = catalog.seriesDetails(vod)
                    val all = seasons.flatMap { it.episodes }
                    val start = all.indexOfFirst { it.key == item.id }
                    if (start < 0) throw IllegalStateException(tr("Folge nicht gefunden."))
                    val queue = all.mapIndexed { i, e ->
                        PlayerEntry(
                            title = item.title,
                            subtitle = String.format(java.util.Locale.ROOT, tr("S%02dE%02d"), e.season, e.number) + " · " + e.title,
                            streamUrl = e.streamUrl,
                            favoriteKey = FavoritesRepository.key(source.id, "episode:" + e.key),
                            meta = "Staffel ${e.season} · Folge ${e.number}",
                            episodeTitle = e.title,
                            tmdbId = meta.tmdbId,
                            season = e.season,
                            episode = e.number,
                            year = meta.year,
                            isSeries = true,
                            logoTmdbId = meta.tmdbId,
                            startMs = if (i == start) item.positionMs else 0L,
                            serverKey = ServerProgress.key(type.kind, e.key),
                            plot = e.plot ?: meta.plot
                        )
                    }
                    openFullscreen { VodPlayerScreen(queue, start, source.id, onClose) }
                }
            }.onFailure {
                AppLog.w(type.label, "Abspielen fehlgeschlagen", it)
                android.widget.Toast.makeText(context, it.message ?: tr("Titel lässt sich nicht abspielen."), android.widget.Toast.LENGTH_SHORT).show()
            }
            busy = false
        }
    }

    val data = home
    when {
        data == null && error != null -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(error!!, color = Az.Error)
        }
        data == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            com.avio.player.ui.ExpressiveLoading(color = Az.Accent)
        }
        data.resume.isEmpty() && data.nextUp.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(tr("Noch nichts angefangen. Filme und Serien findest du in den Bibliotheken oben."), color = Az.Muted)
        }
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (data.resume.isNotEmpty()) item { HomeRow(tr("Weiterschauen"), data.resume, ::play) }
            if (data.nextUp.isNotEmpty()) item { HomeRow(tr("Nächste Folge"), data.nextUp, ::play) }
        }
    }
}

@Composable
private fun HomeRow(title: String, items: List<ServerHomeItem>, onPlay: (ServerHomeItem) -> Unit) {
    Column {
        Text(title, color = Az.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { it.id }) { item ->
                Column(Modifier.width(150.dp)) {
                    PosterCard(item.title, item.posterUrl, null) { onPlay(item) }
                    if (item.progress > 0f) {
                        Box(
                            Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp)
                                .background(Az.Text.copy(alpha = 0.25f))
                        ) {
                            Box(Modifier.fillMaxWidth(item.progress).height(4.dp).background(Az.Accent))
                        }
                    }
                    item.episodeLabel?.let {
                        Text(it, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
