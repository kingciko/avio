package com.azeyn.player.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.azeyn.player.data.AccentSetting
import com.azeyn.player.ui.Az
import com.azeyn.player.ui.FontSetting
import com.azeyn.player.ui.IptvTheme

/** Open font list, as the settings pop-up draws each name in its own face. */
@Preview(name = "Schriften", widthDp = 440, heightDp = 560, showBackground = true, backgroundColor = 0xFF20262E)
@Composable
private fun FontPickerPreview() {
    IptvTheme {
        Column(
            Modifier.fillMaxWidth().background(Az.ElevatedSolid, RoundedCornerShape(22.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Schrift", color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Schrift der ganzen App. Die Vorschau wechselt sofort.", color = Az.Muted, fontSize = 12.sp)
            FontSetting.presets.forEach { font ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ag", color = Az.Text, fontFamily = font.family, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    Spacer(Modifier.width(12.dp))
                    Text(font.label, color = Az.Text, fontFamily = font.family, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                }
            }
            Text(
                "Avio Player — Live-TV, Filme und Serien",
                color = Az.Text,
                fontFamily = FontSetting.current.family,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

/** Accent colours offered in Einstellungen. Blue stays the default. */
@Preview(name = "Akzentfarben", widthDp = 440, heightDp = 420, showBackground = true, backgroundColor = 0xFF20262E)
@Composable
private fun AccentPickerPreview() {
    IptvTheme {
        Column(
            Modifier.fillMaxWidth().background(Az.ElevatedSolid, RoundedCornerShape(22.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Akzentfarbe", color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            AccentSetting.presets.forEach { (name, color) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(color)
                    Spacer(Modifier.width(12.dp))
                    Text(name, color = Az.Text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (color == AccentSetting.presets.first().second) {
                        Text("✓", color = Az.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
