package com.avio.player.playback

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
        // Frame rate measured from the frames' timestamps (TS streams often do not state it).
        @Volatile var measuredFps = 0f
        var lastPtsUs = -1L
        val deltas = ArrayList<Long>()
    }

    /** Frame rate stated by the stream, else the one measured while playing (0 = unknown yet). */
    fun frameRate(player: Player): Float {
        val exo = player as? ExoPlayer ?: return 0f
        exo.videoFormat?.frameRate?.takeIf { it > 0f }?.let { return it }
        return synchronized(infos) { infos[exo] }?.measuredFps ?: 0f
    }

    private val infos = WeakHashMap<ExoPlayer, Info>()

    fun attach(player: ExoPlayer) {
        val info = Info()
        synchronized(infos) { infos[player] = info }
        player.setVideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
            synchronized(info) {
                val last = info.lastPtsUs
                info.lastPtsUs = presentationTimeUs
                val d = presentationTimeUs - last
                if (last >= 0 && d in 5_000..100_000 && info.deltas.size < 90) {
                    info.deltas += d
                    if (info.deltas.size >= 30) {
                        val median = info.deltas.sorted()[info.deltas.size / 2]
                        info.measuredFps = 1_000_000f / median
                    }
                }
            }
        }
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) {
                info.video = decoderName; info.dropped = 0
                synchronized(info) { info.deltas.clear(); info.lastPtsUs = -1L; info.measuredFps = 0f }
            }

            // New sound format: until a decoder starts it goes straight to the TV/amp (passthrough).
            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime, format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
            ) { info.audio = null }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long
            ) { info.audio = decoderName }

            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                info.dropped += droppedFrames
            }

            // Goes to the admin panel (without the stream address), to find problems on old devices.
            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: androidx.media3.common.PlaybackException) {
                val detail = buildString {
                    appendLine("Fehler: " + error.errorCodeName + " (" + error.errorCode + ")")
                    info.video?.let { appendLine("Video-Decoder: $it") }
                    info.audio?.let { appendLine("Audio-Decoder: $it") }
                    player.videoFormat?.let { appendLine("Video: ${it.sampleMimeType} ${it.width}x${it.height} ${it.codecs ?: ""}") }
                    player.audioFormat?.let { appendLine("Audio: ${it.sampleMimeType} ${it.channelCount} Kanäle ${it.codecs ?: ""}") }
                    appendLine("Modus: " + com.avio.player.ui.DevicePerf.mode.name)
                    append(android.util.Log.getStackTraceString(error))
                }
                com.avio.player.data.ErrorReports.playback(error.errorCodeName + (error.message?.let { ": $it" } ?: ""), detail)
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
            f.sampleMimeType?.let { lines += com.avio.player.ui.tr("Video") + ": " + it.substringAfter('/').uppercase(Locale.ROOT) }
            if (f.frameRate > 0) lines += "Bildrate: ${"%.2f".format(Locale.ROOT, f.frameRate)} fps"
            else info?.measuredFps?.takeIf { it > 0f }?.let { lines += "Bildrate: ${"%.2f".format(Locale.ROOT, it)} fps (gemessen)" }
            if (f.bitrate > 0) lines += "Bitrate: ${f.bitrate / 1000} kbit/s"
        }
        info?.video?.let { lines += "Video-Decoder: $it (${kind(it)})" }
        exo.audioFormat?.let { f ->
            f.sampleMimeType?.let { lines += com.avio.player.ui.tr("Ton") + ": " + it.substringAfter('/').uppercase(Locale.ROOT) }
            if (f.channelCount > 0) lines += "Kanäle: ${f.channelCount}" + if (f.sampleRate > 0) " · ${f.sampleRate / 1000.0} kHz" else ""
            f.language?.takeIf { it != "und" }?.let { lines += com.avio.player.ui.tr("Sprache") + ": " + it.uppercase(Locale.ROOT) }
        }
        if (exo.audioFormat != null) {
            lines += info?.audio?.let { "Ton-Decoder: $it (${kind(it)})" } ?: "Ton: direkt an TV/Verstärker (Passthrough)"
        }
        val tunneling = (exo.trackSelector as? DefaultTrackSelector)?.parameters?.tunnelingEnabled == true
        lines += com.avio.player.ui.tr("Bild-Ton-Sync (Tunneling)") + ": " + com.avio.player.ui.tr(if (tunneling) "An" else "Aus")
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
        if (endsAt == 0L) return com.avio.player.ui.tr("Schlaf-Timer aus")
        val left = ((endsAt - System.currentTimeMillis()) / 60_000L).coerceAtLeast(0L) + 1
        return "Schlaf-Timer: noch $left min"
    }
}
