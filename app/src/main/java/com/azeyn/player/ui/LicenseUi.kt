package com.azeyn.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.License
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** "Aktiv bis 16.11.2027", "Testphase · noch 5 Tage" … for the current licence. */
fun licenseStatusText(): String {
    val date = License.until?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) }
    return when (License.state) {
        License.State.ACTIVE -> if (date == null) tr("Lizenz aktiv · unbegrenzt") else tr("Lizenz aktiv bis") + " " + date
        License.State.TRIAL -> tr("Testphase · noch") + " " + (License.daysLeft() ?: 0) + " " + tr("Tage")
        License.State.EXPIRED -> if (License.plan == null) tr("Testphase abgelaufen") else tr("Lizenz abgelaufen")
        License.State.BLOCKED -> tr("Gerät gesperrt")
        License.State.UNKNOWN -> tr("Noch keine Verbindung zum Lizenzserver")
    }
}

private fun stateColor(): Color = when (License.state) {
    License.State.ACTIVE -> Color(0xFF3DDC84)
    License.State.TRIAL -> Color(0xFFFFC857)
    License.State.UNKNOWN -> Az.Muted
    else -> Color(0xFFFF6B6B)
}

/** Device id, QR code to the activation page and status – used in settings and on the lock screen. */
@Composable
fun LicenseCard(modifier: Modifier = Modifier, checkFocus: FocusRequester? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deviceId = remember { License.deviceId(context) }
    var deviceKey by remember { mutableStateOf(License.deviceKey(context)) }
    val url = remember(deviceKey) { License.portalUrl(context) }
    val qr = remember(url) { qrBitmap(url, 420) }
    var result by remember { mutableStateOf<String?>(null) }
    val qrBox: @Composable () -> Unit = {
        Box(
            Modifier.size(190.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
            contentAlignment = Alignment.Center
        ) { if (qr != null) Image(qr.asImageBitmap(), tr("QR-Code zum Kundenportal"), Modifier.size(170.dp)) }
    }
    val info: @Composable () -> Unit = {
        Column(Modifier.widthIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Geräte-ID"), color = Az.Muted, fontSize = 13.sp)
            Text(deviceId, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
            Text(tr("Device Key"), color = Az.Muted, fontSize = 13.sp)
            Text(deviceKey, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor()))
                Spacer(Modifier.width(8.dp))
                Text(licenseStatusText(), color = Color.White, fontSize = 15.sp)
            }
            Text(
                tr("QR-Code mit dem Handy scannen – das Kundenportal öffnet sich. Dort Lizenz aktivieren und Playlists oder Jellyfin/Emby an dieses Gerät senden. Oder auf") +
                    " " + License.serverUrl.removePrefix("https://") + "/portal " + tr("mit Geräte-ID und Device Key anmelden."),
                color = Az.Muted, fontSize = 13.sp
            )
            Spacer(Modifier.height(4.dp))
            TvPill(
                if (License.checking) "Prüfe …" else "Status prüfen",
                modifier = if (checkFocus != null) Modifier.focusRequester(checkFocus) else Modifier
            ) {
                if (License.checking) return@TvPill
                scope.launch {
                    val ok = License.check(context)
                    if (ok) com.azeyn.player.data.PortalInbox.sync(context)
                    result = if (ok) licenseStatusText() else tr("Lizenzserver nicht erreichbar. Bitte Internetverbindung prüfen.")
                }
            }
            if (checkFocus == null) {
                TvPill("Neuen Device Key erzeugen") {
                    deviceKey = License.newDeviceKey(context)
                    scope.launch {
                        val ok = License.check(context)
                        result = if (ok) tr("Neuer Device Key aktiv – der alte gilt nicht mehr.")
                        else tr("Lizenzserver nicht erreichbar. Bitte Internetverbindung prüfen.")
                    }
                }
            }
            result?.let { Text(it, color = Az.Cyan, fontSize = 13.sp) }
        }
    }
    // Narrow screens (phone upright): QR code above the text instead of beside it.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        if (maxWidth < 520.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { qrBox(); info() }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) { qrBox(); info() }
        }
    }
}

/**
 * Full-screen lock when the trial or licence has run out (or the device is
 * blocked). Checks the server every 15 s, so it disappears by itself right
 * after the user activated the device on the website.
 */
@Composable
fun LicenseLock(onExit: () -> Unit) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusSoon(focus)
        while (true) {
            delay(15_000)
            License.check(context)
        }
    }
    BackHandler { onExit() }
    val title = when (License.state) {
        License.State.BLOCKED -> tr("Dieses Gerät ist gesperrt")
        License.State.UNKNOWN -> tr("Lizenzserver nicht erreichbar")
        else -> if (License.plan == null) tr("Die Testphase ist abgelaufen") else tr("Die Lizenz ist abgelaufen")
    }
    val text = when (License.state) {
        License.State.BLOCKED -> tr("Bitte wende dich an den AVIO-Support.")
        License.State.UNKNOWN -> tr("AVIO muss sich einmal mit dem Lizenzserver verbinden. Bitte Internetverbindung prüfen.")
        else -> tr("Aktiviere AVIO mit einem Lizenzcode, um weiterzuschauen. Deine Playlists und Einstellungen bleiben erhalten.")
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xF20B1014)).focusable(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AvioLogo(size = 30.sp)
            Spacer(Modifier.height(4.dp))
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(text, color = Az.Muted, fontSize = 15.sp, modifier = Modifier.widthIn(max = 640.dp))
            Spacer(Modifier.height(6.dp))
            LicenseCard(checkFocus = focus)
            Spacer(Modifier.height(4.dp))
            TvPill("App beenden", onClick = onExit)
        }
    }
}

/** Message from the admin panel, shown once per text for a few seconds. */
@Composable
fun LicenseMessageBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val message = License.message ?: return
    val prefs = remember { context.getSharedPreferences("azeyn_license", android.content.Context.MODE_PRIVATE) }
    var visible by remember(message) { mutableStateOf(prefs.getString("seen_message", null) != message) }
    LaunchedEffect(message) {
        if (!visible) return@LaunchedEffect
        delay(12_000)
        visible = false
        prefs.edit().putString("seen_message", message).apply()
    }
    if (!visible) return
    Box(
        modifier.padding(top = 18.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xE6151D23))
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) { Text(message, color = Color.White, fontSize = 15.sp) }
}

/** "Vom Kundenportal übernommen: Playlist „X“" for a few seconds. */
@Composable
fun PortalImportBanner(modifier: Modifier = Modifier) {
    val text = com.azeyn.player.data.PortalInbox.lastMessage ?: return
    LaunchedEffect(text) {
        delay(8_000)
        com.azeyn.player.data.PortalInbox.clearMessage()
    }
    Box(
        modifier.padding(top = 18.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xE6151D23))
            .padding(horizontal = 22.dp, vertical = 12.dp)
    ) { Text(tr("Vom Kundenportal übernommen:") + " " + text, color = Color.White, fontSize = 15.sp) }
}
