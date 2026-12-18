package com.avio.player.ui.settings

import com.avio.player.ui.enterOnChange
import com.avio.player.ui.glassOutline
import com.avio.player.ui.frostedPanel
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import dev.chrisbanes.haze.hazeSource
import com.avio.player.ui.frostedGlass
import com.avio.player.ui.tr
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.focus.onFocusChanged
import com.avio.player.ui.neonFocus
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
import com.avio.player.data.CatalogSettings
import com.avio.player.data.PlaybackHistoryRepository
import com.avio.player.data.PlaylistConfig
import com.avio.player.data.PlaylistRepository
import com.avio.player.data.RefreshMode
import com.avio.player.playback.PlaybackSettings
import com.avio.player.ui.Az
import com.avio.player.ui.FocusRow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings: the five areas on the left (symbol + name), the chosen area on
 * the right. A choice with up to three options switches with OK; more options
 * open as a sub-page on the right, Back returns to the row it came from.
 * On a narrow (upright) phone the areas sit in a row above the content.
 */
@Composable
fun AppSettingsScreen(
    onDataRefreshed: () -> Unit,
    onAddPlaylist: () -> Unit = {},
    onEditPlaylist: (PlaylistConfig) -> Unit = {},
    onDeletePlaylist: (String) -> Unit = {},
    playlistsVersion: Int = 0
) {
    var message by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(SettingsCategory.LOOK) }
    val say: (String) -> Unit = { message = it }
    val nav = remember { SettingsNav() }
    val categoryFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { com.avio.player.ui.focusSoon(categoryFocus) }
    LaunchedEffect(category) { nav.clear() }
    androidx.activity.compose.BackHandler(enabled = nav.stack.isNotEmpty()) { nav.pop() }
    val onCategory: (SettingsCategory) -> Unit = { category = it; message = null }

    androidx.compose.runtime.CompositionLocalProvider(LocalSettingsNav provides nav) {
        val glass = com.avio.player.ui.rememberGlassState()
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 640.dp
            val overlayWidth = if (wide) (maxWidth * 0.46f).coerceIn(420.dp, 600.dp) else maxWidth
            val right: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Text(tr(category.label), color = Az.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 10.dp))
                    message?.let {
                        Text(it, color = Az.AccentText, fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                                .glassOutline(RoundedCornerShape(com.avio.player.ui.AzRadii.sm)).padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().enterOnChange(category).verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (category) {
                            SettingsCategory.GENERAL -> GeneralTab(say)
                            SettingsCategory.PLAYLISTS -> PlaylistsTab(onAddPlaylist, onEditPlaylist, onDeletePlaylist, playlistsVersion, onDataRefreshed, say)
                            SettingsCategory.PLAYBACK -> PlaybackTab(say)
                            SettingsCategory.LOOK -> LookTab()
                            SettingsCategory.SERVERS -> ServersTab(say)
                            SettingsCategory.MEDIA -> MediaTab(say)
                        }
                    }
                    Text(
                        tr("Hoch/Runter zum Blättern, OK zum Ändern, Zurück zum Schließen"),
                        color = Az.Muted, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp)
                            .border(1.dp, Az.GlassEdge, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
            Box(Modifier.fillMaxSize().hazeSource(glass)) {
                if (wide) {
                    Row(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 16.dp)) {
                        Column(Modifier.width(270.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(tr("Einstellungen"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
                            settingsCategories.forEach { c ->
                                CategoryRow(c, c == category, modifier = if (c == category) Modifier.focusRequester(categoryFocus) else Modifier) { onCategory(c) }
                            }
                        }
                        Spacer(Modifier.width(28.dp))
                        right(Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp)) {
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                            items(settingsCategories.size) { i ->
                                val c = settingsCategories[i]
                                CategoryRow(c, c == category, compact = true,
                                    modifier = if (c == category) Modifier.focusRequester(categoryFocus) else Modifier) { onCategory(c) }
                            }
                        }
                        right(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
            // Sub-pages open as a frosted panel on the right over the dimmed page (UHF style).
            nav.stack.lastOrNull()?.let { page ->
                SettingsOverlay(page.title, overlayWidth, glass, onClose = { nav.pop() }) { page.content() }
            }
        }
    }
}

/** An area on the left: symbol tile and name; accent field while focused, light field when chosen. */
@Composable
private fun CategoryRow(category: SettingsCategory, selected: Boolean, compact: Boolean = false, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(com.avio.player.ui.AzRadii.sm)
    Row(
        modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .then(
                when {
                    focused -> Modifier.neonFocus(true)
                    selected -> Modifier.background(Az.FocusFill, shape)
                    else -> Modifier
                }
            )
            .onFocusChanged {
                focused = it.isFocused
                // On the TV the content follows the focus.
                if (it.isFocused && !selected) onSelect()
            }
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).background(if (selected || focused) Az.Violet else Az.Elevated, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(category.icon, contentDescription = null, tint = if (selected || focused) Color.White else Az.Text, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(tr(category.label), color = if (selected || focused) Az.Text else Az.Muted, fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
    }
}

private enum class SettingsCategory(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    LOOK("Erscheinungsbild", com.avio.player.ui.AzIcons.Image),
    GENERAL("Allgemein", com.avio.player.ui.AzIcons.Settings),
    PLAYLISTS("Konten", com.avio.player.ui.AzIcons.Playlist),
    SERVERS("Mediathek", com.avio.player.ui.AzIcons.Movie),
    PLAYBACK("Wiedergabe", com.avio.player.ui.AzIcons.Play),
    MEDIA("Untertitel", com.avio.player.ui.AzIcons.Series)
}

private fun formatDate(ms: Long): String = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ms))

// ------------------------------------------------------------------ Allgemein

@Composable
private fun GeneralTab(say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        {
            SettingsCard("Profil", "Name, Bild und Kinderprofil. Der Wechsel aus einem Kinderprofil fragt die Eltern-PIN.") {
                var open by remember { mutableStateOf(false) }
                val profile = com.avio.player.data.Profiles.current
                FocusRow(onClick = { open = true }) {
                    com.avio.player.ui.ProfileAvatar(profile, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(profile.name, color = Az.Text, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("›", color = Az.Muted)
                }
                if (open) com.avio.player.ui.ProfileDialog(onDismiss = { open = false })
            }
        },
        {
            SettingsCard("Start & Wetter") {
                var intro by remember { mutableStateOf(CatalogSettings.introEnabled(context)) }
                SwitchSetting("Intro beim Start", intro) { intro = it; CatalogSettings.setIntroEnabled(context, it) }
                WeatherField(say)
            }
        },
        { SettingsCard("Jugendschutz", "Filme ab der Altersfreigabe und gesperrte Gruppen starten nur mit der Eltern-PIN.") { ParentalSettings(say) } },
        {
            if (com.avio.player.data.FullVersion.enabled) SettingsCard("Vollversion") { com.avio.player.ui.FullVersionCard() }
            else SettingsCard("Lizenz") {
                if (com.avio.player.data.License.enabled) com.avio.player.ui.LicenseCard()
                else Text(tr("In dieser Testversion ist die Lizenzprüfung ausgeschaltet."), color = Az.Muted, fontSize = 13.sp)
                Text(tr("Lizenzen werden ausschließlich auf der rlim-Website gekauft. Es gibt keine In-App-Käufe."), color = Az.Muted, fontSize = 12.sp)
            }
        },
        {
            if (com.avio.player.data.FullVersion.enabled && com.avio.player.data.License.enabled)
                SettingsCard("Kundenportal", "Playlists bequem am Handy oder Computer eingeben und an dieses Gerät senden.") { com.avio.player.ui.LicenseCard() }
        },
        {
            SettingsCard("Updates") {
                var checking by remember { mutableStateOf(false) }
                var available by remember { mutableStateOf<com.avio.player.data.UpdateInfo?>(null) }
                ActionField(if (checking) "Prüfe …" else "Nach Updates suchen", "Version " + com.avio.player.BuildConfig.VERSION_NAME) {
                    if (checking) return@ActionField
                    checking = true
                    scope.launch {
                        val found = com.avio.player.data.UpdateChecker.check(context)
                        checking = false
                        if (found != null) available = found else say(tr("rlim Player ist auf dem neuesten Stand."))
                    }
                }
                available?.let { com.avio.player.ui.UpdateDialog(it, onDismiss = { available = null }) }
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
                if (!com.avio.player.ui.isTvDevice(context)) {
                    ActionField("Protokoll teilen") {
                        runCatching { com.avio.player.ui.shareLog(context) }.onFailure { say(tr("Teilen ist auf diesem Gerät nicht möglich.")) }
                    }
                }
                ActionField("Protokoll löschen") { com.avio.player.data.AppLog.clear(); say(tr("Protokoll gelöscht.")) }
                if (logPanel) com.avio.player.ui.LogDownloadPanel(onDismiss = { logPanel = false })
            }
        },
        {
            SettingsCard("Über rlim Player") {
                com.avio.player.ui.IptvBrand()
                Text(tr("Version ") + com.avio.player.BuildConfig.VERSION_NAME + " (" + com.avio.player.BuildConfig.VERSION_CODE + ")" +
                    " · Signatur " + com.avio.player.data.AppLog.signature(context), color = Az.Muted, fontSize = 12.sp)
                var licensesPanel by remember { mutableStateOf(false) }
                var privacyPanel by remember { mutableStateOf(false) }
                ActionField("Datenschutz") { privacyPanel = true }
                ActionField("Open-Source-Lizenzen") { licensesPanel = true }
                com.avio.player.ui.TmdbAttribution(Modifier.padding(top = 4.dp))
                if (licensesPanel) com.avio.player.ui.LicensesPanel(onDismiss = { licensesPanel = false })
                if (privacyPanel) com.avio.player.ui.PrivacyPanel(onDismiss = { privacyPanel = false })
            }
        }
    ))
}

/** Town for the weather next to the clock: field → pop-up with search. */
@Composable
private fun WeatherField(say: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weather = com.avio.player.data.WeatherRepository
    var place by remember { mutableStateOf(weather.place(context)) }
    var device by remember { mutableStateOf(weather.prefersDevice(context) && weather.hasLocationPermission(context)) }
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.avio.player.data.WeatherPlace>>(emptyList()) }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            weather.setPreferDevice(context, true)
            device = true
            open = false
            say(tr("Wetter folgt dem Gerätestandort."))
        } else {
            say(tr("Standortfreigabe verweigert. Es gilt der eingestellte Ort."))
        }
    }
    SettingField("Wetter", when {
        device -> tr("Gerätestandort")
        place != null -> place?.name ?: tr("Aus")
        else -> tr("Aus")
    }) { open = true }
    if (open) androidx.compose.ui.window.Dialog(onDismissRequest = { open = false }) {
        com.avio.player.ui.DialogBlur()
        Column(
            Modifier.width(460.dp).frostedGlass().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(tr("Wetter"), color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(tr("Temperatur in °C von Open-Meteo. Mit Standortfreigabe gilt der Gerätestandort, sonst der Ort unten."), color = Az.Muted, fontSize = 12.sp)
            FocusRow(onClick = {
                if (weather.hasLocationPermission(context)) {
                    weather.setPreferDevice(context, true)
                    device = true
                    open = false
                    say(tr("Wetter folgt dem Gerätestandort."))
                } else {
                    askLocation.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }) { Text(tr("Gerätestandort verwenden"), color = Az.Text, modifier = Modifier.weight(1f)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.avio.player.ui.TvTextField(query, { query = it }, "Ort eingeben, z. B. Hamburg", Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                com.avio.player.ui.TvPill("Suchen") {
                    if (query.isBlank()) return@TvPill
                    scope.launch {
                        results = runCatching { com.avio.player.data.WeatherRepository.search(query) }.getOrDefault(emptyList())
                        if (results.isEmpty()) say(tr("Kein Ort gefunden."))
                    }
                }
            }
            results.forEach { found ->
                FocusRow(onClick = {
                    com.avio.player.data.WeatherRepository.setPlace(context, found)
                    place = found
                    device = false
                    open = false
                    say(tr("Wetter eingestellt: ") + found.name)
                }) { Text(found.name, color = Az.Text, modifier = Modifier.weight(1f)) }
            }
            if (place != null || device) FocusRow(onClick = {
                com.avio.player.data.WeatherRepository.setPlace(context, null)
                place = null
                device = false
                open = false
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
                    val kind = when (p.kind) { "XTREAM" -> "Xtream Codes"; else -> "M3U" }
                    SettingField(p.name, kind, arrow = "⋯") { actionsFor = p }
                }
                ActionField("+ Playlist hinzufügen") { onAdd() }
            }
        },
        {
            SettingsCard("Aktualisierung", "Wann die Sender- und Filmlisten neu vom Anbieter geladen werden. Fehlendes Programm ergänzt rlim automatisch aus freien EPG-Quellen.") {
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
    LayoutManager()

    actionsFor?.let { p ->
        val nav = LocalSettingsNav.current
        val index = playlists.indexOfFirst { it.id == p.id }
        val options = buildList {
            add("edit")
            if (index > 0) add("up")
            if (index in 0 until playlists.size - 1) add("down")
            add("delete")
        }
        ChoiceDialog(
            title = p.name, options = options, selected = { false },
            label = { when (it) { "edit" -> tr("Bearbeiten"); "up" -> tr("Nach oben"); "down" -> tr("Nach unten"); else -> tr("Löschen") } },
            onDismiss = { actionsFor = null }
        ) { action ->
            when (action) {
                "edit" -> onEdit(p)
                "delete" -> onDelete(p.id)
                // Not a composition scope: the dialog is gone before this finishes.
                else -> kotlinx.coroutines.MainScope().launch {
                    PlaylistRepository(context.applicationContext).move(p.id, if (action == "up") -1 else 1)
                    nav?.pop()
                    onDataRefreshed()
                }
            }
        }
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
                SelectSetting("Audio-Decoder", com.avio.player.playback.AudioDecoder.entries, audio, { tr(it.label) },
                    description = tr("FFmpeg dekodiert Dolby Digital, DTS, TrueHD und MP2 in der App. Hilft, wenn der Ton fehlt oder hakt.") +
                        if (!com.avio.player.playback.PlayerFactory.ffmpegAvailable()) " " + tr("(FFmpeg ist auf diesem Gerät nicht verfügbar.)") else "",
                    hint = { it.hint }) { audio = it; PlaybackSettings.setAudioDecoder(context, it) }
                var afrLive by remember { mutableStateOf(PlaybackSettings.autoFrameRate(context, true)) }
                var afrVod by remember { mutableStateOf(PlaybackSettings.autoFrameRate(context, false)) }
                val afrText = "Stellt den Fernseher auf die Bildrate des Senders/Films um (z. B. 50 Hz). Beim Start ist der Bildschirm kurz schwarz."
                SwitchSetting("Bildrate anpassen: Live TV", afrLive, afrText) { afrLive = it; PlaybackSettings.setAutoFrameRate(context, true, it) }
                SwitchSetting("Bildrate anpassen: Filme & Serien", afrVod, afrText) { afrVod = it; PlaybackSettings.setAutoFrameRate(context, false, it) }
                var timeshift by remember { mutableStateOf(com.avio.player.playback.Timeshift.enabled(context)) }
                SwitchSetting("Timeshift", timeshift,
                    description = "Live TV pausieren und zurückspulen: Der Sender wird beim Schauen auf dem Gerät zwischengespeichert (bis ca. 30 Minuten, je nach freiem Speicher). Weiter zurück geht es bei Sendern mit Archiv.") {
                    timeshift = it; com.avio.player.playback.Timeshift.setEnabled(context, it)
                }
                var failover by remember { mutableStateOf(com.avio.player.data.ChannelBackups.Prefs.enabled(context)) }
                SwitchSetting("Ersatzquelle bei Störung", failover,
                    description = "Fällt ein Sender aus, spielt rlim Player automatisch denselben Sender aus einer anderen Playlist oder eine andere Version (HD/FHD) ab.") {
                    failover = it; com.avio.player.data.ChannelBackups.Prefs.setEnabled(context, it)
                }
            }
        },
        {
            SettingsCard("Netzwerk") {
                var buffer by remember { mutableStateOf(PlaybackSettings.buffer(context)) }
                SelectSetting("Puffer", com.avio.player.playback.BufferSize.entries, buffer, { tr(it.label) },
                    description = "Kleiner schaltet schneller um, größer hat weniger Aussetzer.", hint = { it.hint }) {
                    buffer = it; PlaybackSettings.setBuffer(context, it)
                }
                var agent by remember { mutableStateOf(PlaybackSettings.userAgent(context)) }
                var customAgent by remember { mutableStateOf(PlaybackSettings.customUserAgent(context)) }
                SelectSetting("User-Agent", com.avio.player.playback.UserAgent.entries, agent, { tr(it.label) },
                    description = "Mit welcher Kennung rlim Streams abruft. Manche Anbieter liefern nur an bestimmte Player.") {
                    agent = it; PlaybackSettings.setUserAgent(context, it)
                }
                if (agent == com.avio.player.playback.UserAgent.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        com.avio.player.ui.TvTextField(customAgent, { customAgent = it }, "Eigener User-Agent", Modifier.weight(1f),
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                        com.avio.player.ui.TvPill("Speichern", selected = true) {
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
            SettingsCard("Akzentfarbe", "Erscheinungsbild der App. Änderungen gelten sofort und bleiben gespeichert.") {
                val accent = com.avio.player.data.AccentSetting
                val current = accent.presets.firstOrNull { it.second == accent.color } ?: accent.presets.last()
                SelectSetting(
                    "Akzentfarbe",
                    accent.presets,
                    current,
                    { tr(it.first) },
                    description = "Aktive Navigation, Buttons, Fokusrahmen und Status.",
                    leading = { ColorDot(it.second) }
                ) { accent.set(context, it.second) }
            }
        },
        {
            SettingsCard("Sprache & Größe") {
                val chosen = remember { com.avio.player.data.AppLanguage.chosen(context) }
                val languages = com.avio.player.data.AppLanguage.choices
                SelectSetting("Sprache", languages.map { it.first }, chosen,
                    { code -> languages.firstOrNull { it.first == code }?.second ?: code },
                    description = "Sprache der App – unabhängig von der Sprache des Fernsehers.") { code ->
                    if (code != chosen) {
                        com.avio.player.data.AppLanguage.setChosen(context, code)
                        (context as? android.app.Activity)?.recreate()
                    }
                }
                val fonts = com.avio.player.ui.FontSetting
                SelectSetting(
                    "Schrift",
                    fonts.presets,
                    fonts.current,
                    { it.label },
                    description = "Schrift der ganzen App. Die Vorschau wechselt sofort.",
                    valueFont = fonts.current.family,
                    optionFont = { it.family },
                    leading = { font ->
                        Text(
                            "Ag",
                            color = Az.Text,
                            fontFamily = font.family,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                    }
                ) { fonts.set(context, it) }
                Text(
                    tr("rlim Player — Live-TV, Filme und Serien"),
                    color = Az.Text,
                    fontFamily = fonts.current.family,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp
                )
                SelectSetting("Schriftgröße", com.avio.player.data.UiSize.entries, com.avio.player.data.UiSizeSetting.current,
                    { tr(it.label) }, hint = { it.description }) { com.avio.player.data.UiSizeSetting.set(context, it) }
                val fit = com.avio.player.ui.ScreenFit
                SelectSetting("Bildrand (Overscan)", fit.overscanLabels.indices.toList(), fit.overscan, { tr(fit.overscanLabels[it]) },
                    description = "Schneidet dein Fernseher die Ränder ab, rückt Menüs und Listen etwas nach innen.") {
                    fit.setOverscan(context, it)
                }
                SelectSetting("Senderliste im Player", fit.listLabels.indices.toList(), fit.listWidth, { tr(fit.listLabels[it]) },
                    description = "Breite von Gruppen- und Senderliste beim Live-TV-Schauen.") { fit.setListWidth(context, it) }
            }
        },
        { SettingsCard("Hintergrund") { BackgroundSettings() } },
        { PerformanceCard() }
    ))
}

/** Automatic / full / light effects; a change restarts the screen so every part picks it up. */
@Composable
private fun PerformanceCard() {
    val context = LocalContext.current
    val perf = com.avio.player.ui.DevicePerf
    val detected = remember(context) { perf.detectedLow(context) }
    SettingsCard(
        "Leistung",
        tr("Sparsam schaltet Glas, Leuchten, Animationen, Intro und Hintergrundvideo ab und hält Bilder und Puffer klein.") + " " +
            tr(if (detected) "Dieses Gerät wurde als schwächer erkannt." else "Dieses Gerät wurde als leistungsstark erkannt.")
    ) {
        SelectSetting("Leistungsmodus", com.avio.player.ui.PerfMode.entries, perf.mode, { tr(it.label) }, hint = { it.hint }) { mode ->
            if (mode != perf.mode) {
                perf.setMode(context, mode)
                (context as? android.app.Activity)?.recreate()
            }
        }
    }
}

@Composable
private fun BackgroundSettings() {
    val context = LocalContext.current
    val bg = com.avio.player.ui.BackgroundVideoSetting
    var wallpapers by remember { mutableStateOf(bg.wallpapers(context)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && bg.addWallpaper(context, uri)) wallpapers = bg.wallpapers(context)
    }
    val options = listOf("anim", "solid") + wallpapers.map { it.absolutePath }
    val selected = bg.image ?: if (bg.enabled) "anim" else "solid"
    SelectSetting("Hintergrund", options, selected, { key ->
        when (key) {
            "anim" -> tr("Animiert")
            "solid" -> tr("Einfarbig (Theme)")
            else -> tr("Eigenes Bild") + " " + (wallpapers.indexOfFirst { it.absolutePath == key } + 1)
        }
    }, hint = { key -> when (key) { "anim" -> "Dezente Bewegung"; "solid" -> "Ruhig, dem Theme folgend"; else -> null } },
        leading = { key ->
            if (key != "anim" && key != "solid") coil3.compose.AsyncImage(
                model = java.io.File(key), contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(width = 40.dp, height = 22.dp)
            )
        }) { key ->
        when (key) {
            "anim" -> bg.set(context, true)
            "solid" -> bg.set(context, false)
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

// ------------------------------------------------------------------ Untertitel

// ------------------------------------------------------------------ Mediathek

/** Own media servers: once connected they appear as an entry in the menu. */
@Composable
private fun ServersTab(say: (String) -> Unit) {
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        { SettingsCard("Jellyfin") { ServerLoginSection(com.avio.player.data.MediaServerType.JELLYFIN, say) } },
        { SettingsCard("Plex") { PlexSection(say) } },
        { SettingsCard("Emby") { ServerLoginSection(com.avio.player.data.MediaServerType.EMBY, say) } }
    ))
}

/** Jellyfin or Emby: server, user name and password; checked by signing in. */
@Composable
private fun ServerLoginSection(type: com.avio.player.data.MediaServerType, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = com.avio.player.data.MediaServers.configs[type]
    var server by remember { mutableStateOf(connected?.endpoint.orEmpty()) }
    var user by remember { mutableStateOf(connected?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Text(
        if (connected != null) "Verbunden mit ${connected.endpoint} als ${connected.username}."
        else "Server, Benutzername und Passwort eingeben.",
        color = Az.Muted, fontSize = 12.sp
    )
    com.avio.player.ui.TvTextField(server, { server = it }, "Server (z. B. http://192.168.1.10:8096)", Modifier.padding(top = 4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        com.avio.player.ui.TvTextField(user, { user = it }, "Benutzername", Modifier.weight(1f),
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
        com.avio.player.ui.TvTextField(password, { password = it }, if (connected != null) "Passwort (neu)" else "Passwort",
            Modifier.weight(1f), password = true, keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        com.avio.player.ui.TvPill(if (busy) "Verbinde …" else "${type.label} verbinden", selected = true) {
            if (busy) return@TvPill
            if (!server.startsWith("http://") && !server.startsWith("https://")) {
                onMessage(tr("Die Server-Adresse muss mit http:// oder https:// beginnen.")); return@TvPill
            }
            busy = true
            scope.launch {
                runCatching { com.avio.player.data.MediaServers.connect(context, type, server, user, password) }
                    .onSuccess { onMessage("${type.label} verbunden – jetzt im Menü."); password = "" }
                    .onFailure {
                        com.avio.player.data.AppLog.e(type.label, "Verbinden fehlgeschlagen", it)
                        onMessage(it.message ?: tr("Verbindung fehlgeschlagen."))
                    }
                busy = false
            }
        }
        if (connected != null) {
            com.avio.player.ui.TvPill("Entfernen") {
                com.avio.player.data.MediaServers.disconnect(context, type)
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
    val link = com.avio.player.data.PlexLink
    val connected = com.avio.player.data.MediaServers.configs[com.avio.player.data.MediaServerType.PLEX]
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
            val qr = remember(qrText) { com.avio.player.ui.qrBitmap(qrText, 420) }
            qr?.let {
                androidx.compose.foundation.Image(
                    it.asImageBitmap(), contentDescription = tr("QR-Code für Plex"),
                    modifier = Modifier.size(150.dp).background(Color.White).padding(6.dp)
                )
            }
            Column {
                Text(tr("Mit dem Handy scannen und anmelden – fertig."), color = Az.Text, fontSize = 14.sp)
                Text(tr("Oder auf plex.tv/link eingeben:"), color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Text(code, color = Az.Cyan, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
                Text(tr("Warte auf Bestätigung …"), color = Az.Muted, fontSize = 12.sp)
            }
        }
    }
    if (link.busy && link.code == null) Text(tr("Suche deinen Plex-Server …"), color = Az.Muted, fontSize = 12.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (!link.busy) {
            com.avio.player.ui.TvPill(if (connected != null) "Neu verbinden" else "Mit Plex verbinden", selected = true,
                modifier = Modifier.focusRequester(actionFocus)) {
                started = true
                link.start(context)
            }
        } else {
            if (link.code != null && !com.avio.player.ui.isTvDevice(context)) {
                com.avio.player.ui.TvPill("Bei Plex anmelden", selected = true, modifier = Modifier.focusRequester(actionFocus)) {
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(link.qrUrl ?: "https://plex.tv/link")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                com.avio.player.ui.TvPill("Abbrechen") { link.cancel(context) }
            } else {
                com.avio.player.ui.TvPill("Abbrechen", modifier = Modifier.focusRequester(actionFocus)) { link.cancel(context) }
            }
        }
        if (connected != null && !link.busy) {
            com.avio.player.ui.TvPill("Entfernen") {
                com.avio.player.data.MediaServers.disconnect(context, com.avio.player.data.MediaServerType.PLEX)
                onMessage(tr("Plex entfernt."))
            }
        }
    }
}

@Composable
private fun MediaTab(say: (String) -> Unit) {
    SettingsGrid(cards = listOf<@Composable () -> Unit>(
        { SettingsCard("Online-Untertitel (OpenSubtitles)") { OpenSubtitlesSection(say) } }
    ))
}

/** Account / API key for subtitles from OpenSubtitles.com (all optional). */
@Composable
private fun OpenSubtitlesSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val client = com.avio.player.data.OpenSubtitlesClient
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
    com.avio.player.ui.TvTextField(user, { user = it }, "Benutzername", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    com.avio.player.ui.TvTextField(pass, { pass = it }, if (client.hasPassword(context)) "Passwort (gespeichert – neu eingeben zum Ändern)" else "Passwort", password = true)
    com.avio.player.ui.TvTextField(key, { key = it }, "Eigener API-Schlüssel (optional)", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        com.avio.player.ui.TvPill("Speichern") {
            client.save(context, key, user, pass.takeIf { it.isNotBlank() } ?: if (user.isBlank()) "" else null)
            pass = ""
            onMessage(tr(if (client.available(context)) "OpenSubtitles gespeichert." else "Kein API-Schlüssel – Online-Untertitel sind aus."))
        }
    }
}

/** Panel for a settings sub-page: frosted glass on the right, the rest of the screen dimmed. */
@Composable
private fun SettingsOverlay(
    title: String,
    width: androidx.compose.ui.unit.Dp,
    glass: dev.chrisbanes.haze.HazeState,
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    val first = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(title) {
        repeat(12) {
            androidx.compose.runtime.withFrameNanos { }
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                .clickable(interactionSource = null, indication = null, onClick = onClose)
        )
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.align(Alignment.CenterEnd).width(width).fillMaxHeight()
                .padding(12.dp)
                .frostedPanel(glass, shape)
                // Keep the focus inside the panel while it is open.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)) {
                Text(tr(title).uppercase(), color = Az.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp, maxLines = 1, modifier = Modifier.weight(1f))
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .focusRequester(first),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) { content() }
        }
    }
}

/** Categories shown; the IPTV-only edition has no media servers ("Mediathek"). */
private val settingsCategories: List<SettingsCategory> =
    SettingsCategory.entries.filter { it != SettingsCategory.SERVERS || com.avio.player.data.MediaServers.enabled }
