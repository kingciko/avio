package com.azeyn.player.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.azeyn.player.data.LiveCatalog
import com.azeyn.player.data.LiveChannel
import com.azeyn.player.data.LiveGroup
import com.azeyn.player.data.NowNext
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.NetImage

/** Survives leaving the screen for the full-screen player, so the group stays selected. */
class LiveTvState {
    var groupId by mutableStateOf<String?>(null)
}

/**
 * Live TV browser: groups on the left, channels as a list on the right with the
 * current programme. Moving onto a group shows its channels immediately.
 */
@Composable
fun LiveTvScreen(
    repository: PlaylistRepository,
    state: LiveTvState,
    openFullscreen: ((@Composable () -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var playlistsLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        playlist = runCatching { repository.all().firstOrNull() }.getOrNull()
        playlistsLoaded = true
    }

    val source = playlist
    if (source == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (playlistsLoaded) {
                Text("Füge zuerst unter Playlists eine Quelle hinzu.", color = Az.Muted)
            } else {
                CircularProgressIndicator(color = Az.Cyan)
            }
        }
        return
    }

    val catalog = remember(source.id) { LiveCatalog(context, source) }
    var groups by remember(source.id) { mutableStateOf<List<LiveGroup>>(emptyList()) }
    var channels by remember(source.id) { mutableStateOf<List<LiveChannel>>(emptyList()) }
    var loading by remember(source.id) { mutableStateOf(true) }
    var error by remember(source.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(source.id) {
        loading = true
        error = null
        try {
            groups = catalog.groups()
        } catch (e: Exception) {
            error = e.message ?: "Sender konnten nicht geladen werden."
        }
        loading = false
    }
    LaunchedEffect(source.id, state.groupId, loading) {
        if (!loading && error == null) {
            channels = runCatching { catalog.channels(state.groupId) }.getOrDefault(emptyList())
        }
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Az.Cyan)
                Text("Sender werden geladen …", color = Az.Muted)
            }
        }
        return
    }
    val message = error
    if (message != null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(message, color = Az.Error)
        }
        return
    }

    val selectedGroupFocus = remember { FocusRequester() }
    val allGroups = remember(groups) { listOf<LiveGroup?>(null) + groups }

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.width(250.dp).fillMaxHeight().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(allGroups) { _, group ->
                val id = group?.id
                val isSelected = id == state.groupId
                FocusRow(
                    onClick = { state.groupId = id },
                    modifier = if (isSelected) Modifier.focusRequester(selectedGroupFocus) else Modifier,
                    selected = isSelected,
                    onFocused = { state.groupId = id }
                ) {
                    Text(
                        group?.name ?: "Alle Sender",
                        color = if (isSelected) Az.Cyan else androidx.compose.ui.graphics.Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (channels.isEmpty()) {
                item { Text("Keine Sender in dieser Gruppe.", color = Az.Muted, modifier = Modifier.padding(16.dp)) }
            }
            itemsIndexed(channels) { index, channel ->
                FocusRow(
                    onClick = {
                        val list = channels
                        val groupId = state.groupId
                        val content: @Composable () -> Unit = {
                            LivePlayerScreen(
                                catalog = catalog,
                                groups = groups,
                                initialChannels = list,
                                initialIndex = index,
                                initialGroupId = groupId,
                                onClose = { openFullscreen(null) }
                            )
                        }
                        openFullscreen(content)
                    },
                    // Left from a channel goes back to the selected group, not the nearest one.
                    modifier = Modifier.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                            runCatching { selectedGroupFocus.requestFocus() }.isSuccess
                        } else {
                            false
                        }
                    }
                ) {
                    Text("${index + 1}", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.width(44.dp))
                    NetImage(channel.logoUrl, Modifier.size(46.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            channel.name,
                            color = androidx.compose.ui.graphics.Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (catalog.hasEpg) NowLine(catalog, channel)
                    }
                }
            }
        }
    }
}

/** "On now" title with a thin progress bar for one channel row. */
@Composable
private fun NowLine(catalog: LiveCatalog, channel: LiveChannel) {
    val info by produceState<NowNext?>(initialValue = null, channel.key) {
        value = catalog.nowNext(channel)
    }
    val now = info?.now
    if (now == null) {
        Text("Keine Programminfo", color = Az.Muted, fontSize = 12.sp, maxLines = 1)
        return
    }
    val total = (now.endMs - now.startMs).coerceAtLeast(1L)
    val fraction = ((System.currentTimeMillis() - now.startMs).toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Text(now.title, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    LinearProgressIndicator(
        progress = { fraction },
        modifier = Modifier.fillMaxWidth().height(3.dp),
        color = Az.Cyan,
        trackColor = Az.Elevated
    )
}
