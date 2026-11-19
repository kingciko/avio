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

/**
 * A wallpaper: background, optionally a cut-out foreground drawn over the clock,
 * and where the foreground starts in the middle of the picture (fraction of the
 * height), so the clock can dip behind it.
 */
private class DepthScene(val background: Any, val foreground: Any?, val skyline: Float? = null)

/** Built-in depth wallpapers (foreground cut out with a depth map). */
private val DEPTH_SCENES = listOf(
    "dschungel" to 0.517f, "fjord" to 0.561f, "canyon" to 0.533f,
    "vulkan" to 0.387f, "highlands" to 0.515f, "sternennacht" to 0.714f
).map { (name, skyline) ->
    DepthScene("file:///android_asset/wallpapers/${name}_bg.webp", "file:///android_asset/wallpapers/${name}_fg.webp", skyline)
}

/**
 * Places the clock so about a third of its (stretched) height lies below
 * [horizon]; never higher than [minTop] (room for the date).
 */
private fun Modifier.layoutDippingBehind(horizon: Dp, stretch: Float, minTop: Dp): Modifier = this.layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(p.width, p.height) {
        val visual = p.height * stretch
        val visualTop = (horizon.roundToPx() - visual * 0.66f).coerceAtLeast(minTop.toPx())
        // The layer is scaled around its centre: shift so the visual top lands at visualTop.
        val top = visualTop + (visual - p.height) / 2f
        p.place(0, top.toInt())
    }
}

/** Places the element so its vertical centre is at [y] from the top. */
private fun Modifier.layoutCenteredAt(y: Dp): Modifier = this.layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
    layout(p.width, p.height) {
        p.place(0, y.roundToPx() - p.height / 2)
    }
}

/** The current dashboard picture; the other pages show it blurred behind their glass. */
object GlassBackdrop {
    var picture by mutableStateOf<Any?>(null)
}

private data class DockItem(val id: String, val label: String, val icon: ImageVector)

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

    // ---------- background: built-in depth wallpapers (clock between the layers) or own pictures
    val wallpaper = com.azeyn.player.ui.BackgroundVideoSetting.image
    val scenes = remember(wallpaper) {
        if (wallpaper != null) com.azeyn.player.ui.BackgroundVideoSetting.wallpapers(context).shuffled()
            .ifEmpty { listOf(java.io.File(wallpaper)) }.map { DepthScene(it, null) }
        else DEPTH_SCENES.shuffled()
    }
    var index by remember { mutableStateOf(0) }
    LaunchedEffect(scenes) {
        index = 0
        while (scenes.size > 1) { delay(20 * 60_000L); index = (index + 1) % scenes.size }
    }
    val scene = scenes.getOrNull(index)
    val picture = scene?.background
    LaunchedEffect(picture) { GlassBackdrop.picture = picture }

    // ---------- dock
    val dock = remember(extraSections) {
        listOf(
            DockItem("Live TV", "Live TV", AzIcons.LiveTv),
            DockItem("Filme", "Filme", AzIcons.Movie),
            DockItem("Serien", "Serien", AzIcons.Series),
            DockItem("Sport", "Sport", AzIcons.Sport)
        ) + extraSections.map { DockItem(it, it, if (it == "Downloads") AzIcons.Download else AzIcons.Playlist) } +
            DockItem("Einstellungen", "Einstellungen", AzIcons.Settings)
    }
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
        val dockTile = when {
            portrait -> DpSize(50.dp, 50.dp)
            compact -> DpSize(76.dp, 60.dp)
            else -> DpSize(92.dp, 74.dp)
        }
        // iOS lock screen: a very large clock whose lower part disappears behind the
        // foreground (peaks, towers, clouds) of the wallpaper.
        // Antonio Light is already tall and slim: less stretching, bigger size.
        val clockSize = if (portrait) (maxWidth.value * 0.48f).coerceIn(120f, 260f).sp
            else (maxHeight.value * 0.48f).coerceIn(150f, 360f).sp
        val clockStretch = if (portrait) 1.3f else 1.25f
        val clockCenterY = maxHeight * (if (portrait) 0.34f else 0.44f)
        val screenHeight = maxHeight
        Crossfade(scene, animationSpec = tween(1600), label = "scene", modifier = Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }) { sc ->
            Box(Modifier.fillMaxSize()) {
                if (sc != null) AsyncImage(sc.background, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                // Clock between background and foreground.
                // With a depth wallpaper the lower third of the clock dips behind the horizon of the picture.
                val anchor = sc?.skyline?.let { Modifier.layoutDippingBehind(screenHeight * it, clockStretch, minTop = screenHeight * 0.13f) }
                    ?: Modifier.layoutCenteredAt(clockCenterY)
                GlassClock(clockSize, Modifier.align(Alignment.TopCenter).then(anchor), clockStretch)
                sc?.foreground?.let { fg ->
                    AsyncImage(fg, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        // Soft shade at the top and bottom keeps date and dock readable.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.30f), 0.22f to Color.Transparent, 0.75f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.45f)
        )))
        CompositionLocalProvider(LocalGlass provides GlassSource(picture, screen, origin)) {
            val side = if (portrait) 16.dp else 32.dp
            Box(Modifier.fillMaxSize().padding(start = side, end = side, top = 14.dp)) {
                TopLine(onOpen, portrait)
                if (source == null) {
                    Glass(Modifier.align(Alignment.Center).clickable(onClick = onAddPlaylist)) {
                        Text(tr("Playlist hinzufügen"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp))
                    }
                }
            }
            // The dock stays fixed at the bottom of the start screen.
            Box(Modifier.align(Alignment.BottomCenter).padding(start = side, end = side, bottom = 14.dp)) {
                Dock(dock, active, dockFocus, dockTile, labels = !portrait, onFocus = { active = it; state.dockFocus = it }, onOpen = onOpen)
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

@Composable
private fun TopLine(onOpen: (String) -> Unit, portrait: Boolean) {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val weather by produceState<com.azeyn.player.data.WeatherNow?>(null) {
        while (true) {
            value = com.azeyn.player.data.WeatherRepository.current(context) ?: value
            delay(30 * 60_000L)
        }
    }
    val date = SimpleDateFormat("EEEE, d. MMMM", Locale.getDefault()).format(Date(now))
    val weatherText = weather?.let { w -> "  ·  " + w.temperature.toInt() + "° " + tr(weatherWord(w.code)) }.orEmpty()
    if (portrait) {
        // Upright: buttons on top, greeting and date below, all centred.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundGlassButton(AzIcons.Search, "Suche") { onOpen("Suche") }
                RoundGlassButton(AzIcons.Guide, "TV-Guide") { onOpen("EPG") }
                RoundGlassButton(AzIcons.Star, "Favoriten") { onOpen("Favoriten") }
            }
            Spacer(Modifier.height(14.dp))
            // Like the iOS lock screen: only the date (and weather) above the clock.
            Text(date, color = Color.White.copy(alpha = 0.95f), fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            if (weatherText.isNotEmpty()) Text(weatherText.removePrefix("  ·  "), color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp,
                fontWeight = FontWeight.Medium)
        }
        return
    }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(6.dp))
            Text(date + weatherText, color = Color.White.copy(alpha = 0.95f), fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundGlassButton(AzIcons.Search, "Suche") { onOpen("Suche") }
            RoundGlassButton(AzIcons.Guide, "TV-Guide") { onOpen("EPG") }
            RoundGlassButton(AzIcons.Star, "Favoriten") { onOpen("Favoriten") }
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
 * Large clock in "glass" letters: a soft see-through fill with a light
 * gradient, a bright outline and a faint shadow.
 */
@Composable
private fun GlassClock(size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, stretch: Float = 1.7f) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1_000L * (60 - Calendar.getInstance().get(Calendar.SECOND)).coerceAtLeast(1)) }
    }
    val text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
    val density = LocalDensity.current
    // "Stretchy time": tall display numerals (Inter Display, modelled on SF Pro Display).
    val base = androidx.compose.ui.text.TextStyle(
        fontFamily = com.azeyn.player.ui.Antonio, fontWeight = FontWeight.Light, fontSize = size, letterSpacing = 0.sp
    )
    val px = with(density) { size.toPx() }
    val rim = (px / 90f).coerceIn(1.5f, 3.5f)
    val diagonal = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.98f), Color.White.copy(alpha = 0.18f), Color.White.copy(alpha = 0.70f)),
        start = Offset.Zero, end = Offset.Infinite
    )
    // Stretched tall like the iOS "stretchy" clock.
    Box(modifier.graphicsLayer { scaleY = stretch }) {
        // Soft shadow under the glass.
        Text(text, style = base.copy(color = Color.Black.copy(alpha = 0.10f),
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, px / 30f), px / 8f)))
        // Glass body: almost clear, a little brighter at the top.
        Text(text, style = base.copy(brush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.42f), 0.5f to Color.White.copy(alpha = 0.17f), 1f to Color.White.copy(alpha = 0.28f)
        )))
        // Light rim: bright upper-left, fading, lit again lower-right (refraction edge).
        Text(text, style = base.copy(brush = diagonal, drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = rim)))
        // Inner specular line, shifted up-left.
        Text(text, modifier = Modifier.offset { IntOffset(-(rim * 0.8f).toInt(), -(rim * 0.8f).toInt()) },
            style = base.copy(color = Color.White.copy(alpha = 0.35f), drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = rim * 0.5f)))
    }
}

// ------------------------------------------------------------------ dock

@Composable
private fun Dock(items: List<DockItem>, active: String, first: FocusRequester, tile: DpSize, labels: Boolean, onFocus: (String) -> Unit, onOpen: (String) -> Unit) {
    Glass(shape = RoundedCornerShape(28.dp)) {
        Row(
            Modifier.padding(horizontal = if (labels) 18.dp else 10.dp, vertical = 12.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(if (labels) 14.dp else 8.dp, Alignment.CenterHorizontally),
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
    // Only the symbol sits on the dock: no frame. Focus = larger symbol with a soft light behind it.
    val scale by animateFloatAsState(if (focused) 1.3f else 1f, tween(180), label = "dock")
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "glow")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier
                .size(size)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClick = onClick
                )
                .drawBehind {
                    if (glow > 0f) drawCircle(
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.38f * glow), Color.Transparent),
                            center = center, radius = this.size.minDimension * 0.7f
                        ),
                        radius = this.size.minDimension * 0.7f
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
                Icon(item.icon, contentDescription = tr(item.label),
                    tint = if (focused || selected) Color.White else Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(if (size.height < 70.dp) 26.dp else 32.dp))
                if (label) {
                    Spacer(Modifier.height(4.dp))
                    Text(tr(item.label), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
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
