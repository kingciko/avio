package com.avio.player.data

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * One catalog per playlist and type for the whole app session, so every
 * screen shares data that was loaded once. Background refreshes run on
 * [scope].
 */
object Catalogs {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val live = HashMap<String, LiveCatalog>()
    private val vod = HashMap<String, VodCatalog>()

    private fun key(p: PlaylistConfig) =
        listOf(p.id, p.kind, p.endpoint.trim().trimEnd('/'), p.username.orEmpty().trim()).joinToString("|")

    private val flights = ConcurrentHashMap<String, CompletableDeferred<Any>>()
    /** Finished loads, so a second catalog object does not fetch again. */
    private val ready = ConcurrentHashMap<String, Any>()

    /**
     * One load per key, even if two catalog objects ask at the same time
     * (preload during the intro and again when the home screen starts).
     */
    @Suppress("UNCHECKED_CAST")
    internal suspend fun <T> share(key: String, block: suspend () -> T): T {
        ready[key]?.let { return it as T }
        val created = CompletableDeferred<T>()
        val raced = flights.putIfAbsent(key, created as CompletableDeferred<Any>)
        if (raced != null) return raced.await() as T
        try {
            val value = block()
            ready[key] = value as Any
            created.complete(value)
            return value
        } catch (error: Throwable) {
            created.completeExceptionally(error)
            throw error
        } finally {
            flights.remove(key, created)
        }
    }

    @Synchronized
    fun live(context: Context, playlist: PlaylistConfig): LiveCatalog =
        live.getOrPut(key(playlist)) { LiveCatalog(context.applicationContext, playlist) }

    @Synchronized
    fun vod(context: Context, playlist: PlaylistConfig, kind: VodKind): VodCatalog =
        vod.getOrPut(key(playlist) + "|" + kind.name) { VodCatalog(context.applicationContext, playlist, kind) }

    /** Loads Live TV, movies and series in the background right after start. */
    fun preload(context: Context, playlist: PlaylistConfig) {
        val app = context.applicationContext
        scope.launch { runCatching { live(app, playlist).groups() } }
        scope.launch { runCatching { vod(app, playlist, VodKind.MOVIES).groups() } }
        scope.launch { runCatching { vod(app, playlist, VodKind.SERIES).groups() } }
    }

    /** Low memory: drop what can be loaded again (programme info, extra guide history). */
    fun trimMemory() {
        val catalogs = synchronized(this) { live.values.toList() }
        catalogs.forEach { it.trimMemory() }
        ExtraEpg.trim()
    }

    @Synchronized
    fun clear() {
        live.clear()
        vod.clear()
        flights.clear()
        ready.clear()
        M3uCache.clear()
    }
}
