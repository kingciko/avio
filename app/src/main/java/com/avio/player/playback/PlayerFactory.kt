package com.avio.player.playback

import android.content.Context
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.avio.player.data.AppLog
import com.avio.player.ui.DevicePerf
import io.github.peerless2012.ass.media.kt.buildWithAssSupport

/** Playback options from the settings. */
object PlaybackSettings {
    private const val PREFS = "azeyn_settings"

    /**
     * Hardware A/V sync (tunneling). Default: on for TV devices from Android 9 on that are
     * not in the light mode; older boxes often show picture or sound errors with it.
     */
    fun tunneling(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(
                "tunneling",
                com.avio.player.ui.isTvDevice(context) && android.os.Build.VERSION.SDK_INT >= 28 &&
                    !DevicePerf.constrained(context)
            )

    fun setTunneling(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("tunneling", on).apply()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Buffer size; the old "large buffer" switch becomes "Groß". */
    fun buffer(context: Context): BufferSize {
        val p = prefs(context)
        p.getString("buffer_size", null)?.let { name -> BufferSize.entries.firstOrNull { it.name == name }?.let { return it } }
        return if (p.getBoolean("large_buffer", false)) BufferSize.LARGE else BufferSize.NORMAL
    }

    fun setBuffer(context: Context, value: BufferSize) = prefs(context).edit().putString("buffer_size", value.name).apply()

    /** Who decodes the sound: the box, FFmpeg as fallback, or always FFmpeg. */
    fun audioDecoder(context: Context): AudioDecoder =
        prefs(context).getString("audio_decoder", null)?.let { n -> AudioDecoder.entries.firstOrNull { it.name == n } } ?: AudioDecoder.AUTO

    fun setAudioDecoder(context: Context, value: AudioDecoder) = prefs(context).edit().putString("audio_decoder", value.name).apply()

    /** User agent sent with streams; some providers only answer certain players. */
    fun userAgent(context: Context): UserAgent =
        prefs(context).getString("user_agent", null)?.let { n -> UserAgent.entries.firstOrNull { it.name == n } } ?: UserAgent.AVIO

    fun customUserAgent(context: Context): String = prefs(context).getString("user_agent_custom", null).orEmpty()

    fun setUserAgent(context: Context, value: UserAgent, custom: String? = null) = prefs(context).edit().apply {
        putString("user_agent", value.name)
        if (custom != null) putString("user_agent_custom", custom.trim())
    }.apply()

    fun userAgentString(context: Context): String = when (val ua = userAgent(context)) {
        UserAgent.CUSTOM -> customUserAgent(context).ifBlank { UserAgent.AVIO.value }
        else -> ua.value
    }

    /** Auto frame rate: switch the TV's refresh rate to the stream's frame rate. */
    fun autoFrameRate(context: Context, live: Boolean): Boolean =
        prefs(context).getBoolean(if (live) "afr_live" else "afr_vod", false)

    fun setAutoFrameRate(context: Context, live: Boolean, on: Boolean) =
        prefs(context).edit().putBoolean(if (live) "afr_live" else "afr_vod", on).apply()
}

/** Buffer sizes (ms): how much is loaded before playback starts and kept ahead. */
enum class BufferSize(val label: String, val hint: String, val minMs: Int, val maxMs: Int, val startLiveMs: Int, val startVodMs: Int, val rebufferMs: Int) {
    SMALL("Klein", "Schnellstes Umschalten", 8_000, 25_000, 1_000, 1_500, 2_500),
    NORMAL("Normal", "Ausgewogen", 15_000, 40_000, 1_500, 2_500, 4_000),
    MEDIUM("Mittel", "Für 4K", 25_000, 60_000, 2_500, 3_500, 5_000),
    LARGE("Groß", "Schwaches Netz", 40_000, 120_000, 4_000, 5_000, 8_000)
}

/** User agents for streams. */
enum class UserAgent(val label: String, val value: String) {
    AVIO("rlim", "AVIO/" + com.avio.player.BuildConfig.VERSION_NAME + " (Linux; Android)"),
    VLC("VLC", "VLC/3.0.21 LibVLC/3.0.21"),
    EXO("ExoPlayer", "ExoPlayerLib/2.19.1"),
    BROWSER("Browser", "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"),
    CUSTOM("Eigener", "")
}

/** Audio decoding: hardware of the box or FFmpeg (software, in the app). */
enum class AudioDecoder(val label: String, val hint: String) {
    AUTO("Automatisch", "Box, sonst FFmpeg"),
    SOFTWARE("Software", "Immer FFmpeg"),
    HARDWARE("Hardware", "Nur die Box")
}

/**
 * Builds the player for live TV and movies:
 * - tunneling: the TV's video decoder and audio output share one clock, which
 *   keeps sound in sync on 4K streams (ignored where the device can't do it);
 * - decoder fallback: if the hardware decoder refuses a stream, the next one
 *   is tried instead of failing;
 * - buffer sized for live streams, optionally larger;
 * - on low-end boxes (DevicePerf): smaller buffers, resolution caps, no
 *   tunneling for the preview pane so surface hand-offs stay cheap.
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
     * Skipped when tunneling is already off (typical on constrained boxes).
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
     * Raises or lowers the resolution cap when the shared live player moves
     * between the small preview and fullscreen — without rebuilding the player.
     */
    fun applyViewport(context: Context, player: ExoPlayer, preview: Boolean) {
        val selector = player.trackSelector as? DefaultTrackSelector ?: return
        val app = context.applicationContext
        val (maxW, maxH) = if (preview) DevicePerf.previewMaxVideoSize(app) else DevicePerf.maxVideoSize(app)
        val current = selector.parameters
        if (current.maxVideoWidth == maxW && current.maxVideoHeight == maxH) return
        selector.parameters = current.buildUpon().setMaxVideoSize(maxW, maxH).build()
        AppLog.i("Player", "Viewport: MaxVideo=${maxW}x$maxH preview=$preview")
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

    /** Whether the FFmpeg audio decoders could be loaded on this device. */
    fun ffmpegAvailable(): Boolean = runCatching {
        Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary").getMethod("isAvailable").invoke(null) as Boolean
    }.getOrDefault(false)

    /** [audioFocus] false: for extra Multiview tiles, which must not pause each other. */
    fun create(context: Context, live: Boolean, preview: Boolean = false, audioFocus: Boolean = true): ExoPlayer =
        build(context, live, preview, audioFocus).also { PlaybackDiagnostics.attach(it) }

    private fun build(context: Context, live: Boolean, preview: Boolean, audioFocus: Boolean = true): ExoPlayer {
        val app = context.applicationContext
        val lowEnd = DevicePerf.constrained(app)
        val settingsBuffer = PlaybackSettings.buffer(app)
        // Preview and weak boxes: prefer a small buffer so channel switches and
        // decoder startup stay light; never enlarge past the user's choice.
        val buffer = when {
            preview -> BufferSize.SMALL
            lowEnd && settingsBuffer.ordinal > BufferSize.NORMAL.ordinal -> BufferSize.NORMAL
            lowEnd -> BufferSize.SMALL
            else -> settingsBuffer
        }
        // Tunneling binds the decoder to one surface — costly when the shared
        // live player moves between preview and fullscreen. Always off for the
        // preview pane; off on constrained boxes for fullscreen too.
        val tunneling = when {
            preview || lowEnd -> false
            else -> PlaybackSettings.tunneling(app)
        }
        // Keep AUTO so FFmpeg still covers AC3/DTS when the box has no HW path;
        // user override in settings always wins.
        val audio = PlaybackSettings.audioDecoder(app)
        val (maxW, maxH) = if (preview) DevicePerf.previewMaxVideoSize(app) else DevicePerf.maxVideoSize(app)

        val trackSelector = DefaultTrackSelector(app).apply {
            parameters = buildUponParameters()
                .setTunnelingEnabled(tunneling)
                .setMaxVideoSize(maxW, maxH)
                .setForceHighestSupportedBitrate(false)
                .build()
        }
        // FFmpeg (in the app) decodes AC3, E-AC3, DTS, TrueHD, MP2 … when the box can't,
        // or always when "Software" is chosen. Hardware-only skips the extension path.
        val renderers = DefaultRenderersFactory(app).setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                when (audio) {
                    AudioDecoder.AUTO -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                    AudioDecoder.SOFTWARE -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                    AudioDecoder.HARDWARE -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                }
            )
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (preview) buffer.minMs.coerceAtMost(6_000) else buffer.minMs,
                if (preview) buffer.maxMs.coerceAtMost(18_000) else buffer.maxMs,
                if (live) {
                    if (preview) buffer.startLiveMs.coerceAtMost(800) else buffer.startLiveMs
                } else {
                    buffer.startVodMs
                },
                if (preview) buffer.rebufferMs.coerceAtMost(1_500) else buffer.rebufferMs
            )
            // Weak boxes (often 1 GB RAM): a size cap wins over the buffer time, so a long
            // buffer of a 4K stream cannot push the app out of memory.
            .setPrioritizeTimeOverSizeThresholds(!lowEnd)
            .apply { if (lowEnd) setTargetBufferBytes(if (preview) 8 * 1024 * 1024 else 32 * 1024 * 1024) }
            .build()

        AppLog.i(
            if (preview) "LivePreview" else if (live) "LivePlayer" else "VodPlayer",
            "Player: Tunneling=$tunneling, Puffer=${buffer.label}, Ton=${audio.label}, " +
                "MaxVideo=${maxW}x$maxH, LowEnd=$lowEnd, FFmpeg=${ffmpegAvailable()}"
        )
        // IPTV transport streams often lack the markers the default reader
        // expects; these flags make reading them more tolerant.
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
        val dataSources = dataSourceFactory(app)
        // A fresh builder each time: build() may only be called once per builder.
        fun builder() = ExoPlayer.Builder(app, renderers)
            .apply {
                if (live) setLivePlaybackSpeedControl(
                    androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl.Builder()
                        .setFallbackMinPlaybackSpeed(1f).setFallbackMaxPlaybackSpeed(1f).build()
                )
            }
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            // Takes the audio focus: music/videos of other apps stop when AVIO plays.
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ audioFocus
            )
            .setHandleAudioBecomingNoisy(audioFocus)
        if (!live) {
            // Movies/series: ASS/SSA subtitles (MKV or external) drawn by libass, with styling.
            val withAss = runCatching {
                builder().buildWithAss(app, dataSources, extractors, renderers)
            }.onFailure { AppLog.w("VodPlayer", "libass nicht verfügbar", it) }.getOrNull()
            if (withAss != null) return withAss
        }
        return builder()
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSources, extractors))
            .build()
    }

    private fun ExoPlayer.Builder.buildWithAss(
        app: Context,
        dataSources: androidx.media3.datasource.DataSource.Factory,
        extractors: androidx.media3.extractor.ExtractorsFactory,
        renderers: androidx.media3.exoplayer.RenderersFactory
    ): ExoPlayer = buildWithAssSupport(
        context = app,
        renderType = io.github.peerless2012.ass.media.type.AssRenderType.CUES,
        dataSourceFactory = dataSources,
        extractorsFactory = extractors,
        renderersFactory = renderers
    )

    private val streamHttp by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Streams are loaded through OkHttp with the user agent chosen in the settings. */
    fun dataSourceFactory(context: Context): androidx.media3.datasource.DataSource.Factory {
        val app = context.applicationContext
        val http = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(streamHttp)
            .setUserAgent(PlaybackSettings.userAgentString(app))
        return androidx.media3.datasource.DefaultDataSource.Factory(app, http)
    }
}
