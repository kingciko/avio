package com.avio.player.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.alpha
import com.avio.player.data.ThemeSetting
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avio.player.data.WeatherNow
import com.avio.player.data.WeatherRepository
import kotlinx.coroutines.delay
import java.util.Date

/**
 * Clock and weather for the top bar. Not focusable: on a TV the D-pad must
 * stay on the navigation tabs. [sample] is only for previews.
 */
@Composable
fun ClockWeather(modifier: Modifier = Modifier, sample: WeatherNow? = null) {
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            val wait = 60_000L - (System.currentTimeMillis() % 60_000L)
            delay(wait.coerceIn(1_000L, 60_000L))
        }
    }
    val weather by produceState(sample) {
        if (sample != null) return@produceState
        while (true) {
            value = runCatching { WeatherRepository.current(context) }.getOrNull() ?: value
            delay(20L * 60_000L)
        }
    }
    val timeText = remember(now) { DateFormat.getTimeFormat(context).format(Date(now)) }
    // Full date, e.g. "10. Dezember 2026".
    val dateText = remember(now) {
        DateUtils.formatDateTime(context, now, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)
    }
    val calm = remember(context) { DevicePerf.lightEffects(context) }
    Box(modifier.focusProperties { canFocus = false }, contentAlignment = Alignment.CenterStart) {
        // The weather symbol floats large and see-through behind temperature, clock and date,
        // without making the bar taller.
        weather?.let { reading ->
            Box(Modifier.matchParentSize().wrapContentSize(Alignment.Center, unbounded = true)) {
                AnimatedWeatherIcon(
                    reading.code, reading.isDay,
                    Modifier.requiredSize(72.dp).alpha(if (ThemeSetting.isDark) 0.42f else 0.5f),
                    animate = !calm
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
            weather?.let { reading ->
                Text(
                    "${kotlin.math.round(reading.temperature).toInt()}°",
                    color = Az.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(14.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(timeText, color = Az.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(dateText, color = Az.Muted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Preview(name = "Leiste", widthDp = 1100, heightDp = 72, showBackground = true, backgroundColor = 0xFF1A1F26)
@Composable
private fun ClockWeatherPreview() {
    IptvTheme {
        Row(
            Modifier.fillMaxWidth().background(Az.Rail).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IptvBrand()
            Spacer(Modifier.weight(1f))
            ClockWeather(sample = WeatherNow(18.0, 2))
        }
    }
}

/** Collapsed side bar: just the time, small. */
@Composable
fun RailClock(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(15_000); now = System.currentTimeMillis() } }
    Text(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(now)),
        color = Az.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)
}
