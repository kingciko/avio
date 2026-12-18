package com.avio.player.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.FullVersion

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

private fun buyLabel(): String = tr("Vollversion kaufen") + (FullVersion.price?.let { " · $it" } ?: "")

/** Status line: trial days left or full version. */
fun fullVersionStatus(): String = when {
    FullVersion.purchased -> tr("Vollversion aktiv")
    FullVersion.daysLeft() > 0 -> tr("Testphase · noch") + " " + FullVersion.daysLeft() + " " +
        tr(if (FullVersion.daysLeft() == 1) "Tag" else "Tage")
    else -> tr("Testphase abgelaufen")
}

/** Settings: status, buy and restore. */
@Composable
fun FullVersionCard(modifier: Modifier = Modifier, buyFocus: FocusRequester? = null) {
    val context = LocalContext.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(
                if (FullVersion.purchased) Color(0xFF3DDC84) else if (FullVersion.inTrial) Color(0xFFFFC857) else Color(0xFFFF6B6B)))
            Spacer(Modifier.width(8.dp))
            Text(fullVersionStatus(), color = Az.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        if (!FullVersion.purchased) {
            Text(
                tr("Einmal kaufen, für immer nutzen: alle Funktionen, keine Werbung, kein Abo. Der Kauf gilt für alle Geräte mit deinem Google-Konto."),
                color = Az.Muted, fontSize = 13.sp, modifier = Modifier.widthIn(max = 560.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPill(if (FullVersion.busy) tr("Bitte warten …") else buyLabel(), selected = true,
                    modifier = if (buyFocus != null) Modifier.focusRequester(buyFocus) else Modifier) {
                    if (!FullVersion.busy) context.activity()?.let { FullVersion.buy(it) }
                }
                TvPill(tr("Kauf wiederherstellen")) { FullVersion.restore(context) }
            }
        }
        FullVersion.message?.let { Text(tr(it), color = Az.Cyan, fontSize = 13.sp) }
    }
}

/** Full-screen lock after the trial: buy or restore; playlists and settings stay. */
@Composable
fun FullVersionLock(onExit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(focus) }
    BackHandler { onExit() }
    Box(
        Modifier.fillMaxSize().background(Color(0xF20B0B0D)).focusable(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.padding(24.dp).popIn().glassSurface(RoundedCornerShape(28.dp), 18.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AvioLogo(size = 30.sp)
            Spacer(Modifier.height(4.dp))
            Text(tr("Die Testphase ist abgelaufen"), color = Az.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center)
            Text(
                tr("Hol dir die Vollversion, um weiterzuschauen. Deine Playlists und Einstellungen bleiben erhalten."),
                color = Az.Muted, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 560.dp)
            )
            Spacer(Modifier.height(6.dp))
            FullVersionCard(buyFocus = focus)
            Spacer(Modifier.height(4.dp))
            TvPill(tr("App beenden"), onClick = onExit)
        }
    }
}
