package com.azeyn.player.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/** Address of the privacy policy (also shown as QR code on TVs). */
const val PRIVACY_URL = "https://avio.cko.pp.ua/datenschutz.html"

/** One open-source component shipped in AVIO and the licence it comes under. */
private class OssEntry(val name: String, val holder: String, val license: String, val file: String, val url: String)

private val OssEntries = listOf(
    OssEntry("FFmpeg (Audio-Decoder)", "© FFmpeg-Entwickler", "LGPL 2.1 oder neuer", "LGPL-2.1.txt",
        "https://github.com/FFmpeg/FFmpeg/tree/release/6.0"),
    OssEntry("AndroidX Media3 / ExoPlayer", "© The Android Open Source Project", "Apache 2.0", "Apache-2.0.txt",
        "https://github.com/androidx/media"),
    OssEntry("Jetpack Compose & AndroidX", "© The Android Open Source Project", "Apache 2.0", "Apache-2.0.txt",
        "https://developer.android.com/jetpack/androidx"),
    OssEntry("ass-media", "© peerless2012", "MIT", "MIT.txt", "https://github.com/peerless2012/libass-android"),
    OssEntry("libass", "© libass-Entwickler", "ISC", "ISC.txt", "https://github.com/libass/libass"),
    OssEntry("android-youtube-player", "© Pierfrancesco Soffritti", "MIT", "MIT.txt",
        "https://github.com/PierfrancescoSoffritti/android-youtube-player"),
    OssEntry("OkHttp", "© Square, Inc.", "Apache 2.0", "Apache-2.0.txt", "https://github.com/square/okhttp"),
    OssEntry("Coil", "© Coil Contributors", "Apache 2.0", "Apache-2.0.txt", "https://github.com/coil-kt/coil"),
    OssEntry("ZXing", "© ZXing authors", "Apache 2.0", "Apache-2.0.txt", "https://github.com/zxing/zxing"),
    OssEntry("Kotlin & kotlinx.coroutines", "© JetBrains s.r.o.", "Apache 2.0", "Apache-2.0.txt",
        "https://github.com/Kotlin/kotlinx.coroutines"),
    OssEntry("Manrope (Schrift)", "© The Manrope Project Authors", "SIL Open Font License 1.1", "Manrope-OFL.txt",
        "https://github.com/sharanda/manrope"),
    OssEntry("Antonio (Schrift)", "© The Antonio Project Authors", "SIL Open Font License 1.1", "Antonio-OFL.txt",
        "https://github.com/googlefonts/antonioFont"),
    OssEntry("TeX Gyre Heros (Schrift)", "© B. Jackowski, J. M. Nowacki (GUST e-foundry)", "GUST Font License", "TeXGyreHeros-GUST.txt",
        "https://www.gust.org.pl/projects/e-foundry/tex-gyre"),
    OssEntry("Bebas Neue (Schrift)", "© Dharma Type", "SIL Open Font License 1.1", "BebasNeue-OFL.txt",
        "https://github.com/dharmatype/Bebas-Neue"),
    OssEntry("Inter (Schrift)", "© The Inter Project Authors", "SIL Open Font License 1.1", "Inter-OFL.txt",
        "https://github.com/rsms/inter"),
)

/**
 * Open-source licences: the components on the left, the full licence text of
 * the chosen one on the right (scrolls with up/down while focused).
 */
@Composable
fun LicensesPanel(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableIntStateOf(0) }
    val entry = OssEntries[selected]
    val text = remember(entry.file) {
        runCatching { context.assets.open("licenses/" + entry.file).bufferedReader().use { it.readText() } }
            .getOrDefault("")
    }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(firstFocus) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(selected) { scroll.scrollTo(0) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.88f).clip(RoundedCornerShape(24.dp))
                .background(Az.ElevatedSolid).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Column(Modifier.width(320.dp).fillMaxHeight()) {
                Text(tr("Open-Source-Lizenzen"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(tr("AVIO nutzt diese freien Komponenten. Danke an alle Entwickler!"), color = Az.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(OssEntries) { i, item ->
                        var focused by remember { mutableStateOf(false) }
                        Column(
                            Modifier.fillMaxWidth()
                                .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier)
                                .onFocusChanged { focused = it.isFocused; if (it.isFocused) selected = i }
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (focused) Az.AccentSoft.copy(alpha = 0.28f) else if (i == selected) Az.Surface else Color.Transparent)
                                .focusable()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(item.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(item.license, color = Az.Muted, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                TvPill("Schließen", onClick = onDismiss)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text(entry.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(entry.holder + " · " + entry.license, color = Az.Muted, fontSize = 13.sp)
                Text(entry.url, color = Az.Cyan, fontSize = 13.sp)
                if (entry.file == "LGPL-2.1.txt") {
                    Text(
                        tr("FFmpeg ist unverändert als eigene Bibliothek eingebunden (nur Audio-Decoder). Den Quellcode gibt es unter der Adresse oben; auf Anfrage stellen wir ihn auch bereit."),
                        color = Az.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.35f))
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(420f) }; true }
                                Key.DirectionUp -> if (scroll.value > 0) { scope.launch { scroll.animateScrollBy(-420f) }; true } else false
                                else -> false
                            }
                        }
                        .focusable()
                        .padding(16.dp)
                ) {
                    Text(
                        text, color = Color(0xFFCDD3DA), fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxSize().verticalScroll(scroll)
                    )
                }
            }
        }
    }
}

/** Mandatory TMDB credit (with the official logo when assets/tmdb_logo.png exists). */
@Composable
fun TmdbAttribution(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val logo = remember {
        runCatching { context.assets.open("tmdb_logo.png").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (logo != null) Image(logo.asImageBitmap(), "TMDB", Modifier.height(28.dp))
        Text(
            "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            color = Az.Muted, fontSize = 12.sp
        )
    }
}

/** Short privacy summary with QR code / address of the full policy. */
@Composable
fun PrivacyPanel(onDismiss: () -> Unit) {
    val qr = remember { qrBitmap(PRIVACY_URL, 420) }
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(closeFocus) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.fillMaxWidth(0.8f).clip(RoundedCornerShape(24.dp)).background(Az.ElevatedSolid).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(200.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                contentAlignment = Alignment.Center
            ) { if (qr != null) Image(qr.asImageBitmap(), "QR-Code", Modifier.size(180.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Datenschutz"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(tr("AVIO hat kein Konto, keine Werbung und kein Tracking. Playlists, Favoriten und Verlauf bleiben auf diesem Gerät, Zugangsdaten werden dort verschlüsselt gespeichert."), color = Az.Muted, fontSize = 14.sp)
                Text(tr("Für Zusatzfunktionen fragt die App diese Dienste direkt an: TMDB (Filminfos, Poster), YouTube (Trailer), epgshare01 (Zusatz-EPG), Open-Meteo (Wetter), OpenSubtitles (Untertitel), TheIntroDB (Intro überspringen) und Plex (Anmeldung). Dabei sieht der jeweilige Dienst deine IP-Adresse."), color = Az.Muted, fontSize = 14.sp)
                Text(tr("Für die Lizenzprüfung meldet sich die App mit einer zufälligen Geräte-ID, dem Gerätemodell und der App-Version beim AVIO-Lizenzserver."), color = Az.Muted, fontSize = 14.sp)
                Text(tr("Filminfos, Spielpläne (API-Sports, TheSportsDB) und das Zusatz-EPG holt die App vorrangig über den AVIO-Server; die Dienste sehen dann deine IP-Adresse nicht. Poster und Logos werden direkt geladen."), color = Az.Muted, fontSize = 14.sp)
                Text(tr("Vollständige Datenschutzerklärung:"), color = Az.Muted, fontSize = 12.sp)
                Text(PRIVACY_URL, color = Az.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                TvPill("Schließen", modifier = Modifier.focusRequester(closeFocus), onClick = onDismiss)
            }
        }
    }
}
