package com.azeyn.player.ui.settings

import com.azeyn.player.ui.tr
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.AppLog
import com.azeyn.player.data.BackupManager
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.ChoiceTile
import com.azeyn.player.ui.TvTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Settings → System: save everything into one password-protected file and
 * restore it (also on another device). Without a file manager (some TVs) the
 * file goes to / comes from the Download folder.
 */
@Composable
internal fun BackupSettings(onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun restartApp() {
        (context as? android.app.Activity)?.recreate()
    }

    fun restoreBytes(bytes: ByteArray) {
        busy = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { BackupManager.restore(context, bytes, password) } }
                .onSuccess { onMessage(tr("Sicherung wiederhergestellt – AVIO startet neu.")); restartApp() }
                .onFailure { onMessage(it.message ?: tr("Wiederherstellen fehlgeschlagen.")) }
            busy = false
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { BackupManager.create(context, password) }
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }
            }.onSuccess { onMessage(tr("Sicherung gespeichert.")) }
                .onFailure { AppLog.e("Backup", "Sichern fehlgeschlagen", it); onMessage(it.message ?: tr("Sichern fehlgeschlagen.")) }
            busy = false
        }
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull()
        if (bytes == null) onMessage(tr("Datei nicht lesbar.")) else restoreBytes(bytes)
    }

    /** No file manager on the device: save into the Download folder directly. */
    fun saveToDownloads() {
        busy = true
        scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { BackupManager.create(context, password) }
                withContext(Dispatchers.IO) {
                    if (Build.VERSION.SDK_INT >= 29) {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, BackupManager.fileName())
                            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                        }
                        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
                        context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                    } else {
                        val dir = context.getExternalFilesDir(null)!!
                        java.io.File(dir, BackupManager.fileName()).writeBytes(bytes)
                    }
                }
            }.onSuccess { onMessage("Sicherung im Ordner „Download“ gespeichert: ${BackupManager.fileName()}") }
                .onFailure { onMessage(it.message ?: tr("Sichern fehlgeschlagen.")) }
            busy = false
        }
    }

    /** No file manager: take the newest AVIO backup this app saved in Download. */
    fun restoreFromDownloads() {
        if (Build.VERSION.SDK_INT < 29) { onMessage(tr("Kein Dateimanager auf diesem Gerät.")); return }
        val resolver = context.contentResolver
        val uri = resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME),
            null, null, MediaStore.Downloads.DATE_ADDED + " DESC"
        )?.use { c ->
            var found: Uri? = null
            while (found == null && c.moveToNext()) {
                if (c.getString(1).orEmpty().lowercase(Locale.ROOT).endsWith(".avio")) {
                    found = android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0))
                }
            }
            found
        }
        if (uri == null) { onMessage(tr("Keine AVIO-Sicherung im Ordner „Download“ gefunden.")); return }
        val bytes = runCatching { resolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull()
        if (bytes == null) onMessage(tr("Datei nicht lesbar.")) else restoreBytes(bytes)
    }

    Text(
        tr("Sichert Einstellungen, Playlists, Mediaserver, Favoriten, Jugendschutz und Erinnerungen in eine Datei – ") +
            "geschützt mit deinem Passwort, auch auf einem anderen Gerät wiederherstellbar.",
        color = Az.Muted, fontSize = 13.sp
    )
    TvTextField(password, { password = it }, "Passwort für die Sicherung (mind. 4 Zeichen)", Modifier.padding(top = 4.dp),
        password = true, keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        ChoiceTile(if (busy) "Bitte warten …" else "Sichern", "In eine Datei") {
            if (busy) return@ChoiceTile
            if (password.length < 4) { onMessage(tr("Bitte zuerst ein Passwort (mind. 4 Zeichen) eingeben.")); return@ChoiceTile }
            try { saveLauncher.launch(BackupManager.fileName()) } catch (_: android.content.ActivityNotFoundException) { saveToDownloads() }
        }
        ChoiceTile("Wiederherstellen", "Aus einer Datei") {
            if (busy) return@ChoiceTile
            if (password.length < 4) { onMessage(tr("Bitte das Passwort der Sicherung eingeben.")); return@ChoiceTile }
            try { openLauncher.launch(arrayOf("*/*")) } catch (_: android.content.ActivityNotFoundException) { restoreFromDownloads() }
        }
    }
}
