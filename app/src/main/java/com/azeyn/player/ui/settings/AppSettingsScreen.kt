package com.azeyn.player.ui.settings

import androidx.compose.foundation.background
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings: playlist refresh interval and manual refresh, playlists, history
 * and image cache. Licenses are bought and managed on the AZEYN website.
 */
@Composable
fun AppSettingsScreen(onOpenPlaylists: () -> Unit, onDataRefreshed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(CatalogSettings.refreshMode(context)) }
    var lastUpdated by remember { mutableLongStateOf(CatalogSettings.lastUpdated(context) ?: 0L) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 720.dp),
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
