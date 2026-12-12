package com.avio.player.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.License
import kotlinx.coroutines.delay

/**
 * Thin line at the bottom of every page: device id, device key and the portal
 * address, so a playlist can be entered on the website without opening the settings.
 */
@Composable
fun DeviceStrip(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val text by produceState("") {
        while (true) {
            val host = License.serverUrl.removePrefix("https://").removePrefix("http://")
            value = tr("Geräte-ID") + ": " + License.deviceId(context) + "   ·   " +
                tr("Device Key") + ": " + License.deviceKey(context) + "   ·   " + host + "/portal"
            // The key can be renewed in the settings.
            delay(60_000)
        }
    }
    if (text.isEmpty()) return
    Text(
        text,
        color = Az.Muted,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .focusProperties { canFocus = false }
            .padding(horizontal = 12.dp, vertical = 3.dp)
    )
}
