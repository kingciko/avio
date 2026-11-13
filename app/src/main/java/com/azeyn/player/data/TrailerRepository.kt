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
            NewPipe.init(OkHttpDownloader, Localization("de", "DE"), ContentCountry("DE"))
            initialized = true
        }
    }

    suspend fun find(title: String, trailerRef: String?): Trailer = withContext(Dispatchers.IO) {
        init()
        val url = watchUrl(trailerRef) ?: search("$title Trailer Deutsch") ?: search("$title Trailer")
            ?: throw IllegalStateException("Kein Trailer gefunden.")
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
        Trailer(info.name, url, sources)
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

    private fun search(query: String): String? = runCatching {
        val extractor = ServiceList.YouTube.getSearchExtractor(query)
        extractor.fetchPage()
        extractor.initialPage.items.filterIsInstance<StreamInfoItem>().firstOrNull()?.url
    }.getOrNull()

    private fun headersFor(url: String): Map<String, String> = when {
        YoutubeParsingHelper.isVisionOsStreamingUrl(url) ->
            mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(Localization("de", "DE")))
        YoutubeParsingHelper.isWebStreamingUrl(url) ->
            mapOf("User-Agent" to DESKTOP_UA, "Origin" to "https://www.youtube.com", "Referer" to "https://www.youtube.com/")
        else -> mapOf("User-Agent" to YoutubeParsingHelper.getVisionOsUserAgent(Localization("de", "DE")))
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
