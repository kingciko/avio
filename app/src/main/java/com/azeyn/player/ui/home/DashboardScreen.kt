package com.azeyn.player.ui.home

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.azeyn.player.data.DurationStore
import com.azeyn.player.data.FavoritesRepository
import com.azeyn.player.data.LiveChannel
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.RecentChannels
import com.azeyn.player.data.SportEvent
import com.azeyn.player.data.VodItem
import com.azeyn.player.data.VodKind
import com.azeyn.player.data.displayLogo
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.AzIcons
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.focusSoon
import com.azeyn.player.ui.liquidGlass
import com.azeyn.player.ui.liquidRim
import com.azeyn.player.ui.live.LivePlayerScreen
import com.azeyn.player.ui.player.PlayerEntry
import com.azeyn.player.ui.player.VodPlayerScreen
import com.azeyn.player.ui.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * Design preview: a calm start screen like a TV launcher. Full-screen picture
 * in the background (popular films from TMDB or own wallpapers), greeting,
 * date, weather and a large clock; a dock with big symbols at the bottom.
 * Above the dock, frosted glass panels preview the focused entry:
 * Live TV → last channels, Filme/Serien → continue + new, Sport → next games.
 */

/** What the glass panels need to blur: the current picture and where the screen starts. */
private class GlassSource(val model: Any?, val screen: DpSize, val origin: Offset)

private val LocalGlass = staticCompositionLocalOf { GlassSource(null, DpSize.Zero, Offset.Zero) }

/** Real blur needs Android 12; older boxes get a darker see-through glass. */
private val canBlur = Build.VERSION.SDK_INT >= 31

/**
 * Frosted glass: the background picture is drawn again inside the panel,
 * moved so it lines up with the screen, and blurred.
 */
@Composable
private fun Glass(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(18.dp), content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    val density = LocalDensity.current
    var pos by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .onGloballyPositioned { pos = it.positionInRoot() - glass.origin }
            .clip(shape)
    ) {
        if (canBlur && glass.model != null && glass.screen != DpSize.Zero) {
            Box(Modifier.matchParentSize().clipToBounds()) {
                AsyncImage(
                    model = glass.model, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .requiredSize(glass.screen)
                        .offset { IntOffset(-pos.x.toInt(), -pos.y.toInt()) }
                        .blur(26.dp)
                )
            }
        }
        // Liquid glass on top of the blurred picture.
        Box(
            Modifier.matchParentSize()
                .then(if (canBlur) Modifier else Modifier.background(Color(0xFF20262C).copy(alpha = 0.6f)))
                .liquidRim(shape, tint = 0.08f)
        )
        content()
    }
}

/** A coloured background: diagonal gradient plus a soft light patch. */
private class ColorScene(val colors: List<Color>, val glow: Color) {
    val brush: Brush get() = Brush.linearGradient(colors, start = Offset.Zero, end = Offset.Infinite)
}

/** Calm colour backgrounds for the start screen; one is picked now and then. */
private val COLOR_SCENES = listOf(
    ColorScene(listOf(Color(0xFF0B2E6B), Color(0xFF1B6CA8), Color(0xFF14A3A8)), Color(0xFF6FE3E0)),
    ColorScene(listOf(Color(0xFF2E1A5E), Color(0xFF8E3F7E), Color(0xFFE07A6A)), Color(0xFFFFB38A)),
    ColorScene(listOf(Color(0xFF0E3B3A), Color(0xFF1C6E58), Color(0xFF6FA84A)), Color(0xFFB6E36F)),
    ColorScene(listOf(Color(0xFF18123F), Color(0xFF452A86), Color(0xFFB0479E)), Color(0xFFE98BE0)),
    ColorScene(listOf(Color(0xFF131C2E), Color(0xFF26405E), Color(0xFF4A7AA0)), Color(0xFF9CC7EA))
)

/** Places the element so its vertical centre is at [y] from the top. */
private fun Modifier.layoutCenteredAt(y: Dp): Modifier = this.layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(p.width, p.height) {
        p.place(0, y.roundToPx() - p.height / 2)
    }
}

/** The current dashboard colours; the other pages show them darkened behind their glass. */
object GlassBackdrop {
    var brush by mutableStateOf<Brush?>(null)
}

private data class DockItem(val id: String, val label: String, val icon: ImageVector, val art: Int? = null)

/** App-style tile pictures for the dock (falls back to the line symbol). */
private fun dockArt(id: String): Int? = when {
    id == "Live TV" -> com.azeyn.player.R.drawable.dock_live
    id == "Filme" -> com.azeyn.player.R.drawable.dock_movies
    id == "Serien" -> com.azeyn.player.R.drawable.dock_series
    id == "Sport" -> com.azeyn.player.R.drawable.dock_sport
    id == "Einstellungen" -> com.azeyn.player.R.drawable.dock_settings
    id.contains("plex", ignoreCase = true) -> com.azeyn.player.R.drawable.dock_plex
    id.contains("aio", ignoreCase = true) -> com.azeyn.player.R.drawable.dock_aiostreams
    else -> null
}

/**
 * The start screen of the preview. [extraSections] are Jellyfin/Emby/Plex/
 * Downloads when connected; [onOpen] opens a section by its name.
 */
@Composable
fun DashboardScreen(
    repository: PlaylistRepository,
    state: HomeState,
    extraSections: List<String>,
    onOpen: (String) -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (VodItem) -> Unit,
    onAddPlaylist: () -> Unit,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (!state.playlistsLoaded) state.playlist = runCatching { repository.all().firstOrNull() }.getOrNull()
        state.playlistsLoaded = true
    }
    val source = state.playlist

    // ---------- background: a colour gradient; changes every 20 minutes, the clock moves with it
    val scenes = remember { COLOR_SCENES.shuffled() }
    var index by remember { mutableStateOf(0) }
    var clockAlign by remember { mutableStateOf(-1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20 * 60_000L)
            index = (index + 1) % scenes.size
            clockAlign = listOf(-1, 0, 1).random()
        }
    }
    val scene = scenes[index]
    LaunchedEffect(scene) { GlassBackdrop.brush = scene.brush }

    // ---------- dock
    val dock = remember(extraSections) {
        listOf(
            DockItem("Live TV", "Live TV", AzIcons.LiveTv),
            DockItem("Filme", "Filme", AzIcons.Movie),
            DockItem("Serien", "Serien", AzIcons.Series),
            DockItem("Sport", "Sport", AzIcons.Sport)
        ) + extraSections.map { DockItem(it, it, if (it == "Downloads") AzIcons.Download else AzIcons.Playlist) } +
            DockItem("Einstellungen", "Einstellungen", AzIcons.Settings)
    }.map { it.copy(art = dockArt(it.id)) }
    var active by remember { mutableStateOf(state.dockFocus) }
    val dockFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(dockFocus) }

    var pickedEvent by remember { mutableStateOf<SportEvent?>(null) }
    fun playLive(channel: LiveChannel, list: List<LiveChannel>) {
        val src = source ?: return
        scope.launch { openLiveChannel(context, src, channel, list, openFullscreen) }
    }
    fun pickEvent(event: SportEvent) {
        if (event.channels.size == 1) playLive(event.channels.first(), event.channels) else pickedEvent = event
    }
    fun playShelf(entry: ShelfEntry) {
        openFullscreen {
            VodPlayerScreen(
                queue = listOf(PlayerEntry(entry.title, entry.subtitle, entry.url, entry.favoriteKey, meta = entry.subtitle)),
                startIndex = 0, playlistId = entry.playlistId, onClose = { openFullscreen(null) }
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val screen = DpSize(maxWidth, maxHeight)
        var origin by remember { mutableStateOf(Offset.Zero) }
        val portrait = maxHeight > maxWidth
        val compact = maxHeight < 460.dp
        // Only the app pictures on the dock, no names; the dock is just a few pixels larger.
        val dockTile = when {
            portrait -> DpSize(44.dp, 44.dp)
            compact -> DpSize(48.dp, 48.dp)
            else -> DpSize(58.dp, 58.dp)
        }
        // Large clock in front of the colour background, fully visible.
        val clockSize = if (portrait) (maxWidth.value * 0.42f).coerceIn(110f, 230f).sp
            else (maxHeight.value * 0.40f).coerceIn(130f, 300f).sp
        val clockStretch = if (portrait) 1.25f else 1.2f
        val clockCenterY = maxHeight * (if (portrait) 0.36f else 0.43f)
        val side = if (portrait) 16.dp else 32.dp
        val align = if (portrait) 0 else clockAlign
        Crossfade(scene, animationSpec = tween(1600), label = "scene", modifier = Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }) { sc ->
            Box(Modifier.fillMaxSize().background(sc.brush).drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(sc.glow.copy(alpha = 0.35f), Color.Transparent),
                        center = Offset(size.width * 0.78f, size.height * 0.22f), radius = size.maxDimension * 0.55f),
                    radius = size.maxDimension * 0.55f, center = Offset(size.width * 0.78f, size.height * 0.22f)
                )
            })
        }
        val placement = when (align) {
            -1 -> Modifier.align(Alignment.TopStart).padding(start = side)
            1 -> Modifier.align(Alignment.TopEnd).padding(end = side)
            else -> Modifier.align(Alignment.TopCenter)
        }
        DepthClock(clockSize, Color.White.copy(alpha = 0.96f), placement.then(Modifier.layoutCenteredAt(clockCenterY)), clockStretch)
        // Soft shade at the top and bottom keeps date and dock readable.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.18f), 0.22f to Color.Transparent, 0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)
        )))
        CompositionLocalProvider(LocalGlass provides GlassSource(null, screen, origin)) {
            Box(Modifier.fillMaxSize().padding(start = side, end = side, top = 14.dp)) {
                TopLine(onOpen, portrait, align = align)
                if (source == null) {
                    Glass(Modifier.align(Alignment.Center).clickable(onClick = onAddPlaylist)) {
                        Text(tr("Playlist hinzufügen"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp))
                    }
                }
            }
            // The dock stays fixed at the bottom of the start screen.
            Box(Modifier.align(Alignment.BottomCenter).padding(start = side, end = side, bottom = 14.dp)) {
                Dock(dock, active, dockFocus, dockTile, labels = false, onFocus = { active = it; state.dockFocus = it }, onOpen = onOpen)
            }
        }
    }
    pickedEvent?.let { event ->
        SportChannelPicker(event, onDismiss = { pickedEvent = null }) { channel, list ->
            pickedEvent = null
            playLive(channel, list)
        }
    }
}

// ------------------------------------------------------------------ top: greeting, date, weather, buttons

/** "Guten Morgen", "Guten Tag" or "Guten Abend" by the time of day. */
private fun greeting(now: Long): String {
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..10 -> "Guten Morgen"
        in 11..17 -> "Guten Tag"
        else -> "Guten Abend"
    }
}

@Composable
private fun TopLine(onOpen: (String) -> Unit, portrait: Boolean, align: Int = -1, darkInk: Boolean = false) {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val weather by produceState<com.azeyn.player.data.WeatherNow?>(null) {
        while (true) {
            value = com.azeyn.player.data.WeatherRepository.current(context) ?: value
            delay(30 * 60_000L)
        }
    }
    val date = SimpleDateFormat("EEEE, d. MMMM", Locale.getDefault()).format(Date(now))
    val weatherText = weather?.let { w -> "  ·  " + w.temperature.toInt() + "° " + tr(weatherWord(w.code)) }.orEmpty().trimEnd()
    // Greeting with the name of the signed-in profile (left out for the unnamed first profile).
    val profile = com.azeyn.player.data.Profiles.current
    val name = profile.name.takeUnless { profile.id == com.azeyn.player.data.Profiles.DEFAULT_ID && it == "Profil 1" }
    val hello = tr(greeting(now)) + (name?.let { ", $it" } ?: "")
    // Dark ink on a bright sky, white on a dark one.
    val ink = if (darkInk) Color(0xFF23272D) else Color.White
    val textShadow = if (darkInk) null else androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 8f)
    @Composable
    fun Texts(alignment: Alignment.Horizontal, big: Boolean) {
        Column(horizontalAlignment = alignment) {
            Text(hello, color = ink.copy(alpha = 0.82f), fontSize = if (big) 18.sp else 16.sp, fontWeight = FontWeight.Medium,
                style = androidx.compose.ui.text.TextStyle(shadow = textShadow))
            Text(date + weatherText, color = ink.copy(alpha = 0.96f), fontSize = if (big) 23.sp else 19.sp, fontWeight = FontWeight.SemiBold,
                style = androidx.compose.ui.text.TextStyle(shadow = textShadow))
        }
    }
    @Composable
    fun Buttons() {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundGlassButton(AzIcons.Search, "Suche") { onOpen("Suche") }
            RoundGlassButton(AzIcons.Guide, "TV-Guide") { onOpen("EPG") }
            RoundGlassButton(AzIcons.Star, "Favoriten") { onOpen("Favoriten") }
        }
    }
    if (portrait) {
        // Upright: buttons on top, greeting, date and weather below, centred like the clock.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.align(Alignment.End)) { Buttons() }
            Spacer(Modifier.height(14.dp))
            Texts(Alignment.CenterHorizontally, big = false)
        }
        return
    }
    // The text follows the clock: left, centre or right (then beside the buttons).
    Box(Modifier.fillMaxWidth()) {
        when (align) {
            1 -> Row(Modifier.align(Alignment.TopEnd), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 4.dp)) { Texts(Alignment.End, big = true) }
                Spacer(Modifier.width(22.dp))
                Buttons()
            }
            0 -> {
                Box(Modifier.align(Alignment.TopCenter).padding(top = 4.dp)) { Texts(Alignment.CenterHorizontally, big = true) }
                Box(Modifier.align(Alignment.TopEnd)) { Buttons() }
            }
            else -> {
                Box(Modifier.align(Alignment.TopStart).padding(top = 4.dp)) { Texts(Alignment.Start, big = true) }
                Box(Modifier.align(Alignment.TopEnd)) { Buttons() }
            }
        }
    }
}

private fun Modifier.shadowText(): Modifier = this

private fun weatherWord(code: Int) = when (code) {
    0 -> "Klar"
    1, 2 -> "Leicht bewölkt"
    3 -> "Bewölkt"
    45, 48 -> "Nebel"
    in 51..67, in 80..82 -> "Regen"
    in 71..77, 85, 86 -> "Schnee"
    in 95..99 -> "Gewitter"
    else -> ""
}

@Composable
private fun RoundGlassButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.12f else 1f, tween(160), label = "btn")
    Glass(
        Modifier.size(46.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.border(2.dp, Az.Cyan, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        shape = CircleShape
    ) {
        Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = tr(label), tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

/**
 * Large clock without outline: solid light numerals
 * with a soft shadow falling downwards, stretched tall.
 */
@Composable
private fun DepthClock(size: androidx.compose.ui.unit.TextUnit, color: Color, modifier: Modifier = Modifier, stretch: Float = 1.25f) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1_000L * (60 - Calendar.getInstance().get(Calendar.SECOND)).coerceAtLeast(1)) }
    }
    val text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
    val px = with(LocalDensity.current) { size.toPx() }
    val tint by androidx.compose.animation.animateColorAsState(color, tween(1200), label = "clockColor")
    val style = androidx.compose.ui.text.TextStyle(
        fontFamily = com.azeyn.player.ui.Antonio, fontWeight = FontWeight.Light, fontSize = size, letterSpacing = 0.sp,
        color = tint,
        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, px / 26f), px / 14f)
    )
    Box(modifier.graphicsLayer { scaleY = stretch }) {
        Text(text, style = style)
    }
}

// ------------------------------------------------------------------ dock

@Composable
private fun Dock(items: List<DockItem>, active: String, first: FocusRequester, tile: DpSize, labels: Boolean, onFocus: (String) -> Unit, onOpen: (String) -> Unit) {
    // The dock hugs the pictures: only a few pixels around them.
    Glass(shape = RoundedCornerShape(tile.height * 0.235f + 6.dp)) {
        Row(
            Modifier.horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (tile.height > 50.dp) 12.dp else 9.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                DockTile(item, tile, labels, selected = item.id == active,
                    modifier = if (item.id == active) Modifier.focusRequester(first) else Modifier,
                    onFocus = { onFocus(item.id) }) { onOpen(item.id) }
            }
        }
    }
}

@Composable
private fun DockTile(item: DockItem, size: DpSize, label: Boolean, selected: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Only the app picture sits on the dock. Focus = slightly larger with a thin white ring.
    val scale by animateFloatAsState(if (focused) 1.1f else 1f, tween(180), label = "dock")
    val shape = RoundedCornerShape(size.height * 0.235f)
    Box(
        modifier
            .size(size)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null, onClick = onClick
            )
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentAlignment = Alignment.Center
    ) {
        if (item.art != null) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(item.art), contentDescription = tr(item.label),
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()
            )
        } else {
            // Sections without a picture (e.g. Jellyfin, Downloads): the symbol on a matching tile.
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.16f), shape), contentAlignment = Alignment.Center) {
                Icon(item.icon, contentDescription = tr(item.label), tint = Color.White, modifier = Modifier.size(size.height * 0.5f))
            }
        }
        if (focused) Box(Modifier.matchParentSize().border(2.dp, Color.White.copy(alpha = 0.95f), shape))
    }
}

// ------------------------------------------------------------------ previews above the dock

@Composable
private fun Preview(
    section: String,
    state: HomeState,
    portrait: Boolean,
    playLive: (LiveChannel, List<LiveChannel>) -> Unit,
    playShelf: (ShelfEntry) -> Unit,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (VodItem) -> Unit,
    pickEvent: (SportEvent) -> Unit
) {
    // One or two panels: side by side, or stacked when the phone is upright.
    val panels = mutableListOf<Pair<String, @Composable () -> Unit>>()
    when (section) {
        "Live TV" -> panels += panel("Zuletzt gesehen") {
            val channels = state.liveNow
            if (channels.isEmpty()) EmptyHint("Noch keine Sender geschaut.")
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(channels.size) { i -> ChannelChip(channels[i]) { playLive(channels[i], channels) } }
            }
        }
        "Filme", "Serien" -> {
            val series = section == "Serien"
            panels += panel(if (series) "Weiterschauen" else "Fortsetzen") {
                val continueList = state.continueShelf.filter { isSeriesEntry(it, state) == series }
                if (continueList.isEmpty()) EmptyHint(if (series) "Noch keine Folge angefangen." else "Noch keinen Film angefangen.")
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(continueList.size) { i ->
                        val e = continueList[i]
                        val progress = if (e.durationMs > 0) (e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f) else null
                        MiniPoster(e.title, e.posterUrl, progress) { playShelf(e) }
                    }
                }
            }
            panels += panel("Neu hinzugefügt") {
                val fresh = (if (series) state.newSeries else state.newMovies).orEmpty()
                if (fresh.isEmpty()) EmptyHint("Wird geladen …")
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(fresh.size.coerceAtMost(12)) { i ->
                        val item = fresh[i]
                        MiniPoster(item.name, item.posterUrl, null) { if (series) onOpenSeries(item) else onOpenMovie(item) }
                    }
                }
            }
        }
        "Sport" -> panels += panel("Nächste Spiele") {
            val events = homeSportsPicks(state.sports.orEmpty(), 4)
            if (state.sports == null) EmptyHint("Wird geladen …")
            else if (events.isEmpty()) EmptyHint("Heute keine Spiele in deiner Playlist.")
            else {
                // Upright: 2 × 2, sideways: one row of 4.
                val rows = if (portrait) events.chunked(2) else listOf(events)
                val perRow = if (portrait) 2 else 4
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { e -> GameChip(e, Modifier.weight(1f)) { pickEvent(e) } }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    if (portrait) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            panels.forEach { (title, content) -> PreviewPanel(title, Modifier.weight(1f), content) }
        }
    } else {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            panels.forEach { (title, content) -> PreviewPanel(title, Modifier.weight(1f), content) }
        }
    }
}

/** A titled preview panel (the content lambda must be composable, hence this helper). */
private fun panel(title: String, content: @Composable () -> Unit): Pair<String, @Composable () -> Unit> = title to content

@Composable
private fun PreviewPanel(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Glass(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Az.Cyan, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(tr(title).uppercase(Locale.getDefault()), color = Az.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
            content()
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Text(tr(text), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
    }
}

/** Focus frame used by all small preview items. */
@Composable
private fun PreviewFocus(width: Dp, onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, tween(150), label = "pv")
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.width(width).fillMaxHeight()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(if (focused) 2.dp else 0.dp, if (focused) Az.Cyan else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) { content(focused) }
}

@Composable
private fun ChannelChip(channel: LiveChannel, onClick: () -> Unit) {
    PreviewFocus(112.dp, onClick) {
        Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            NetImage(channel.displayLogo, Modifier.weight(1f).fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(channel.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MiniPoster(title: String, poster: String?, progress: Float?, onClick: () -> Unit) {
    PreviewFocus(58.dp, onClick) {
        Box(Modifier.fillMaxSize()) {
            if (poster != null) NetImage(poster, Modifier.fillMaxSize(), ContentScale.Crop)
            else Text(title, color = Color.White, fontSize = 11.sp, maxLines = 4, modifier = Modifier.padding(6.dp))
            if (progress != null) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.6f)))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp).background(Az.Cyan))
            }
        }
    }
}

@Composable
private fun GameChip(event: SportEvent, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val live = event.isLive()
    val f = event.fixture
    Column(
        modifier.fillMaxHeight().clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(if (focused) 2.dp else 0.dp, if (focused) Az.Cyan else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (live) tr("LIVE") + (f?.elapsed?.let { " $it'" } ?: "") else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(event.startMs)),
                color = if (live) Color.White else Az.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = if (live) Modifier.background(Az.Error, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp) else Modifier
            )
            Spacer(Modifier.weight(1f))
            f?.leagueLogo?.let { NetImage(it, Modifier.size(width = 26.dp, height = 16.dp)) }
        }
        if (f != null && f.hasTeams) {
            TeamRow(f.home!!, f.homeLogo, f.scoreHome.takeIf { live })
            TeamRow(f.away!!, f.awayLogo, f.scoreAway.takeIf { live })
        } else {
            Text(event.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(listOfNotNull(event.competition, event.channels.firstOrNull()?.name).joinToString(" · "),
            color = Color.White.copy(alpha = 0.65f), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TeamRow(name: String, logo: String?, score: Int?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (logo != null) NetImage(logo, Modifier.size(16.dp)) else Spacer(Modifier.width(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (score != null) Text(score.toString(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

// ------------------------------------------------------------------ data

private val episodeHint = Regex("\\bS\\d{1,2}\\s*E\\d{1,3}\\b|staffel|folge|episode|\\bs\\d{1,2}\\b", RegexOption.IGNORE_CASE)

private fun key(value: String) = value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/** A history entry is an episode when its subtitle says so or its title is a series. */
private fun isSeriesEntry(entry: ShelfEntry, state: HomeState): Boolean =
    episodeHint.containsMatchIn(entry.subtitle.orEmpty()) || episodeHint.containsMatchIn(entry.title) ||
        state.newSeries.orEmpty().any { key(it.name) == key(entry.title) }

/** Loads what the previews show (continue, new titles, recent channels, sport); kept in [state]. */
@Composable
private fun LoadDashboardData(state: HomeState, source: PlaylistConfig) {
    val context = LocalContext.current
    LaunchedEffect(source.id) {
        val movies = com.azeyn.player.data.Catalogs.vod(context, source, VodKind.MOVIES)
        val series = com.azeyn.player.data.Catalogs.vod(context, source, VodKind.SERIES)
        if (state.loadedFor != source.id) {
            state.newMovies = runCatching { movies.newest(20) }.getOrDefault(emptyList())
            state.newSeries = runCatching { series.newest(20) }.getOrDefault(emptyList())
        }
        val posters = state.posters ?: HashMap<String, String>().also { map ->
            runCatching { movies.items(null) + series.items(null) }.getOrDefault(emptyList()).forEach { item ->
                item.posterUrl?.let { map.putIfAbsent(key(item.name), it) }
            }
            state.posters = map
        }
        val history = runCatching { PlaybackHistoryRepository(context.applicationContext).all() }.getOrDefault(emptyList())
        state.continueShelf = history.filter { it.positionMs > 0L }.take(20).map { entry ->
            val playlistId = entry.playlistId ?: source.id
            ShelfEntry(entry.title, entry.subtitle, entry.url, playlistId, FavoritesRepository.key(playlistId, entry.url),
                posters[key(entry.title)], entry.positionMs, DurationStore.get(context, entry.url))
        }
        state.loadedFor = source.id
    }
    LaunchedEffect(source.id) {
        val recent = RecentChannels.limit(RecentChannels.all(context, source.id))
        if (recent.isEmpty()) return@LaunchedEffect
        val all = runCatching { com.azeyn.player.data.Catalogs.live(context, source).channels(null) }.getOrDefault(emptyList()).associateBy { it.key }
        state.liveNow = recent.mapNotNull { all[it.key] }
    }
    LaunchedEffect(source.id) {
        val catalog = com.azeyn.player.data.Catalogs.live(context, source)
        while (true) {
            state.sports = runCatching { com.azeyn.player.data.SportsGuide.events(catalog, source.id) }.getOrDefault(state.sports.orEmpty())
            delay(10 * 60_000L)
        }
    }
}

/** Opens the full-screen Live player on [channel] (with [list] for zapping). */
internal suspend fun openLiveChannel(
    context: android.content.Context,
    source: PlaylistConfig,
    channel: LiveChannel,
    list: List<LiveChannel>,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val catalog = com.azeyn.player.data.Catalogs.live(context, source)
    val all = list.ifEmpty { runCatching { catalog.channels(null) }.getOrDefault(emptyList()) }
    val index = all.indexOfFirst { it.key == channel.key }.coerceAtLeast(0)
    val groups = runCatching { catalog.groups() }.getOrDefault(emptyList())
    com.azeyn.player.data.PinPrompt.ask(com.azeyn.player.data.ParentalControl.channelReason(source.id, channel.groupId)) {
        openFullscreen {
            LivePlayerScreen(
                catalog = catalog, groups = groups, initialChannels = all, initialIndex = index,
                initialGroupId = null, onClose = { openFullscreen(null) }
            )
        }
    }
}

// ------------------------------------------------------------------ Sport page (dock → Sport)

/** All sport events by sport, as its own page in the preview. */
@Composable
fun SportsPage(repository: PlaylistRepository, state: HomeState, onBack: () -> Unit, openFullscreen: ((@Composable () -> Unit)?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (state.playlist == null) state.playlist = runCatching { repository.all().firstOrNull() }.getOrNull()
    }
    val source = state.playlist
    LaunchedEffect(source?.id) {
        val src = source ?: return@LaunchedEffect
        if (state.sports == null) {
            val catalog = com.azeyn.player.data.Catalogs.live(context, src)
            state.sports = runCatching { com.azeyn.player.data.SportsGuide.events(catalog, src.id) }.getOrDefault(emptyList())
        }
    }
    var picked by remember { mutableStateOf<SportEvent?>(null) }
    fun play(channel: LiveChannel, list: List<LiveChannel>) {
        val src = source ?: return
        scope.launch { openLiveChannel(context, src, channel, list, openFullscreen) }
    }
    BackHandler(onBack = onBack)
    SportsOverviewScreen(state.sports, onBack = onBack) { event ->
        if (event.channels.size == 1) play(event.channels.first(), event.channels) else picked = event
    }
    picked?.let { event ->
        SportChannelPicker(event, onDismiss = { picked = null }) { channel, list -> picked = null; play(channel, list) }
    }
}
