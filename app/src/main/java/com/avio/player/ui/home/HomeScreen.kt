package com.avio.player.ui.home

import com.avio.player.ui.accentGlass
import com.avio.player.ui.tr
import com.avio.player.data.displayLogo
import com.avio.player.ui.flyIn3d
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.DurationStore
import com.avio.player.data.FavoriteItem
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.NowNext
import com.avio.player.data.PlaybackHistoryRepository
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.RecentChannels
import com.avio.player.data.ThemeSetting
import com.avio.player.data.VodItem
import com.avio.player.data.VodKind
import com.avio.player.data.VodMeta
import com.avio.player.ui.Az
import com.avio.player.ui.AzIcons
import com.avio.player.ui.DevicePerf
import com.avio.player.ui.NetImage
import com.avio.player.ui.glassBackdrop
import com.avio.player.ui.glass
import com.avio.player.ui.neonGlow
import com.avio.player.ui.neonFocus
import com.avio.player.ui.neonFrame
import com.avio.player.ui.glassPlaceholder
import com.avio.player.ui.stopAtBottom
import com.avio.player.ui.live.LivePlayerScreen
import com.avio.player.ui.player.PlayerEntry
import com.avio.player.ui.player.VodPlayerScreen
import kotlinx.coroutines.async
import com.avio.player.ui.isTvDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val ROW_LENGTH = 20
private const val HERO_COUNT = 6
/** At most this many tiles per row on Home. */
private const val ROW_MAX = 6
/** Poster decode target for shelf tiles (2:3 at ~112 dp on 2x). */
private const val POSTER_DECODE_W = 224
private const val POSTER_DECODE_H = 336
private const val HERO_DECODE_W = 960
private const val HERO_DECODE_H = 540

/**
 * Everything the start page shows, kept by the app while other pages or the
 * player are open, so returning to Home is instant.
 */
class HomeState {
    var playlist by mutableStateOf<PlaylistConfig?>(null)
    var playlistsLoaded by mutableStateOf(false)
    internal var heroes by mutableStateOf<List<HeroItem>>(emptyList())
    internal var continueShelf by mutableStateOf<List<ShelfEntry>>(emptyList())
    internal var favoriteShelf by mutableStateOf<List<ShelfEntry>>(emptyList())
    var newMovies by mutableStateOf<List<VodItem>?>(null)
    var newSeries by mutableStateOf<List<VodItem>?>(null)
    /** Sport events from the guide (null = still loading). */
    var sports by mutableStateOf<List<com.avio.player.data.SportEvent>?>(null)
    var showSports by mutableStateOf(false)
    var liveNow by mutableStateOf<List<LiveChannel>>(emptyList())
    internal var posters: HashMap<String, String>? = null
    internal var loadedFor: String? = null
    val listState = androidx.compose.foundation.lazy.LazyListState()
}

internal class HeroItem(val item: VodItem, val meta: VodMeta? = null, val streamUrl: String? = null)

/** A history or favorite entry with the poster found in the catalog. */
internal class ShelfEntry(
    val title: String,
    val subtitle: String?,
    val url: String,
    val playlistId: String,
    val favoriteKey: String,
    val posterUrl: String?,
    val positionMs: Long,
    val durationMs: Long
)

/**
 * Start page: a large rotating feature of new movies, then rows for
 * continue watching, live channels, sport, favorites and new titles.
 */
@Composable
fun HomeScreen(
    repository: PlaylistRepository,
    onAddPlaylist: () -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (VodItem) -> Unit,
    onShowAllMovies: () -> Unit = {},
    onShowAllSeries: () -> Unit = {},
    openFullscreen: ((@Composable () -> Unit)?) -> Unit,
    /** A recently watched channel: played in the Live TV tab (playlist id, channel). */
    onOpenLive: ((String, LiveChannel) -> Unit)? = null,
    state: HomeState = remember { HomeState() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lowEnd = remember { DevicePerf.constrained(context) }
    var playlist by state::playlist
    var playlistsLoaded by state::playlistsLoaded
    var heroes by state::heroes
    var continueShelf by state::continueShelf
    var favoriteShelf by state::favoriteShelf
    var newMovies by state::newMovies
    var newSeries by state::newSeries
    var sports by state::sports
    var pickedEvent by remember { mutableStateOf<com.avio.player.data.SportEvent?>(null) }
    var liveNow by state::liveNow

    LaunchedEffect(Unit) {
        if (!playlistsLoaded) {
            playlist = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { repository.all().firstOrNull() }.getOrNull()
            }
        }
        playlistsLoaded = true
    }
    val source = playlist
    // First paint: newest rows only. Personal shelves + hero details follow after a frame.
    LaunchedEffect(source?.id) {
        if (source == null) return@LaunchedEffect
        val movies = com.avio.player.data.Catalogs.vod(context, source, VodKind.MOVIES)
        val series = com.avio.player.data.Catalogs.vod(context, source, VodKind.SERIES)
        val firstVisit = state.loadedFor != source.id
        if (firstVisit) {
            val newest = kotlinx.coroutines.coroutineScope {
                val m = async(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { movies.newest(ROW_LENGTH) }.getOrDefault(emptyList())
                }
                val s = async(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { series.newest(ROW_LENGTH) }.getOrDefault(emptyList())
                }
                m.await() to s.await()
            }
            newMovies = newest.first
            newSeries = newest.second
            heroes = newest.first.take(HERO_COUNT).map { HeroItem(it) }
            state.loadedFor = source.id
        }
        // Let the first frames draw before history / favorites / full poster index.
        kotlinx.coroutines.yield()
        val history = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { PlaybackHistoryRepository(context.applicationContext).all() }.getOrDefault(emptyList())
        }
        val favorites = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { FavoritesRepository(context.applicationContext).all() }.getOrDefault(emptyList())
        }
        val neededTitles = LinkedHashSet<String>().apply {
            history.forEach { add(normalize(it.title)) }
            favorites.forEach { add(normalize(it.title)) }
        }
        val posters = state.posters ?: HashMap<String, String>().also { map ->
            // Prefer newest covers; only scan full catalogs when personal rows need titles.
            (newMovies.orEmpty() + newSeries.orEmpty()).forEach { item ->
                item.posterUrl?.let { map.putIfAbsent(normalize(item.name), it) }
            }
            if (neededTitles.any { it !in map }) {
                runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        (movies.items(null) + series.items(null)).forEach { item ->
                            item.posterUrl?.let { map.putIfAbsent(normalize(item.name), it) }
                        }
                    }
                }
            }
            state.posters = map
        }
        continueShelf = history.filter { it.positionMs > 0L }.take(ROW_LENGTH).map { entry ->
            val playlistId = entry.playlistId ?: source.id
            ShelfEntry(
                entry.title, entry.subtitle, entry.url, playlistId,
                FavoritesRepository.key(playlistId, entry.url),
                posters[normalize(entry.title)], entry.positionMs, DurationStore.get(context, entry.url)
            )
        }
        favoriteShelf = favorites.filter { it.subtitle != "Live TV" }.take(ROW_LENGTH).map { fav: FavoriteItem ->
            ShelfEntry(
                fav.title, fav.subtitle, fav.streamUrl, fav.playlistId, fav.key,
                posters[normalize(fav.title)], 0L, DurationStore.get(context, fav.streamUrl)
            )
        }
        // Android TV / Google TV home screen: "Weiterschauen" and the starred live channels.
        if (com.avio.player.data.TvHome.supported(context)) {
            val shelf = continueShelf
            scope.launch {
                com.avio.player.data.TvHome.syncContinue(context, shelf.map {
                    com.avio.player.data.TvHome.Entry(com.avio.player.data.TvHome.code(it.url), it.title, it.subtitle, it.posterUrl, it.positionMs, it.durationMs)
                })
                val liveFavs = favorites.filter { it.subtitle == "Live TV" }
                val channels = if (liveFavs.isEmpty()) emptyList() else
                    runCatching { com.avio.player.data.Catalogs.live(context, source).channels(null) }.getOrDefault(emptyList())
                com.avio.player.data.TvHome.syncFavorites(context, liveFavs.map { fav ->
                    val channel = channels.firstOrNull { FavoritesRepository.key(fav.playlistId, it.key) == fav.key }
                    com.avio.player.data.TvHome.Entry(com.avio.player.data.TvHome.code(fav.key), fav.title, null, channel?.displayLogo, 0L, 0L)
                })
            }
        }
        if (!firstVisit) return@LaunchedEffect
        // Hero details: first slide immediately; remaining slides stagger in (slower on low-end).
        val picks = newMovies.orEmpty().take(HERO_COUNT)
        picks.forEachIndexed { i, item ->
            if (i > 0) delay(if (lowEnd) 900 else 120)
            runCatching { movies.movieDetails(item) }.onSuccess { (meta, url) ->
                heroes = heroes.toMutableList().also { list -> if (i < list.size) list[i] = HeroItem(item, meta, url) }
            }
            kotlinx.coroutines.yield()
        }
    }
    LaunchedEffect(source?.id) {
        if (source == null) return@LaunchedEffect
        kotlinx.coroutines.delay(if (lowEnd) 400 else 80)
        val recent = RecentChannels.limit(RecentChannels.all(context, source.id))
        if (recent.isEmpty()) return@LaunchedEffect
        if (liveNow.map { it.key } == recent.map { it.key }) return@LaunchedEffect
        val all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.avio.player.data.Catalogs.live(context, source).channels(null) }.getOrDefault(emptyList())
        }.associateBy { it.key }
        liveNow = recent.mapNotNull { all[it.key] }
    }
    // Sport guide is expensive (many EPG calls) — defer past first paint, refresh slowly.
    LaunchedEffect(source?.id) {
        if (source == null) return@LaunchedEffect
        kotlinx.coroutines.delay(if (lowEnd) 2_500 else 800)
        val catalog = com.avio.player.data.Catalogs.live(context, source)
        while (true) {
            sports = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.avio.player.data.SportsGuide.events(catalog, source.id)
                }
            }.getOrDefault(sports.orEmpty())
            kotlinx.coroutines.delay(10 * 60_000L)
        }
    }

    if (!playlistsLoaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { com.avio.player.ui.ExpressiveLoading(color = Az.Cyan) }
        return
    }
    if (source == null) {
        Column(
            Modifier.fillMaxSize().padding(40.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            com.avio.player.ui.AvioLogo(size = 64.sp)
            Spacer(Modifier.height(18.dp))
            Text(tr("ONE PLAYER. ALL ENTERTAINMENT."), color = Az.Cyan, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(tr("Live TV, Filme und Serien – mit deiner eigenen Playlist."), color = Az.Text.copy(alpha = 0.85f), fontSize = 16.sp)
            Spacer(Modifier.height(22.dp))
            HomeButton("Playlist hinzufügen", onClick = onAddPlaylist)
        }
        return
    }

    val liveCatalog = remember(source.id) { com.avio.player.data.Catalogs.live(context, source) }

    fun playShelf(entry: ShelfEntry) {
        openFullscreen {
            VodPlayerScreen(
                queue = listOf(PlayerEntry(entry.title, entry.subtitle, entry.url, entry.favoriteKey, meta = entry.subtitle)),
                startIndex = 0,
                playlistId = entry.playlistId,
                onClose = { openFullscreen(null) }
            )
        }
    }

    fun playLive(channel: LiveChannel, list: List<LiveChannel>) {
        scope.launch {
            val all = list.ifEmpty { runCatching { liveCatalog.channels(null) }.getOrDefault(emptyList()) }
            val index = all.indexOfFirst { it.key == channel.key }.coerceAtLeast(0)
            val groups = runCatching { liveCatalog.groups() }.getOrDefault(emptyList())
            openFullscreen {
                LivePlayerScreen(
                    catalog = liveCatalog,
                    groups = groups,
                    initialChannels = all,
                    initialIndex = index,
                    initialGroupId = null,
                    backCloses = true,
                    onClose = { openFullscreen(null) }
                )
            }
        }
    }

    // Opened from the TV home screen (Play Next row or the AVIO favourites row).
    val tvLink = com.avio.player.data.TvHome.pending
    LaunchedEffect(tvLink, continueShelf, source?.id) {
        val link = tvLink ?: return@LaunchedEffect
        val code = link.lastPathSegment ?: run { com.avio.player.data.TvHome.pending = null; return@LaunchedEffect }
        when (link.host) {
            "continue" -> {
                val entry = continueShelf.firstOrNull { com.avio.player.data.TvHome.code(it.url) == code } ?: return@LaunchedEffect
                com.avio.player.data.TvHome.pending = null
                playShelf(entry)
            }
            "live" -> {
                val src = source ?: return@LaunchedEffect
                com.avio.player.data.TvHome.pending = null
                val fav = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { FavoritesRepository(context.applicationContext).all() }.getOrDefault(emptyList())
                }.firstOrNull { com.avio.player.data.TvHome.code(it.key) == code } ?: return@LaunchedEffect
                val favPlaylist = repository.all().firstOrNull { it.id == fav.playlistId } ?: src
                val channel = runCatching { com.avio.player.data.Catalogs.live(context, favPlaylist).channels(null) }.getOrDefault(emptyList())
                    .firstOrNull { FavoritesRepository.key(fav.playlistId, it.key) == fav.key } ?: return@LaunchedEffect
                onOpenLive?.invoke(favPlaylist.id, channel) ?: playLive(channel, emptyList())
            }
            else -> com.avio.player.data.TvHome.pending = null
        }
    }

    fun pickEvent(event: com.avio.player.data.SportEvent) {
        // Channels open only shortly before the start, not hours ahead.
        if (!event.canWatch()) {
            // Not open yet: OK sets (or removes) a reminder 5 minutes before the start.
            val at = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.opensAt))
            val channel = event.channels.firstOrNull()
            val playlistId = playlist?.id
            val text = if (channel != null && playlistId != null) {
                val set = com.avio.player.data.Reminders.toggle(
                    com.avio.player.data.Reminder(playlistId, channel.key, channel.name, event.title, event.startMs, leadMs = 5 * 60_000L)
                )
                if (set) tr("Erinnerung gesetzt: 5 Minuten vor Beginn") + " (" + at + ")." else tr("Erinnerung entfernt.")
            } else tr("Die Sender sind 5 Minuten vor Beginn verfügbar") + " (" + at + ")."
            android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (event.channels.size == 1) playLive(event.channels.first(), event.channels) else pickedEvent = event
    }

    // Overview of all sport events ("Weitere" in the sport row).
    if (state.showSports) {
        SportsOverviewScreen(sports, onBack = { state.showSports = false }, onPick = ::pickEvent)
        pickedEvent?.let { event ->
            SportChannelPicker(event, onDismiss = { pickedEvent = null }) { channel, list ->
                pickedEvent = null
                playLive(channel, list)
            }
        }
        return
    }

    // When a row gets focus the page scrolls so that row's heading sits at the
    // top (the feature area scrolls away completely instead of being cut);
    // focusing the feature area scrolls back to the very top.
    fun pivot(target: Int) = Modifier.onFocusChanged {
        if (it.hasFocus) scope.launch { state.listState.animateScrollToItem(target) }
    }
    LazyColumn(Modifier.fillMaxSize().stopAtBottom(), state = state.listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        var slot = 0
        if (heroes.isNotEmpty()) {
            item {
                Box(pivot(0)) { Hero(
                    heroes,
                    onPlay = { hero ->
                        val url = hero.streamUrl ?: return@Hero
                        val info = listOfNotNull(hero.meta?.year, hero.meta?.genre).joinToString(" · ").ifBlank { null }
                        openFullscreen {
                            VodPlayerScreen(
                                queue = listOf(
                                    PlayerEntry(
                                        hero.item.name, info, url,
                                        FavoritesRepository.key(source.id, "movie:" + hero.item.key), meta = info,
                                        year = hero.meta?.year, logoTmdbId = hero.meta?.tmdbId, plot = hero.meta?.plot
                                    )
                                ),
                                startIndex = 0,
                                playlistId = source.id,
                                onClose = { openFullscreen(null) }
                            )
                        }
                    },
                    onDetails = { onOpenMovie(it.item) },
                    onTrailer = { hero ->
                        openFullscreen {
                            com.avio.player.ui.player.TrailerPlayerScreen(hero.item.name, hero.meta?.trailer, hero.meta?.tmdbId, hero.meta?.year) { openFullscreen(null) }
                        }
                    }
                ) }
            }
            slot++
        }
        if (continueShelf.isNotEmpty()) {
            val header = slot
            item { SectionHeader("Weiterschauen", continueShelf.size) }
            item {
                Box(pivot(header)) {
                    Shelf(continueShelf.take(ROW_MAX)) { entry ->
                        val remaining = if (entry.durationMs > 0) entry.durationMs - entry.positionMs else -1L
                        PosterTile(
                            title = entry.title,
                            caption = if (remaining > 0) formatRemaining(remaining) else tr("Weiter bei") + " " + formatClock(entry.positionMs),
                            posterUrl = entry.posterUrl,
                            progress = if (entry.durationMs > 0) entry.positionMs.toFloat() / entry.durationMs else null,
                            onClick = { playShelf(entry) }
                        )
                    }
                }
            }
            slot += 2
        }
        if (liveNow.isNotEmpty()) {
            val header = slot
            item { SectionHeader("Zuletzt geschaute Sender", liveNow.size) }
            item {
                Box(pivot(header)) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(liveNow.take(ROW_MAX), key = { it.key }) { channel ->
                            LiveTile(liveCatalog, channel) { onOpenLive?.invoke(source.id, channel) ?: playLive(channel, emptyList()) }
                        }
                    }
                }
            }
            slot += 2
        }
        val sportList = sports.orEmpty()
        if (sportList.isNotEmpty()) {
            val header = slot
            item { SectionHeader("Sport", sportList.size) }
            item {
                Box(pivot(header)) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(homeSportsPicks(sportList, ROW_MAX), key = { it.id }) { event ->
                            SportEventCard(event) { pickEvent(event) }
                        }
                        if (sportList.size > ROW_MAX) item(key = "more") { SportsMoreTile { state.showSports = true } }
                    }
                }
            }
            slot += 2
        }
        if (favoriteShelf.isNotEmpty()) {
            val header = slot
            item { SectionHeader("Favoriten: Filme & Serien", favoriteShelf.size) }
            item {
                Box(pivot(header)) {
                    Shelf(favoriteShelf.take(ROW_MAX)) { entry ->
                        PosterTile(entry.title, entry.subtitle, entry.posterUrl, null) { playShelf(entry) }
                    }
                }
            }
            slot += 2
        }
        val moviesSlot = slot
        item { Box(pivot(moviesSlot)) { NewRow("Neue Filme", newMovies, onOpenMovie, onShowAllMovies) } }
        val seriesSlot = slot + 1
        item { Box(pivot(seriesSlot)) { NewRow("Neue Serien", newSeries, onOpenSeries, onShowAllSeries) } }
    }

    pickedEvent?.let { event ->
        SportChannelPicker(event, onDismiss = { pickedEvent = null }) { channel, list ->
            pickedEvent = null
            playLive(channel, list)
        }
    }
}

/**
 * Feature area: picture on the right fading into the background, text on the left.
 * [backdrop] replaces the network image (previews only).
 */
@Composable
private fun Hero(
    items: List<HeroItem>,
    onPlay: (HeroItem) -> Unit,
    onDetails: (HeroItem) -> Unit,
    onTrailer: (HeroItem) -> Unit,
    backdrop: (@Composable (HeroItem) -> Unit)? = null,
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var focusedInside by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    LaunchedEffect(items.size, focusedInside, page) {
        if (focusedInside || items.size < 2) return@LaunchedEffect
        delay(if (light) 14_000 else 9_000)
        page = (page + 1) % items.size
    }
    val current = items[page.coerceIn(0, items.size - 1)]
    // Scrim follows the theme: dark UI gets a dark wash into the picture,
    // light UI keeps the pale wash. Ink and chips switch with it.
    val dark = ThemeSetting.isDark
    val heroInk = if (dark) Az.Text else Color(0xFF0B1220)
    val heroMuted = if (dark) Az.Muted else Color(0xFF1F2A3A)
    // Phone in portrait: picture over the full width, text with a smaller margin.
    val phone = remember(context) { com.avio.player.ui.isPhone(context) }
    val heroFrac = if (phone) 1f else 0.68f
    Box(
        Modifier.fillMaxWidth().height(if (phone) 270.dp else 330.dp)
            .onFocusChanged { focusedInside = it.hasFocus }
    ) {
        Box(Modifier.matchParentSize().glassBackdrop(current.item.name)) {
        // Low-end and TV: swap image without Offscreen + DstIn (GPU fill-rate killers on old TVs).
        if (backdrop != null) {
            Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(heroFrac).fillMaxHeight()) { backdrop(current) }
        } else if (light || isTvDevice(context)) {
            NetImage(
                current.meta?.backdropUrl ?: current.item.posterUrl,
                Modifier.align(Alignment.TopEnd).fillMaxWidth(heroFrac).fillMaxHeight(),
                contentScale = ContentScale.Crop,
                decodeWidth = HERO_DECODE_W,
                decodeHeight = HERO_DECODE_H
            )
        } else {
            Crossfade(current, animationSpec = tween(900), label = "hero", modifier = Modifier.align(Alignment.TopEnd)) { hero ->
                NetImage(
                    hero.meta?.backdropUrl ?: hero.item.posterUrl,
                    Modifier.fillMaxWidth(heroFrac).fillMaxHeight()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.horizontalGradient(0f to Color.Transparent, 0.45f to Color.Black),
                                blendMode = BlendMode.DstIn
                            )
                            drawRect(
                                Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn
                            )
                        },
                    contentScale = ContentScale.Crop,
                    decodeWidth = HERO_DECODE_W,
                    decodeHeight = HERO_DECODE_H
                )
            }
        }
        // Theme-coloured wash: solid behind the title, fading into the backdrop.
        val wash = if (dark) Az.Bg else Color(0xFFF4F7FB)
        Box(
            Modifier.fillMaxSize().background(
                if (dark) Brush.horizontalGradient(
                    0f to wash.copy(alpha = 0.98f),
                    0.36f to wash.copy(alpha = 0.94f),
                    0.58f to wash.copy(alpha = 0.62f),
                    0.78f to wash.copy(alpha = 0.16f),
                    1f to Color.Transparent
                ) else Brush.horizontalGradient(
                    0f to Color(0xF2F4F7FB),
                    0.42f to Color(0xCCF4F7FB),
                    0.72f to Color(0x55F4F7FB),
                    1f to Color.Transparent
                )
            )
        )
        }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = if (phone) 16.dp else 40.dp, top = 30.dp, end = if (phone) 16.dp else 0.dp).widthIn(max = 560.dp)
        ) {
            Text(
                tr("FILM  ·  NEU"), color = heroMuted.copy(alpha = 0.85f), fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                current.item.name, color = heroInk, fontSize = 32.sp, fontWeight = FontWeight.Bold,
                lineHeight = 36.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (current.meta?.rating ?: current.item.rating)?.takeIf { it.isNotBlank() && it != "0" }?.let { Chip("★ $it", accent = true) }
                current.meta?.genre?.takeIf { it.isNotBlank() }?.let { Chip(it.split(',').first().trim()) }
                current.meta?.year?.takeIf { it.isNotBlank() }?.let { Chip(it) }
                current.meta?.duration?.takeIf { it.isNotBlank() }?.let { Chip(it) }
            }
            current.meta?.plot?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = heroMuted.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 20.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (current.streamUrl != null) PillButton("Abspielen", AzIcons.Play, primary = true) { onPlay(current) }
                PillButton("Trailer", AzIcons.Movie, primary = false) { onTrailer(current) }
                PillButton("Details", AzIcons.Info, primary = current.streamUrl == null) { onDetails(current) }
            }
        }
        if (items.size > 1) {
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 40.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.indices.forEach { i ->
                    Box(
                        Modifier.height(6.dp).width(if (i == page) 22.dp else 6.dp).clip(CircleShape)
                            .background(Color.White.copy(alpha = if (i == page) 0.9f else 0.35f))
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, accent: Boolean = false) {
    val dark = ThemeSetting.isDark
    val shape = RoundedCornerShape(com.avio.player.ui.AzRadii.sm)
    val color = when {
        accent && dark -> Color(0xFFFFD36A)
        accent -> Color(0xFF8A5A00)
        dark -> Az.Text
        else -> Color(0xFF1F2A3A)
    }
    Text(
        text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(if (dark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.82f), shape)
            .then(if (dark) Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), shape) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun PillButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    val scale by animateFloatAsState(if (focused && !light) 1.06f else 1f, label = "pill")
    val shape = RoundedCornerShape(com.avio.player.ui.AzRadii.sm)
    val dark = ThemeSetting.isDark
    val tint = if (primary) Color.White else if (dark) Az.Text else Color(0xFF0B1220)
    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (light) Modifier else Modifier.shadow(if (focused) 12.dp else 0.dp, shape))
            .then(
                when {
                    focused -> Modifier.neonFocus(true, light = light)
                    primary -> Modifier.accentGlass(shape)
                    dark -> Modifier
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
                    else -> Modifier
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.88f))
                        .border(1.dp, Color(0xFF0B1220).copy(alpha = 0.18f), shape)
                }
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(tr(label), color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SectionHeader(title: String, count: Int? = null) {
    Row(
        Modifier.padding(start = 40.dp, end = 32.dp, top = 22.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(tr(title), color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        if (count != null && count > 0) {
            Spacer(Modifier.width(10.dp))
            Text(
                "$count", color = Az.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.glass(RoundedCornerShape(com.avio.player.ui.AzRadii.sm)).padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun Shelf(entries: List<ShelfEntry>, tile: @Composable (ShelfEntry) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(entries, key = { _, it -> it.url }) { index, entry -> Box(Modifier.flyIn3d(index)) { tile(entry) } }
    }
}

/** Card that grows a little and gets a white rim while focused. */
@Composable
internal fun FocusTile(width: Dp, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Weak boxes and TVs: no scale (graphicsLayer updates on the first key crashed TV GPUs).
    val light = remember(context) { DevicePerf.lightEffects(context) || isTvDevice(context) }
    val tv = light
    val scale by animateFloatAsState(if (focused && !light) 1.06f else 1f, label = "tile")
    Column(
        Modifier
            .width(width)
            .then(if (tv) Modifier else Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) { content(focused) }
}

@Composable
private fun PosterTile(title: String, caption: String?, posterUrl: String?, progress: Float?, onClick: () -> Unit) {
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    FocusTile(112.dp, onClick) { focused ->
        // Expressive: the focused poster's corners spring rounder (no scaling, TV-safe).
        val shape = RoundedCornerShape(com.avio.player.ui.expressiveCorner(focused, com.avio.player.ui.AzRadii.poster, 30.dp))
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .neonGlow(shape, focused, light = light)
                .clip(shape)
                .background(Az.Surface)
                .neonFrame(focused, shape)
        ) {
            // Glass placeholder underneath: shows when there is no poster or it fails to load.
            com.avio.player.ui.GlassPlaceholder(Modifier.fillMaxSize(), title)
            if (!posterUrl.isNullOrBlank()) NetImage(
                posterUrl, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                decodeWidth = POSTER_DECODE_W, decodeHeight = POSTER_DECODE_H
            )
            progress?.let { p ->
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.25f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(p.coerceIn(0f, 1f)).height(4.dp).background(Az.Cyan))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Always one caption line, so rows never change height while scrolling.
        Text(caption ?: " ", color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LiveTile(catalog: LiveCatalog, channel: LiveChannel, onClick: () -> Unit) {
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    val info by produceState<NowNext?>(null, channel.key, light) {
        if (light) delay(600)
        value = runCatching { catalog.nowNext(channel) }.getOrNull()
    }
    // Same size as the movie/series posters: logo as the "poster", programme below.
    FocusTile(112.dp, onClick) { focused ->
        val shape = Az.cardShape
        val now = info?.now
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .neonGlow(shape, focused, light = light)
                .clip(shape)
                .glassPlaceholder()
                .neonFrame(focused),
            contentAlignment = Alignment.Center
        ) {
            if (channel.displayLogo.isNullOrBlank()) {
                Text(initials(channel.name), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            } else {
                NetImage(
                    channel.displayLogo, Modifier.fillMaxWidth().padding(14.dp),
                    contentScale = ContentScale.Fit, decodeWidth = 200, decodeHeight = 200
                )
            }
            // LIVE badge and how far the current programme is.
            Row(
                Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(com.avio.player.ui.AzRadii.xs))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFE5484D)))
                Spacer(Modifier.width(4.dp))
                Text(tr("LIVE"), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            if (now != null) {
                val fraction = ((System.currentTimeMillis() - now.startMs).toFloat() /
                    (now.endMs - now.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.25f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(fraction).height(4.dp).background(Color(0xFFE5484D)))
            }
        }
        Spacer(Modifier.height(8.dp))
        // What is on now (EPG); without a guide the channel name.
        Text(now?.title ?: channel.name, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        val caption = if (now != null) {
            val f = SimpleDateFormat("HH:mm", Locale.getDefault())
            "${f.format(Date(now.startMs))} – ${f.format(Date(now.endMs))} · ${channel.name}"
        } else tr("Live")
        Text(caption, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewRow(title: String, items: List<VodItem>?, onOpen: (VodItem) -> Unit, onShowAll: () -> Unit) {
    if (items != null && items.isEmpty()) return
    SectionHeader(title)
    if (items == null) {
        Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Az.Cyan, strokeWidth = 2.dp)
        }
        return
    }
    LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(items.take(ROW_MAX), key = { _, it -> it.key }) { index, item ->
            Box(Modifier.flyIn3d(index)) { PosterTile(item.name, item.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" }, item.posterUrl, null) { onOpen(item) } }
        }
        if (items.size > ROW_MAX) item(key = "more") { MoreTile(onShowAll) }
    }
}

/** "Weitere" at the end of a row: opens the full section. */
@Composable
private fun MoreTile(onClick: () -> Unit) {
    FocusTile(112.dp, onClick) { focused ->
        val shape = Az.cardShape
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .then(
                    if (focused) Modifier.accentGlass(shape)
                    else Modifier.glass(shape, strong = true)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("›", color = if (focused) Color.White else Az.Text, fontSize = 34.sp, fontWeight = FontWeight.Light)
                Text(tr("Weitere"), color = if (focused) Color.White else Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun normalize(value: String): String =
    value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9äöüß]+"), " ").trim()

private fun initials(name: String): String =
    name.split(' ', '-', '_').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase(Locale.ROOT) }

private fun formatRemaining(ms: Long): String {
    val minutes = (ms / 60_000L).coerceAtLeast(1L)
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "Noch $h Std $m Min" else "Noch $m Min"
}

private fun formatClock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
}

/** "Weitere" at the end of the sport row, as tall as the event cards. */
@Composable
private fun SportsMoreTile(onClick: () -> Unit) {
    FocusTile(112.dp, onClick) { focused ->
        val shape = Az.cardShape
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .then(if (focused) Modifier.accentGlass(shape) else Modifier.glass(shape, strong = true)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("›", color = if (focused) Color.White else Az.Text, fontSize = 34.sp, fontWeight = FontWeight.Light)
                Text(tr("Weitere"), color = if (focused) Color.White else Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HomeButton(label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Text(tr(label),
        color = Color.White,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .accentGlass(RoundedCornerShape(com.avio.player.ui.AzRadii.sm))
            .border(if (focused) 2.dp else 0.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(com.avio.player.ui.AzRadii.sm))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp)
    )
}

@androidx.compose.ui.tooling.preview.Preview(name = "Hero dunkel", widthDp = 1100, heightDp = 360, showBackground = true, backgroundColor = 0xFF15191F)
@Composable
private fun HeroDarkPreview() {
    com.avio.player.ui.IptvTheme {
        Hero(
            items = listOf(
                HeroItem(
                    VodItem(
                        key = "preview",
                        name = "Pressure IDEI (2026)",
                        posterUrl = null,
                        groupId = null,
                        added = 0L,
                        rating = "7.64",
                        xtreamId = null,
                        extension = null,
                        streamUrl = "preview"
                    ),
                    VodMeta(
                        plot = "England, Juni 1944: Unter dem Oberbefehl von US General Dwight D. Eisenhower steht die größte See-Invasion der Menschheitsgeschichte kurz bevor.",
                        genre = "Thriller",
                        year = "2026",
                        duration = "01:41:00",
                        rating = "7.64"
                    ),
                    streamUrl = "preview"
                )
            ),
            onPlay = {},
            onDetails = {},
            onTrailer = {},
            backdrop = {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0f to Color(0xFF243044),
                            0.45f to Color(0xFF5C6B7A),
                            1f to Color(0xFFC4552A)
                        )
                    )
                )
            }
        )
    }
}

