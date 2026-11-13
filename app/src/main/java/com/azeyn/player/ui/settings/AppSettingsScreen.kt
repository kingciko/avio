package com.azeyn.player.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 760.dp)
            .glass(RoundedCornerShape(22.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("Einstellungen", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)

        Section("Playlist-Aktualisierung")
        Text(
            "Sender, Filme und Serien werden auf dem Gerät gespeichert und erst nach diesem Zeitraum neu geladen.",
            color = Az.Muted, fontSize = 13.sp
        )
        Spacer(Modifier.height(6.dp))
        RefreshMode.entries.forEach { option ->
            FocusRow(
                onClick = {
                    mode = option
                    CatalogSettings.setRefreshMode(context, option)
                },
                selected = option == mode
            ) {
                Text(option.label, color = Color.White, modifier = Modifier.weight(1f))
                if (option == mode) Text("✓", color = Az.Cyan)
            }
        }
        Spacer(Modifier.height(4.dp))
        FocusRow(onClick = {
            CatalogSettings.clearCatalog(context)
            lastUpdated = 0L
            message = "Playlist wird beim nächsten Öffnen neu geladen."
            onDataRefreshed()
        }) {
            Column(Modifier.weight(1f)) {
                Text("Jetzt aktualisieren", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    if (lastUpdated > 0L) "Zuletzt geladen: " + formatDate(lastUpdated) else "Noch keine gespeicherten Daten",
                    color = Az.Muted, fontSize = 12.sp
                )
            }
            Text("↻", color = Az.Cyan, fontSize = 20.sp)
        }

        BackdropSection(onBackdropChanged) { message = it }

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

        Section("Start")
        var intro by remember { mutableStateOf(CatalogSettings.introEnabled(context)) }
        FocusRow(onClick = {
            intro = !intro
            CatalogSettings.setIntroEnabled(context, intro)
        }, selected = intro) {
            Column(Modifier.weight(1f)) {
                Text("Startvideo abspielen", color = Color.White)
                Text("Kurzes AZEYN-Intro beim Öffnen der App", color = Az.Muted, fontSize = 12.sp)
            }
            Text(if (intro) "An" else "Aus", color = if (intro) Az.Cyan else Az.Muted, fontWeight = FontWeight.SemiBold)
        }

        Section("Über AZEYN Player")
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.azeyn.player.R.drawable.brand_header), "AZEYN Player – One Player. All Entertainment.",
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
            contentScale = androidx.compose.ui.layout.ContentScale.FillWidth
        )
        Text("Version " + com.azeyn.player.BuildConfig.VERSION_NAME + " (" + com.azeyn.player.BuildConfig.VERSION_CODE + ")",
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
                modifier = Modifier.fillMaxWidth().background(Az.Surface, RoundedCornerShape(12.dp)).padding(12.dp)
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
    BackdropMode.entries.forEach { option ->
        FocusRow(onClick = {
            mode = option
            BackdropSettings.setMode(context, option)
            onChanged()
        }, selected = option == mode) {
            Column(Modifier.weight(1f)) {
                Text(option.label, color = Color.White)
                Text(option.description, color = Az.Muted, fontSize = 12.sp)
            }
            if (option == mode) Text("✓", color = Az.Cyan)
        }
    }
    if (mode != BackdropMode.PLAIN) {
        Text("Wechsel", color = Az.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
        BackdropInterval.entries.forEach { option ->
            FocusRow(onClick = {
                interval = option
                BackdropSettings.setInterval(context, option)
                onChanged()
            }, selected = option == interval) {
                Text(option.label, color = Color.White, modifier = Modifier.weight(1f))
                if (option == interval) Text("✓", color = Az.Cyan)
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
                NetImage(image, Modifier.size(width = 80.dp, height = 45.dp).clip(RoundedCornerShape(6.dp)), androidx.compose.ui.layout.ContentScale.Crop)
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
