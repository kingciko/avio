package com.azeyn.player.ui.settings

import com.azeyn.player.ui.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import com.azeyn.player.data.CatalogSettings
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.data.PlaylistConfig
import com.azeyn.player.data.PlaylistRepository
import com.azeyn.player.data.RefreshMode
import com.azeyn.player.playback.PlaybackSettings
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings in five tabs. Each tab is a set of cards that sit side by side
 * when the screen is wide enough; choices open a small pop-up instead of
 * long rows of buttons.
 */
@Composable
fun AppSettingsScreen(
    onDataRefreshed: () -> Unit,
    onAddPlaylist: () -> Unit = {},
    onEditPlaylist: (PlaylistConfig) -> Unit = {},
    onDeletePlaylist: (String) -> Unit = {},
    playlistsVersion: Int = 0,
    @Suppress("UNUSED_PARAMETER") onBackdropChanged: () -> Unit = {}
) {
    var message by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(SettingsCategory.GENERAL) }
    val say: (String) -> Unit = { message = it }
    val content: @Composable () -> Unit = {
        when (category) {
            SettingsCategory.GENERAL -> GeneralTab(say)
            SettingsCategory.PLAYLISTS -> PlaylistsTab(onAddPlaylist, onEditPlaylist, onDeletePlaylist, playlistsVersion, onDataRefreshed, say)
            SettingsCategory.PLAYBACK -> PlaybackTab(say)
            SettingsCategory.LOOK -> LookTab()
            SettingsCategory.MEDIA -> MediaTab(say)
        }
    }
    if (Az.glassDesign) {
        GlassSettings(category, { category = it; message = null }, message, content)
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(tr("Einstellungen"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
            items(SettingsCategory.entries.size) { i ->
                val c = SettingsCategory.entries[i]
                com.azeyn.player.ui.TvPill(c.label, selected = c == category) { category = c; message = null }
            }
        }
        message?.let {
            Text(it, color = Az.Cyan, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().background(Az.Surface, RoundedCornerShape(4.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
        }
        content()
    }
}

/**
 * Glass design: categories on the left (symbol tile + name, white pill when
 * focused), the chosen category on the right. A choice with many options
 * opens as a sub-page on the right; Back returns to the row it came from.
 * On a narrow (upright) phone the categories sit in a row above the content.
 */
@Composable
private fun GlassSettings(
    category: SettingsCategory,
    onCategory: (SettingsCategory) -> Unit,
    message: String?,
    content: @Composable () -> Unit
) {
    val nav = remember { SettingsNav() }
    val categoryFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { com.azeyn.player.ui.focusSoon(categoryFocus) }
    LaunchedEffect(category) { nav.clear() }
    androidx.activity.compose.BackHandler(enabled = nav.stack.isNotEmpty()) { nav.pop() }
    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsNav provides nav) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 640.dp
            val right: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    val page = nav.stack.lastOrNull()
                    Text(tr(page?.title ?: category.label), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 12.dp))
                    message?.let {
                        Text(it, color = Color.White, fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                                .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (page != null) {
                            ActionField("‹  " + tr("Zurück")) { nav.pop() }
                            page.content()
                        } else content()
                    }
                    Text(
                        tr("Hoch/Runter zum Blättern, OK zum Ändern, Zurück zum Schließen"),
                        color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp,
                        modifier = Modifier.padding(top = 4.dp)
                            .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 30.dp, bottom = 20.dp)) {
                    Column(Modifier.width(300.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Einstellungen"), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 8.dp, bottom = 14.dp))
                        SettingsCategory.entries.forEach { c ->
                            CategoryRow(c, c == category, modifier = if (c == category) Modifier.focusRequester(categoryFocus) else Modifier) { onCategory(c) }
                        }
                    }
                    Spacer(Modifier.width(32.dp))
                    right(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp)) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                        items(SettingsCategory.entries.size) { i ->
                            val c = SettingsCategory.entries[i]
                            CategoryRow(c, c == category, compact = true,
                                modifier = if (c == category) Modifier.focusRequester(categoryFocus) else Modifier) { onCategory(c) }
                        }
                    }
                    right(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

/** A category on the left: rounded glass symbol tile and name; white pill while focused. */
@Composable
private fun CategoryRow(category: SettingsCategory, selected: Boolean, compact: Boolean = false, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .then(
                when {
                    focused -> Modifier.shadow(14.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .background(Color.White.copy(alpha = 0.94f), shape)
                    selected -> Modifier.clip(shape).background(Color.White.copy(alpha = 0.14f), shape)
                    else -> Modifier
                }
            )
            .onFocusChanged {
                focused = it.isFocused
                // On the TV the content follows the focus, like the tvOS settings.
                if (it.isFocused && !selected) onSelect()
            }
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(if (focused) FocusInk.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(category.icon, contentDescription = null,
                tint = if (focused) FocusInk else Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(tr(category.label), color = if (focused) FocusInk else Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, modifier = Modifier.padding(end = 10.dp))
    }
}

private enum class SettingsCategory(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    GENERAL("Allgemein", com.azeyn.player.ui.AzIcons.Settings),
    PLAYLISTS("Playlists", com.azeyn.player.ui.AzIcons.Playlist),
    PLAYBACK("Wiedergabe", com.azeyn.player.ui.AzIcons.Play),
    LOOK("Darstellung", com.azeyn.player.ui.AzIcons.Image),
    MEDIA("Mediathek", com.azeyn.player.ui.AzIcons.Series)
}

private fun formatDate(ms: Long): String = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ms))

// ------------------------------------------------------------------ Allgemein

@Composable
private fun GeneralTab(say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        {
            SettingsCard("Start & Wetter") {
                var intro by remember { mutableStateOf(CatalogSettings.introEnabled(context)) }
                SwitchSetting("Intro beim Start", intro) { intro = it; CatalogSettings.setIntroEnabled(context, it) }
                WeatherField(say)
            }
        },
        { SettingsCard("Jugendschutz", "Filme ab der Altersfreigabe und gesperrte Gruppen starten nur mit der Eltern-PIN.") { ParentalSettings(say) } },
        {
            SettingsCard("Lizenz") {
                if (com.azeyn.player.data.License.enabled) com.azeyn.player.ui.LicenseCard()
                else Text(tr("In dieser Testversion ist die Lizenzprüfung ausgeschaltet."), color = Az.Muted, fontSize = 13.sp)
                Text(tr("Lizenzen werden ausschließlich auf der AVIO-Website gekauft. Es gibt keine In-App-Käufe."), color = Az.Muted, fontSize = 12.sp)
            }
        },
        {
            SettingsCard("Updates") {
                var checking by remember { mutableStateOf(false) }
                var available by remember { mutableStateOf<com.azeyn.player.data.UpdateInfo?>(null) }
                ActionField(if (checking) "Prüfe …" else "Nach Updates suchen", "Version " + com.azeyn.player.BuildConfig.VERSION_NAME) {
                    if (checking) return@ActionField
                    checking = true
                    scope.launch {
                        val found = com.azeyn.player.data.UpdateChecker.check(context)
                        checking = false
                        if (found != null) available = found else say(tr("AVIO ist auf dem neuesten Stand."))
                    }
                }
                available?.let { com.azeyn.player.ui.UpdateDialog(it, onDismiss = { available = null }) }
            }
        },
        {
            SettingsCard("Sicherung") { BackupSettings(say) }
        },
        {
            SettingsCard("Daten & Fehlerprotokoll", "Das Protokoll zeichnet auf, was die App lädt und welche Fehler auftreten; Zugangsdaten werden unkenntlich gemacht.") {
                ActionField("Verlauf löschen") {
                    scope.launch {
                        runCatching { PlaybackHistoryRepository(context.applicationContext).clear() }
                            .onSuccess { say(tr("Verlauf und Weiterschauen wurden gelöscht.")) }
                            .onFailure { say(it.message ?: tr("Verlauf konnte nicht gelöscht werden.")) }
                    }
                }
                ActionField("Bildcache leeren") {
                    val loader = SingletonImageLoader.get(context)
                    loader.memoryCache?.clear(); loader.diskCache?.clear()
                    say(tr("Bildcache geleert."))
                }
                var logPanel by remember { mutableStateOf(false) }
                ActionField("Protokoll aufs Handy", "QR-Code") { logPanel = true }
                if (!com.azeyn.player.ui.isTvDevice(context)) {
                    ActionField("Protokoll teilen") {
                        runCatching { com.azeyn.player.ui.shareLog(context) }.onFailure { say(tr("Teilen ist auf diesem Gerät nicht möglich.")) }
                    }
                }
                ActionField("Protokoll löschen") { com.azeyn.player.data.AppLog.clear(); say(tr("Protokoll gelöscht.")) }
                if (logPanel) com.azeyn.player.ui.LogDownloadPanel(onDismiss = { logPanel = false })
            }
        },
        {
            SettingsCard("Über AVIO") {
                com.azeyn.player.ui.AvioLogo(size = 28.sp, showClaim = true)
                Text(tr("Version ") + com.azeyn.player.BuildConfig.VERSION_NAME + " (" + com.azeyn.player.BuildConfig.VERSION_CODE + ")" +
                    " · Signatur " + com.azeyn.player.data.AppLog.signature(context), color = Az.Muted, fontSize = 12.sp)
                var licensesPanel by remember { mutableStateOf(false) }
                var privacyPanel by remember { mutableStateOf(false) }
                ActionField("Datenschutz") { privacyPanel = true }
                ActionField("Open-Source-Lizenzen") { licensesPanel = true }
                com.azeyn.player.ui.TmdbAttribution(Modifier.padding(top = 4.dp))
                if (licensesPanel) com.azeyn.player.ui.LicensesPanel(onDismiss = { licensesPanel = false })
                if (privacyPanel) com.azeyn.player.ui.PrivacyPanel(onDismiss = { privacyPanel = false })
            }
        }
    ))
}

/** Town for the weather next to the clock: field → pop-up with search. */
@Composable
private fun WeatherField(say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var place by remember { mutableStateOf(com.azeyn.player.data.WeatherRepository.place(context)) }
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.azeyn.player.data.WeatherPlace>>(emptyList()) }
    SettingField("Wetter", place?.name ?: tr("Aus")) { open = true }
    if (open) androidx.compose.ui.window.Dialog(onDismissRequest = { open = false }) {
        Column(
            Modifier.width(460.dp).background(Az.ElevatedSolid, RoundedCornerShape(6.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(tr("Wetter"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(tr("Ort für das Wetter neben der Uhr (Daten von Open-Meteo)."), color = Az.Muted, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.azeyn.player.ui.TvTextField(query, { query = it }, "Ort eingeben, z. B. Hamburg", Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                com.azeyn.player.ui.TvPill("Suchen") {
                    if (query.isBlank()) return@TvPill
                    scope.launch {
                        results = runCatching { com.azeyn.player.data.WeatherRepository.search(query) }.getOrDefault(emptyList())
                        if (results.isEmpty()) say(tr("Kein Ort gefunden."))
                    }
                }
            }
            results.forEach { found ->
                FocusRow(onClick = {
                    com.azeyn.player.data.WeatherRepository.setPlace(context, found)
                    place = found; open = false
                    say(tr("Wetter eingestellt: ") + found.name)
                }) { Text(found.name, color = Color.White, modifier = Modifier.weight(1f)) }
            }
            if (place != null) FocusRow(onClick = {
                com.azeyn.player.data.WeatherRepository.setPlace(context, null); place = null; open = false
            }) { Text(tr("Wetter ausschalten"), color = Az.Muted, modifier = Modifier.weight(1f)) }
        }
    }
}

// ------------------------------------------------------------------ Playlists

@Composable
private fun PlaylistsTab(
    onAdd: () -> Unit,
    onEdit: (PlaylistConfig) -> Unit,
    onDelete: (String) -> Unit,
    version: Int,
    onDataRefreshed: () -> Unit,
    say: (String) -> Unit
) {
    val context = LocalContext.current
    var playlists by remember { mutableStateOf<List<PlaylistConfig>>(emptyList()) }
    LaunchedEffect(version) {
        playlists = runCatching { PlaylistRepository(context.applicationContext).all() }.getOrDefault(emptyList())
    }
    var mode by remember { mutableStateOf(CatalogSettings.refreshMode(context)) }
    var lastUpdated by remember { mutableLongStateOf(CatalogSettings.lastUpdated(context) ?: 0L) }
    var actionsFor by remember { mutableStateOf<PlaylistConfig?>(null) }

    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        {
            SettingsCard("Deine Playlists") {
                if (playlists.isEmpty()) Text(tr("Noch keine Playlists gespeichert."), color = Az.Muted, fontSize = 13.sp)
                playlists.forEach { p ->
                    val kind = when (p.kind) { "XTREAM" -> "Xtream Codes"; "JELLYFIN" -> "Jellyfin"; "EMBY" -> "Emby"; "PLEX" -> "Plex"; else -> "M3U" }
                    SettingField(p.name, kind, arrow = "⋯") { actionsFor = p }
                }
                ActionField("+ Playlist hinzufügen") { onAdd() }
            }
        },
        {
            SettingsCard("Aktualisierung", "Wann die Sender- und Filmlisten neu vom Anbieter geladen werden. Fehlendes Programm ergänzt AVIO automatisch aus freien EPG-Quellen.") {
                SelectSetting("Automatisch", RefreshMode.entries, mode, { tr(it.label) }) {
                    mode = it; CatalogSettings.setRefreshMode(context, it)
                }
                ActionField("Jetzt neu laden", if (lastUpdated > 0L) formatDate(lastUpdated) else "") {
                    CatalogSettings.clearCatalog(context)
                    lastUpdated = 0L
                    say(tr("Playlist wird beim nächsten Öffnen neu geladen."))
                    onDataRefreshed()
                }
            }
        }
    ))
    GroupManager()

    actionsFor?.let { p ->
        ChoiceDialog(
            title = p.name, options = listOf("edit", "delete"), selected = { false },
            label = { if (it == "edit") tr("Bearbeiten") else tr("Löschen") },
            onDismiss = { actionsFor = null }
        ) { action -> if (action == "edit") onEdit(p) else onDelete(p.id) }
    }
}

// ------------------------------------------------------------------ Wiedergabe

@Composable
private fun PlaybackTab(say: (String) -> Unit) {
    val context = LocalContext.current
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        {
            SettingsCard("Bild & Ton") {
                var tunneling by remember { mutableStateOf(PlaybackSettings.tunneling(context)) }
                SwitchSetting("Bild-Ton-Sync", tunneling,
                    description = "Sync über die TV-Hardware hilft, wenn der Ton bei 4K hinterherläuft. Aus, falls das Bild ruckelt.") {
                    tunneling = it; PlaybackSettings.setTunneling(context, it)
                }
                var audio by remember { mutableStateOf(PlaybackSettings.audioDecoder(context)) }
                SelectSetting("Audio-Decoder", com.azeyn.player.playback.AudioDecoder.entries, audio, { tr(it.label) },
                    description = tr("FFmpeg dekodiert Dolby Digital, DTS, TrueHD und MP2 in der App. Hilft, wenn der Ton fehlt oder hakt.") +
                        if (!com.azeyn.player.playback.PlayerFactory.ffmpegAvailable()) " " + tr("(FFmpeg ist auf diesem Gerät nicht verfügbar.)") else "",
                    hint = { it.hint }) { audio = it; PlaybackSettings.setAudioDecoder(context, it) }
                var afrLive by remember { mutableStateOf(PlaybackSettings.autoFrameRate(context, true)) }
                var afrVod by remember { mutableStateOf(PlaybackSettings.autoFrameRate(context, false)) }
                val afrText = "Stellt den Fernseher auf die Bildrate des Senders/Films um (z. B. 50 Hz). Beim Start ist der Bildschirm kurz schwarz."
                SwitchSetting("Bildrate anpassen: Live TV", afrLive, afrText) { afrLive = it; PlaybackSettings.setAutoFrameRate(context, true, it) }
                SwitchSetting("Bildrate anpassen: Filme & Serien", afrVod, afrText) { afrVod = it; PlaybackSettings.setAutoFrameRate(context, false, it) }
            }
        },
        {
            SettingsCard("Netzwerk") {
                var buffer by remember { mutableStateOf(PlaybackSettings.buffer(context)) }
                SelectSetting("Puffer", com.azeyn.player.playback.BufferSize.entries, buffer, { tr(it.label) },
                    description = "Kleiner schaltet schneller um, größer hat weniger Aussetzer.", hint = { it.hint }) {
                    buffer = it; PlaybackSettings.setBuffer(context, it)
                }
                var agent by remember { mutableStateOf(PlaybackSettings.userAgent(context)) }
                var customAgent by remember { mutableStateOf(PlaybackSettings.customUserAgent(context)) }
                SelectSetting("User-Agent", com.azeyn.player.playback.UserAgent.entries, agent, { tr(it.label) },
                    description = "Mit welcher Kennung AVIO Streams abruft. Manche Anbieter liefern nur an bestimmte Player.") {
                    agent = it; PlaybackSettings.setUserAgent(context, it)
                }
                if (agent == com.azeyn.player.playback.UserAgent.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.azeyn.player.ui.TvTextField(customAgent, { customAgent = it }, "Eigener User-Agent", Modifier.weight(1f),
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                        com.azeyn.player.ui.TvPill("Speichern", selected = true) {
                            PlaybackSettings.setUserAgent(context, agent, customAgent); say(tr("User-Agent gespeichert."))
                        }
                    }
                }
            }
        }
    ))
}

// ------------------------------------------------------------------ Darstellung

@Composable
private fun LookTab() {
    val context = LocalContext.current
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        {
            SettingsCard("Sprache & Größe") {
                val chosen = remember { com.azeyn.player.data.AppLanguage.chosen(context) }
                val languages = com.azeyn.player.data.AppLanguage.choices
                SelectSetting("Sprache", languages.map { it.first }, chosen,
                    { code -> languages.firstOrNull { it.first == code }?.second ?: code },
                    description = "Sprache der App – unabhängig von der Sprache des Fernsehers.") { code ->
                    if (code != chosen) {
                        com.azeyn.player.data.AppLanguage.setChosen(context, code)
                        (context as? android.app.Activity)?.recreate()
                    }
                }
                SelectSetting("Schriftgröße", com.azeyn.player.data.UiSize.entries, com.azeyn.player.data.UiSizeSetting.current,
                    { tr(it.label) }, hint = { it.description }) { com.azeyn.player.data.UiSizeSetting.set(context, it) }
                val fit = com.azeyn.player.ui.ScreenFit
                SelectSetting("Bildrand (Overscan)", fit.overscanLabels.indices.toList(), fit.overscan, { tr(fit.overscanLabels[it]) },
                    description = "Schneidet dein Fernseher die Ränder ab, rückt AVIO Menüs und Listen etwas nach innen.") {
                    fit.setOverscan(context, it)
                }
                SelectSetting("Senderliste im Player", fit.listLabels.indices.toList(), fit.listWidth, { tr(fit.listLabels[it]) },
                    description = "Breite von Gruppen- und Senderliste beim Live-TV-Schauen.") { fit.setListWidth(context, it) }
            }
        },
        { SettingsCard("Farbe & Hintergrund") { AccentAndBackground() } }
    ))
}

/** Neon colour (7 presets) and background (animated, black or own wallpaper). */
@Composable
private fun AccentAndBackground() {
    val context = LocalContext.current
    val accent = com.azeyn.player.data.AccentSetting
    val current = accent.presets.firstOrNull { it.second == accent.color } ?: accent.presets.first()
    // The glass design has no accent colour.
    if (!com.azeyn.player.ui.Az.glassDesign) SelectSetting("Neonfarbe", accent.presets, current, { tr(it.first) },
        description = "Farbe der Leuchtlinie am Menü, der Auswahl und des Leuchtens hinter den Postern.",
        leading = { ColorDot(it.second) }) { accent.set(context, it.second) }

    val bg = com.azeyn.player.ui.BackgroundVideoSetting
    var wallpapers by remember { mutableStateOf(bg.wallpapers(context)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && bg.addWallpaper(context, uri)) wallpapers = bg.wallpapers(context)
    }
    val options = listOf("anim", "black") + wallpapers.map { it.absolutePath }
    val selected = bg.image ?: if (bg.enabled) "anim" else "black"
    SelectSetting("Hintergrund", options, selected, { key ->
        when (key) {
            "anim" -> tr(if (com.azeyn.player.ui.Az.glassDesign) "Landschaften mit Tiefeneffekt" else "Animiert")
            "black" -> tr("Schwarz")
            else -> tr("Eigenes Bild") + " " + (wallpapers.indexOfFirst { it.absolutePath == key } + 1)
        }
    }, hint = { key -> when (key) {
        "anim" -> if (com.azeyn.player.ui.Az.glassDesign) "Die Uhr verschwindet halb hinter Bergen, Häusern oder Wolken" else "Wellen in Endlosschleife"
        "black" -> "Ruhig und sparsam"
        else -> null
    } },
        leading = { key ->
            if (key != "anim" && key != "black") coil3.compose.AsyncImage(
                model = java.io.File(key), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(width = 40.dp, height = 22.dp)
            )
        }) { key ->
        when (key) {
            "anim" -> bg.set(context, true)
            "black" -> bg.set(context, false)
            else -> bg.setImage(context, key)
        }
    }
    ActionField("Eigenes Bild hinzufügen") { runCatching { picker.launch(arrayOf("image/*")) } }
    bg.image?.let { path ->
        ActionField("Gewähltes Bild entfernen") {
            bg.removeWallpaper(context, java.io.File(path)); wallpapers = bg.wallpapers(context)
        }
    }
}

// ------------------------------------------------------------------ Mediathek

@Composable
private fun MediaTab(say: (String) -> Unit) {
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        { SettingsCard("Jellyfin") { ServerLoginSection(com.azeyn.player.data.MediaServerType.JELLYFIN, say) } },
        { SettingsCard("Emby") { ServerLoginSection(com.azeyn.player.data.MediaServerType.EMBY, say) } },
        { SettingsCard("Plex") { PlexSection(say) } },
        { SettingsCard("Online-Untertitel (OpenSubtitles)") { OpenSubtitlesSection(say) } }
    ))
}

/** Jellyfin or Emby: server, user name and password; checked by signing in. */
@Composable
private fun ServerLoginSection(type: com.azeyn.player.data.MediaServerType, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = com.azeyn.player.data.MediaServers.configs[type]
    var server by remember { mutableStateOf(connected?.endpoint.orEmpty()) }
    var user by remember { mutableStateOf(connected?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Text(
        if (connected != null) "Verbunden mit ${connected.endpoint} als ${connected.username}."
        else "Server, Benutzername und Passwort eingeben.",
        color = Az.Muted, fontSize = 12.sp
    )
    com.azeyn.player.ui.TvTextField(server, { server = it }, "Server (z. B. http://192.168.1.10:8096)", Modifier.padding(top = 4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        com.azeyn.player.ui.TvTextField(user, { user = it }, "Benutzername", Modifier.weight(1f),
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
        com.azeyn.player.ui.TvTextField(password, { password = it }, if (connected != null) "Passwort (neu)" else "Passwort",
            Modifier.weight(1f), password = true, keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        com.azeyn.player.ui.TvPill(if (busy) "Verbinde …" else "${type.label} verbinden", selected = true) {
            if (busy) return@TvPill
            if (!server.startsWith("http://") && !server.startsWith("https://")) {
                onMessage(tr("Die Server-Adresse muss mit http:// oder https:// beginnen.")); return@TvPill
            }
            busy = true
            scope.launch {
                runCatching { com.azeyn.player.data.MediaServers.connect(context, type, server, user, password) }
                    .onSuccess { onMessage("${type.label} verbunden – jetzt im Menü."); password = "" }
                    .onFailure {
                        com.azeyn.player.data.AppLog.e(type.label, "Verbinden fehlgeschlagen", it)
                        onMessage(it.message ?: tr("Verbindung fehlgeschlagen."))
                    }
                busy = false
            }
        }
        if (connected != null) {
            com.azeyn.player.ui.TvPill("Entfernen") {
                com.azeyn.player.data.MediaServers.disconnect(context, type)
                onMessage("${type.label} entfernt.")
            }
        }
    }
}

/**
 * Plex: shows a code to enter on plex.tv/link (phone or computer); once
 * confirmed, the account's server is linked automatically. Linking keeps
 * running when you switch to the browser.
 */
@Composable
private fun PlexSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val link = com.azeyn.player.data.PlexLink
    val connected = com.azeyn.player.data.MediaServers.configs[com.azeyn.player.data.MediaServerType.PLEX]
    LaunchedEffect(Unit) { link.resume(context) }
    LaunchedEffect(link.message) { link.message?.let { onMessage(it); link.message = null } }
    // The buttons change while linking: keep the focus on the first one instead of losing it to the menu.
    val actionFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(link.busy) {
        if (started) { kotlinx.coroutines.delay(80); runCatching { actionFocus.requestFocus() } }
    }

    Text(
        if (connected != null) "Verbunden mit dem Server „${connected.username}“."
        else "Mit deinem Plex-Konto verknüpfen: Code auf plex.tv/link eingeben oder den QR-Code mit dem Handy scannen.",
        color = Az.Muted, fontSize = 12.sp
    )
    link.code?.let { code ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.padding(top = 8.dp)) {
            // QR code: opens the Plex sign-in with the code already filled in.
            val qrText = link.qrUrl ?: "https://plex.tv/link"
            val qr = remember(qrText) { com.azeyn.player.ui.qrBitmap(qrText, 420) }
            qr?.let {
                androidx.compose.foundation.Image(
                    it.asImageBitmap(), contentDescription = tr("QR-Code für Plex"),
                    modifier = Modifier.size(150.dp).background(Color.White).padding(6.dp)
                )
            }
            Column {
                Text(tr("Mit dem Handy scannen und anmelden – fertig."), color = Color.White, fontSize = 14.sp)
                Text(tr("Oder auf plex.tv/link eingeben:"), color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Text(code, color = Az.Cyan, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                Text(tr("Warte auf Bestätigung …"), color = Az.Muted, fontSize = 12.sp)
            }
        }
    }
    if (link.busy && link.code == null) Text(tr("Suche deinen Plex-Server …"), color = Az.Muted, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (!link.busy) {
            com.azeyn.player.ui.TvPill(if (connected != null) "Neu verbinden" else "Mit Plex verbinden", selected = true,
                modifier = Modifier.focusRequester(actionFocus)) {
                started = true
                link.start(context)
            }
        } else {
            if (link.code != null && !com.azeyn.player.ui.isTvDevice(context)) {
                com.azeyn.player.ui.TvPill("Bei Plex anmelden", selected = true, modifier = Modifier.focusRequester(actionFocus)) {
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(link.qrUrl ?: "https://plex.tv/link")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                com.azeyn.player.ui.TvPill("Abbrechen") { link.cancel(context) }
            } else {
                com.azeyn.player.ui.TvPill("Abbrechen", modifier = Modifier.focusRequester(actionFocus)) { link.cancel(context) }
            }
        }
        if (connected != null && !link.busy) {
            com.azeyn.player.ui.TvPill("Entfernen") {
                com.azeyn.player.data.MediaServers.disconnect(context, com.azeyn.player.data.MediaServerType.PLEX)
                onMessage(tr("Plex entfernt."))
            }
        }
    }
}


/** Account / API key for subtitles from OpenSubtitles.com (all optional). */
@Composable
private fun OpenSubtitlesSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val client = com.azeyn.player.data.OpenSubtitlesClient
    var key by remember { mutableStateOf(client.ownKey(context)) }
    var user by remember { mutableStateOf(client.user(context)) }
    var pass by remember { mutableStateOf("") }
    Text(
        tr("Im Player unter Untertitel → „Online suchen“. Mit kostenlosem OpenSubtitles.com-Konto sind mehr Downloads pro Tag möglich."),
        color = Az.Muted, fontSize = 12.sp
    )
    var langs by remember { mutableStateOf(client.chosenLanguages(context)) }
    var open by remember { mutableStateOf(false) }
    val names = client.languageChoices.toMap()
    SettingField("Gesuchte Sprachen",
        if (langs.isEmpty()) tr("Automatisch") else langs.joinToString { names[it] ?: it }) { open = true }
    if (open) ChoiceDialog(
        title = "Gesuchte Sprachen",
        options = listOf("") + client.languageChoices.map { it.first },
        selected = { if (it.isEmpty()) langs.isEmpty() else it in langs },
        label = { if (it.isEmpty()) tr("Automatisch (App-Sprache und Englisch)") else names[it] ?: it },
        description = "Mehrere Sprachen möglich.",
        multi = true,
        onDismiss = { open = false }
    ) { code ->
        langs = when {
            code.isEmpty() -> emptyList()
            code in langs -> langs - code
            else -> langs + code
        }
        client.setChosenLanguages(context, langs)
    }
    com.azeyn.player.ui.TvTextField(user, { user = it }, "Benutzername", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    com.azeyn.player.ui.TvTextField(pass, { pass = it }, if (client.hasPassword(context)) "Passwort (gespeichert – neu eingeben zum Ändern)" else "Passwort", password = true)
    com.azeyn.player.ui.TvTextField(key, { key = it }, "Eigener API-Schlüssel (optional)", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        com.azeyn.player.ui.TvPill("Speichern") {
            client.save(context, key, user, pass.takeIf { it.isNotBlank() } ?: if (user.isBlank()) "" else null)
            pass = ""
            onMessage(tr(if (client.available(context)) "OpenSubtitles gespeichert." else "Kein API-Schlüssel – Online-Untertitel sind aus."))
        }
    }
}
