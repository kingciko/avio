package com.avio.player.data

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf

/**
 * Logo to show for a channel: the user's own choice, else the provider's, else the one
 * from the extra programme guide (XMLTV), else null (the screens then show the name).
 */
val LiveChannel.displayLogo: String?
    get() = CustomLogos.of(this) ?: logoUrl?.takeIf { it.isNotBlank() } ?: ExtraEpg.logo(this)

/**
 * Logos the user picked for channels. Stored per channel name (without country and quality
 * tags), so the logo also shows for the same channel in other playlists.
 */
object CustomLogos {
    private const val FILE = "rlim_channel_logos"
    private val map = mutableStateMapOf<String, String>()
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).all.forEach { (k, v) -> if (v is String) map[k] = v }
    }

    fun of(channel: LiveChannel): String? = if (map.isEmpty()) null else map[ChannelBackups.nameKey(channel.name)]

    fun set(context: Context, channel: LiveChannel, url: String?) {
        val key = ChannelBackups.nameKey(channel.name)
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (url.isNullOrBlank()) { map.remove(key); edit.remove(key) } else { map[key] = url.trim(); edit.putString(key, url.trim()) }
        edit.apply()
    }
}
