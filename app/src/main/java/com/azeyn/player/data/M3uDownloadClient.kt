package com.azeyn.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class M3uDownloadClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val maxBytes: Long = DEFAULT_MAX_BYTES
) {
    init {
        require(maxBytes > 0) { "Die maximale Downloadgröße muss größer als 0 sein." }
    }

    suspend fun download(url: String): List<PlaylistEntry> = withContext(Dispatchers.IO) {
        val requestUrl = url.trim()
        require(requestUrl.startsWith("https://", true) || requestUrl.startsWith("http://", true)) {
            "Es wird eine gültige HTTP- oder HTTPS-M3U-Adresse benötigt."
        }

        val request = Request.Builder()
            .url(requestUrl)
            .header("Accept", "audio/x-mpegurl, application/vnd.apple.mpegurl, text/plain, */*")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("M3U-Server antwortet mit HTTP ${response.code}.")
            }
            val body = response.body ?: throw IOException("M3U-Server hat keinen Inhalt geliefert.")
            if (body.contentLength() > maxBytes) {
                throw IOException("Die M3U-Datei überschreitet das erlaubte Größenlimit.")
            }
            val bytes = body.byteStream().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > maxBytes) {
                        throw IOException("Die M3U-Datei überschreitet das erlaubte Größenlimit.")
                    }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val content = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            if (!content.trimStart().startsWith("#EXTM3U", ignoreCase = true)) {
                throw IOException("Die Antwort ist keine gültige M3U-Wiedergabeliste.")
            }
            M3uParser.parse(content)
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 20L * 1024L * 1024L
    }
}
