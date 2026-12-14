package com.avio.player.ui.live

import com.avio.player.ui.frostedGlass
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.avio.player.data.LiveCatalog
import com.avio.player.data.LiveChannel
import com.avio.player.data.LiveGroup
import com.avio.player.playback.PlayerFactory
import com.avio.player.ui.Az
import com.avio.player.ui.DevicePerf
import com.avio.player.ui.FocusRow
import com.avio.player.ui.tr
import kotlinx.coroutines.delay

/**
 * Several live channels at once: 2 side by side, 3–4 in a 2×2 grid
 * (weak boxes: 2 at most). The focused tile plays the sound; OK opens a
 * small menu (change channel, full screen, remove). Back returns to full
 * screen with the channel that had the sound.
 */
@Composable
fun MultiviewScreen(
    catalog: LiveCatalog,
    groups: List<LiveGroup>,
    first: LiveChannel,
    onClose: (LiveChannel?) -> Unit
) {
    val context = LocalContext.current
    val max = remember { if (DevicePerf.constrained(context)) 2 else 4 }
    val slots = remember { mutableStateListOf(first) }
    // One player per slot position; the first one holds the audio focus for the app.
    val players = remember { mutableStateListOf<ExoPlayer>() }
    var audio by remember { mutableIntStateOf(0) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    /** Slot the picker fills: an index of [slots], or slots.size for a new tile. */
    var pickFor by remember { mutableStateOf<Int?>(null) }
    val tileFocus = remember { List(4) { FocusRequester() } }
    var refocus by remember { mutableIntStateOf(-1) }

    fun playerAt(i: Int): ExoPlayer {
        while (players.size <= i) {
            players.add(PlayerFactory.create(context, live = true, preview = true, audioFocus = players.isEmpty()))
        }
        return players[i]
    }

    DisposableEffect(Unit) { onDispose { players.forEach { it.release() } } }
    LaunchedEffect(audio, slots.size) {
        players.forEachIndexed { i, p -> p.volume = if (i == audio) 1f else 0f }
    }
    LaunchedEffect(refocus) {
        if (refocus < 0) return@LaunchedEffect
        repeat(10) { delay(40); runCatching { tileFocus[refocus.coerceIn(0, 3)].requestFocus() } }
        refocus = -1
    }
    LaunchedEffect(Unit) { refocus = 0 }

    fun remove(i: Int) {
        if (slots.size <= 1) return
        slots.removeAt(i)
        // Players follow the slots: the removed one stops, the others shift up.
        players.getOrNull(i)?.let { players.removeAt(i); it.release() }
        audio = audio.coerceAtMost(slots.size - 1)
        refocus = audio
    }

    BackHandler {
        when {
            pickFor != null -> { val t = pickFor ?: 0; pickFor = null; refocus = t.coerceAtMost(slots.size) }
            menuFor != null -> { val t = menuFor ?: 0; menuFor = null; refocus = t }
            else -> onClose(slots.getOrNull(audio))
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val cells = slots.size + if (slots.size < max) 1 else 0
        val rows = if (cells <= 2) listOf(0 until cells) else listOf(0 until 2, 2 until cells)
        Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEach { range ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    range.forEach { i ->
                        if (i < slots.size) {
                            key(i, slots[i].streamUrl) {
                                Tile(slots[i], playerAt(i), i == audio, tileFocus[i],
                                    onFocused = { audio = i }, onClick = { menuFor = i })
                            }
                        } else AddTile(tileFocus[i]) { pickFor = slots.size }
                    }
                    // A lone tile in the last row keeps its size.
                    if (rows.size > 1 && range.count() == 1) Box(Modifier.weight(1f))
                }
            }
        }

        menuFor?.let { i ->
            val ch = slots.getOrNull(i) ?: return@let
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { delay(30); runCatching { first.requestFocus() } }
            Column(
                Modifier.align(Alignment.Center).width(340.dp)
                    .frostedGlass().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(ch.name, color = Az.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
                FocusRow(onClick = { menuFor = null; onClose(ch) }, modifier = Modifier.focusRequester(first)) {
                    Text(tr("Vollbild"), color = Az.Text)
                }
                FocusRow(onClick = { menuFor = null; pickFor = i }) { Text(tr("Sender wechseln"), color = Az.Text) }
                if (slots.size > 1) FocusRow(onClick = { menuFor = null; remove(i) }) { Text(tr("Entfernen"), color = Az.Text) }
            }
        }

        pickFor?.let { target ->
            ChannelPicker(catalog, groups, slots.getOrNull(target)?.groupId ?: first.groupId) { ch ->
                pickFor = null
                if (target < slots.size) slots[target] = ch else slots.add(ch)
                audio = target
                refocus = target
            }
        }
    }
}

@Composable
private fun RowScope.Tile(
    channel: LiveChannel,
    player: ExoPlayer,
    withSound: Boolean,
    focus: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(channel.streamUrl) {
        player.setMediaItem(PlayerFactory.liveItem(channel.streamUrl))
        player.prepare()
        player.playWhenReady = true
    }
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.weight(1f).fillMaxHeight()
            .border(if (focused) 1.5.dp else 0.dp, if (focused) Color.White.copy(alpha = 0.8f) else Color.Transparent, shape)
            .padding(3.dp)
            .background(Color(0xFF0A0A0A), shape)
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
            .clickable(onClick = onClick)
            .focusable()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    this.player = player
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                }
            },
            update = { it.player = player },
            onRelease = { it.player = null }
        )
        Row(
            Modifier.align(Alignment.BottomStart).padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (withSound) Text("🔊  ", fontSize = 12.sp)
            Text(channel.name, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RowScope.AddTile(focus: FocusRequester, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.weight(1f).fillMaxHeight()
            .border(1.dp, if (focused) Color.White.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.15f), shape)
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .focusable(),
        contentAlignment = Alignment.Center
    ) {
        Text("+  " + tr("Sender hinzufügen"), color = if (focused) Color.White else Az.Muted, fontSize = 16.sp)
    }
}

/** Groups on the left, their channels on the right. */
@Composable
private fun ChannelPicker(catalog: LiveCatalog, groups: List<LiveGroup>, startGroup: String?, onPick: (LiveChannel) -> Unit) {
    var groupId by remember { mutableStateOf(startGroup ?: groups.firstOrNull { it.id != LiveCatalog.FAVORITES_GROUP }?.id) }
    var channels by remember { mutableStateOf<List<LiveChannel>>(emptyList()) }
    val firstChannel = remember { FocusRequester() }
    var focusChannels by remember { mutableIntStateOf(1) }
    LaunchedEffect(groupId) {
        channels = runCatching { catalog.channels(groupId) }.getOrDefault(emptyList())
    }
    LaunchedEffect(focusChannels, channels) {
        if (focusChannels == 0 || channels.isEmpty()) return@LaunchedEffect
        repeat(8) { delay(40); runCatching { firstChannel.requestFocus() } }
        focusChannels = 0
    }
    Row(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        LazyColumn(Modifier.width(280.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(groups, key = { i, g -> "$i|${g.id}" }) { _, g ->
                FocusRow(onClick = { groupId = g.id; focusChannels++ }, selected = g.id == groupId,
                    onFocused = { groupId = g.id }) {
                    Text(tr(g.name), color = Az.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(channels, key = { i, c -> "$i|${c.key}" }) { i, c ->
                FocusRow(onClick = { onPick(c) }, modifier = if (i == 0) Modifier.focusRequester(firstChannel) else Modifier) {
                    Text("${i + 1}", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.width(44.dp))
                    Text(c.name, color = Az.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
