package com.azeyn.player.ui.settings

import com.azeyn.player.ui.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.Catalogs
import com.azeyn.player.data.ContentFilter
import com.azeyn.player.data.GroupState
import com.azeyn.player.data.ParentalControl
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.VodKind
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.ChoiceTile
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.PinDialog
import com.azeyn.player.ui.TvPill
import java.util.Locale

@Composable
private fun Header(title: String) {
    Text(tr(title).uppercase(Locale.getDefault()), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)
    )
}

/** Settings → Jugendschutz: parental PIN, age limit and which groups are shown. */
@Composable
internal fun ParentalSettings(onMessage: (String) -> Unit) {
    // Step of setting a new PIN: null, "new" (first entry) or "confirm".
    var setup by remember { mutableStateOf<String?>(null) }
    var firstPin by remember { mutableStateOf("") }

    Header("Eltern-PIN")
    Text(
        tr("Mit PIN: Filme und Serien ab der gewählten Altersfreigabe (FSK) und gesperrte Gruppen starten erst nach Eingabe der PIN. ") +
            "Nach der richtigen PIN ist 10 Minuten lang alles frei.",
        color = Az.Muted, fontSize = 13.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!ParentalControl.hasPin) {
            ChoiceTile("PIN festlegen", "4 Ziffern") { setup = "new" }
        } else {
            ChoiceTile("PIN ändern") { setup = "new" }
            ChoiceTile("PIN entfernen", "Jugendschutz aus") {
                ParentalControl.removePin(); onMessage(tr("Eltern-PIN entfernt."))
            }
            ChoiceTile("Jetzt sperren", "PIN wieder verlangen") {
                ParentalControl.lockNow(); onMessage(tr("Gesperrt – die PIN wird wieder verlangt."))
            }
        }
    }
    when (setup) {
        "new" -> PinDialog("Neue PIN", "4 Ziffern eingeben", onDismiss = { setup = null }) { pin ->
            firstPin = pin; setup = "confirm"; true
        }
        "confirm" -> PinDialog("PIN bestätigen", "Dieselbe PIN noch einmal", onDismiss = { setup = null }) { pin ->
            if (pin == firstPin) {
                ParentalControl.setPin(pin); setup = null; onMessage(tr("Eltern-PIN gespeichert."))
                true
            } else false
        }
    }

    Header("Altersfreigabe")
    Text(tr("Ab welcher FSK-Freigabe die PIN verlangt wird. Titel ohne bekannte Freigabe sind nicht gesperrt."), color = Az.Muted, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ParentalControl.limits.forEach { limit ->
            ChoiceTile(if (limit == 0) "Aus" else "ab $limit", selected = limit == ParentalControl.ageLimit) {
                ParentalControl.changeAgeLimit(limit)
            }
        }
    }

    GroupManager()
}

/** Live TV / Filme / Serien groups: OK switches Sichtbar → Mit PIN → Ausgeblendet. */
@Composable
private fun GroupManager() {
    val context = LocalContext.current
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var section by remember { mutableStateOf(ContentFilter.LIVE) }
    var groups by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    LaunchedEffect(Unit) {
        playlists = runCatching { PlaylistRepository(context.applicationContext).all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
        playlist = playlists.firstOrNull()
    }
    LaunchedEffect(playlist, section) {
        val p = playlist ?: return@LaunchedEffect
        groups = null
        groups = runCatching {
            when (section) {
                ContentFilter.LIVE -> Catalogs.live(context, p).allGroups().map { it.id to it.name }
                ContentFilter.MOVIES -> Catalogs.vod(context, p, VodKind.MOVIES).allGroups().map { it.id to it.name }
                else -> Catalogs.vod(context, p, VodKind.SERIES).allGroups().map { it.id to it.name }
            }
        }.getOrDefault(emptyList())
    }

    Header("Gruppen")
    Text(
        tr("Ausgeblendete Gruppen verschwinden überall (auch aus Suche und Home), z. B. 18+ Kanäle. ") +
            "Gruppen „Mit PIN“ bleiben sichtbar, starten aber nur mit der Eltern-PIN.",
        color = Az.Muted, fontSize = 13.sp
    )
    val p = playlist
    if (p == null) {
        Text(tr("Füge zuerst eine Playlist hinzu."), color = Az.Muted, fontSize = 13.sp)
        return
    }
    if (playlists.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
            playlists.forEach { pl -> TvPill(pl.name, selected = pl.id == p.id) { playlist = pl } }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        listOf(ContentFilter.LIVE to "Live TV", ContentFilter.MOVIES to "Filme", ContentFilter.SERIES to "Serien").forEach { (id, label) ->
            TvPill(label, selected = id == section) { section = id }
        }
    }
    val list = groups
    if (list == null) {
        CircularProgressIndicator(color = Az.Cyan)
        return
    }
    if (list.isEmpty()) Text(tr("Keine Gruppen."), color = Az.Muted, fontSize = 13.sp)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        list.forEach { (id, name) ->
            val state = ContentFilter.version.let { ContentFilter.state(p.id, section, id) }
            FocusRow(onClick = {
                val next = GroupState.entries[(state.ordinal + 1) % GroupState.entries.size]
                if (next == GroupState.LOCKED && !ParentalControl.hasPin) {
                    // Without a PIN "locked" would not protect anything: skip to hidden.
                    ContentFilter.set(p.id, section, id, GroupState.HIDDEN)
                } else ContentFilter.set(p.id, section, id, next)
            }) {
                Text(name, color = if (state == GroupState.HIDDEN) Az.Muted else Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    tr(state.label),
                    color = when (state) { GroupState.VISIBLE -> Az.Muted; GroupState.LOCKED -> Az.Cyan; GroupState.HIDDEN -> Az.Error },
                    fontSize = 13.sp
                )
            }
        }
    }
}
