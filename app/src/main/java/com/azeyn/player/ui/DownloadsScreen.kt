package com.azeyn.player.ui

import androidx.compose.ui.draw.clip

import com.azeyn.player.ui.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.Downloads
import kotlinx.coroutines.delay

/** Downloaded movies and episodes: play offline or delete. */
@Composable
fun DownloadsScreen(openFullscreen: ((@Composable () -> Unit)?) -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // Refresh the progress while downloads run.
    LaunchedEffect(Unit) { while (true) { delay(2000); tick++ } }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(tr("Downloads"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(tr("Filme und Folgen aus Jellyfin, Emby und Plex auf diesem Gerät – ohne Internet abspielbar."), color = Az.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        if (Downloads.items.isEmpty()) {
            Text(tr("Noch nichts heruntergeladen. In einem Film oder einer Serie: „Herunterladen“."), color = Az.Muted)
            return@Column
        }
        Downloads.items.toList().forEach { entry ->
            val status = remember(tick, entry.id) { Downloads.status(context, entry) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusRow(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (!status.done) return@FocusRow
                        openFullscreen {
                            com.azeyn.player.ui.player.VodPlayerScreen(
                                queue = listOf(
                                    com.azeyn.player.ui.player.PlayerEntry(
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        streamUrl = android.net.Uri.fromFile(java.io.File(entry.file)).toString(),
                                        favoriteKey = "download:" + entry.id,
                                        meta = entry.subtitle
                                    )
                                ),
                                startIndex = 0,
                                playlistId = "downloads",
                                onClose = { openFullscreen(null) }
                            )
                        }
                    }
                ) {
                    NetImage(entry.posterUrl, Modifier.size(width = 44.dp, height = 62.dp).clip(com.azeyn.player.ui.Az.cardShape))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        entry.subtitle?.let { Text(it, color = Az.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        when {
                            status.done -> Text(tr("▶ Bereit – OK zum Abspielen"), color = Az.Cyan, fontSize = 12.sp)
                            status.failed -> Text(tr("Fehlgeschlagen"), color = Az.Error, fontSize = 12.sp)
                            else -> {
                                Text("Wird geladen … ${(status.progress * 100).toInt()} %", color = Az.Muted, fontSize = 12.sp)
                                Box(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                                    LinearProgressIndicator(
                                        progress = { status.progress },
                                        modifier = Modifier.fillMaxWidth().height(3.dp),
                                        color = Az.Cyan, trackColor = Az.Elevated
                                    )
                                }
                            }
                        }
                    }
                }
                ChoiceTile("Löschen") { Downloads.remove(context, entry) }
            }
        }
    }
}
