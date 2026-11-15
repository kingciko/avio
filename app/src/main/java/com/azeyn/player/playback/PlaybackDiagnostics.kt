package com.azeyn.player.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import java.util.Locale
import java.util.WeakHashMap

/**
 * Stream info for the players: format, resolution, frame rate, which decoder
 * runs (hardware, software or FFmpeg), buffer and dropped frames.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PlaybackDiagnostics {
    private class Info {
        @Volatile var video: String? = null
        @Volatile var audio: String? = null
        @Volatile var dropped = 0
    }

    private val infos = WeakHashMap<ExoPlayer, Info>()

    fun attach(player: ExoPlayer) {
        val info = Info()
        synchronized(infos) { infos[player] = info }
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) { info.video = decoderName; info.dropped = 0 }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) { info.audio = decoderName }

            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                info.dropped += droppedFrames
            }
        })
    }

    private fun kind(decoder: String): String {
        val d = decoder.lowercase(Locale.ROOT)
        return when {
            "ffmpeg" in d -> "FFmpeg, Software"
            d.startsWith("c2.android") || d.startsWith("omx.google") -> "Software"
            else -> "Hardware"
        }
    }

    fun lines(player: Player): List<String> {
        val exo = player as? ExoPlayer ?: return listOf("Keine Informationen verfügbar")
        val info = synchronized(infos) { infos[exo] }
        val lines = ArrayList<String>()
        exo.videoFormat?.let { f ->
            if (f.width > 0) lines += "Auflösung: ${f.width} × ${f.height}"
            f.sampleMimeType?.let { lines += "Video: " + it.substringAfter('/').uppercase(Locale.ROOT) }
            if (f.frameRate > 0) lines += "Bildrate: ${"%.2f".format(Locale.ROOT, f.frameRate)} fps"
            if (f.bitrate > 0) lines += "Bitrate: ${f.bitrate / 1000} kbit/s"
        }
        info?.video?.let { lines += "Video-Decoder: $it (${kind(it)})" }
        exo.audioFormat?.let { f ->
            f.sampleMimeType?.let { lines += "Ton: " + it.substringAfter('/').uppercase(Locale.ROOT) }
            if (f.channelCount > 0) lines += "Kanäle: ${f.channelCount}" + if (f.sampleRate > 0) " · ${f.sampleRate / 1000.0} kHz" else ""
            f.language?.takeIf { it != "und" }?.let { lines += "Sprache: " + it.uppercase(Locale.ROOT) }
        }
        info?.audio?.let { lines += "Ton-Decoder: $it (${kind(it)})" }
        val tunneling = (exo.trackSelector as? DefaultTrackSelector)?.parameters?.tunnelingEnabled == true
        lines += "Bild-Ton-Sync (Tunneling): " + if (tunneling) "an" else "aus"
        val buffered = (exo.bufferedPosition - exo.currentPosition).coerceAtLeast(0L)
        lines += "Puffer: ${"%.1f".format(Locale.ROOT, buffered / 1000.0)} s"
        info?.let { lines += "Verworfene Bilder: ${it.dropped}" }
        return lines
    }
}

/** Sleep timer: stops playback and closes AVIO after the chosen time (players' moon button). */
object SleepTimer {
    val options = listOf(0, 15, 30, 60, 90, 120)
    var endsAt by mutableLongStateOf(0L)
        private set
    private var minutes = 0

    /** Switches to the next duration; returns the minutes now set (0 = off). */
    fun cycle(): Int {
        val next = options[(options.indexOf(minutes).coerceAtLeast(0) + 1) % options.size]
        minutes = next
        endsAt = if (next == 0) 0L else System.currentTimeMillis() + next * 60_000L
        return next
    }

    /** Sets the timer to [m] minutes from now (0 = off). */
    fun set(m: Int) {
        minutes = m
        endsAt = if (m == 0) 0L else System.currentTimeMillis() + m * 60_000L
    }

    /** Minutes chosen last (0 = off). */
    val chosen: Int get() = if (endsAt == 0L) 0 else minutes

    fun expired(now: Long = System.currentTimeMillis()) = endsAt in 1..now

    fun clear() { minutes = 0; endsAt = 0L }

    fun label(): String {
        if (endsAt == 0L) return "Schlaf-Timer aus"
        val left = ((endsAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L) + 1
        return "Schlaf-Timer: noch $left min"
    }
}
