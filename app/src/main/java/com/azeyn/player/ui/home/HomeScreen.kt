package com.azeyn.player.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.FavoritesRepository
import com.azeyn.player.data.PlaybackHistoryItem
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.VodCatalog
import com.azeyn.player.data.VodItem
import com.azeyn.player.data.VodKind
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.player.VodPlayerScreen
import com.azeyn.player.ui.vod.PosterCard

private const val ROW_LENGTH = 20

/**
 * Start page: continue watching, then the movies and series most recently
 * added by the provider. Without a playlist it points to adding one.
 */
@Composable
fun HomeScreen(
    repository: PlaylistRepository,
    onAddPlaylist: () -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (VodItem) -> Unit,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var playlistsLoaded by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf<List<PlaybackHistoryItem>>(emptyList()) }
    var newMovies by remember { mutableStateOf<List<VodItem>?>(null) }
    var newSeries by remember { mutableStateOf<List<VodItem>?>(null) }

    LaunchedEffect(Unit) {
        playlist = runCatching { repository.all().firstOrNull() }.getOrNull()
        playlistsLoaded = true
        recent = runCatching {
            PlaybackHistoryRepository(context.applicationContext).all().filter { it.positionMs > 0L }.take(ROW_LENGTH)
        }.getOrDefault(emptyList())
    }
    val source = playlist
    LaunchedEffect(source?.id) {
        if (source == null) return@LaunchedEffect
        newMovies = runCatching { VodCatalog(context, source, VodKind.MOVIES).newest(ROW_LENGTH) }.getOrDefault(emptyList())
        newSeries = runCatching { VodCatalog(context, source, VodKind.SERIES).newest(ROW_LENGTH) }.getOrDefault(emptyList())
    }

    if (!playlistsLoaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Az.Cyan) }
        return
    }
    if (source == null) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Text("Willkommen bei AZEYN", color = Az.Cyan, fontSize = 13.sp, letterSpacing = 2.sp)
            Text("Alles an einem Ort.", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("Live TV, Filme und Serien – mit deiner eigenen Playlist.", color = Az.Muted)
            Spacer(Modifier.height(18.dp))
            HomeButton("Playlist hinzufügen", onClick = onAddPlaylist)
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp)) {
        if (recent.isNotEmpty()) {
            item { SectionTitle("Weiterschauen") }
            item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recent, key = { it.url }) { entry ->
                        ContinueCard(entry) {
                            val playlistId = entry.playlistId ?: source.id
                            openFullscreen {
                                VodPlayerScreen(
                                    title = entry.title,
                                    subtitle = entry.subtitle,
                                    streamUrl = entry.url,
                                    playlistId = playlistId,
                                    favoriteKey = FavoritesRepository.key(playlistId, entry.url),
                                    onClose = { openFullscreen(null) }
                                )
                            }
                        }
                    }
                }
            }
        }
        item { PosterRow("Neu hinzugefügte Filme", newMovies, onOpenMovie) }
        item { PosterRow("Neu hinzugefügte Serien", newSeries, onOpenSeries) }
    }
}

@Composable
private fun PosterRow(title: String, items: List<VodItem>?, onOpen: (VodItem) -> Unit) {
    if (items != null && items.isEmpty()) return
    SectionTitle(title)
    if (items == null) {
        Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Az.Cyan, strokeWidth = 2.dp)
        }
        return
    }
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items, key = { it.key }) { item ->
            Box(Modifier.width(130.dp)) {
                PosterCard(item.name, item.posterUrl, item.rating?.let { "★ $it" }) { onOpen(item) }
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: PlaybackHistoryItem, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Az.Elevated else Az.Surface)
            .border(if (focused) 3.dp else 0.dp, if (focused) Az.Cyan else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(entry.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        entry.subtitle?.let { Text(it, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text("${entry.positionMs / 60000L} Min. gesehen", color = Az.Muted, fontSize = 12.sp)
        Text("▶ Fortsetzen", color = Az.Cyan, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp)
    )
}

@Composable
private fun HomeButton(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(
        label,
        color = if (focused) Color.Black else Color.White,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Az.Cyan else Az.Violet)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp)
    )
}

