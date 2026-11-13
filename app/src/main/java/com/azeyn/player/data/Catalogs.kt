package com.azeyn.player.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * One catalog per playlist and type for the whole app session, so every
 * screen shares data that was loaded once. Background refreshes run on
 * [scope].
 */
object Catalogs {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val live = HashMap<String, LiveCatalog>()
    private val vod = HashMap<String, VodCatalog>()

    private fun key(p: PlaylistConfig) = listOf(p.id, p.kind, p.endpoint, p.username.orEmpty()).joinToString("|")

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

    @Synchronized
    fun clear() {
        live.clear()
        vod.clear()
        M3uCache.clear()
    }
}
