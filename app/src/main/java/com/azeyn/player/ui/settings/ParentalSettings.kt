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
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.PinDialog

/** Asks for the parental PIN first when one is set. */
private val pinGuard: (() -> Unit) -> Unit = { action ->
    val reason = if (ParentalControl.hasPin) "PIN für den Jugendschutz" else null
    com.azeyn.player.data.PinPrompt.ask(reason) { action() }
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
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    var section by remember { mutableStateOf(ContentFilter.LIVE) }
    var groups by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var unlocked by remember { mutableStateOf(!ParentalControl.hasPin) }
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

    SettingsCard(
        "Gruppen",
        "Ausgeblendete Gruppen verschwinden überall (auch aus Suche und Home), z. B. 18+ Kanäle. Gruppen „Mit PIN“ bleiben sichtbar, starten aber nur mit der Eltern-PIN."
    ) {
        val p = playlist
        if (p == null) {
            Text(tr("Füge zuerst eine Playlist hinzu."), color = Az.Muted, fontSize = 13.sp)
            return@SettingsCard
        }
        if (!unlocked) {
            ActionField("Gruppen bearbeiten", tr("PIN nötig")) { pinGuard { unlocked = true } }
            return@SettingsCard
        }
        val sections = listOf(ContentFilter.LIVE to "Live TV", ContentFilter.MOVIES to "Filme", ContentFilter.SERIES to "Serien")
        SettingsGrid(minWidth = 260.dp, cards = listOf<@Composable () -> Unit>(
            { SelectSetting("Playlist", playlists, p, { it.name }) { playlist = it } },
            { SelectSetting("Bereich", sections.map { it.first }, section, { id -> tr(sections.first { it.first == id }.second) }) { section = it } }
        ))
        val list = groups
        if (list == null) {
            CircularProgressIndicator(color = Az.Cyan)
            return@SettingsCard
        }
        if (list.isEmpty()) Text(tr("Keine Gruppen."), color = Az.Muted, fontSize = 13.sp)
        // Two or three columns of groups on wide screens.
        SettingsGrid(minWidth = 280.dp, cards = list.chunked(((list.size + 2) / 3).coerceAtLeast(1)).map { chunk ->
            @Composable {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    chunk.forEach { (id, name) ->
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
        })
    }
}
