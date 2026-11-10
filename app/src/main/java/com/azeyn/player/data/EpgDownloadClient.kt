package com.azeyn.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

class EpgDownloadClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build(),
    private val maxBytes: Long = 80L * 1024L * 1024L
) {
    suspend fun download(url: String): XmlTvGuide = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept-Encoding", "gzip").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("EPG-Server antwortet mit HTTP ${response.code}.")
            val body = response.body ?: throw IOException("EPG-Server hat keine Daten geliefert.")
            val source = body.byteStream()
            val decoded = if (response.header("Content-Encoding")?.contains("gzip", true) == true ||
                url.substringBefore('?').endsWith(".gz", true)) GZIPInputStream(source) else source
            val bounded = LimitedInputStream(decoded, maxBytes)
            XmlTvParser.parse(bounded)
        }
    }

    private class LimitedInputStream(
        input: java.io.InputStream,
        private val limit: Long
    ) : java.io.FilterInputStream(input) {
        private var count = 0L
        override fun read(): Int {
            val value = super.read()
            if (value >= 0 && ++count > limit) throw IOException("Die EPG-Datei überschreitet das Größenlimit.")
            return value
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val read = super.read(buffer, offset, length)
            if (read > 0) {
                count += read
                if (count > limit) throw IOException("Die EPG-Datei überschreitet das Größenlimit.")
            }
            return read
        }
    }
}
