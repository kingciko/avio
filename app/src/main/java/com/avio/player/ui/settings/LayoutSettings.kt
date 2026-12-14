package com.avio.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.Catalogs
import com.avio.player.data.ContentFilter
import com.avio.player.data.ContentLayout
import com.avio.player.data.LiveChannel
import com.avio.player.data.LiveGroup
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.ui.Az
import com.avio.player.ui.TvTextField
import com.avio.player.ui.tr

/** State of the ordering pages; kept outside composition so sub-pages do not lose it. */
private class OrderState {
    var moving by mutableStateOf<String?>(null)
}

/**
 * Playlists → Sender & Gruppen: own order and names for the live groups,
 * own order of the channels inside a group.
 */
@Composable
internal fun LayoutManager() {
    val context = LocalContext.current
    val nav = LocalSettingsNav.current
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    var playlist by remember { mutableStateOf<PlaylistConfig?>(null) }
    LaunchedEffect(Unit) {
        playlists = runCatching { PlaylistRepository(context.applicationContext).all() }.getOrDefault(emptyList())
            .filter { it.kind != "JELLYFIN" && it.kind != "EMBY" && it.kind != "PLEX" }
        playlist = playlists.firstOrNull()
    }
    SettingsCard("Sender & Gruppen", "Eigene Reihenfolge und Namen für Live-Gruppen und Sender.") {
        val p = playlist
        if (p == null) {
            Text(tr("Füge zuerst eine Playlist hinzu."), color = Az.Muted, fontSize = 13.sp)
            return@SettingsCard
        }
        if (playlists.size > 1) SelectSetting("Playlist", playlists, p, { it.name }) { playlist = it }
        val v = ContentFilter.version
        SwitchSetting("Smarte Gruppen", remember(p.id, v) { ContentLayout.smartGroups(p.id) },
            "Erkennt deutsche, österreichische, Schweizer, türkische, italienische, britische und spanische Sender und ordnet sie zusätzlich in Gruppen wie „Deutschland › Sky Bundesliga“, „Türkei › Ulusal“ oder „Italien › Rai“."
        ) { ContentLayout.setSmartGroups(p.id, it) }
        SwitchSetting("Länderkürzel entfernen", remember(p.id, v) { ContentLayout.cleanNames(p.id) },
            "„DE: Sat.1“ oder „|DE| Sat.1“ wird zu „Sat.1“."
        ) { ContentLayout.setCleanNames(p.id, it) }
        SwitchSetting("Saubere Senderlogos", remember(v) { ContentLayout.cleanLogos() },
            "Bekannte Sender bekommen ein Logo mit durchsichtigem Hintergrund aus einer freien Logo-Sammlung (tv-logo/tv-logos)."
        ) { ContentLayout.setCleanLogos(it) }
        ActionField("Gruppen ordnen & umbenennen") {
            val st = OrderState()
            nav?.push(tr("Gruppen ordnen"), "Gruppen ordnen & umbenennen") { GroupOrderPage(p, st) }
        }
        ActionField("Eigene Ordnung zurücksetzen") { ContentLayout.reset(p.id) }
    }
}

@Composable
private fun GroupOrderPage(p: PlaylistConfig, st: OrderState) {
    val context = LocalContext.current
    val nav = LocalSettingsNav.current
    var groups by remember { mutableStateOf<List<LiveGroup>?>(null) }
    LaunchedEffect(ContentFilter.version) {
        groups = runCatching { Catalogs.live(context, p).orderedGroups() }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val moving = st.moving
        Text(
            if (moving == null) tr("OK auf eine Gruppe: verschieben, umbenennen oder Sender ordnen.")
            else tr("Ziel wählen und OK drücken – die Gruppe wird dort eingefügt."),
            color = if (moving == null) Az.Muted else Az.AccentText, fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        val list = groups ?: return@Column com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
        if (list.isEmpty()) Text(tr("Keine Gruppen."), color = Az.Muted, fontSize = 13.sp)
        list.forEachIndexed { index, g ->
            key(g.id) {
                val custom = ContentLayout.groupName(p.id, g.id)
                val mark = when {
                    g.id == moving -> "⇅"
                    custom != null -> "✎"
                    else -> "›"
                }
                SettingField(custom ?: g.name, if (custom != null) g.name else "", arrow = mark,
                    valueColor = Az.Muted) {
                    val m = st.moving
                    if (m != null) {
                        val ids = list.map { it.id }.toMutableList()
                        ids.remove(m)
                        ids.add(index.coerceAtMost(ids.size), m)
                        st.moving = null
                        ContentLayout.setGroupOrder(p.id, ids)
                    } else {
                        nav?.push(custom ?: g.name, null) { GroupActions(p, g, st) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupActions(p: PlaylistConfig, g: LiveGroup, st: OrderState) {
    val nav = LocalSettingsNav.current
    val custom = ContentLayout.groupName(p.id, g.id)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ActionField("Verschieben") { st.moving = g.id; nav?.pop() }
        ActionField("Umbenennen") { nav?.push(tr("Umbenennen"), null) { RenamePage(p, g) } }
        ActionField("Sender ordnen") {
            val cs = OrderState()
            nav?.push(custom ?: g.name, null) { ChannelOrderPage(p, g, cs) }
        }
        if (custom != null) ActionField("Originalname", g.name) { ContentLayout.renameGroup(p.id, g.id, null); nav?.pop() }
    }
}

@Composable
private fun RenamePage(p: PlaylistConfig, g: LiveGroup) {
    val nav = LocalSettingsNav.current
    var name by remember { mutableStateOf(ContentLayout.groupName(p.id, g.id) ?: g.name) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TvTextField(name, { name = it }, tr("Neuer Name"), keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
        ActionField("Speichern") {
            ContentLayout.renameGroup(p.id, g.id, name.takeIf { it.isNotBlank() && it.trim() != g.name })
            nav?.pop(); nav?.pop()
        }
    }
}

@Composable
private fun ChannelOrderPage(p: PlaylistConfig, g: LiveGroup, st: OrderState) {
    val context = LocalContext.current
    var channels by remember { mutableStateOf<List<LiveChannel>?>(null) }
    LaunchedEffect(ContentFilter.version) {
        channels = runCatching { Catalogs.live(context, p).channels(g.id) }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val moving = st.moving
        Text(
            if (moving == null) tr("OK auf einen Sender, dann OK auf den neuen Platz.")
            else tr("Ziel wählen und OK drücken – der Sender wird dort eingefügt."),
            color = if (moving == null) Az.Muted else Az.AccentText, fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        val list = channels ?: return@Column com.avio.player.ui.ExpressiveLoading(color = Az.Cyan)
        if (list.isEmpty()) Text(tr("Keine Sender."), color = Az.Muted, fontSize = 13.sp)
        list.forEachIndexed { index, c ->
            key(c.key, index) {
                SettingField("${index + 1}.  ${c.name}", "", arrow = if (c.key == moving) "⇅" else "") {
                    val m = st.moving
                    if (m == null) st.moving = c.key
                    else {
                        val keys = list.map { it.key }.distinct().toMutableList()
                        keys.remove(m)
                        keys.add(index.coerceAtMost(keys.size), m)
                        st.moving = null
                        ContentLayout.setChannelOrder(p.id, g.id, keys)
                    }
                }
            }
        }
    }
}
