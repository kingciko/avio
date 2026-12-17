package com.avio.player.ui.vod

import com.avio.player.ui.enterOnChange
import com.avio.player.ui.frostedGlass
import com.avio.player.ui.tr
import com.avio.player.ui.flyIn3d
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableIntStateOf
import com.avio.player.data.VodEpisode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.FavoritesRepository
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.VodCatalog
import com.avio.player.data.VodGroup
import com.avio.player.data.VodItem
import com.avio.player.data.VodKind
import com.avio.player.data.VodMeta
import com.avio.player.data.VodSeason
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.glass
import com.avio.player.ui.neonGlow
import com.avio.player.ui.neonFocus
import com.avio.player.ui.neonFrame
import com.avio.player.ui.isTvDevice
import androidx.compose.ui.graphics.graphicsLayer
import com.avio.player.ui.focusItem
import com.avio.player.ui.focusSoon
import com.avio.player.ui.stopAtBottom
import com.avio.player.ui.LocalContentEntry
import com.avio.player.ui.NetImage
import com.avio.player.ui.glassBackdrop
import com.avio.player.ui.glassSurface
import com.avio.player.ui.heroFrost
import com.avio.player.ui.posterGlass
import com.avio.player.ui.player.VodPlayerScreen
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.avio.player.ui.SectionSearchField
import com.avio.player.ui.searchKey
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Survives leaving the screen for the player, so group and detail stay open. */
/** One row of the group column: a playlist header or a group (null = all titles). */
/** Group id of the "Weiterschauen" entry: titles stopped part-way, newest first. */
private const val CONTINUE_GROUP = "__continue__"

private data class VodGroupEntry(val playlist: PlaylistConfig, val group: VodGroup?, val header: Boolean = false)

class VodState {
    /** Playlist whose group is selected (several playlists are shown one below the other). */
    var playlistId by mutableStateOf<String?>(null)
    /** Playlists whose groups are folded out (only matters with more than one playlist). */
    val expanded = androidx.compose.runtime.mutableStateListOf<String>()
    var groupId by mutableStateOf<String?>(null)
    var detail by mutableStateOf<VodItem?>(null)
    var query by mutableStateOf("")
    /** Set when a title opens, so focus returns to that title afterwards. */
    var returnFocus = false
    /** Title that was opened last and where the grid stood, to come back to it. */
    var lastKey: String? = null
    var gridIndex = 0
    var gridOffset = 0
    /** Title opened from another page (Home hero, search): Back returns there. */
    var backTo: (() -> Unit)? = null

    /** Closes the detail page; back to the page it was opened from, if any. */
    fun closeDetail() {
        val back = backTo
        backTo = null
        detail = null
        back?.invoke()
    }

    /** Back to the start: "Alle", top of the grid, no title open. */
    fun reset() {
        playlistId = null
        groupId = null
        detail = null
        query = ""
        returnFocus = false
        backTo = null
        lastKey = null
        gridIndex = 0
        gridOffset = 0
    }
}

/** Movies or series: groups on the left, poster grid on the right, detail page on select. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VodScreen(
    repository: PlaylistRepository,
    kind: VodKind,
    state: VodState,
    /** Fixed source (e.g. the Jellyfin server) instead of the first playlist. */
    fixedSource: PlaylistConfig? = null,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    var playlists by remember(fixedSource) { mutableStateOf(listOfNotNull(fixedSource)) }
    var playlistsLoaded by remember(fixedSource) { mutableStateOf(fixedSource != null) }
    LaunchedEffect(fixedSource) {
        if (fixedSource != null) return@LaunchedEffect
        playlists = runCatching { repository.all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
        playlistsLoaded = true
        if (playlists.none { it.id == state.playlistId }) state.playlistId = playlists.firstOrNull()?.id
        state.playlistId?.let { if (it !in state.expanded) state.expanded.add(it) }
    }
    val source = playlists.firstOrNull { it.id == state.playlistId } ?: playlists.firstOrNull()
    if (source == null) {
        Centered {
            if (playlistsLoaded) Text(tr("Füge zuerst unter Playlists eine Quelle hinzu."), color = Az.Muted)
            else com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
        }
        return
    }

    val catalog = remember(source.id, kind) { com.avio.player.data.Catalogs.vod(context, source, kind) }

    val detail = state.detail
    if (detail != null) {
        BackHandler { state.closeDetail() }
        if (kind == VodKind.MOVIES) {
            MovieDetail(catalog, detail, onBack = { state.closeDetail() }, openFullscreen = openFullscreen,
                onOpen = { state.detail = it })
        } else {
            SeriesDetail(catalog, detail, onBack = { state.closeDetail() }, openFullscreen = openFullscreen,
                onOpen = { state.detail = it })
        }
        return
    }

    // Groups of every playlist, loaded together so switching between them is instant.
    var groupsByPlaylist by remember(kind, playlists) { mutableStateOf<Map<String, List<VodGroup>>>(emptyMap()) }
    var gridItems by remember(source.id, kind) { mutableStateOf<List<VodItem>>(emptyList()) }
    var loading by remember(kind, playlists) { mutableStateOf(true) }
    var error by remember(kind, playlists) { mutableStateOf<String?>(null) }

    LaunchedEffect(kind, playlists) {
        loading = true
        error = null
        val loaded = LinkedHashMap<String, List<VodGroup>>()
        val failures = ArrayList<String>()
        playlists.map { p ->
            p to async { runCatching { com.avio.player.data.Catalogs.vod(context, p, kind).groups() } }
        }.forEach { (p, job) ->
            job.await().onSuccess { loaded[p.id] = it }.onFailure {
                loaded[p.id] = emptyList(); failures += (if (playlists.size > 1) "${p.name}: " else "") + (it.message ?: "Inhalte konnten nicht geladen werden.")
            }
        }
        groupsByPlaylist = loaded
        if (failures.size == playlists.size) error = failures.joinToString("\n")
        loading = false
    }
    val searching = searchKey(state.query).length >= 2
    // "Weiterschauen": titles of this playlist stopped part-way (the device remembers the spot).
    var continueItems by remember(source.id, kind) { mutableStateOf<List<VodItem>>(emptyList()) }
    var continueBadges by remember(source.id, kind) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(source.id, kind, loading) {
        if (loading) return@LaunchedEffect
        val episode = Regex("^S\\d+E\\d+")
        val started = runCatching { com.avio.player.data.PlaybackHistoryRepository(context.applicationContext).all() }
            .getOrDefault(emptyList())
            .filter { it.positionMs > 0L && (it.playlistId == null || it.playlistId == source.id) }
            .filter { (it.subtitle?.let(episode::containsMatchIn) == true) == (kind == VodKind.SERIES) }
        if (started.isEmpty()) { continueItems = emptyList(); return@LaunchedEffect }
        val byName = runCatching { catalog.items(null) }.getOrDefault(emptyList()).groupBy { it.name }
        val found = LinkedHashMap<String, VodItem>()
        val badges = HashMap<String, String>()
        started.forEach { h ->
            val item = byName[h.title]?.firstOrNull() ?: return@forEach
            if (found.containsKey(item.key)) return@forEach
            found[item.key] = item
            val total = com.avio.player.data.DurationStore.get(context, h.url)
            badges[item.key] = if (kind == VodKind.SERIES && h.subtitle != null) "▶ " + h.subtitle.substringBefore(" ·")
                else if (total > 0) "▶ " + (h.positionMs * 100 / total) + " %" else "▶"
        }
        continueItems = found.values.toList()
        continueBadges = badges
        if (continueItems.isEmpty() && state.groupId == CONTINUE_GROUP) state.groupId = null
    }
    LaunchedEffect(source.id, kind, state.groupId, state.query, loading, groupsByPlaylist, continueItems) {
        if (loading || error != null) return@LaunchedEffect
        val q = searchKey(state.query)
        gridItems = runCatching {
            if (q.length >= 2) catalog.search(state.query, 500)
            else if (state.groupId == CONTINUE_GROUP) continueItems
            else catalog.items(state.groupId)
        }.getOrDefault(emptyList())
    }

    if (loading) {
        Centered {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
                Text(if (kind == VodKind.MOVIES) tr("Filme werden geladen …") else tr("Serien werden geladen …"), color = Az.Muted)
            }
        }
        return
    }
    error?.let { message ->
        Centered { Text(message, color = Az.Error) }
        return
    }

    // Rows of the group column: with several playlists each one gets a header
    // that folds its groups in and out.
    val multi = playlists.size > 1
    // Phone in portrait: group picker above the posters instead of the side list.
    val phone = remember { com.avio.player.ui.isPhone(context) }
    var groupPicker by remember { mutableStateOf(false) }
    val continueName = tr("Weiterschauen")
    val entries = remember(groupsByPlaylist, multi, state.expanded.toList(), continueItems.isNotEmpty(), source.id) {
        playlists.flatMap { p ->
            val header = if (multi) listOf(VodGroupEntry(p, null, header = true)) else emptyList()
            val open = !multi || p.id in state.expanded
            val resume = if (p.id == source.id && continueItems.isNotEmpty()) listOf(VodGroup(CONTINUE_GROUP, continueName)) else emptyList()
            header + if (open) (resume + listOf<VodGroup?>(null) + (groupsByPlaylist[p.id] ?: emptyList())).map { VodGroupEntry(p, it) } else emptyList()
        }
    }
    // Back from a title: the grid starts where it was, not at the top.
    val gridState = rememberLazyGridState(
        if (state.returnFocus) state.gridIndex else 0,
        if (state.returnFocus) state.gridOffset else 0
    )
    val restoreFocus = remember { FocusRequester() }
    val groupListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val firstItemFocus = remember { FocusRequester() }
    val selectedGroupFocus = remember { FocusRequester() }
    var focusedIndex by remember { mutableStateOf(-1) }
    val scope = rememberCoroutineScope()

    fun focusSelectedGroup() {
        val target = entries.indexOfFirst { !it.header && it.playlist.id == source.id && it.group?.id == state.groupId }
        if (target < 0) return
        scope.launch { groupListState.focusItem(target, selectedGroupFocus) }
    }

    // From the side menu, focus enters at the remembered group (first time: "Alle").
    val entry = LocalContentEntry.current
    DisposableEffect(entry, entries) {
        entry.focus = { focusSelectedGroup() }
        onDispose { entry.focus = null }
    }
    // Back from a title: focus goes straight to that title, not to the group.
    LaunchedEffect(Unit) {
        if (!state.returnFocus) return@LaunchedEffect
        state.returnFocus = false
        val key = state.lastKey
        val index = if (key == null) -1 else kotlinx.coroutines.withTimeoutOrNull(4000) {
            androidx.compose.runtime.snapshotFlow { gridItems.indexOfFirst { it.key == key } }.first { it >= 0 }
        } ?: -1
        if (index < 0) { focusSelectedGroup(); return@LaunchedEffect }
        androidx.compose.runtime.withFrameNanos { }
        gridState.focusItem(index, restoreFocus)
    }
    if (groupPicker) {
        val all = entries.filter { !it.header } + playlists.filter { multi && it.id !in state.expanded }
            .flatMap { p -> (listOf<VodGroup?>(null) + (groupsByPlaylist[p.id] ?: emptyList())).map { VodGroupEntry(p, it) } }
        com.avio.player.ui.settings.ChoiceDialog(
            title = tr("Kategorien"), options = all,
            selected = { it.playlist.id == source.id && it.group?.id == state.groupId },
            label = { e -> (if (multi) e.playlist.name + " · " else "") + (e.group?.name ?: tr("Alle")) },
            onDismiss = { groupPicker = false }
        ) { e -> state.playlistId = e.playlist.id; state.groupId = e.group?.id; state.query = "" }
    }
    Row(Modifier.fillMaxSize()) {
        if (!phone) LazyColumn(
            state = groupListState,
            modifier = Modifier
                // Right from any group always lands on the first title.
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                        if (gridItems.isNotEmpty()) scope.launch { gridState.focusItem(0, firstItemFocus) }
                        true
                    } else false
                }
                .stopAtBottom()
                .width(250.dp).fillMaxHeight().padding(top = 12.dp, bottom = 12.dp, end = 8.dp).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(entries) { row ->
                if (row.header) {
                    val open = row.playlist.id in state.expanded
                    FocusRow(onClick = {
                        if (open) state.expanded.remove(row.playlist.id) else state.expanded.add(row.playlist.id)
                    }) {
                        Text(if (open) "▾" else "▸", color = Az.Cyan, modifier = Modifier.width(18.dp))
                        Text(row.playlist.name.uppercase(), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 1.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    return@items
                }
                val group = row.group
                val id = group?.id
                val isSelected = row.playlist.id == source.id && id == state.groupId && !searching
                FocusRow(
                    onClick = { state.playlistId = row.playlist.id; state.groupId = id; state.query = "" },
                    selected = isSelected,
                    onFocused = { if (!searching) { state.playlistId = row.playlist.id; state.groupId = id } },
                    modifier = (if (isSelected) Modifier.focusRequester(selectedGroupFocus) else Modifier)
                        .padding(start = if (multi) 10.dp else 0.dp)
                ) {
                    Text(
                        group?.name ?: tr("Alle"),
                        color = if (isSelected) Az.Cyan else Az.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // Back from the titles (or search) steps to the groups; from there the menu takes over.
        var gridFocused by remember { mutableStateOf(false) }
        BackHandler(enabled = gridFocused) { focusSelectedGroup() }
        Column(Modifier.weight(1f).fillMaxHeight().padding(8.dp).onFocusChanged { gridFocused = it.hasFocus }) {
            if (phone) {
                val current = entries.firstOrNull { !it.header && it.playlist.id == source.id && it.group?.id == state.groupId }?.group?.name ?: tr("Alle")
                com.avio.player.ui.PickerButton(tr("Kategorie"), current) { groupPicker = true }
                Spacer(Modifier.height(10.dp))
            }
            SectionSearchField(
                query = state.query,
                onQueryChange = { state.query = it },
                placeholder = if (kind == VodKind.MOVIES) tr("Filme suchen") else tr("Serien suchen")
            )
            Spacer(Modifier.height(10.dp))
            if (gridItems.isEmpty()) {
                Centered { Text(if (searching) tr("Keine Treffer.") else tr("Nichts in dieser Kategorie."), color = Az.Muted) }
            } else androidx.compose.runtime.CompositionLocalProvider(
                // Steady scrolling: the focused row always lands at the same height.
                androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides PosterPivot
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    // Five small posters side by side, two to three rows visible on a TV.
                    columns = GridCells.Fixed(if (phone) 3 else 5),
                    // Room for the neon glow around the posters.
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp),
                    // Left from the first column returns to the current group.
                    modifier = Modifier.fillMaxSize().enterOnChange(source.id to state.groupId, durationMs = 260).stopAtBottom().onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft && !searching) {
                            val column = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusedIndex }?.column ?: 0
                            if (column == 0) {
                                focusSelectedGroup()
                                true
                            } else false
                        } else false
                    },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(gridItems, key = { _, it -> it.key }) { index, item ->
                        Box(
                            (if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                                .then(if (item.key == state.lastKey) Modifier.focusRequester(restoreFocus) else Modifier)
                                .flyIn3d(index)
                                .onFocusChanged { if (it.hasFocus) focusedIndex = index }
                        ) {
                            PosterCard(item.name, item.posterUrl,
                                (if (state.groupId == CONTINUE_GROUP) continueBadges[item.key] else null) ?: item.rating?.let { "★ $it" }) {
                                state.returnFocus = true
                                state.lastKey = item.key
                                state.gridIndex = gridState.firstVisibleItemIndex
                                state.gridOffset = gridState.firstVisibleItemScrollOffset
                                state.detail = item
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PosterCard(title: String, posterUrl: String?, badge: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Weak boxes and TVs: no scale (graphicsLayer updates on the first key crashed TV GPUs).
    val light = remember(context) { com.avio.player.ui.DevicePerf.lightEffects(context) || isTvDevice(context) }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (focused && !light) 1.06f else 1f, label = "poster"
    )
    val shape = RoundedCornerShape(com.avio.player.ui.AzRadii.poster)
    Column(
        Modifier
            .then(if (light) Modifier else Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
            .neonGlow(shape, focused, light = light)
            .clip(shape)
            .background(if (focused) Az.Elevated else Az.Surface)
            .neonFrame(focused)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(shape).posterGlass(shape)) {
            // Glass placeholder underneath: shows when there is no poster or it fails to load.
            com.avio.player.ui.GlassPlaceholder(Modifier.fillMaxSize(), title)
            if (!posterUrl.isNullOrBlank()) NetImage(
                posterUrl, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                decodeWidth = 240, decodeHeight = 360
            )
            badge?.let {
                Text(
                    it, color = Az.AccentText, fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(com.avio.player.ui.AzRadii.xs))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            // Always two lines, so every tile in a row has the same height.
            title, color = Az.Text, fontSize = 12.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp, modifier = Modifier.padding(8.dp)
        )
    }
}

@Composable
private fun MovieDetail(
    catalog: VodCatalog,
    item: VodItem,
    onBack: () -> Unit,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit,
    onOpen: (VodItem) -> Unit = {}
) {
    var meta by remember(item.key) { mutableStateOf<VodMeta?>(null) }
    var streamUrl by remember(item.key) { mutableStateOf<String?>(null) }
    var error by remember(item.key) { mutableStateOf<String?>(null) }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(item.key) {
        runCatching { catalog.movieDetails(item) }
            .onSuccess { (m, url) -> meta = m; streamUrl = url }
            .onFailure { error = it.message ?: tr("Details konnten nicht geladen werden.") }
    }
    LaunchedEffect(streamUrl) { if (streamUrl != null) runCatching { playFocus.requestFocus() } }
    // Saved spots on this device (refreshed after the player closes).
    var progressTick by remember { mutableIntStateOf(0) }
    val savedPositions = rememberSavedPositions(progressTick)

    val guarded = rememberParentalGuard(catalog, item, meta, openFullscreen)
    DetailFrame(item, meta, onBack, below = { DetailExtras(catalog, item, meta, onOpen) }) {
        val url = streamUrl
        if (url == null) {
            if (error != null) Text(error!!, color = Az.Error) else com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
        } else {
            fun play(playUrl: String, fromStart: Boolean = false) {
                val playlist = catalog.playlist
                guarded {
                    val info = listOfNotNull(meta?.year, meta?.genre, meta?.duration)
                        .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null }
                    VodPlayerScreen(
                        queue = listOf(
                            com.avio.player.ui.player.PlayerEntry(
                                title = item.name,
                                subtitle = info,
                                streamUrl = playUrl,
                                favoriteKey = FavoritesRepository.key(playlist.id, "movie:" + item.key),
                                meta = info,
                                year = meta?.year,
                                logoTmdbId = meta?.tmdbId,
                                serverKey = com.avio.player.data.ServerProgress.key(playlist.kind, item.key.substringAfter(':')),
                                fromStart = fromStart,
                                plot = meta?.plot
                            )
                        ),
                        startIndex = 0,
                        playlistId = playlist.id,
                        onClose = { openFullscreen(null); progressTick++ }
                    )
                }
            }
            val sources = meta?.sources.orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (sources.size > 1) {
                    // The server offers several versions: all are listed, the viewer chooses.
                    Text("${sources.size} Quellen – bitte auswählen", color = Az.Muted, fontSize = 13.sp)
                    sources.forEachIndexed { i, source ->
                        val at = savedPositions[source.url] ?: 0L
                        ActionButton(
                            "▶  " + source.label + (if (at > 0L) " · " + tr("weiter ab") + " " + clockText(at) else ""),
                            if (i == 0) Modifier.focusRequester(playFocus) else Modifier,
                            primary = i == 0
                        ) { play(source.url) }
                    }
                }
                val savedAt = savedPositions[url] ?: 0L
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (sources.size <= 1) {
                        if (savedAt > 0L) {
                            // Stopped part-way: continue there, or start over.
                            ActionButton("▶  " + tr("Weiterschauen ab") + " " + clockText(savedAt), Modifier.focusRequester(playFocus), primary = true) { play(url) }
                            ActionButton("↺  " + tr("Von vorne")) { play(url, fromStart = true) }
                        } else {
                            ActionButton("▶  Abspielen", Modifier.focusRequester(playFocus), primary = true) { play(url) }
                        }
                    } else if (sources.any { (savedPositions[it.url] ?: 0L) > 0L }) {
                        ActionButton("↺  " + tr("Von vorne")) { play(sources.first().url, fromStart = true) }
                    }
                    if (catalog.isMediaServer) {
                        // Jellyfin/Emby/Plex: save on the device for offline viewing (first version if several).
                        val context = androidx.compose.ui.platform.LocalContext.current
                        ActionButton("⬇  Herunterladen") {
                            val started = com.avio.player.data.Downloads.start(
                                context, item.name, meta?.year, sources.firstOrNull()?.url ?: url, item.posterUrl
                            )
                            android.widget.Toast.makeText(
                                context, if (started) tr("Download gestartet – unter „Downloads“ im Menü") else tr("Schon heruntergeladen"),
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    ActionButton("🎬  Trailer") {
                        val trailer = meta?.trailer
                        openFullscreen {
                            com.avio.player.ui.player.TrailerPlayerScreen(item.name, trailer, meta?.tmdbId, meta?.year, series = false) { openFullscreen(null) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesDetail(
    catalog: VodCatalog,
    item: VodItem,
    onBack: () -> Unit,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit,
    onOpen: (VodItem) -> Unit = {}
) {
    var meta by remember(item.key) { mutableStateOf<VodMeta?>(null) }
    var seasons by remember(item.key) { mutableStateOf<List<VodSeason>?>(null) }
    var seasonIndex by remember(item.key) { mutableStateOf(0) }
    var error by remember(item.key) { mutableStateOf<String?>(null) }
    val trailerFocus = remember { FocusRequester() }
    val episodeFocus = remember { FocusRequester() }
    LaunchedEffect(item.key) {
        // Focus starts on the page (not in the side menu) right away.
        focusSoon(trailerFocus)
        runCatching { catalog.seriesDetails(item) }
            .onSuccess { (m, s) ->
                meta = m
                // Coming back from an episode: same season, same episode.
                val last = SeriesMemory.lastEpisode[item.key]
                val restored = s.indexOfFirst { season -> season.episodes.any { it.key == last } }
                if (restored >= 0) seasonIndex = restored
                seasons = s
            }
            .onFailure { error = it.message ?: tr("Folgen konnten nicht geladen werden.") }
    }
    LaunchedEffect(seasons) {
        if (!seasons.isNullOrEmpty()) focusSoon(episodeFocus)
    }

    val guarded = rememberParentalGuard(catalog, item, meta, openFullscreen)
    var progressTick by remember { mutableIntStateOf(0) }
    val savedPositions = rememberSavedPositions(progressTick)
    var askEpisode by remember { mutableStateOf<VodEpisode?>(null) }
    fun playEpisode(episode: VodEpisode, fromStart: Boolean) {
        val list = seasons ?: return
        SeriesMemory.lastEpisode[item.key] = episode.key
        val playlist = catalog.playlist
        val all = list.flatMap { it.episodes }
        val queue = all.map { e ->
            com.avio.player.ui.player.PlayerEntry(
                title = item.name,
                subtitle = String.format(java.util.Locale.ROOT, tr("S%02dE%02d"), e.season, e.number) + " · " + e.title,
                streamUrl = e.streamUrl,
                favoriteKey = FavoritesRepository.key(playlist.id, "episode:" + e.key),
                meta = "Staffel ${e.season} · Folge ${e.number}",
                episodeTitle = e.title,
                tmdbId = meta?.tmdbId,
                season = e.season,
                episode = e.number,
                year = meta?.year,
                isSeries = true,
                logoTmdbId = meta?.tmdbId,
                serverKey = com.avio.player.data.ServerProgress.key(playlist.kind, e.key),
                fromStart = fromStart && e.key == episode.key,
                plot = e.plot ?: meta?.plot
            )
        }
        val start = all.indexOfFirst { it.key == episode.key }.coerceAtLeast(0)
        guarded {
            VodPlayerScreen(
                queue = queue,
                startIndex = start,
                playlistId = playlist.id,
                onClose = { openFullscreen(null); progressTick++ }
            )
        }
    }
    askEpisode?.let { episode ->
        ResumeDialog(
            title = String.format(java.util.Locale.ROOT, tr("S%02dE%02d"), episode.season, episode.number) + " · " + episode.title,
            savedAt = savedPositions[episode.streamUrl] ?: 0L,
            onResume = { askEpisode = null; playEpisode(episode, false) },
            onRestart = { askEpisode = null; playEpisode(episode, true) },
            onDismiss = { askEpisode = null }
        )
    }
    DetailFrame(item, meta, onBack, below = { DetailExtras(catalog, item, meta, onOpen) }) {
        val list = seasons
        ActionButton("🎬  Trailer", Modifier.focusRequester(trailerFocus)) {
            val trailer = meta?.trailer
            openFullscreen {
                com.avio.player.ui.player.TrailerPlayerScreen(item.name, trailer, meta?.tmdbId, meta?.year, series = true) { openFullscreen(null) }
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            list == null && error != null -> Text(error!!, color = Az.Error)
            list == null -> com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
            list.isEmpty() -> Text(tr("Keine Folgen gefunden."), color = Az.Muted)
            else -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(list) { i, season ->
                        ActionButton("Staffel ${season.number}", primary = i == seasonIndex) { seasonIndex = i }
                    }
                }
                Spacer(Modifier.height(10.dp))
                val season = list[seasonIndex.coerceIn(0, list.size - 1)]
                if (catalog.isMediaServer) {
                    // Jellyfin/Emby/Plex: the whole season onto the device for offline viewing.
                    val context = androidx.compose.ui.platform.LocalContext.current
                    ActionButton("⬇  Staffel ${season.number} herunterladen") {
                        val count = season.episodes.count { e ->
                            com.avio.player.data.Downloads.start(
                                context, item.name,
                                String.format(java.util.Locale.ROOT, "S%02dE%02d", e.season, e.number) + " · " + e.title,
                                e.streamUrl, item.posterUrl
                            )
                        }
                        android.widget.Toast.makeText(
                            context, if (count > 0) "$count Folge(n) werden heruntergeladen – unter „Downloads“ im Menü" else tr("Schon heruntergeladen"),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    Spacer(Modifier.height(10.dp))
                }
                val last = SeriesMemory.lastEpisode[item.key]
                val focusKey = season.episodes.firstOrNull { it.key == last }?.key ?: season.episodes.firstOrNull()?.key
                season.episodes.forEach { episode ->
                    val at = savedPositions[episode.streamUrl] ?: 0L
                    FocusRow(modifier = if (episode.key == focusKey) Modifier.focusRequester(episodeFocus) else Modifier, onClick = {
                        if (at > 0L) askEpisode = episode else playEpisode(episode, false)
                    }) {
                        Text("${episode.number}", color = Az.Cyan, modifier = Modifier.width(36.dp))
                        Text(episode.title, color = Az.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        if (at > 0L) Text(clockText(at) + "  ", color = Az.AccentText, fontSize = 13.sp)
                        Text("▶", color = Az.Muted)
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/** Backdrop, poster and metadata, with [actions] under the text. */
@Composable
private fun DetailFrame(
    item: VodItem,
    meta: VodMeta?,
    onBack: () -> Unit,
    below: @Composable () -> Unit = {},
    actions: @Composable () -> Unit
) {
    val phoneFrame = com.avio.player.ui.isPhone(LocalContext.current)
    // The whole detail page sits in a floating glass card with rounded corners.
    Box(Modifier.fillMaxSize()
        .padding(start = if (phoneFrame) 8.dp else 12.dp, end = if (phoneFrame) 8.dp else 16.dp, top = 10.dp, bottom = 10.dp)
        .glassSurface(RoundedCornerShape(28.dp), 18.dp)
        .posterGlass(RoundedCornerShape(28.dp), strength = 0.55f)) {
        val backdrop = meta?.backdropUrl ?: item.posterUrl
        if (backdrop != null) {
            Box(Modifier.fillMaxSize().glassBackdrop(backdrop)) {
                NetImage(
                    backdrop, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    decodeWidth = 1280, decodeHeight = 720
                )
            }
            // Picture stays sharp; a wash keeps poster and text readable.
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Az.Bg.copy(alpha = 0.95f), Az.Bg.copy(alpha = 0.78f), Az.Bg.copy(alpha = 0.45f)))))
        }
        val phone = com.avio.player.ui.isPhone(LocalContext.current)
        Row(Modifier.fillMaxSize().padding(if (phone) 14.dp else 24.dp)) {
            NetImage(
                item.posterUrl,
                Modifier.width(if (phone) 104.dp else 180.dp).aspectRatio(2f / 3f).clip(Az.cardShape),
                contentScale = ContentScale.Crop,
                decodeWidth = 360, decodeHeight = 540
            )
            Spacer(Modifier.width(if (phone) 14.dp else 24.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ActionButton("←  Zurück", onClick = onBack)
                Spacer(Modifier.height(12.dp))
                Text(item.name, color = Az.Text, fontSize = if (phone) 21.sp else 28.sp, fontWeight = FontWeight.Bold)
                val chips = listOfNotNull(meta?.year, meta?.duration, meta?.genre, (meta?.rating ?: item.rating)?.let { "★ $it" })
                if (chips.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(chips.joinToString("  ·  "), color = Az.Muted, fontSize = 14.sp)
                }
                meta?.plot?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = Az.Text.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 21.sp)
                }
                meta?.director?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("Regie: $it", color = Az.Muted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(18.dp))
                actions()
                below()
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    // Expressive pill button; corners tighten when focused.
    com.avio.player.ui.PillButton(label, onClick, modifier, primary = primary)
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}


/** Last opened episode per series, so returning from the player lands on it. */
private object SeriesMemory {
    val lastEpisode = HashMap<String, String>()
}

/**
 * Opens the player only after the parental PIN when the title is in a locked
 * group or rated at/above the age limit (Settings → Jugendschutz).
 */
@Composable
private fun rememberParentalGuard(
    catalog: com.avio.player.data.VodCatalog,
    item: VodItem,
    meta: VodMeta?,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
): (@Composable () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    return { content ->
        scope.launch {
            val reason = com.avio.player.data.ParentalControl.reason(catalog, item, meta)
            com.avio.player.data.PinPrompt.ask(reason) { openFullscreen(content) }
        }
    }
}

/**
 * Moving between posters scrolls the grid so the focused row always sits at
 * the same height (a little below the top), instead of jumping by whatever
 * was missing to show it completely.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private val PosterPivot = object : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        if (size > containerSize) return offset
        val target = containerSize * 0.12f
        return offset - target
    }
}

/** Saved playback positions on this device by stream address; read again when [tick] changes. */
@Composable
private fun rememberSavedPositions(tick: Int): Map<String, Long> {
    val context = LocalContext.current
    val positions by androidx.compose.runtime.produceState(emptyMap<String, Long>(), tick) {
        if (tick > 0) kotlinx.coroutines.delay(400) // the player writes the last spot as it closes
        value = runCatching {
            com.avio.player.data.PlaybackHistoryRepository(context.applicationContext).all()
                .filter { it.positionMs > 0L }.associate { it.url to it.positionMs }
        }.getOrDefault(emptyMap())
    }
    return positions
}

private fun clockText(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    else String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** An episode stopped part-way: continue there or start over. */
@Composable
private fun ResumeDialog(title: String, savedAt: Long, onResume: () -> Unit, onRestart: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.frostedGlass().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(title, color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionButton("▶  " + tr("Weiterschauen ab") + " " + clockText(savedAt), Modifier.focusRequester(first), primary = true, onClick = onResume)
                ActionButton("↺  " + tr("Von vorne"), onClick = onRestart)
            }
        }
    }
}
