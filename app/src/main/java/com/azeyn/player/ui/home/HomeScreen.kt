package com.azeyn.player.ui.home

import com.azeyn.player.ui.tr
import com.azeyn.player.data.displayLogo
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
import com.azeyn.player.data.DurationStore
import com.azeyn.player.data.FavoriteItem
import com.azeyn.player.data.FavoritesRepository
import com.azeyn.player.data.LiveCatalog
import com.azeyn.player.data.LiveChannel
import com.azeyn.player.data.NowNext
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.RecentChannels
import com.azeyn.player.data.ThemeSetting
import com.azeyn.player.data.VodItem
import com.azeyn.player.data.VodKind
import com.azeyn.player.data.VodMeta
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.AzIcons
import com.azeyn.player.ui.DevicePerf
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.glass
import com.azeyn.player.ui.neonGlow
import com.azeyn.player.ui.neonFocus
import com.azeyn.player.ui.neonFrame
import com.azeyn.player.ui.stopAtBottom
import com.azeyn.player.ui.live.LivePlayerScreen
import com.azeyn.player.ui.player.PlayerEntry
import com.azeyn.player.ui.player.VodPlayerScreen
import kotlinx.coroutines.async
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
    var sports by mutableStateOf<List<com.azeyn.player.data.SportEvent>?>(null)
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
    var pickedEvent by remember { mutableStateOf<com.azeyn.player.data.SportEvent?>(null) }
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
        val movies = com.azeyn.player.data.Catalogs.vod(context, source, VodKind.MOVIES)
        val series = com.azeyn.player.data.Catalogs.vod(context, source, VodKind.SERIES)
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
            runCatching { com.azeyn.player.data.Catalogs.live(context, source).channels(null) }.getOrDefault(emptyList())
        }.associateBy { it.key }
        liveNow = recent.mapNotNull { all[it.key] }
    }
    // Sport guide is expensive (many EPG calls) — defer past first paint, refresh slowly.
    LaunchedEffect(source?.id) {
        if (source == null) return@LaunchedEffect
        kotlinx.coroutines.delay(if (lowEnd) 2_500 else 800)
        val catalog = com.azeyn.player.data.Catalogs.live(context, source)
        while (true) {
            sports = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.azeyn.player.data.SportsGuide.events(catalog, source.id)
                }
            }.getOrDefault(sports.orEmpty())
            kotlinx.coroutines.delay(10 * 60_000L)
        }
    }

    if (!playlistsLoaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Az.Cyan) }
        return
    }
    if (source == null) {
        Column(
            Modifier.fillMaxSize().padding(40.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            com.azeyn.player.ui.AvioLogo(size = 64.sp)
            Spacer(Modifier.height(18.dp))
            Text(tr("ONE PLAYER. ALL ENTERTAINMENT."), color = Az.Cyan, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(tr("Live TV, Filme und Serien – mit deiner eigenen Playlist."), color = Az.Text.copy(alpha = 0.85f), fontSize = 16.sp)
            Spacer(Modifier.height(22.dp))
            HomeButton("Playlist hinzufügen", onClick = onAddPlaylist)
        }
        return
    }

    val liveCatalog = remember(source.id) { com.azeyn.player.data.Catalogs.live(context, source) }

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
                    onClose = { openFullscreen(null) }
                )
            }
        }
    }

    fun pickEvent(event: com.azeyn.player.data.SportEvent) {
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
        item { TopBar(source) }
        slot++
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
                                        FavoritesRepository.key(source.id, "movie:" + hero.item.key), meta = info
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
                            com.azeyn.player.ui.player.TrailerPlayerScreen(hero.item.name, hero.meta?.trailer, hero.meta?.tmdbId, hero.meta?.year) { openFullscreen(null) }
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
                            caption = if (remaining > 0) formatRemaining(remaining) else "Weiter bei " + formatClock(entry.positionMs),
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
                            LiveTile(liveCatalog, channel) { playLive(channel, emptyList()) }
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

@Composable
private fun TopBar(source: PlaylistConfig) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(20_000)
        }
    }
    val context = LocalContext.current
    val weather by produceState<com.azeyn.player.data.WeatherNow?>(null) {
        while (true) {
            value = com.azeyn.player.data.WeatherRepository.current(context) ?: value
            delay(30L * 60_000L)
        }
    }
    // Top right: weather, date and time.
    Row(
        Modifier.fillMaxWidth().padding(start = 28.dp, end = 32.dp, top = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.weight(1f))
        weather?.let { w ->
            Text(w.symbol, fontSize = 18.sp)
            Spacer(Modifier.width(6.dp))
            Text("${kotlin.math.round(w.temperature).toInt()}°", color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(16.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
                color = Az.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold
            )
            Text(
                SimpleDateFormat("d. MMMM yyyy", Locale.GERMAN).format(Date(now)),
                color = Az.Muted, fontSize = 11.sp
            )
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
    Box(
        Modifier.fillMaxWidth().height(330.dp)
            .onFocusChanged { focusedInside = it.hasFocus }
    ) {
        // Low-end: swap image without Offscreen + DstIn (GPU fill-rate killers on old TVs).
        if (backdrop != null) {
            Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.68f).fillMaxHeight()) { backdrop(current) }
        } else if (light) {
            NetImage(
                current.meta?.backdropUrl ?: current.item.posterUrl,
                Modifier.align(Alignment.TopEnd).fillMaxWidth(0.68f).fillMaxHeight(),
                contentScale = ContentScale.Crop,
                decodeWidth = HERO_DECODE_W,
                decodeHeight = HERO_DECODE_H
            )
        } else {
            Crossfade(current, animationSpec = tween(900), label = "hero", modifier = Modifier.align(Alignment.TopEnd)) { hero ->
                NetImage(
                    hero.meta?.backdropUrl ?: hero.item.posterUrl,
                    Modifier.fillMaxWidth(0.68f).fillMaxHeight()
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
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 40.dp, top = 30.dp).widthIn(max = 560.dp)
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
    val shape = RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm)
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
    val shape = RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm)
    val dark = ThemeSetting.isDark
    val tint = if (primary) Color.White else if (dark) Az.Text else Color(0xFF0B1220)
    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (light) Modifier else Modifier.shadow(if (focused) 12.dp else 0.dp, shape))
            .then(
                when {
                    focused -> Modifier.neonFocus(true, light = light)
                    primary -> Modifier.clip(shape).background(Az.Violet)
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
                modifier = Modifier.glass(RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm)).padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun Shelf(entries: List<ShelfEntry>, tile: @Composable (ShelfEntry) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(entries, key = { it.url }) { tile(it) }
    }
}

/** Card that grows a little and gets a white rim while focused. */
@Composable
private fun FocusTile(width: Dp, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    val scale by animateFloatAsState(if (focused && !light) 1.06f else 1f, label = "tile")
    Column(
        Modifier
            .width(width)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) { content(focused) }
}

@Composable
private fun PosterTile(title: String, caption: String?, posterUrl: String?, progress: Float?, onClick: () -> Unit) {
    val context = LocalContext.current
    val light = remember(context) { DevicePerf.lightEffects(context) }
    FocusTile(112.dp, onClick) { focused ->
        val shape = androidx.compose.ui.graphics.RectangleShape
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .neonGlow(shape, focused, light = light)
                .clip(shape)
                .background(Az.Surface)
                .neonFrame(focused)
        ) {
            if (posterUrl != null) {
                NetImage(
                    posterUrl, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    decodeWidth = POSTER_DECODE_W, decodeHeight = POSTER_DECODE_H
                )
            } else {
                Box(
                    Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A4A80), Color(0xFF0E1A30)))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(title, color = Az.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(12.dp))
                }
            }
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
    FocusTile(230.dp, onClick) { focused ->
        val shape = RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm)
        Column(
            Modifier.fillMaxWidth()
                .then(if (light) Modifier else Modifier.shadow(if (focused) 14.dp else 0.dp, shape))
                .then(
                    if (focused) Modifier.clip(shape).background(Az.FocusFill).border(2.dp, Az.Accent, shape)
                    else Modifier.glass(shape)
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm))
                        .background(Brush.linearGradient(listOf(Color(0xFF3A63B8), Color(0xFF1A2C66)))),
                    contentAlignment = Alignment.Center
                ) {
                    if (channel.displayLogo.isNullOrBlank()) {
                        Text(initials(channel.name), color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    } else {
                        NetImage(
                            channel.displayLogo, Modifier.fillMaxSize().padding(4.dp),
                            decodeWidth = 72, decodeHeight = 72
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(channel.name, color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(info?.now?.title ?: tr("Live"), color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            val now = info?.now
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFE5484D)))
                Spacer(Modifier.width(5.dp))
                Text(tr("LIVE"), color = Color(0xFFE5484D), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                val fraction = if (now != null) {
                    ((System.currentTimeMillis() - now.startMs).toFloat() / (now.endMs - now.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                } else 0f
                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(Az.Secondary)) {
                    Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(Color(0xFFE5484D)))
                }
                if (now != null) {
                    Spacer(Modifier.width(8.dp))
                    val f = SimpleDateFormat("HH:mm", Locale.getDefault())
                    Text("${f.format(Date(now.startMs))} – ${f.format(Date(now.endMs))}", color = Az.Muted, fontSize = 10.sp)
                }
            }
        }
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
        items(items.take(ROW_MAX), key = { it.key }) { item ->
            PosterTile(item.name, item.rating?.takeIf { it.isNotBlank() && it != "0" }?.let { "★ $it" }, item.posterUrl, null) { onOpen(item) }
        }
        if (items.size > ROW_MAX) item(key = "more") { MoreTile(onShowAll) }
    }
}

/** "Weitere" at the end of a row: opens the full section. */
@Composable
private fun MoreTile(onClick: () -> Unit) {
    FocusTile(112.dp, onClick) { focused ->
        val shape = androidx.compose.ui.graphics.RectangleShape
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .then(
                    if (focused) Modifier.clip(shape).background(Az.Accent)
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
        val shape = androidx.compose.ui.graphics.RectangleShape
        Box(
            Modifier.fillMaxWidth().height(138.dp)
                .then(if (focused) Modifier.clip(shape).background(Az.Accent) else Modifier.glass(shape, strong = true)),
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
            .clip(RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm))
            .background(if (focused) Az.Accent else Az.Violet)
            .border(if (focused) 2.dp else 0.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(com.azeyn.player.ui.AzRadii.sm))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp)
    )
}

@androidx.compose.ui.tooling.preview.Preview(name = "Hero dunkel", widthDp = 1100, heightDp = 360, showBackground = true, backgroundColor = 0xFF15191F)
@Composable
private fun HeroDarkPreview() {
    com.azeyn.player.ui.IptvTheme {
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

