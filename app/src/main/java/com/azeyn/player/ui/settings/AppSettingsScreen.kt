package com.azeyn.player.ui.settings

import com.azeyn.player.ui.tr
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.azeyn.player.data.BackdropInterval
import com.azeyn.player.data.BackdropMode
import com.azeyn.player.data.BackdropSettings
import com.azeyn.player.ui.NetImage
import com.azeyn.player.ui.SectionSearchField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import com.azeyn.player.data.CatalogSettings
import com.azeyn.player.data.PlaybackHistoryRepository
import com.azeyn.player.data.RefreshMode
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FocusRow
import com.azeyn.player.ui.ChoiceTile
import com.azeyn.player.ui.glass
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings: playlist refresh interval and manual refresh, playlists, history
 * and image cache. Licenses are bought and managed on the AVIO website.
 */
@Composable
fun AppSettingsScreen(onOpenPlaylists: () -> Unit, onDataRefreshed: () -> Unit, onBackdropChanged: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(CatalogSettings.refreshMode(context)) }
    var lastUpdated by remember { mutableLongStateOf(CatalogSettings.lastUpdated(context) ?: 0L) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(tr("Einstellungen"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        // Categories: only the chosen one is shown below.
        var category by remember { mutableStateOf(SettingsCategory.GENERAL) }
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
        ) {
            items(SettingsCategory.entries.size) { i ->
                val c = SettingsCategory.entries[i]
                com.azeyn.player.ui.TvPill(c.label, selected = c == category) {
                    // Jugendschutz itself is protected by the PIN.
                    val reason = if (c == SettingsCategory.PARENTAL && com.azeyn.player.data.ParentalControl.hasPin) "PIN für den Jugendschutz" else null
                    com.azeyn.player.data.PinPrompt.ask(reason) { category = c; message = null }
                }
            }
        }
        when (category) {
            SettingsCategory.GENERAL -> {
        Section("Playlist-Aktualisierung")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RefreshMode.entries.forEach { option ->
                ChoiceTile(option.label, selected = option == mode) {
                    mode = option
                    CatalogSettings.setRefreshMode(context, option)
                }
            }
            ChoiceTile(
                "↻ Jetzt",
                if (lastUpdated > 0L) formatDate(lastUpdated) else "Neu laden"
            ) {
                CatalogSettings.clearCatalog(context)
                lastUpdated = 0L
                message = tr("Playlist wird beim nächsten Öffnen neu geladen.")
                onDataRefreshed()
            }
        }

        Section("Inhalte")
        FocusRow(onClick = onOpenPlaylists) {
            Text(tr("Playlists verwalten"), color = Color.White, modifier = Modifier.weight(1f))
            Text("›", color = Az.Muted, fontSize = 20.sp)
        }
        FocusRow(onClick = {
            scope.launch {
                runCatching { PlaybackHistoryRepository(context.applicationContext).clear() }
                    .onSuccess { message = tr("Verlauf und Weiterschauen wurden gelöscht.") }
                    .onFailure { message = it.message ?: tr("Verlauf konnte nicht gelöscht werden.") }
            }
        }) {
            Text(tr("Verlauf löschen"), color = Color.White, modifier = Modifier.weight(1f))
        }
        FocusRow(onClick = {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            message = tr("Bildcache geleert.")
        }) {
            Text(tr("Bildcache leeren"), color = Color.White, modifier = Modifier.weight(1f))
        }

        Section("Zusatz-EPG")
        Text(
            tr("Freie Programmdaten (epgshare01) für Sender, zu denen dein Anbieter kein Programm liefert. ") +
                "AVIO erkennt die Länder deiner Playlists selbst (z. B. „DE:“, „TR |“) und lädt nur diese. Aktualisierung alle 12 Stunden.",
            color = Az.Muted, fontSize = 13.sp
        )
        var extraOn by remember { mutableStateOf(com.azeyn.player.data.ExtraEpg.enabled(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceTile("Zusatz-EPG", if (extraOn) "An" else "Aus", selected = extraOn) {
                extraOn = !extraOn; com.azeyn.player.data.ExtraEpg.setEnabled(context, extraOn)
            }
            if (extraOn) ChoiceTile("Jetzt aktualisieren", "Programmdaten neu laden") {
                scope.launch {
                    message = tr("Zusatz-EPG wird geladen …")
                    runCatching {
                        val playlists = com.azeyn.player.data.PlaylistRepository(context.applicationContext).all()
                            .filter { it.kind == "XTREAM" || it.kind == "M3U" }
                        val catalogs = playlists.map { p -> com.azeyn.player.data.Catalogs.live(context, p) }
                        val all = catalogs.flatMap { it.channels(null) }
                        val names = catalogs.flatMap { it.allGroups() }.associate { it.id to it.name }
                        com.azeyn.player.data.ExtraEpg.ensure(context, all, names, force = true)
                    }
                    message = "Zusatz-EPG: Programm für ${com.azeyn.player.data.ExtraEpg.matchedCount()} Sender."
                }
            }
        }
        if (extraOn && com.azeyn.player.data.ExtraEpg.detected.isNotEmpty()) {
            Text(
                tr("Erkannte Länder: ") + com.azeyn.player.data.ExtraEpg.detected.joinToString { com.azeyn.player.data.ExtraEpg.countryName(it) },
                color = Az.Muted, fontSize = 12.sp
            )
        }
        WeatherSection { message = it }
        Section("Intro")
        var intro by remember { mutableStateOf(CatalogSettings.introEnabled(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("An", "Intro beim Start", selected = intro) {
                intro = true; CatalogSettings.setIntroEnabled(context, true)
            }
            ChoiceTile("Aus", "Direkt zur App", selected = !intro) {
                intro = false; CatalogSettings.setIntroEnabled(context, false)
            }
        }

            }
            SettingsCategory.PLAYBACK -> {
        Section("Bild-Ton-Sync")
        Text(
            tr("Bild-Ton-Sync über die TV-Hardware hilft, wenn der Ton bei 4K hinterherläuft. Greift ab dem nächsten Sender/Film."),
            color = Az.Muted, fontSize = 13.sp
        )
        var tunneling by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.tunneling(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceTile("Sync an", "Hardware-Sync", selected = tunneling) {
                tunneling = true; com.azeyn.player.playback.PlaybackSettings.setTunneling(context, true)
            }
            ChoiceTile("Sync aus", "Falls Bild ruckelt", selected = !tunneling) {
                tunneling = false; com.azeyn.player.playback.PlaybackSettings.setTunneling(context, false)
            }
        }

        Section("Puffer")
        Text(tr("Wie viel vorgeladen wird: kleiner schaltet schneller um, größer hat weniger Aussetzer."), color = Az.Muted, fontSize = 13.sp)
        var buffer by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.buffer(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.azeyn.player.playback.BufferSize.entries.forEach { option ->
                ChoiceTile(option.label, option.hint, selected = option == buffer) {
                    buffer = option; com.azeyn.player.playback.PlaybackSettings.setBuffer(context, option)
                }
            }
        }

        Section("Audio-Decoder")
        Text(
            tr("FFmpeg (Software) dekodiert Dolby Digital (AC3/E-AC3), DTS, TrueHD und MP2 in der App. Hilft, wenn der Ton fehlt, hakt oder nicht synchron ist.") +
                if (!com.azeyn.player.playback.PlayerFactory.ffmpegAvailable()) " (FFmpeg ist auf diesem Gerät nicht verfügbar.)" else "",
            color = Az.Muted, fontSize = 13.sp
        )
        var audio by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.audioDecoder(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.azeyn.player.playback.AudioDecoder.entries.forEach { option ->
                ChoiceTile(option.label, option.hint, selected = option == audio) {
                    audio = option; com.azeyn.player.playback.PlaybackSettings.setAudioDecoder(context, option)
                }
            }
        }

        Section("User-Agent")
        Text(tr("Mit welcher Kennung AVIO Streams abruft. Manche Anbieter liefern nur an bestimmte Player – dann hier wechseln. Gilt ab dem nächsten Sender/Film."),
            color = Az.Muted, fontSize = 13.sp)
        var agent by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.userAgent(context)) }
        var customAgent by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.customUserAgent(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.azeyn.player.playback.UserAgent.entries.forEach { option ->
                ChoiceTile(option.label, selected = option == agent) {
                    agent = option; com.azeyn.player.playback.PlaybackSettings.setUserAgent(context, option)
                }
            }
        }
        if (agent == com.azeyn.player.playback.UserAgent.CUSTOM) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                com.azeyn.player.ui.TvTextField(customAgent, { customAgent = it }, "Eigener User-Agent", Modifier.weight(1f),
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
                com.azeyn.player.ui.TvPill("Speichern", selected = true) {
                    com.azeyn.player.playback.PlaybackSettings.setUserAgent(context, agent, customAgent)
                    message = tr("User-Agent gespeichert.")
                }
            }
        }

        Section("Bildrate anpassen (AFR)")
        Text(
            tr("Stellt den Fernseher auf die Bildrate des Senders/Films um (z. B. 50 Hz). Das Bild läuft gleichmäßiger; ") +
                "beim Start ist der Bildschirm kurz schwarz. Nicht jedes Gerät unterstützt das.",
            color = Az.Muted, fontSize = 13.sp
        )
        var afrLive by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.autoFrameRate(context, true)) }
        var afrVod by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.autoFrameRate(context, false)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceTile("Live TV", if (afrLive) "An" else "Aus", selected = afrLive) {
                afrLive = !afrLive; com.azeyn.player.playback.PlaybackSettings.setAutoFrameRate(context, true, afrLive)
            }
            ChoiceTile("Filme & Serien", if (afrVod) "An" else "Aus", selected = afrVod) {
                afrVod = !afrVod; com.azeyn.player.playback.PlaybackSettings.setAutoFrameRate(context, false, afrVod)
            }
        }
            }
            SettingsCategory.LOOK -> {
        Section("Sprache")
        Text(tr("Sprache der App – unabhängig von der Sprache des Fernsehers."), color = Az.Muted, fontSize = 13.sp)
        val chosenLanguage = remember { com.azeyn.player.data.AppLanguage.chosen(context) }
        com.azeyn.player.data.AppLanguage.choices.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (code, name) ->
                    ChoiceTile(name, selected = code == chosenLanguage) {
                        if (code != chosenLanguage) {
                            com.azeyn.player.data.AppLanguage.setChosen(context, code)
                            (context as? android.app.Activity)?.recreate()
                        }
                    }
                }
            }
        }
        Section("Bildrand (Overscan)")
        Text(tr("Schneidet dein Fernseher die Ränder ab, rückt AVIO Menüs und Listen etwas nach innen."), color = Az.Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.azeyn.player.ui.ScreenFit.overscanLabels.forEachIndexed { i, label ->
                ChoiceTile(label, selected = i == com.azeyn.player.ui.ScreenFit.overscan) {
                    com.azeyn.player.ui.ScreenFit.setOverscan(context, i)
                }
            }
        }
        Section("Senderliste im Player")
        Text(tr("Breite von Gruppen- und Senderliste beim Live-TV-Schauen."), color = Az.Muted, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.azeyn.player.ui.ScreenFit.listLabels.forEachIndexed { i, label ->
                ChoiceTile(label, selected = i == com.azeyn.player.ui.ScreenFit.listWidth) {
                    com.azeyn.player.ui.ScreenFit.setListWidth(context, i)
                }
            }
        }
        Section("Darstellung")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            com.azeyn.player.data.UiSize.entries.forEach { option ->
                ChoiceTile(
                    option.label, option.description,
                    selected = option == com.azeyn.player.data.UiSizeSetting.current
                ) { com.azeyn.player.data.UiSizeSetting.set(context, option) }
            }
        }

        AccentSection()
            }
            SettingsCategory.PARENTAL -> ParentalSettings { message = it }
            SettingsCategory.MEDIA -> {
        Section("Mediaserver")
        Text(
            tr("Eigene Mediatheken verbinden – Jellyfin, Emby und Plex, jeweils ein Server. Jeder verbundene Server bekommt einen eigenen Eintrag im Menü."),
            color = Az.Muted, fontSize = 13.sp
        )
        ServerLoginSection(com.azeyn.player.data.MediaServerType.JELLYFIN) { message = it }
        ServerLoginSection(com.azeyn.player.data.MediaServerType.EMBY) { message = it }
        PlexSection { message = it }
        OpenSubtitlesSection { message = it }

            }
            SettingsCategory.SYSTEM -> {
        Section("Sicherung")
        BackupSettings { message = it }
        UpdateSection { message = it }
        Section("Fehlerprotokoll")
        Text(
            tr("Zeichnet auf, was die App lädt und welche Fehler auftreten. Zugangsdaten und Serveradressen werden unkenntlich gemacht."),
            color = Az.Muted, fontSize = 13.sp
        )
        var logPanel by remember { mutableStateOf(false) }
        val tv = remember { com.azeyn.player.ui.isTvDevice(context) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("Aufs Handy", "Per QR-Code laden") { logPanel = true }
            if (!tv) {
                ChoiceTile("Teilen", "Mail, Messenger …") {
                    runCatching { com.azeyn.player.ui.shareLog(context) }
                        .onFailure { message = tr("Teilen ist auf diesem Gerät nicht möglich.") }
                }
            }
            ChoiceTile("Löschen", "Neu beginnen") {
                com.azeyn.player.data.AppLog.clear()
                message = tr("Protokoll gelöscht.")
            }
        }
        if (logPanel) com.azeyn.player.ui.LogDownloadPanel(onDismiss = { logPanel = false })

        Section("Über AVIO")
        com.azeyn.player.ui.AvioLogo(size = 34.sp, showClaim = true)
        Text(tr("Version ") + com.azeyn.player.BuildConfig.VERSION_NAME + " (" + com.azeyn.player.BuildConfig.VERSION_CODE + ")" +
            " · Signatur " + com.azeyn.player.data.AppLog.signature(context),
            color = Az.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        Section("Lizenz")
        if (com.azeyn.player.data.License.enabled) {
            com.azeyn.player.ui.LicenseCard(Modifier.padding(vertical = 6.dp))
        } else {
            Text(tr("In dieser Testversion ist die Lizenzprüfung ausgeschaltet."), color = Az.Muted, fontSize = 13.sp)
        }
        Text(
            tr("Lizenzen (monatlich, jährlich, Lifetime) werden ausschließlich auf der AVIO-Website gekauft und verwaltet. ") +
                tr("Es gibt keine In-App-Käufe."),
            color = Az.Muted, fontSize = 13.sp
        )

        Section("Rechtliches")
        var licensesPanel by remember { mutableStateOf(false) }
        var privacyPanel by remember { mutableStateOf(false) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("Datenschutz", "Was AVIO speichert und anfragt") { privacyPanel = true }
            ChoiceTile("Open-Source-Lizenzen", "Verwendete Komponenten") { licensesPanel = true }
        }
        com.azeyn.player.ui.TmdbAttribution(Modifier.padding(top = 10.dp))
        if (licensesPanel) com.azeyn.player.ui.LicensesPanel(onDismiss = { licensesPanel = false })
        if (privacyPanel) com.azeyn.player.ui.PrivacyPanel(onDismiss = { privacyPanel = false })

            }
        }

        message?.let {
            Spacer(Modifier.height(12.dp))
            Text(
                it, color = Az.Cyan,
                modifier = Modifier.fillMaxWidth().background(Az.Surface, RoundedCornerShape(4.dp)).padding(12.dp)
            )
        }
    }
}

private enum class SettingsCategory(val label: String) {
    GENERAL("Allgemein"), PLAYBACK("Wiedergabe"), LOOK("Darstellung"), PARENTAL("Jugendschutz"), MEDIA("Mediathek"), SYSTEM("System & Info")
}

@Composable
private fun Section(title: String) {
    Text(tr(title).uppercase(Locale.getDefault()), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)
    )
}

private fun formatDate(ms: Long): String = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ms))

/** Background style, change interval and own images. */
@Composable
private fun BackdropSection(onChanged: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(BackdropSettings.mode(context)) }
    var interval by remember { mutableStateOf(BackdropSettings.interval(context)) }
    var images by remember { mutableStateOf(BackdropSettings.images(context)) }
    var link by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        BackdropSettings.addImages(context, uris.map(Uri::toString))
        images = BackdropSettings.images(context)
        onMessage("${uris.size} Bild(er) hinzugefügt.")
        onChanged()
    }

    Section("Hintergrund")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BackdropMode.entries.forEach { option ->
            ChoiceTile(option.label, option.description, selected = option == mode) {
                mode = option
                BackdropSettings.setMode(context, option)
                onChanged()
            }
        }
    }
    if (mode == BackdropMode.AURORA || mode == BackdropMode.POSTERS || mode == BackdropMode.CUSTOM) {
        Text(tr("Bild wechselt alle"), color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BackdropInterval.entries.forEach { option ->
                ChoiceTile(option.label, selected = option == interval) {
                    interval = option
                    BackdropSettings.setInterval(context, option)
                    onChanged()
                }
            }
        }
    }
    if (mode == BackdropMode.CUSTOM) {
        Text(tr("Eigene Bilder"), color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        FocusRow(onClick = {
            try {
                picker.launch(arrayOf("image/*"))
            } catch (e: ActivityNotFoundException) {
                onMessage(tr("Auf diesem Gerät gibt es keine Bildauswahl – füge die Bilder per Link hinzu."))
            }
        }) {
            Text(tr("Bilder vom Gerät hinzufügen"), color = Color.White, modifier = Modifier.weight(1f))
            Text("+", color = Az.Cyan, fontSize = 20.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionSearchField(
                query = link,
                onQueryChange = { link = it },
                placeholder = tr("Bild-Link (https://…)"),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            FocusRow(onClick = {
                val url = link.trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    BackdropSettings.addImages(context, listOf(url))
                    images = BackdropSettings.images(context)
                    link = ""
                    onChanged()
                } else {
                    onMessage(tr("Bitte einen Link beginnend mit https:// eingeben."))
                }
            }) {
                Text(tr("Hinzufügen"), color = Color.White)
            }
        }
        if (images.isEmpty()) {
            Text(tr("Noch keine eigenen Bilder – bis dahin läuft Aurora."), color = Az.Muted, fontSize = 12.sp)
        }
        images.forEach { image ->
            FocusRow(onClick = {
                BackdropSettings.removeImage(context, image)
                images = BackdropSettings.images(context)
                onChanged()
            }) {
                NetImage(image, Modifier.size(width = 80.dp, height = 45.dp).clip(RoundedCornerShape(4.dp)), androidx.compose.ui.layout.ContentScale.Crop)
                Spacer(Modifier.width(12.dp))
                Text(
                    image.substringAfterLast('/').ifBlank { image },
                    color = Color.White, fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(tr("Entfernen"), color = Az.Muted, fontSize = 12.sp)
            }
        }
    }
}

/** Town for the weather shown next to the clock on Home. */
@Composable
private fun WeatherSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var place by remember { mutableStateOf(com.azeyn.player.data.WeatherRepository.place(context)) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.azeyn.player.data.WeatherPlace>>(emptyList()) }

    Section("Wetter")
    Text(
        place?.let { "Standort: ${it.name} · Daten von Open-Meteo" } ?: tr("Kein Standort – das Wetter wird nicht angezeigt."),
        color = Az.Muted, fontSize = 13.sp
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        com.azeyn.player.ui.TvTextField(
            query, { query = it }, "Ort eingeben, z. B. Hamburg", Modifier.weight(1f),
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Text
        )
        com.azeyn.player.ui.TvPill("Suchen") {
            if (query.isBlank()) return@TvPill
            scope.launch {
                results = runCatching { com.azeyn.player.data.WeatherRepository.search(query) }.getOrDefault(emptyList())
                if (results.isEmpty()) onMessage(tr("Kein Ort gefunden."))
            }
        }
        if (place != null) {
            com.azeyn.player.ui.TvPill("Aus") {
                com.azeyn.player.data.WeatherRepository.setPlace(context, null)
                place = null
                results = emptyList()
            }
        }
    }
    results.forEach { found ->
        FocusRow(onClick = {
            com.azeyn.player.data.WeatherRepository.setPlace(context, found)
            place = found
            results = emptyList()
            query = ""
            onMessage("Wetter für ${found.name} eingestellt.")
        }) {
            Text(found.name, color = Color.White, modifier = Modifier.weight(1f))
            Text(tr("Übernehmen"), color = Az.Cyan, fontSize = 13.sp)
        }
    }
}

/**
 * Update from an APK file: compares version and signature with the installed
 * app first and names the exact reason if Android would refuse it.
 */
@Composable
private fun UpdateSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    var check by remember { mutableStateOf<com.azeyn.player.data.ApkCheck?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { com.azeyn.player.data.UpdateInstaller.check(context, uri) }
            .onSuccess { result ->
                check = result
                com.azeyn.player.data.AppLog.i("Update", "Geprüft: ${result.versionName} (${result.versionCode}), Signatur ${result.signature}, installiert ${result.installedVersionCode}/${result.installedSignature}")
            }
            .onFailure { onMessage(it.message ?: tr("Datei konnte nicht gelesen werden.")) }
    }

    // In-app update from the update address.
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf<com.azeyn.player.data.UpdateInfo?>(null) }
    var auto by remember { mutableStateOf(com.azeyn.player.data.UpdateChecker.autoCheck(context)) }
    var address by remember { mutableStateOf(com.azeyn.player.data.UpdateChecker.customUrl(context)) }
    var checking by remember { mutableStateOf(false) }
    Section("Updates")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile(if (checking) "Prüfe …" else "Jetzt prüfen", "Version " + com.azeyn.player.BuildConfig.VERSION_NAME) {
            if (checking) return@ChoiceTile
            checking = true
            scope.launch {
                val found = com.azeyn.player.data.UpdateChecker.check(context)
                checking = false
                if (found != null) available = found else onMessage(tr("AVIO ist aktuell (oder die Update-Adresse ist nicht erreichbar)."))
            }
        }
        ChoiceTile("Beim Start", "Automatisch prüfen", selected = auto) {
            auto = true; com.azeyn.player.data.UpdateChecker.setAutoCheck(context, true)
        }
        ChoiceTile("Nur manuell", "Nicht beim Start", selected = !auto) {
            auto = false; com.azeyn.player.data.UpdateChecker.setAutoCheck(context, false)
        }
    }
    Text(
        if (com.azeyn.player.data.UpdateChecker.customUrl(context).isBlank()) tr("Update-Quelle: AVIO-Updateserver (avio.cko.pp.ua).")
        else "Update-Quelle: eigene Adresse (unten). Leeren, um den AVIO-Updateserver zu nutzen.",
        color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 4.dp)) {
        com.azeyn.player.ui.TvTextField(address, { address = it }, "Eigene Adresse (optional, latest.json)", Modifier.weight(1f))
        com.azeyn.player.ui.TvPill("Speichern") {
            com.azeyn.player.data.UpdateChecker.setUrl(context, address)
            onMessage(if (address.isBlank()) tr("Hinterlegte Update-Quelle wird verwendet.") else tr("Eigene Update-Adresse gespeichert."))
        }
    }
    available?.let { com.azeyn.player.ui.UpdateDialog(it, onDismiss = { available = null }) }

    Section("Update aus Datei")
    Text(
        tr("APK-Datei auswählen – die App prüft Version und Signatur und installiert das Update ohne Deinstallieren."),
        color = Az.Muted, fontSize = 13.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile("APK auswählen", "Aus Downloads") {
            try {
                picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
            } catch (e: ActivityNotFoundException) {
                onMessage(tr("Auf diesem Gerät gibt es keine Dateiauswahl."))
            }
        }
        val current = check
        if (current != null && current.problem == null) {
            ChoiceTile("Installieren", "Version ${current.versionName}", selected = true) {
                if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                    onMessage(tr("Bitte erlauben: AVIO darf Apps installieren."))
                    runCatching {
                        context.startActivity(
                            Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                } else {
                    runCatching { com.azeyn.player.data.UpdateInstaller.install(context, current) }
                        .onFailure {
                            com.azeyn.player.data.AppLog.e("Update", "Installation konnte nicht starten", it)
                            onMessage("Installation konnte nicht starten: ${it.message}")
                        }
                }
            }
        }
    }
    check?.let { c ->
        Text(
            "Datei: Version ${c.versionName} (Nr. ${c.versionCode}) · Signatur ${c.signature}\n" +
                "Installiert: Nr. ${c.installedVersionCode} · Signatur ${c.installedSignature}",
            color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
        )
        c.problem?.let { Text(it, color = Az.Error, fontSize = 13.sp) }
    }
}

/** Neon colour for the menu line, focus and the glow behind posters. */
@Composable
private fun AccentSection() {
    val context = LocalContext.current
    val current = com.azeyn.player.data.AccentSetting.color
    val bg = com.azeyn.player.ui.BackgroundVideoSetting
    var wallpapers by remember { mutableStateOf(bg.wallpapers(context)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && bg.addWallpaper(context, uri)) wallpapers = bg.wallpapers(context)
    }
    Section("Hintergrund")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceTile("Animiert", "Wellen in Endlosschleife", selected = bg.image == null && bg.enabled) { bg.set(context, true) }
        ChoiceTile("Schwarz", "Ruhig und sparsam", selected = bg.image == null && !bg.enabled) { bg.set(context, false) }
        ChoiceTile("+ Wallpaper hinzufügen", "Bild aus dem Dateimanager") {
            runCatching { picker.launch(arrayOf("image/*")) }
        }
    }
    if (wallpapers.isNotEmpty()) {
        Text(tr("Eigene Wallpaper – OK wählt aus, „Entfernen“ löscht das gewählte."), color = Az.Muted, fontSize = 12.sp)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(wallpapers.size) { i ->
                val file = wallpapers[i]
                val chosen = bg.image == file.absolutePath
                var focused by remember { mutableStateOf(false) }
                coil3.compose.AsyncImage(
                    model = file, contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.width(160.dp).height(90.dp)
                        .border(if (focused || chosen) 2.dp else 0.dp, if (focused) Color.White else Az.Cyan, RoundedCornerShape(3.dp))
                        .clip(RoundedCornerShape(3.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .clickable { bg.setImage(context, file.absolutePath) }
                )
            }
        }
        bg.image?.let { path ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceTile("Entfernen", "Gewähltes Wallpaper löschen") {
                    bg.removeWallpaper(context, java.io.File(path)); wallpapers = bg.wallpapers(context)
                }
            }
        }
    }

    Section("Neonfarbe")
    Text(tr("Farbe der Leuchtlinie am Menü, der Auswahl und des Leuchtens hinter den Postern."), color = Az.Muted, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
        com.azeyn.player.data.AccentSetting.presets.forEach { (name, color) ->
            ColorSwatch(color, selected = color == current, label = name) {
                com.azeyn.player.data.AccentSetting.set(context, color)
            }
        }
    }
    Text(tr("Eigene Farbe"), color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(com.azeyn.player.data.AccentSetting.palette.size) { i ->
            val color = com.azeyn.player.data.AccentSetting.palette[i]
            ColorSwatch(color, selected = color == current, label = null) {
                com.azeyn.player.data.AccentSetting.set(context, color)
            }
        }
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, label: String?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(if (label != null) 52.dp else 40.dp)
                .shadow(if (focused || selected) 14.dp else 0.dp, androidx.compose.foundation.shape.CircleShape, ambientColor = color, spotColor = color)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(color)
                .border(
                    if (focused) 3.dp else if (selected) 2.dp else 0.dp,
                    if (focused) Color.White else if (selected) Color.White.copy(alpha = 0.7f) else Color.Transparent,
                    androidx.compose.foundation.shape.CircleShape
                )
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", color = Color.Black, fontWeight = FontWeight.Bold)
        }
        label?.let { Text(it, color = if (selected) Color.White else Az.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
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

    Text(type.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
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

    Text(tr("Plex"), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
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
    Section("Online-Untertitel (OpenSubtitles)")
    Text(
        tr("Im Player unter Untertitel → „Online suchen“. Ohne Konto sind wenige Downloads pro Tag möglich, mit kostenlosem OpenSubtitles.com-Konto mehr. Ein eigener API-Schlüssel ist nur nötig, wenn die App keinen mitbringt."),
        color = Az.Muted, fontSize = 13.sp
    )
    Text(tr("Gesuchte Sprachen"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
    Text(tr("Nichts gewählt = automatisch (App-Sprache und Englisch). Mehrere Sprachen möglich."), color = Az.Muted, fontSize = 12.sp)
    var langs by remember { mutableStateOf(client.chosenLanguages(context)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceTile("Automatisch", selected = langs.isEmpty()) {
            langs = emptyList(); client.setChosenLanguages(context, langs)
        }
    }
    client.languageChoices.chunked(5).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (code, name) ->
                ChoiceTile(name, selected = code in langs) {
                    langs = if (code in langs) langs - code else langs + code
                    client.setChosenLanguages(context, langs)
                }
            }
        }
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
