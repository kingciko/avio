package com.avio.player.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.tvprovider.media.tv.PreviewChannelHelper
import androidx.tvprovider.media.tv.PreviewChannel
import androidx.tvprovider.media.tv.PreviewProgram
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Android TV / Google TV home screen: "Weiterschauen" in the system's
 * Play Next row and an own row "rlim Favoriten" with the starred live channels.
 * Only titles, pictures and a short code go to the system – never stream
 * addresses or log-ins. Opening an entry starts AVIO with avio://continue/… or
 * avio://live/…, which [MainActivity] hands to the home screen via [pending].
 */
object TvHome {
    private const val BRAND = "rlim"
    private const val PREFS = "azeyn_tv_home"
    private val lock = Mutex()

    /** Link from the TV home screen, waiting for the home screen to open it. */
    var pending by mutableStateOf<Uri?>(null)

    class Entry(val code: String, val title: String, val subtitle: String?, val imageUrl: String?, val positionMs: Long, val durationMs: Long)

    /** Short code of an address / key (the system only ever sees this). */
    fun code(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        .take(10).joinToString("") { "%02x".format(it) }

    fun supported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature("android.software.leanback") &&
            !Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

    /** Takes a link the app was started with (from the TV home screen). */
    fun handle(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "avio" && (data.host == "continue" || data.host == "live")) pending = data
    }

    private fun safeImage(url: String?): Uri? =
        url?.takeIf { it.startsWith("http") && !Regex("(?i)password|username|token").containsMatchIn(it) }?.let(Uri::parse)

    /** Replaces AVIO's entries in the system's "Play Next" row. */
    suspend fun syncContinue(context: Context, entries: List<Entry>) {
        if (!supported(context)) return
        lock.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val app = context.applicationContext
                    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val wanted = entries.take(10)
                    val signature = wanted.joinToString("|") { it.code + ":" + it.positionMs / 60_000 }
                    if (prefs.getString("watch_next_sig", null) == signature) return@runCatching
                    prefs.getString("watch_next_ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.forEach { id ->
                        runCatching { app.contentResolver.delete(TvContractCompat.buildWatchNextProgramUri(id), null, null) }
                    }
                    val ids = wanted.mapNotNull { e ->
                        val builder = WatchNextProgram.Builder()
                            .setType(TvContractCompat.PreviewPrograms.TYPE_MOVIE)
                            .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                            .setLastEngagementTimeUtcMillis(System.currentTimeMillis())
                            .setTitle(e.title)
                            .setInternalProviderId(e.code)
                            .setIntentUri(Uri.parse("avio://continue/" + e.code))
                            .setLastPlaybackPositionMillis(e.positionMs.toInt())
                        e.subtitle?.let { builder.setDescription(it) }
                        if (e.durationMs > 0) builder.setDurationMillis(e.durationMs.toInt())
                        safeImage(e.imageUrl)?.let { builder.setPosterArtUri(it).setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_2_3) }
                        app.contentResolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, builder.build().toContentValues())
                            ?.let { ContentUris.parseId(it) }
                    }
                    prefs.edit().putString("watch_next_ids", ids.joinToString(",")).putString("watch_next_sig", signature).apply()
                }.onFailure { AppLog.w("TvHome", "Weiterschauen nicht übertragen", it) }
            }
        }
    }

    /** Own row on the TV home screen with the starred live channels. */
    suspend fun syncFavorites(context: Context, channels: List<Entry>) {
        if (!supported(context)) return
        lock.withLock {
            withContext(Dispatchers.IO) {
                runCatching {
                    val app = context.applicationContext
                    val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val wanted = channels.take(20)
                    val signature = wanted.joinToString("|") { it.code }
                    val helper = PreviewChannelHelper(app)
                    var channelId = prefs.getLong("channel_id", -1L)
                    if (channelId > 0 && runCatching { helper.getPreviewChannel(channelId) }.getOrNull() == null) channelId = -1L
                    // Row made before the rebrand: new name and logo once.
                    if (channelId > 0 && prefs.getString("channel_brand", null) != BRAND) {
                        ContextCompat.getDrawable(app, com.avio.player.R.mipmap.ic_launcher)?.toBitmap(160, 160)?.let { logo ->
                            runCatching {
                                helper.updatePreviewChannel(channelId, PreviewChannel.Builder()
                                    .setDisplayName("rlim Favoriten")
                                    .setAppLinkIntentUri(Uri.parse("avio://home"))
                                    .setInternalProviderId("avio_favorites")
                                    .setLogo(logo)
                                    .build())
                                prefs.edit().putString("channel_brand", BRAND).apply()
                            }
                        }
                    }
                    if (prefs.getString("channel_sig", null) == signature) return@runCatching
                    if (channelId < 0) {
                        if (wanted.isEmpty()) return@runCatching
                        val logo = ContextCompat.getDrawable(app, com.avio.player.R.mipmap.ic_launcher)?.toBitmap(160, 160) ?: return@runCatching
                        channelId = helper.publishDefaultChannel(
                            PreviewChannel.Builder()
                                .setDisplayName("rlim Favoriten")
                                .setAppLinkIntentUri(Uri.parse("avio://home"))
                                .setInternalProviderId("avio_favorites")
                                .setLogo(logo)
                                .build()
                        )
                        prefs.edit().putLong("channel_id", channelId).putString("channel_brand", BRAND).apply()
                    }
                    prefs.getString("program_ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.forEach { id ->
                        runCatching { helper.deletePreviewProgram(id) }
                    }
                    val ids = wanted.map { e ->
                        val builder = PreviewProgram.Builder()
                            .setChannelId(channelId)
                            .setType(TvContractCompat.PreviewPrograms.TYPE_CHANNEL)
                            .setTitle(e.title)
                            .setInternalProviderId(e.code)
                            .setIntentUri(Uri.parse("avio://live/" + e.code))
                            .setLive(true)
                        e.subtitle?.let { builder.setDescription(it) }
                        safeImage(e.imageUrl)?.let { builder.setPosterArtUri(it).setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_1_1) }
                        helper.publishPreviewProgram(builder.build())
                    }
                    prefs.edit().putString("program_ids", ids.joinToString(",")).putString("channel_sig", signature).apply()
                }.onFailure { AppLog.w("TvHome", "Favoriten-Zeile nicht übertragen", it) }
            }
        }
    }
}
