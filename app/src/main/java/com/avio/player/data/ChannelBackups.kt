package com.avio.player.data

import android.content.Context
import java.text.Normalizer
import java.util.Locale

/** A copy of a channel in some playlist that can stand in when the channel fails. */
data class ChannelBackup(val playlist: PlaylistConfig, val channel: LiveChannel)

/**
 * Finds the same channel in the user's other playlists (and other copies in the same
 * playlist, such as "HD" and "FHD" variants), so a failing stream can switch over by itself.
 * Channels count as the same when their EPG id matches or their names do after dropping
 * country prefixes, quality tags and symbols.
 */
object ChannelBackups {
    private val prefix = Regex("^(?:[a-z]{2,3}\\s*[:|\\-]|\\|[a-z]{2,3}\\|)\\s*")
    private val quality = Regex("\\b(?:uhd|fhd|hd|sd|hevc|h265|h264|4k|8k|1080p?|720p?|50fps|60fps|raw|backup|vip|plus|\\+)\\b")

    /** Key that is equal for copies of one channel: "DE: Das Erste HD" and "Das Erste FHD" → "daserste". */
    fun nameKey(name: String): String {
        var t = name.lowercase(Locale.ROOT)
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.replace(Regex("\\[[^]]*]|\\([^)]*\\)"), " ")
        t = prefix.replace(t.trim(), "")
        t = t.replace(Regex("[^a-z0-9+ ]+"), " ")
        t = quality.replace(t, " ")
        return t.replace(Regex("\\s+"), "")
    }

    /**
     * Backups for [channel] (which plays from [playlistId]), best first: same playlist other
     * stream, then other playlists in the user's order. Never returns the channel itself.
     */
    suspend fun find(context: Context, playlistId: String, channel: LiveChannel): List<ChannelBackup> {
        if (!Prefs.enabled(context)) return emptyList()
        val key = nameKey(channel.name)
        if (key.length < 2 && channel.epgId.isNullOrBlank()) return emptyList()
        val playlists = runCatching { PlaylistRepository(context.applicationContext).all() }.getOrDefault(emptyList())
            .sortedBy { if (it.id == playlistId) 0 else 1 }
        val out = ArrayList<ChannelBackup>()
        for (p in playlists) {
            val all = runCatching { Catalogs.live(context, p).channels(null) }.getOrNull() ?: continue
            all.filter { c ->
                c.streamUrl != channel.streamUrl &&
                    ParentalControl.channelReason(p.id, c.groupId) == null &&
                    ((!channel.epgId.isNullOrBlank() && c.epgId.equals(channel.epgId, ignoreCase = true)) || nameKey(c.name) == key)
            }.take(4).forEach { out.add(ChannelBackup(p, it)) }
            if (out.size >= 6) break
        }
        return out.distinctBy { it.channel.streamUrl }
    }

    /** Switch: automatic failover on/off (on by default). */
    object Prefs {
        private const val FILE = "rlim_live_options"
        fun enabled(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("failover", true)
        fun setEnabled(context: Context, value: Boolean) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("failover", value).apply()
    }
}
