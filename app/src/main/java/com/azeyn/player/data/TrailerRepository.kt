package com.azeyn.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

/** One way to play a trailer; the player tries them in order. */
sealed class TrailerSource {
    abstract val headers: Map<String, String>

    data class Hls(val url: String, override val headers: Map<String, String>) : TrailerSource()
    data class Progressive(val url: String, override val headers: Map<String, String>) : TrailerSource()
    data class Merged(val videoUrl: String, val audioUrl: String, override val headers: Map<String, String>) : TrailerSource()
}

data class Trailer(val title: String, val watchUrl: String, val sources: List<TrailerSource>)

/**
 * Finds and resolves YouTube trailers with NewPipeExtractor, without the
 * YouTube app or an API key: the provider's trailer id is used when present,
 * otherwise YouTube is searched for "<title> Trailer".
 */
object TrailerRepository {
    private const val DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Volatile private var initialized = false

    private fun init() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            NewPipe.init(OkHttpDownloader, Localization(AppLanguage.code(), AppLanguage.country()), ContentCountry(AppLanguage.country()))
            initialized = true
        }
    }

    /**
     * Tries candidates in order until one plays: official TMDB trailers (app
     * language first, then English), the provider's trailer, then YouTube
     * search in the app language and in English. Private, removed or blocked
     * videos are skipped.
     */
    suspend fun find(
        title: String,
        trailerRef: String?,
        tmdbId: String? = null,
        year: String? = null,
        series: Boolean = false
    ): Trailer = withContext(Dispatchers.IO) {
        init()
        val clean = LibraryTitles.clean(title).ifBlank { title }
        val tried = HashSet<String>()
        var lastError: Throwable? = null
        val official = runCatching { TmdbClient.trailerKeys(tmdbId, title, year, series) }.getOrDefault(emptyList())
        // Searches only run when the earlier candidates did not play.
        val candidates = sequence {
            yieldAll(official.take(4).map { "https://www.youtube.com/watch?v=$it" })
            watchUrl(trailerRef)?.let { yield(it) }
            yieldAll(search("$clean ${year?.take(4).orEmpty()} ${AppLanguage.trailerQuery()}".replace(Regex("\\s+"), " ")).take(3))
            if (AppLanguage.code() != "en") yieldAll(search("$clean ${year?.take(4).orEmpty()} official trailer".replace(Regex("\\s+"), " ")).take(3))
        }
        for (url in candidates) {
            if (!tried.add(url)) continue
            if (tried.size > 8) break
            try {
                return@withContext resolve(url)
            } catch (e: Exception) {
                lastError = e
                AppLog.w("Trailer", "Überspringe $url: ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}")
            }
        }
        throw IllegalStateException(if (tried.isEmpty()) "Kein Trailer gefunden." else "Kein abspielbarer Trailer gefunden.", lastError)
    }

    private fun resolve(url: String): Trailer {
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        val sources = ArrayList<TrailerSource>()

        info.hlsUrl.takeIf { it.isNotBlank() }?.let { sources += TrailerSource.Hls(it, headersFor(it)) }

        val video = info.videoOnlyStreams
            .filter { it.isUrl && it.format == MediaFormat.MPEG_4 && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.height <= 1080 }
            .maxByOrNull { it.height }
        val audio = info.audioStreams
            .filter { it.isUrl && it.format == MediaFormat.M4A && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { it.averageBitrate }
        if (video != null && audio != null) {
            sources += TrailerSource.Merged(video.content, audio.content, headersFor(video.content))
        }
        info.videoStreams
            .filter { it.isUrl && !it.isVideoOnly && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { it.height }
            ?.let { sources += TrailerSource.Progressive(it.content, headersFor(it.content)) }

        if (sources.isEmpty()) throw IllegalStateException("Trailer lässt sich nicht abspielen.")
        AppLog.i("Trailer", "Gefunden: ${info.name}")
        return Trailer(info.name, url, sources)
    }

    /** Accepts a bare video id or any YouTube link. */
    private fun watchUrl(ref: String?): String? {
        val value = ref?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (Regex("^[A-Za-z0-9_-]{11}$").matches(value)) return "https://www.youtube.com/watch?v=$value"
        if (value.contains("youtube.com") || value.contains("youtu.be")) {
            return if (value.startsWith("http")) value else "https://$value"
        }
        return null
    }

    private fun search(query: String): List<String> = runCatching {
        val extractor = ServiceList.YouTube.getSearchExtractor(query)
        extractor.fetchPage()
        extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
            // Skip live streams and very long videos (full movies, compilations).
            .filter { it.duration in 1..600 }
            .map { it.url }
    }.getOrDefault(emptyList())

    private fun headersFor(url: String): Map<String, String> = when {
        YoutubeParsingHelper.isVisionOsStreamingUrl(url) ->
            mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(Localization(AppLanguage.code(), AppLanguage.country())))
        YoutubeParsingHelper.isWebStreamingUrl(url) ->
            mapOf("User-Agent" to DESKTOP_UA, "Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/")
        else -> mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(Localization(AppLanguage.code(), AppLanguage.country())))
    }

    private object OkHttpDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val data = request.dataToSend()
            val body = when {
                data != null -> data.toRequestBody()
                request.httpMethod() == "POST" -> ByteArray(0).toRequestBody()
                else -> null
            }
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(request.httpMethod(), body)
                .header("User-Agent", DESKTOP_UA)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            http.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) throw ReCaptchaException("reCaptcha Challenge requested", request.url())
                return Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body.string(),
                    response.request.url.toString()
                )
            }
        }
    }
}
