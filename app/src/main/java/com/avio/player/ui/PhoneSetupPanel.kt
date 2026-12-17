package com.avio.player.ui

import com.avio.player.ui.tr
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.avio.player.data.PhonePlaylist
import com.avio.player.data.PhoneSetupServer
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Shows a QR code; the phone opens a small form, and what is sent there
 * fills the playlist form on the TV. The web page only exists while this
 * panel is open.
 */
@Composable
fun PhoneSetupPanel(onReceived: (PhonePlaylist) -> Unit, onDismiss: () -> Unit) {
    var address by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val server = remember {
        PhoneSetupServer { data -> main.post { onReceived(data) } }
    }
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
                Text(tr("Per Handy eingeben"), color = Az.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(
                    tr("1. Handy ins gleiche WLAN wie den Fernseher.\n") +
                        "2. QR-Code mit der Kamera scannen.\n" +
                        "3. Daten eintippen und „An Fernseher senden“.",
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

internal fun qrBitmap(text: String, size: Int): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(size * size) { i -> if (matrix.get(i % size, i / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}.getOrNull()
