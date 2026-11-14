package com.azeyn.player.ui.settings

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
 * and image cache. Licenses are bought and managed on the AZEYN website.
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
        Text("Einstellungen", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        Section("Playlist-Aktualisierung")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RefreshMode.entries.forEach { option ->
                ChoiceTile(option.label, selected = option == mode, modifier = Modifier.weight(1f)) {
                    mode = option
                    CatalogSettings.setRefreshMode(context, option)
                }
            }
            ChoiceTile(
                "↻ Jetzt",
                if (lastUpdated > 0L) formatDate(lastUpdated) else "Neu laden",
                modifier = Modifier.weight(1f)
            ) {
                CatalogSettings.clearCatalog(context)
                lastUpdated = 0L
                message = "Playlist wird beim nächsten Öffnen neu geladen."
                onDataRefreshed()
            }
        }

        Section("Mediaserver")
        // Only one media library: once one is connected, the others are hidden until it is removed.
        val connectedServer = com.azeyn.player.data.MediaServerType.entries
            .firstOrNull { com.azeyn.player.data.MediaServers.configs.containsKey(it) }
        Text(
            if (connectedServer == null) "Eine eigene Mediathek verbinden – Jellyfin, Emby oder Plex. Es ist nur ein Server möglich; er bekommt einen eigenen Eintrag im Menü."
            else "Verbunden: ${connectedServer.label}. Es ist nur ein Mediaserver möglich – für einen anderen zuerst diesen entfernen.",
            color = Az.Muted, fontSize = 13.sp
        )
        if (connectedServer == null || connectedServer == com.azeyn.player.data.MediaServerType.JELLYFIN)
            ServerLoginSection(com.azeyn.player.data.MediaServerType.JELLYFIN) { message = it }
        if (connectedServer == null || connectedServer == com.azeyn.player.data.MediaServerType.EMBY)
            ServerLoginSection(com.azeyn.player.data.MediaServerType.EMBY) { message = it }
        if (connectedServer == null || connectedServer == com.azeyn.player.data.MediaServerType.PLEX)
            PlexSection { message = it }

        AccentSection()

        Section("Inhalte")
        FocusRow(onClick = onOpenPlaylists) {
            Text("Playlists verwalten", color = Color.White, modifier = Modifier.weight(1f))
            Text("›", color = Az.Muted, fontSize = 20.sp)
        }
        FocusRow(onClick = {
            scope.launch {
                runCatching { PlaybackHistoryRepository(context.applicationContext).clear() }
                    .onSuccess { message = "Verlauf und Weiterschauen wurden gelöscht." }
                    .onFailure { message = it.message ?: "Verlauf konnte nicht gelöscht werden." }
            }
        }) {
            Text("Verlauf löschen", color = Color.White, modifier = Modifier.weight(1f))
        }
        FocusRow(onClick = {
            val loader = SingletonImageLoader.get(context)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
            message = "Bildcache geleert."
        }) {
            Text("Bildcache leeren", color = Color.White, modifier = Modifier.weight(1f))
        }

        WeatherSection { message = it }

        Section("Wiedergabe")
        Text(
            "Bild-Ton-Sync über die TV-Hardware hilft, wenn der Ton bei 4K hinterherläuft. Greift ab dem nächsten Sender/Film.",
            color = Az.Muted, fontSize = 13.sp
        )
        var tunneling by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.tunneling(context)) }
        var largeBuffer by remember { mutableStateOf(com.azeyn.player.playback.PlaybackSettings.largeBuffer(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("Sync an", "Hardware-Sync", selected = tunneling, modifier = Modifier.width(160.dp)) {
                tunneling = true; com.azeyn.player.playback.PlaybackSettings.setTunneling(context, true)
            }
            ChoiceTile("Sync aus", "Falls Bild ruckelt", selected = !tunneling, modifier = Modifier.width(160.dp)) {
                tunneling = false; com.azeyn.player.playback.PlaybackSettings.setTunneling(context, false)
            }
            ChoiceTile("Puffer normal", "Schnelles Umschalten", selected = !largeBuffer, modifier = Modifier.width(170.dp)) {
                largeBuffer = false; com.azeyn.player.playback.PlaybackSettings.setLargeBuffer(context, false)
            }
            ChoiceTile("Puffer groß", "Weniger Aussetzer", selected = largeBuffer, modifier = Modifier.width(170.dp)) {
                largeBuffer = true; com.azeyn.player.playback.PlaybackSettings.setLargeBuffer(context, true)
            }
        }

        Section("Darstellung")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            com.azeyn.player.data.UiSize.entries.forEach { option ->
                ChoiceTile(
                    option.label, option.description,
                    selected = option == com.azeyn.player.data.UiSizeSetting.current,
                    modifier = Modifier.width(180.dp)
                ) { com.azeyn.player.data.UiSizeSetting.set(context, option) }
            }
        }

        Section("Startvideo")
        var intro by remember { mutableStateOf(CatalogSettings.introEnabled(context)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("An", "Intro beim Start", selected = intro, modifier = Modifier.width(180.dp)) {
                intro = true; CatalogSettings.setIntroEnabled(context, true)
            }
            ChoiceTile("Aus", "Direkt zur App", selected = !intro, modifier = Modifier.width(180.dp)) {
                intro = false; CatalogSettings.setIntroEnabled(context, false)
            }
        }

        Section("Fehlerprotokoll")
        Text(
            "Zeichnet auf, was die App lädt und welche Fehler auftreten. Zugangsdaten und Serveradressen werden unkenntlich gemacht.",
            color = Az.Muted, fontSize = 13.sp
        )
        var logPanel by remember { mutableStateOf(false) }
        val tv = remember { com.azeyn.player.ui.isTvDevice(context) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceTile("Aufs Handy", "Per QR-Code laden", modifier = Modifier.width(180.dp)) { logPanel = true }
            if (!tv) {
                ChoiceTile("Teilen", "Mail, Messenger …", modifier = Modifier.width(180.dp)) {
                    runCatching { com.azeyn.player.ui.shareLog(context) }
                        .onFailure { message = "Teilen ist auf diesem Gerät nicht möglich." }
                }
            }
            ChoiceTile("Löschen", "Neu beginnen", modifier = Modifier.width(180.dp)) {
                com.azeyn.player.data.AppLog.clear()
                message = "Protokoll gelöscht."
            }
        }
        if (logPanel) com.azeyn.player.ui.LogDownloadPanel(onDismiss = { logPanel = false })

        UpdateSection { message = it }

        Section("Über AZEYN Player")
        com.azeyn.player.ui.AzeynLogo(size = 34.sp)
        Text("ONE PLAYER. ALL ENTERTAINMENT.", color = Az.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
        Text("Version " + com.azeyn.player.BuildConfig.VERSION_NAME + " (" + com.azeyn.player.BuildConfig.VERSION_CODE + ")" +
            " · Signatur " + com.azeyn.player.data.AppLog.signature(context),
            color = Az.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        Section("Lizenz")
        Text(
            "Lizenzen (monatlich, jährlich, Lifetime) werden ausschließlich auf der AZEYN-Website gekauft und verwaltet. " +
                "Es gibt keine In-App-Käufe.",
            color = Az.Muted, fontSize = 13.sp
        )

        message?.let {
            Spacer(Modifier.height(12.dp))
            Text(
                it, color = Az.Cyan,
                modifier = Modifier.fillMaxWidth().background(Az.Surface, RoundedCornerShape(4.dp)).padding(12.dp)
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title.uppercase(Locale.getDefault()), color = Az.Cyan, fontSize = 12.sp, letterSpacing = 2.sp,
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
            ChoiceTile(option.label, option.description, selected = option == mode, modifier = Modifier.weight(1f)) {
                mode = option
                BackdropSettings.setMode(context, option)
                onChanged()
            }
        }
    }
    if (mode == BackdropMode.AURORA || mode == BackdropMode.POSTERS || mode == BackdropMode.CUSTOM) {
        Text("Bild wechselt alle", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BackdropInterval.entries.forEach { option ->
                ChoiceTile(option.label, selected = option == interval, modifier = Modifier.width(150.dp)) {
                    interval = option
                    BackdropSettings.setInterval(context, option)
                    onChanged()
                }
            }
        }
    }
    if (mode == BackdropMode.CUSTOM) {
        Text("Eigene Bilder", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        FocusRow(onClick = {
            try {
                picker.launch(arrayOf("image/*"))
            } catch (e: ActivityNotFoundException) {
                onMessage("Auf diesem Gerät gibt es keine Bildauswahl – füge die Bilder per Link hinzu.")
            }
        }) {
            Text("Bilder vom Gerät hinzufügen", color = Color.White, modifier = Modifier.weight(1f))
            Text("+", color = Az.Cyan, fontSize = 20.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionSearchField(
                query = link,
                onQueryChange = { link = it },
                placeholder = "Bild-Link (https://…)",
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
                    onMessage("Bitte einen Link beginnend mit https:// eingeben.")
                }
            }, modifier = Modifier.width(140.dp)) {
                Text("Hinzufügen", color = Color.White)
            }
        }
        if (images.isEmpty()) {
            Text("Noch keine eigenen Bilder – bis dahin läuft Aurora.", color = Az.Muted, fontSize = 12.sp)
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
                Text("Entfernen", color = Az.Muted, fontSize = 12.sp)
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
        place?.let { "Standort: ${it.name} · Daten von Open-Meteo" } ?: "Kein Standort – das Wetter wird nicht angezeigt.",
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
                if (results.isEmpty()) onMessage("Kein Ort gefunden.")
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
            Text("Übernehmen", color = Az.Cyan, fontSize = 13.sp)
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
            .onFailure { onMessage(it.message ?: "Datei konnte nicht gelesen werden.") }
    }

    // In-app update from the update address.
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf<com.azeyn.player.data.UpdateInfo?>(null) }
    var auto by remember { mutableStateOf(com.azeyn.player.data.UpdateChecker.autoCheck(context)) }
    var address by remember { mutableStateOf(com.azeyn.player.data.UpdateChecker.customUrl(context)) }
    var checking by remember { mutableStateOf(false) }
    Section("Updates")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile(if (checking) "Prüfe …" else "Jetzt prüfen", "Version " + com.azeyn.player.BuildConfig.VERSION_NAME, modifier = Modifier.width(190.dp)) {
            if (checking) return@ChoiceTile
            checking = true
            scope.launch {
                val found = com.azeyn.player.data.UpdateChecker.check(context)
                checking = false
                if (found != null) available = found else onMessage("AZEYN Player ist aktuell (oder die Update-Adresse ist nicht erreichbar).")
            }
        }
        ChoiceTile("Beim Start", "Automatisch prüfen", selected = auto, modifier = Modifier.width(190.dp)) {
            auto = true; com.azeyn.player.data.UpdateChecker.setAutoCheck(context, true)
        }
        ChoiceTile("Nur manuell", "Nicht beim Start", selected = !auto, modifier = Modifier.width(190.dp)) {
            auto = false; com.azeyn.player.data.UpdateChecker.setAutoCheck(context, false)
        }
    }
    Text(
        if (com.azeyn.player.data.UpdateChecker.hasBuiltIn) "Update-Quelle: in der App hinterlegt (verschlüsselt)."
        else "Keine Update-Quelle hinterlegt – unten eine eigene Adresse eintragen.",
        color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp)
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 4.dp)) {
        com.azeyn.player.ui.TvTextField(address, { address = it }, "Eigene Adresse (optional, latest.json)", Modifier.weight(1f))
        com.azeyn.player.ui.TvPill("Speichern") {
            com.azeyn.player.data.UpdateChecker.setUrl(context, address)
            onMessage(if (address.isBlank()) "Hinterlegte Update-Quelle wird verwendet." else "Eigene Update-Adresse gespeichert.")
        }
    }
    available?.let { com.azeyn.player.ui.UpdateDialog(it, onDismiss = { available = null }) }

    Section("Update aus Datei")
    Text(
        "APK-Datei auswählen – die App prüft Version und Signatur und installiert das Update ohne Deinstallieren.",
        color = Az.Muted, fontSize = 13.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile("APK auswählen", "Aus Downloads", modifier = Modifier.width(200.dp)) {
            try {
                picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
            } catch (e: ActivityNotFoundException) {
                onMessage("Auf diesem Gerät gibt es keine Dateiauswahl.")
            }
        }
        val current = check
        if (current != null && current.problem == null) {
            ChoiceTile("Installieren", "Version ${current.versionName}", selected = true, modifier = Modifier.width(200.dp)) {
                if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                    onMessage("Bitte erlauben: AZEYN Player darf Apps installieren.")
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
    Section("Hintergrund")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceTile("Animiert", "Wellen in Endlosschleife", selected = com.azeyn.player.ui.BackgroundVideoSetting.enabled,
            modifier = Modifier.width(200.dp)) { com.azeyn.player.ui.BackgroundVideoSetting.set(context, true) }
        ChoiceTile("Schwarz", "Ruhig und sparsam", selected = !com.azeyn.player.ui.BackgroundVideoSetting.enabled,
            modifier = Modifier.width(200.dp)) { com.azeyn.player.ui.BackgroundVideoSetting.set(context, false) }
    }

    Section("Neonfarbe")
    Text("Farbe der Leuchtlinie am Menü, der Auswahl und des Leuchtens hinter den Postern.", color = Az.Muted, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
        com.azeyn.player.data.AccentSetting.presets.forEach { (name, color) ->
            ColorSwatch(color, selected = color == current, label = name) {
                com.azeyn.player.data.AccentSetting.set(context, color)
            }
        }
    }
    Text("Eigene Farbe", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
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
                onMessage("Die Server-Adresse muss mit http:// oder https:// beginnen."); return@TvPill
            }
            busy = true
            scope.launch {
                runCatching { com.azeyn.player.data.MediaServers.connect(context, type, server, user, password) }
                    .onSuccess { onMessage("${type.label} verbunden – jetzt im Menü."); password = "" }
                    .onFailure {
                        com.azeyn.player.data.AppLog.e(type.label, "Verbinden fehlgeschlagen", it)
                        onMessage(it.message ?: "Verbindung fehlgeschlagen.")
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
 * confirmed, the account's server is linked automatically.
 */
@Composable
private fun PlexSection(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = com.azeyn.player.data.MediaServers.configs[com.azeyn.player.data.MediaServerType.PLEX]
    var code by remember { mutableStateOf<String?>(null) }
    var linking by remember { mutableStateOf(false) }

    Text("Plex", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
    Text(
        if (connected != null) "Verbunden mit dem Server „${connected.username}“."
        else "Mit deinem Plex-Konto verknüpfen: du bekommst einen Code für plex.tv/link.",
        color = Az.Muted, fontSize = 12.sp
    )
    code?.let {
        Text("Auf plex.tv/link eingeben:", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Text(it, color = Az.Cyan, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
        Text("Warte auf Bestätigung …", color = Az.Muted, fontSize = 12.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
        com.azeyn.player.ui.TvPill(if (linking) "Verknüpfe …" else "Mit Plex verbinden", selected = true) {
            if (linking) return@TvPill
            linking = true
            scope.launch {
                val clientId = com.azeyn.player.data.MediaServers.plexClientId(context)
                runCatching {
                    val (pinId, pinCode) = com.azeyn.player.data.PlexClient.requestPin(clientId)
                    code = pinCode
                    var token: String? = null
                    // Up to 5 minutes for entering the code.
                    repeat(100) {
                        if (token == null) {
                            kotlinx.coroutines.delay(3_000)
                            token = com.azeyn.player.data.PlexClient.pollPin(clientId, pinId)
                        }
                    }
                    val account = token ?: throw IllegalStateException("Der Code wurde nicht rechtzeitig bestätigt.")
                    val servers = com.azeyn.player.data.PlexClient.servers(clientId, account)
                    val (name, url) = servers.firstOrNull() ?: throw IllegalStateException("In deinem Plex-Konto wurde kein Server gefunden.")
                    com.azeyn.player.data.MediaServers.savePlex(context, url, name, account)
                    name
                }.onSuccess { onMessage("Plex verbunden: $it – jetzt im Menü.") }
                    .onFailure {
                        com.azeyn.player.data.AppLog.e("Plex", "Verknüpfen fehlgeschlagen", it)
                        onMessage(it.message ?: "Plex-Verbindung fehlgeschlagen.")
                    }
                code = null
                linking = false
            }
        }
        if (connected != null) {
            com.azeyn.player.ui.TvPill("Entfernen") {
                com.azeyn.player.data.MediaServers.disconnect(context, com.azeyn.player.data.MediaServerType.PLEX)
                onMessage("Plex entfernt.")
            }
        }
    }
}
