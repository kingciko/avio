package com.avio.player.ui

import com.avio.player.ui.tr
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.avio.player.data.AppLog
import com.avio.player.data.LogDownloadServer
import java.io.File

/** QR code to download the log on a phone in the same Wi-Fi. */
@Composable
fun LogDownloadPanel(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val server = remember { LogDownloadServer { AppLog.report(context.applicationContext) } }
    DisposableEffect(server) {
        address = server.start()
        failed = address == null
        onDispose { server.stop() }
    }
    val qr = remember(address) { address?.let { qrBitmap(it, 480) } }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(closeFocus) }

    com.avio.player.ui.AnimatedDialog(onDismissRequest = onDismiss) {

        com.avio.player.ui.DialogBlur()
        Row(
            Modifier.glassSurface(RoundedCornerShape(24.dp), 16.dp).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (qr != null) Image(qr.asImageBitmap(), "QR-Code", Modifier.size(200.dp))
                else Text(if (failed) tr("Kein Netzwerk") else "…", color = Color.Black)
            }
            Column(Modifier.width(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Protokoll aufs Handy"), color = Az.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    tr("Handy ins gleiche WLAN, QR-Code scannen – die Datei „avio-protokoll.txt“ wird heruntergeladen. ") +
                        "Zugangsdaten und Serveradressen sind darin unkenntlich gemacht.",
                    color = Az.Muted, fontSize = 14.sp
                )
                address?.let {
                    Text(tr("Oder im Browser öffnen:"), color = Az.Muted, fontSize = 12.sp)
                    Text(it, color = Az.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                if (failed) Text(tr("Der Fernseher ist mit keinem Netzwerk verbunden."), color = Az.Error, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                TvPill("Schließen", modifier = Modifier.focusRequester(closeFocus), onClick = onDismiss)
            }
        }
    }
}

/** Phones: hands the log file to the share sheet (mail, messenger, Drive …). */
fun shareLog(context: Context) {
    val dir = File(context.cacheDir, "logs").apply { mkdirs() }
    val file = File(dir, "avio-protokoll.txt").apply { writeText(AppLog.report(context.applicationContext)) }
    val uri = FileProvider.getUriForFile(context, "com.avio.player.logs", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, "rlim – Fehlerprotokoll")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Protokoll teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
