package com.avio.player.playback

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.avio.player.data.AppLog
import com.avio.player.ui.DevicePerf
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/** Settings and helpers for live timeshift (pause and rewind live TV). */
object Timeshift {
    private const val PREFS = "azeyn_settings"
    private const val MB = 1024L * 1024L

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("timeshift", true)

    fun setEnabled(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("timeshift", on).apply()

    /** Only plain transport streams can be buffered locally (HLS has its own window). */
    fun supports(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return url.startsWith("http", ignoreCase = true) && !path.endsWith(".m3u8") && !path.endsWith(".mpd") &&
            (path.endsWith(".ts") || "/live/" in path || !path.substringAfterLast('/').contains('.'))
    }

    /**
     * Ring buffer size: up to 1.5 GB (≈ 30–45 min HD), at most half of the free
     * space; weak devices 400 MB. Below 1 GB free there is no timeshift (0).
     */
    fun capacity(context: Context): Long {
        val free = runCatching { StatFs(context.cacheDir.path).availableBytes }.getOrDefault(0L)
        if (free < 1024 * MB) return 0L
        val max = if (DevicePerf.constrained(context)) 400 * MB else 1536 * MB
        return minOf(max, free / 2)
    }

    /** Removes buffers left over from a crash. */
    fun cleanUp(context: Context) {
        context.cacheDir.listFiles { f -> f.name.startsWith("timeshift-") }?.forEach { it.delete() }
    }
}

/**
 * Records one live stream into a ring file while it is watched. The player reads
 * from this file instead of the provider, so there is still only one connection,
 * and pause / rewind / back to live work without the provider's help.
 */
class TimeshiftBuffer(context: Context, private val url: String, private val userAgent: String, val capacity: Long) {
    private val file = File(context.cacheDir, "timeshift-${System.nanoTime()}.ts")
    private val raf = RandomAccessFile(file, "rw")
    private val lock = Object()
    /** (wall time ms, bytes written) about every half second. */
    private val index = ArrayDeque<LongArray>()

    @Volatile var written = 0L
        private set
    @Volatile var failure: IOException? = null
        private set
    @Volatile private var stopped = false

    /** Oldest byte that is still in the ring. */
    val earliest: Long get() = (written - capacity).coerceAtLeast(0L)

    private val thread = Thread({ record() }, "timeshift").apply { isDaemon = true; start() }

    private fun record() {
        val buf = ByteArray(64 * 1024)
        var failures = 0
        while (!stopped) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val input = response.body.byteStream()
                    while (!stopped) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n > 0) { append(buf, n); failures = 0 }
                    }
                }
            } catch (e: Throwable) {
                if (stopped) break
                failures++
                // Connection drops are bridged; the stream continues where it is now.
                if ((written == 0L && failures >= 3) || failures >= 8) {
                    failure = e as? IOException ?: IOException(e)
                    AppLog.w("Timeshift", "Aufnahme beendet: ${e.javaClass.simpleName}")
                    synchronized(lock) { lock.notifyAll() }
                    break
                }
                try { Thread.sleep(1000) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun append(b: ByteArray, n: Int) {
        var off = 0
        var left = n
        while (left > 0) {
            val at = written % capacity
            val chunk = minOf(left.toLong(), capacity - at).toInt()
            synchronized(raf) { raf.seek(at); raf.write(b, off, chunk) }
            off += chunk
            left -= chunk
            synchronized(lock) { written += chunk }
        }
        synchronized(lock) {
            val now = System.currentTimeMillis()
            if (index.isEmpty() || now - index.last()[0] >= 500) index.addLast(longArrayOf(now, written))
            while (index.size > 2 && index[1][1] <= earliest) index.removeFirst()
            lock.notifyAll()
        }
    }

    /** Wall time of the oldest buffered moment. */
    fun earliestTime(): Long = synchronized(lock) {
        val e = earliest
        index.firstOrNull { it[1] >= e }?.get(0) ?: System.currentTimeMillis()
    }

    /** Byte position that was live at [timeMs] (aligned to TS packets). */
    fun positionAt(timeMs: Long): Long = synchronized(lock) {
        val entry = index.lastOrNull { it[0] <= timeMs } ?: index.firstOrNull() ?: return 0L
        val pos = entry[1].coerceIn(earliest, written)
        pos - pos % 188
    }

    /** Wall time at which byte [pos] was received. */
    fun timeAt(pos: Long): Long = synchronized(lock) {
        index.lastOrNull { it[1] <= pos }?.get(0) ?: index.firstOrNull()?.get(0) ?: System.currentTimeMillis()
    }

    /** Reads at [pos]; waits for new data at the live edge. -1 = ended. */
    fun read(pos: Long, dst: ByteArray, off: Int, len: Int): Int {
        synchronized(lock) {
            while (pos >= written && !stopped && failure == null) {
                try { lock.wait(250) } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException()
                }
            }
            if (pos >= written) failure?.let { throw it }
            if (pos >= written) return -1
        }
        val avail = minOf((written - pos), len.toLong())
        val at = pos % capacity
        val chunk = minOf(avail, capacity - at).toInt()
        synchronized(raf) { raf.seek(at); raf.readFully(dst, off, chunk) }
        return chunk
    }

    fun stop() {
        stopped = true
        thread.interrupt()
        synchronized(lock) { lock.notifyAll() }
        runCatching { synchronized(raf) { raf.close() } }
        file.delete()
    }

    /** Player source that starts at byte [start] of this buffer. */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun mediaSource(start: Long): MediaSource =
        ProgressiveMediaSource.Factory({ TimeshiftDataSource(this, start) }, extractors)
            .createMediaSource(MediaItem.fromUri("timeshift://live/$start"))

    companion object {
        private val http by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        @androidx.annotation.OptIn(UnstableApi::class)
        private val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setTsExtractorFlags(
                androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private class TimeshiftDataSource(private val buffer: TimeshiftBuffer, private val start: Long) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var pos = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        pos = maxOf(start + dataSpec.position, buffer.earliest)
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        // Paused longer than the ring holds: continue at the oldest data still there.
        val oldest = this.buffer.earliest
        if (pos < oldest) pos = oldest + (188 - oldest % 188) % 188
        val n = this.buffer.read(pos, buffer, offset, length)
        if (n < 0) return C.RESULT_END_OF_INPUT
        pos += n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (uri != null) {
            uri = null
            transferEnded()
        }
    }
}
