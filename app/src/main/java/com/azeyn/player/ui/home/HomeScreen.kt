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
import com.azeyn.player.data.Fixture
import com.azeyn.player.data.LiveCatalog
import com.azeyn.player.data.LiveChannel
import com.azeyn.player.data.SportsRepository
import com.azeyn.player.data.RecentChannel
import com.azeyn.player.data.RecentChannels
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.live.LivePlayerScreen
import com.azeyn.player.ui.player.VodPlayerScreen
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.window.Dialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var playlistsLoaded by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf<List<PlaybackHistoryItem>>(emptyList()) }
    var newMovies by remember { mutableStateOf<List<VodItem>?>(null) }
    var newSeries by remember { mutableStateOf<List<VodItem>?>(null) }
    var fixtures by remember { mutableStateOf<List<Fixture>>(emptyList()) }
    var pickedFixture by remember { mutableStateOf<Fixture?>(null) }
    var recentChannels by remember { mutableStateOf<List<RecentChannel>>(emptyList()) }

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
    LaunchedEffect(Unit) { fixtures = runCatching { SportsRepository.today() }.getOrDefault(emptyList()) }
    LaunchedEffect(source?.id) {
        if (source != null) recentChannels = RecentChannels.limit(RecentChannels.all(context, source.id))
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

    val liveCatalog = remember(source.id) { LiveCatalog(context, source) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp)) {
        if (recentChannels.isNotEmpty()) {
            item { SectionTitle("Zuletzt gesehene Sender") }
            item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recentChannels, key = { it.key }) { recent ->
                        ChannelCard(recent) {
                            scope.launch {
                                val all = runCatching { liveCatalog.channels(null) }.getOrDefault(emptyList())
                                val index = all.indexOfFirst { it.key == recent.key }
                                if (index < 0) return@launch
                                val groups = runCatching { liveCatalog.groups() }.getOrDefault(emptyList())
                                openFullscreen {
                                    LivePlayerScreen(
                                        catalog = liveCatalog,
                                        groups = groups,
                                        initialChannels = all,
                                        initialIndex = index,
                                        initialGroupId = null,
                                        onClose = { openFullscreen(null) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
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
        if (fixtures.isNotEmpty()) {
            item { SectionTitle("Sport heute") }
            item {
                LazyRow(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(fixtures.take(30), key = { it.sport + it.id }) { fixture ->
                        FixtureCard(fixture) { pickedFixture = fixture }
                    }
                }
            }
        }
        item { PosterRow("Neu hinzugefügte Filme", newMovies, onOpenMovie) }
        item { PosterRow("Neu hinzugefügte Serien", newSeries, onOpenSeries) }
    }

    pickedFixture?.let { fixture ->
        ChannelPicker(
            catalog = liveCatalog,
            fixture = fixture,
            onDismiss = { pickedFixture = null },
            onPlay = { catalog, list, index ->
                pickedFixture = null
                openFullscreen {
                    LivePlayerScreen(
                        catalog = catalog,
                        groups = emptyList(),
                        initialChannels = list,
                        initialIndex = index,
                        initialGroupId = null,
                        onClose = { openFullscreen(null) }
                    )
                }
            }
        )
    }
}

@Composable
private fun ChannelCard(channel: RecentChannel, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Az.Elevated else Az.Surface)
            .border(if (focused) 3.dp else 0.dp, if (focused) Az.Cyan else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NetImage(channel.logoUrl, Modifier.size(64.dp))
        Text(channel.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FixtureCard(fixture: Fixture, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(250.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) Az.Elevated else Az.Surface)
            .border(if (focused) 3.dp else 0.dp, if (focused) Az.Cyan else Color.Transparent, RoundedCornerShape(14.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (fixture.isLive) {
                Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Az.Error, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            } else {
                Text(if (fixture.startMs > 0) SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(fixture.startMs)) else "--:--",
                    color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Text(fixture.sport, color = Az.Muted, fontSize = 11.sp)
        }
        Text(fixture.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(fixture.league, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Lists live channels that probably show the fixture; selecting one starts the live player. */
@Composable
private fun ChannelPicker(
    catalog: LiveCatalog,
    fixture: Fixture,
    onDismiss: () -> Unit,
    onPlay: (LiveCatalog, List<LiveChannel>, Int) -> Unit
) {
    var matches by remember(fixture.id) { mutableStateOf<List<LiveChannel>?>(null) }
    LaunchedEffect(fixture.id) {
        matches = runCatching { SportsRepository.matchChannels(fixture, catalog.channels(null)) }.getOrDefault(emptyList())
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(460.dp).background(Az.Bg, RoundedCornerShape(18.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(fixture.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(fixture.league, color = Az.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            val list = matches
            when {
                list == null -> CircularProgressIndicator(color = Az.Cyan)
                list.isEmpty() -> FocusRow(onClick = onDismiss) {
                    Text("Keine passenden Sender gefunden.", color = Az.Muted)
                }
                else -> LazyColumn(Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(list.size) { i ->
                        val channel = list[i]
                        FocusRow(onClick = { onPlay(catalog, list, i) }) {
                            NetImage(channel.logoUrl, Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(channel.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            Text("▶", color = Az.Cyan)
                        }
                    }
                }
            }
        }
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

