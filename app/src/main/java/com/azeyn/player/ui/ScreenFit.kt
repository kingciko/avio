package com.azeyn.player.ui

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * Fitting AVIO to the screen: some TVs cut off the picture edges (overscan),
 * and the channel list in the player can be narrower or wider. Set under
 * Settings → Darstellung, kept per device.
 */
object ScreenFit {
    private const val PREFS = "azeyn_settings"
    val overscanLabels = listOf("Aus", "Klein", "Mittel", "Groß")
    private val overscanFractions = listOf(0f, 0.025f, 0.045f, 0.065f)
    val listLabels = listOf("Schmal", "Normal", "Breit")

    var overscan by mutableIntStateOf(0)
        private set
    var listWidth by mutableIntStateOf(1)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        overscan = p.getInt("overscan", 0).coerceIn(0, 3)
        listWidth = p.getInt("player_list_width", 1).coerceIn(0, 2)
    }

    fun setOverscan(context: Context, value: Int) {
        overscan = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("overscan", value).apply()
    }

    fun setListWidth(context: Context, value: Int) {
        listWidth = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("player_list_width", value).apply()
    }

    val overscanFraction: Float get() = overscanFractions[overscan]

    /** Group and channel column widths in the player, as part of the screen width. */
    val groupFraction: Float get() = listOf(0.16f, 0.20f, 0.24f)[listWidth]
    val channelFraction: Float get() = listOf(0.26f, 0.31f, 0.37f)[listWidth]

    /** Safe margins against overscan for the current screen. */
    @Composable
    fun insets(): PaddingValues {
        val c = LocalConfiguration.current
        val x = (c.screenWidthDp * overscanFraction).dp
        val y = (c.screenHeightDp * overscanFraction).dp
        return PaddingValues(start = x, end = x, top = y, bottom = y)
    }
}
