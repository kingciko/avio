package com.azeyn.player.playback

import android.content.Context
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.azeyn.player.data.AppLog

/** Playback options from the settings. */
object PlaybackSettings {
    private const val PREFS = "azeyn_settings"

    /** Hardware A/V sync (tunneling). Default: on for TV devices. */
    fun tunneling(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("tunneling", com.azeyn.player.ui.isTvDevice(context))

    fun setTunneling(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("tunneling", on).apply()

    /** Larger buffer: fewer stalls on 4K/weak connections, a little more delay when switching. */
    fun largeBuffer(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("large_buffer", false)

    fun setLargeBuffer(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("large_buffer", on).apply()
}

/**
 * Builds the player for live TV and movies:
 * - tunneling: the TV's video decoder and audio output share one clock, which
 *   keeps sound in sync on 4K streams (ignored where the device can't do it);
 * - decoder fallback: if the hardware decoder refuses a stream, the next one
 *   is tried instead of failing;
 * - buffer sized for live streams, optionally larger.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PlayerFactory {
    /**
     * Some TVs cannot output multichannel (5.1) sound while tunneling is on and
     * refuse the audio track ("Cannot create AudioTrack"). Then tunneling is
     * switched off for good on this device and the title is started again.
     * Returns true when the error was handled this way.
     */
    fun recoverFromAudioError(context: Context, player: ExoPlayer, error: androidx.media3.common.PlaybackException): Boolean {
        if (error.errorCode != androidx.media3.common.PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED) return false
        val selector = player.trackSelector as? DefaultTrackSelector ?: return false
        if (!selector.parameters.tunnelingEnabled) return false
        AppLog.w("Player", "Tonausgabe mit Tunneling nicht möglich – Tunneling wird auf diesem Gerät abgeschaltet")
        PlaybackSettings.setTunneling(context.applicationContext, false)
        selector.parameters = selector.buildUponParameters().setTunnelingEnabled(false).build()
        player.prepare()
        player.playWhenReady = true
        return true
    }

    /**
     * With tunneling the TV's video decoder is bound to one output surface.
     * When the shared live player moves between the small preview and full
     * screen, many boxes keep playing sound but show a black picture. Starting
     * the stream again on the new surface brings the picture back.
     */
    fun reattach(player: androidx.media3.common.Player) {
        val exo = player as? ExoPlayer ?: return
        val selector = exo.trackSelector as? DefaultTrackSelector ?: return
        if (!selector.parameters.tunnelingEnabled) return
        if (exo.currentMediaItem == null || exo.playbackState == androidx.media3.common.Player.STATE_IDLE) return
        AppLog.i("Player", "Bildwechsel mit Tunneling: Stream wird auf der neuen Fläche neu gestartet")
        exo.stop()
        exo.prepare()
        exo.playWhenReady = true
    }

    /**
     * Xtream servers deliver live channels as MPEG-TS (.ts) and as HLS (.m3u8).
     * When a .ts stream cannot be read, the HLS variant often works.
     */
    fun alternativeLiveUrl(url: String): String? =
        if ("/live/" in url && url.substringBefore('?').endsWith(".ts")) {
            url.substringBefore('?').removeSuffix(".ts") + ".m3u8" +
                (url.substringAfter('?', "").takeIf { it.isNotEmpty() }?.let { "?$it" } ?: "")
        } else null

    /**
     * Live items always play at normal speed: ExoPlayer would otherwise speed
     * up or slow down HLS live streams slightly to hold the live offset, which
     * makes the picture look slow and the sound drift.
     */
    fun liveItem(url: String): androidx.media3.common.MediaItem =
        androidx.media3.common.MediaItem.Builder().setUri(url)
            .setLiveConfiguration(
                androidx.media3.common.MediaItem.LiveConfiguration.Builder()
                    .setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build()
            ).build()

    fun create(context: Context, live: Boolean): ExoPlayer {
        val app = context.applicationContext
        val tunneling = PlaybackSettings.tunneling(app)
        val large = PlaybackSettings.largeBuffer(app)

        val trackSelector = DefaultTrackSelector(app).apply {
            parameters = buildUponParameters().setTunnelingEnabled(tunneling).build()
        }
        val renderers = DefaultRenderersFactory(app).setEnableDecoderFallback(true)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ if (large) 30_000 else 15_000,
                /* maxBufferMs = */ if (large) 60_000 else 40_000,
                /* bufferForPlaybackMs = */ if (live) 1_500 else 2_500,
                /* bufferForPlaybackAfterRebufferMs = */ if (large) 6_000 else 4_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        AppLog.i(if (live) "LivePlayer" else "VodPlayer", "Player: Tunneling=$tunneling, großer Puffer=$large")
        // IPTV transport streams often lack the markers the default reader
        // expects; these flags make reading them more tolerant.
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
        val mediaSources = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(app, extractors)
        return ExoPlayer.Builder(app, renderers)
            .setMediaSourceFactory(mediaSources)
            .apply {
                if (live) setLivePlaybackSpeedControl(
                    androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl.Builder()
                        .setFallbackMinPlaybackSpeed(1f).setFallbackMaxPlaybackSpeed(1f).build()
                )
            }
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .build()
    }
}
