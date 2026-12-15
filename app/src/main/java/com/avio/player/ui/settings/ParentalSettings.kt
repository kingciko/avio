package com.avio.player.ui.settings

import com.avio.player.ui.tr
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
import com.avio.player.data.Catalogs
import com.avio.player.data.ContentFilter
import com.avio.player.data.GroupState
import com.avio.player.data.ParentalControl
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.VodKind
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import com.avio.player.ui.PinDialog

/** Asks for the parental PIN first when one is set. */
private val pinGuard: (() -> Unit) -> Unit = { action ->
    val reason = if (ParentalControl.hasPin) "PIN für den Jugendschutz" else null
    com.avio.player.data.PinPrompt.ask(reason) { action() }
}

/** Allgemein → Jugendschutz: parental PIN and age limit (changes need the PIN). */
@Composable
internal fun ParentalSettings(onMessage: (String) -> Unit) {
    // Step of setting a new PIN: null, "new" (first entry) or "confirm".
    var setup by remember { mutableStateOf<String?>(null) }
    var firstPin by remember { mutableStateOf("") }
    var actions by remember { mutableStateOf(false) }

    SettingField("Eltern-PIN", if (ParentalControl.hasPin) tr("Aktiv") else tr("Aus")) {
        if (!ParentalControl.hasPin) setup = "new" else pinGuard { actions = true }
    }
    if (actions) ChoiceDialog(
        title = "Eltern-PIN",
        options = listOf("change", "lock", "remove"),
        selected = { false },
        label = { when (it) { "change" -> tr("PIN ändern"); "lock" -> tr("Jetzt sperren"); else -> tr("PIN entfernen") } },
        hint = { when (it) { "lock" -> "PIN wieder verlangen"; "remove" -> "Jugendschutz aus"; else -> null } },
        onDismiss = { actions = false }
    ) {
        when (it) {
            "change" -> setup = "new"
            "lock" -> { ParentalControl.lockNow(); onMessage(tr("Gesperrt – die PIN wird wieder verlangt.")) }
            else -> { ParentalControl.removePin(); onMessage(tr("Eltern-PIN entfernt.")) }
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
    SelectSetting(
        "Altersfreigabe", ParentalControl.limits, ParentalControl.ageLimit,
        { if (it == 0) tr("Aus") else tr("ab") + " $it" },
        description = "Ab welcher Freigabe (FSK) die PIN verlangt wird. Titel ohne bekannte Freigabe sind nicht gesperrt.",
        guard = pinGuard
    ) { ParentalControl.changeAgeLimit(it) }
}

/**
 * Playlists → Gruppen: which Live TV / Filme / Serien groups are shown.
 * OK on a group switches Sichtbar → Mit PIN → Ausgeblendet (needs the PIN when set).
 */
@Composable
internal fun GroupManager() {
    val context = LocalContext.current
    val nav = LocalSettingsNav.current
    var playlists by remember { mutableStateOf<List<PlaylistConfig>?>(null) }
    LaunchedEffect(Unit) {
        playlists = runCatching { PlaylistRepository(context.applicationContext).all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
    }
    SettingsCard(
        "Gruppenverwaltung",
        "Welche Gruppen sichtbar, mit PIN geschützt oder ausgeblendet sind. Ausgeblendete Gruppen verschwinden überall (auch aus Suche und Home), z. B. 18+ Kanäle."
    ) {
        val list = playlists ?: return@SettingsCard
        if (list.isEmpty()) {
            Text(tr("Füge zuerst eine Playlist hinzu."), color = Az.Muted, fontSize = 13.sp)
            return@SettingsCard
        }
        ActionField("Gruppenverwaltung öffnen") {
            val open = { nav?.push(tr("Gruppenverwaltung"), "Gruppenverwaltung öffnen") { GroupManagerPage(list) } }
            if (ParentalControl.hasPin) pinGuard { open() } else open()
        }
    }
}

/** Own page: playlist and section on top, then every group with its state (OK switches it). */
@Composable
private fun GroupManagerPage(playlists: List<PlaylistConfig>) {
    val context = LocalContext.current
    var playlist by remember { mutableStateOf(playlists.first()) }
    var section by remember { mutableStateOf(ContentFilter.LIVE) }
    var groups by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    LaunchedEffect(playlist, section) {
        val p = playlist
        groups = null
        groups = runCatching {
            when (section) {
                ContentFilter.LIVE -> Catalogs.live(context, p).allGroups().map { it.id to it.name }
                ContentFilter.MOVIES -> Catalogs.vod(context, p, VodKind.MOVIES).allGroups().map { it.id to it.name }
                else -> Catalogs.vod(context, p, VodKind.SERIES).allGroups().map { it.id to it.name }
            }
        }.getOrDefault(emptyList())
    }
    val p = playlist
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            tr("OK auf eine Gruppe wechselt: Sichtbar → Mit PIN → Ausgeblendet. „Mit PIN“ startet nur mit der Eltern-PIN."),
            color = Az.Muted, fontSize = 13.sp
        )
        val sections = listOf(ContentFilter.LIVE to "Live TV", ContentFilter.MOVIES to "Filme", ContentFilter.SERIES to "Serien")
        SettingsGrid(minWidth = 260.dp, cards = listOf<@Composable () -> Unit>(
            { if (playlists.size > 1) SelectSetting("Playlist", playlists, p, { it.name }) { playlist = it } },
            { SelectSetting("Bereich", sections.map { it.first }, section, { id -> tr(sections.first { it.first == id }.second) }) { section = it } }
        ))
        // Order of the groups: as the playlist sends them, A–Z, or own order.
        val nav = LocalSettingsNav.current
        val sort = ContentFilter.version.let { com.avio.player.data.ContentLayout.groupSort(p.id, section) }
        val sorts = listOf(
            com.avio.player.data.ContentLayout.GroupSort.ORIGINAL to "Wie in der Playlist",
            com.avio.player.data.ContentLayout.GroupSort.ALPHA to "Alphabetisch",
            com.avio.player.data.ContentLayout.GroupSort.CUSTOM to "Eigene Reihenfolge"
        )
        SelectSetting("Sortierung", sorts.map { it.first }, sort, { s -> tr(sorts.first { it.first == s }.second) }) {
            com.avio.player.data.ContentLayout.setGroupSort(p.id, section, it)
        }
        if (sort == com.avio.player.data.ContentLayout.GroupSort.CUSTOM && section == ContentFilter.LIVE) {
            ActionField("Gruppen selbst sortieren") {
                val st = OrderState()
                nav?.push(tr("Gruppen ordnen"), "Gruppen ordnen & umbenennen") { GroupOrderPage(p, st) }
            }
        }
        val list = groups
        if (list == null) {
            com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
            return@Column
        }
        if (list.isEmpty()) Text(tr("Keine Gruppen."), color = Az.Muted, fontSize = 13.sp)
        list.forEach { (id, name) ->
            val state = ContentFilter.version.let { ContentFilter.state(p.id, section, id) }
            FocusRow(onClick = {
                val next = GroupState.entries[(state.ordinal + 1) % GroupState.entries.size]
                if (next == GroupState.LOCKED && !ParentalControl.hasPin) {
                    // Without a PIN "locked" would not protect anything: skip to hidden.
                    ContentFilter.set(p.id, section, id, GroupState.HIDDEN)
                } else ContentFilter.set(p.id, section, id, next)
            }) {
                Text(name, color = if (state == GroupState.HIDDEN) Az.Muted else Az.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    tr(state.label),
                    color = when (state) { GroupState.VISIBLE -> Az.Muted; GroupState.LOCKED -> Az.Cyan; GroupState.HIDDEN -> Az.Error },
                    fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                )
            }
        }
    }
}
