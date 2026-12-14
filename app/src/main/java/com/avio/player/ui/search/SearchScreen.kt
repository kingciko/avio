package com.avio.player.ui.search

import com.avio.player.ui.tr
import com.avio.player.data.displayLogo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.VodCatalog
import com.avio.player.data.VodItem
import com.avio.player.data.VodKind
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.NetImage
import com.avio.player.ui.live.LivePlayerScreen
import kotlinx.coroutines.async
import kotlinx.coroutines.delay

private const val MAX_RESULTS = 25

/** Search across live channels, movies and series of the active playlist. */
@Composable
fun SearchScreen(
    repository: PlaylistRepository,
    onOpenMovie: (VodItem) -> Unit,
    onOpenSeries: (VodItem) -> Unit,
    /** A hit from a media server (Jellyfin / Emby, e.g. AIOStreams): opened in that server's section. */
    onOpenServer: (com.avio.player.data.MediaServerType, VodKind, VodItem) -> Unit = { _, _, _ -> },
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val tv = remember { com.avio.player.ui.isTvDevice(context) }
    var editing by remember { mutableStateOf(false) }
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var movies by remember { mutableStateOf<List<VodItem>>(emptyList()) }
    var series by remember { mutableStateOf<List<VodItem>>(emptyList()) }
    // Online hits of connected media servers: (server, kind) -> titles.
    var serverHits by remember { mutableStateOf<List<Triple<com.avio.player.data.MediaServerType, VodKind, List<VodItem>>>>(emptyList()) }

    LaunchedEffect(Unit) { playlist = runCatching { repository.all().firstOrNull() }.getOrNull() }
    val source = playlist
    val liveCatalog = remember(source?.id) { source?.let { com.avio.player.data.Catalogs.live(context, it) } }
    val movieCatalog = remember(source?.id) { source?.let { com.avio.player.data.Catalogs.vod(context, it, VodKind.MOVIES) } }
    val seriesCatalog = remember(source?.id) { source?.let { com.avio.player.data.Catalogs.vod(context, it, VodKind.SERIES) } }

    LaunchedEffect(query, source?.id) {
        val q = normalize(query)
        if (q.length < 2 || source == null) {
            live = emptyList(); movies = emptyList(); series = emptyList(); serverHits = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        busy = true
        val result = kotlinx.coroutines.coroutineScope {
            val liveJob = async(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { liveCatalog!!.channels(null).filter { normalize(it.name).contains(q) }.take(MAX_RESULTS) }
                    .getOrDefault(emptyList())
            }
            val movieJob = async(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { movieCatalog!!.items(null).filter { normalize(it.name).contains(q) }.take(MAX_RESULTS) }
                    .getOrDefault(emptyList())
            }
            val seriesJob = async(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { seriesCatalog!!.items(null).filter { normalize(it.name).contains(q) }.take(MAX_RESULTS) }
                    .getOrDefault(emptyList())
            }
            Triple(liveJob.await(), movieJob.await(), seriesJob.await())
        }
        live = result.first
        movies = result.second
        series = result.third
        busy = false
        // Media servers search on the server itself (AIOStreams: online in its catalogs).
        serverHits = kotlinx.coroutines.coroutineScope {
            com.avio.player.data.MediaServers.configs.entries
                .filter { it.key != com.avio.player.data.MediaServerType.PLEX }
                .flatMap { (type, server) ->
                    val whole = server.copy(id = type.id + "/")
                    listOf(VodKind.MOVIES, VodKind.SERIES).map { kind ->
                        async {
                            val hits = runCatching { com.avio.player.data.Catalogs.vod(context, whole, kind).search(query, MAX_RESULTS) }
                                .getOrDefault(emptyList())
                            Triple(type, kind, hits)
                        }
                    }
                }.map { it.await() }.filter { it.third.isNotEmpty() }
        }
    }

    // Voice search: the speech recogniser of the device (Google on Android TV), when there is one.
    val voiceIntent = remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, tr("Sender, Filme, Serien suchen"))
    }
    val canSpeak = remember { runCatching { voiceIntent.resolveActivity(context.packageManager) != null }.getOrDefault(false) }
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val text = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) { query = text; editing = false }
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
      androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text(tr("Sender, Filme, Serien suchen")) },
            singleLine = true,
            readOnly = tv && !editing,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { editing = false; focusManager.moveFocus(FocusDirection.Down) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Az.Accent,
                unfocusedBorderColor = Az.Outline,
                focusedTextColor = Az.Text,
                unfocusedTextColor = Az.Text,
                focusedLabelColor = Az.Accent,
                unfocusedLabelColor = Az.Muted,
                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                cursorColor = Az.Accent
            ),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(com.avio.player.ui.AzRadii.sm),
            // On a TV remote, up/down leave the field instead of moving the cursor.
            modifier = Modifier.weight(1f)
                .onFocusChanged { if (it.isFocused && tv && !editing) keyboard?.hide() }
                .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (tv && !editing) { editing = true; keyboard?.show(); true } else false
                    }
                    Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                    Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                    else -> false
                }
            }
        )
        if (canSpeak) {
            Spacer(Modifier.width(10.dp))
            FocusRow(onClick = { runCatching { voice.launch(voiceIntent) } }, modifier = Modifier.width(64.dp)) {
                Text("🎤", fontSize = 22.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
      }
        Spacer(Modifier.size(12.dp))
        when {
            source == null -> Text(tr("Füge zuerst unter Playlists eine Quelle hinzu."), color = Az.Muted)
            busy && live.isEmpty() && movies.isEmpty() && series.isEmpty() ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { com.avio.player.ui.ExpressiveLoading(color = Az.Cyan) }
            normalize(query).length < 2 -> Text(tr("Mindestens 2 Zeichen eingeben."), color = Az.Muted)
            live.isEmpty() && movies.isEmpty() && series.isEmpty() && serverHits.isEmpty() ->
                if (busy) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { com.avio.player.ui.ExpressiveLoading(color = Az.Cyan) }
                else Text(tr("Keine Treffer."), color = Az.Muted)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (live.isNotEmpty()) {
                    item { Header("Live TV") }
                    itemsIndexed(live, key = { i, x -> "l" + x.key + "#" + i }) { _, channel ->
                        ResultRow(channel.name, channel.displayLogo) {
                            val catalog = liveCatalog ?: return@ResultRow
                            openFullscreen {
                                LivePlayerScreen(
                                    catalog = catalog,
                                    groups = emptyList(),
                                    initialChannels = listOf(channel),
                                    initialIndex = 0,
                                    initialGroupId = null,
                                    onClose = { openFullscreen(null) }
                                )
                            }
                        }
                    }
                }
                if (movies.isNotEmpty()) {
                    item { Header("Filme") }
                    itemsIndexed(movies, key = { i, x -> "m" + x.key + "#" + i }) { _, movie -> ResultRow(movie.name, movie.posterUrl) { onOpenMovie(movie) } }
                }
                if (series.isNotEmpty()) {
                    item { Header("Serien") }
                    itemsIndexed(series, key = { i, x -> "s" + x.key + "#" + i }) { _, show -> ResultRow(show.name, show.posterUrl) { onOpenSeries(show) } }
                }
                serverHits.forEach { (type, kind, hits) ->
                    item(key = "h_" + type.id + kind.name) { Header(tr(if (kind == VodKind.MOVIES) "Filme" else "Serien") + " · " + type.label) }
                    itemsIndexed(hits, key = { i, x -> type.id + kind.name + x.key + "#" + i }) { _, hit ->
                        ResultRow(hit.name, hit.posterUrl) { onOpenServer(type, kind, hit) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(tr(text).uppercase(), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp))
}

@Composable
private fun ResultRow(title: String, imageUrl: String?, onClick: () -> Unit) {
    FocusRow(onClick = onClick) {
        NetImage(imageUrl, Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = Az.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

private fun normalize(value: String): String = value.lowercase()
    .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
    .replace(Regex("[^a-z0-9]+"), " ").trim()
