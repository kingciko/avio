package com.avio.player.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.ChannelBackup
import com.avio.player.data.ChannelBackups
import com.avio.player.data.CustomLogos
import com.avio.player.data.ExtraEpg
import com.avio.player.data.LiveChannel
import com.avio.player.data.displayLogo
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.NetImage
import com.avio.player.ui.TvPill
import com.avio.player.ui.TvTextField
import com.avio.player.ui.focusSoon
import com.avio.player.ui.glassSurface
import com.avio.player.ui.tr

private enum class MenuPage { MAIN, LOGO, BACKUPS }

/**
 * Options for one channel (long press / Menu key in the channel list): favourite, the whole
 * group as favourites, own logo, and the copies of the channel in other playlists.
 */
@Composable
internal fun ChannelMenu(
    channel: LiveChannel,
    playlistId: String,
    favorite: Boolean,
    groupName: String?,
    onFavorite: () -> Unit,
    onGroupFavorites: (Boolean) -> Unit,
    onPlayBackup: (ChannelBackup) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    val first = remember { FocusRequester() }
    LaunchedEffect(page) { focusSoon(first) }
    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 520.dp).glassSurface(RoundedCornerShape(24.dp), 16.dp).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                NetImage(channel.displayLogo, Modifier.size(40.dp), ContentScale.Fit)
                Spacer(Modifier.width(12.dp))
                Text(channel.name, color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            when (page) {
                MenuPage.MAIN -> {
                    MenuItem(if (favorite) "★  " + tr("Aus Favoriten entfernen") else "☆  " + tr("Zu Favoriten"), Modifier.focusRequester(first)) {
                        onFavorite(); onDismiss()
                    }
                    if (groupName != null) {
                        MenuItem("★  " + tr("Ganze Gruppe zu Favoriten") + " · " + groupName) { onGroupFavorites(true); onDismiss() }
                        MenuItem("☆  " + tr("Ganze Gruppe aus Favoriten") + " · " + groupName) { onGroupFavorites(false); onDismiss() }
                    }
                    MenuItem("🖼  " + tr("Logo ändern")) { page = MenuPage.LOGO }
                    MenuItem("🔁  " + tr("Andere Quellen dieses Senders")) { page = MenuPage.BACKUPS }
                }
                MenuPage.LOGO -> {
                    var url by remember { mutableStateOf(CustomLogos.of(channel).orEmpty()) }
                    val options = listOfNotNull(
                        channel.logoUrl?.takeIf { it.isNotBlank() }?.let { tr("Logo der Playlist") to it },
                        ExtraEpg.logo(channel)?.let { tr("Logo aus dem TV-Guide") to it }
                    ).distinctBy { it.second }
                    options.forEachIndexed { i, (label, logo) ->
                        FocusRow(onClick = { CustomLogos.set(context, channel, logo); onDismiss() },
                            modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            NetImage(logo, Modifier.size(36.dp), ContentScale.Fit)
                            Spacer(Modifier.width(12.dp))
                            Text(label, color = Az.Text, fontSize = 14.sp)
                        }
                    }
                    TvTextField(url, { url = it }, tr("Bild-Adresse (https://…)"),
                        modifier = (if (options.isEmpty()) Modifier.focusRequester(first) else Modifier).fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvPill(tr("Übernehmen"), selected = true) {
                            if (url.startsWith("http://") || url.startsWith("https://")) { CustomLogos.set(context, channel, url); onDismiss() }
                        }
                        TvPill(tr("Zurücksetzen")) { CustomLogos.set(context, channel, null); onDismiss() }
                        TvPill(tr("Zurück")) { page = MenuPage.MAIN }
                    }
                }
                MenuPage.BACKUPS -> {
                    val list by produceState<List<ChannelBackup>?>(null) { value = ChannelBackups.find(context, playlistId, channel) }
                    when {
                        list == null -> Text(tr("Suche…"), color = Az.Muted, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
                        list!!.isEmpty() -> Text(tr("Keine anderen Quellen gefunden."), color = Az.Muted, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
                        else -> LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(list!!.withIndex().toList(), key = { it.index }) { (i, b) ->
                                FocusRow(onClick = { onPlayBackup(b); onDismiss() }, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                                    NetImage(b.channel.displayLogo, Modifier.size(32.dp), ContentScale.Fit)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(b.channel.name, color = Az.Text, fontSize = 14.sp, maxLines = 1)
                                        Text(b.playlist.name, color = Az.Muted, fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    TvPill(tr("Zurück"), modifier = if (list.isNullOrEmpty()) Modifier.focusRequester(first) else Modifier) { page = MenuPage.MAIN }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusRow(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Text(label, color = Az.Text, fontSize = 15.sp, maxLines = 1)
    }
}
