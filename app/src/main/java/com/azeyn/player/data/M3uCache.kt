package com.azeyn.player.data

import android.content.Context
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Downloads an M3U playlist once and shares it between Live TV, movies and
 * series. The parsed list is kept on the device encrypted (it contains
 * stream links with credentials) and reused within the refresh interval;
 * an older copy is shown at once and refreshed in the background.
 */
object M3uCache {
    private const val MAX_CACHE_CHARS = 40_000_000
    private val mutex = Mutex()
    private val memory = HashMap<String, List<PlaylistEntry>>()

    suspend fun entries(context: Context, playlist: PlaylistConfig): List<PlaylistEntry> = mutex.withLock {
        memory[playlist.id]?.let { return@withLock it }
        val app = context.applicationContext
        val saved = withContext(Dispatchers.IO) { read(app, playlist) }
        if (saved != null) {
            memory[playlist.id] = saved.first
            if (saved.second) {
                Catalogs.scope.launch {
                    runCatching { download(app, playlist) }.onSuccess { fresh -> mutex.withLock { memory[playlist.id] = fresh } }
                }
            }
            return@withLock saved.first
        }
        val fresh = download(app, playlist)
        memory[playlist.id] = fresh
        fresh
    }

    fun clear() {
        synchronized(memory) { memory.clear() }
    }

    private suspend fun download(context: Context, playlist: PlaylistConfig): List<PlaylistEntry> {
        val list = M3uDownloadClient().download(playlist.endpoint)
        withContext(Dispatchers.IO) { write(context, playlist, list) }
        return list
    }

    private fun file(context: Context, playlist: PlaylistConfig): File {
        val dir = CatalogSettings.catalogDir(context)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "m3u_" + playlist.id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".bin")
    }

    /** Entries and whether they are older than the refresh interval. */
    private fun read(context: Context, playlist: PlaylistConfig): Pair<List<PlaylistEntry>, Boolean>? = try {
        val f = file(context, playlist)
        if (!f.exists()) {
            null
        } else {
            val text = SecretStore().decrypt(f.readText())
            val header = text.substringBefore('\n')
            if (header != "AZM3U1|" + playlist.endpoint.hashCode()) {
                null
            } else {
                val list = text.substringAfter('\n').split('\n').mapNotNull { line ->
                    val parts = line.split('\t')
                    if (parts.size < 4 || parts[1].isBlank()) null
                    else PlaylistEntry(
                        title = parts[0],
                        streamUrl = parts[1],
                        logoUrl = parts[2].ifBlank { null },
                        group = parts[3].ifBlank { null },
                        tvgId = parts.getOrNull(4)?.ifBlank { null }
                    )
                }
                val maxAge = CatalogSettings.maxAgeMs(context)
                val expired = maxAge != null && System.currentTimeMillis() - f.lastModified() > maxAge
                list to expired
            }
        }
    } catch (_: Exception) {
        null
    }

    private fun write(context: Context, playlist: PlaylistConfig, list: List<PlaylistEntry>) {
        try {
            fun clean(value: String?) = value.orEmpty().replace('\t', ' ').replace('\n', ' ')
            val text = buildString {
                append("AZM3U1|").append(playlist.endpoint.hashCode()).append('\n')
                list.forEach { e ->
                    append(clean(e.title)).append('\t').append(clean(e.streamUrl)).append('\t')
                        .append(clean(e.logoUrl)).append('\t').append(clean(e.group)).append('\t')
                        .append(clean(e.tvgId)).append('\n')
                }
            }
            if (text.length > MAX_CACHE_CHARS) return
            file(context, playlist).writeText(SecretStore().encrypt(text))
        } catch (_: Exception) {
            // Saving is optional.
        }
    }
}
