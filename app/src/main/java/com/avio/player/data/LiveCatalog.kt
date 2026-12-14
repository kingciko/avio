package com.avio.player.data

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class LiveGroup(val id: String, val name: String)

data class LiveChannel(
    val key: String,
    val name: String,
    val logoUrl: String?,
    val groupId: String?,
    val streamUrl: String,
    val xtreamStreamId: Long?,
    /** Days of catch-up (TV archive) the provider offers for this channel, 0 = none. */
    val archiveDays: Int = 0,
    /** EPG channel id from the provider (tvg-id / epg_channel_id), for the extra guide. */
    val epgId: String? = null
)

data class EpgProgram(val title: String, val startMs: Long, val endMs: Long, val description: String? = null)

/** What is on now, what comes next, and the programmes after that. */
data class NowNext(val now: EpgProgram?, val next: EpgProgram?, val later: List<EpgProgram> = emptyList())

/**
 * Live TV data of one playlist: groups, channels and (for Xtream) what is on now.
 *
 * Xtream channel lists are saved on the device and reused for [MAX_AGE_MS]; the
 * saved file holds stream ids only, never credentials. M3U playlists are loaded
 * once per app start.
 */
class LiveCatalog(context: Context, val playlist: PlaylistConfig) {
    private val appContext = context.applicationContext
    private val isXtream = playlist.kind == "XTREAM"
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private val mutex = Mutex()
    private var groups: List<LiveGroup> = emptyList()
    private var channels: List<LiveChannel>? = null
    /** Short EPG per channel, the most recently used [EPG_CACHE_MAX] only. */
    private val epgCache = object : LinkedHashMap<String, Pair<Long, NowNext>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, NowNext>>?) = size > EPG_CACHE_MAX
    }

    /** Low memory: forget the cached programme info (it is fetched again when needed). */
    fun trimMemory() = synchronized(epgCache) { epgCache.clear() }

    val hasEpg: Boolean get() = isXtream || ExtraEpg.anyEnabled(appContext)

    /** What the screens see: cleaned names plus smart groups; rebuilt when settings change. */
    private class View(val stamp: Int, val src: List<LiveChannel>?, val groups: List<LiveGroup>,
                       val channels: List<LiveChannel>, val byGroup: Map<String?, List<LiveChannel>>)
    @Volatile private var view: View? = null

    private fun view(): View {
        val stamp = ContentFilter.version
        val src = channels
        view?.let { if (it.stamp == stamp && it.src === src) return it }
        val raw = src ?: emptyList()
        val clean = ContentLayout.cleanNames(playlist.id)
        val logos = ContentLayout.cleanLogos()
        val groupNames = groups.associate { it.id to it.name }
        val list = if (clean || logos) raw.map { c ->
            val n = if (clean) SmartGroups.cleanName(c.name) else c.name
            val logo = if (logos) runCatching { TvLogos.find(c.name, c.groupId?.let { groupNames[it] }) }.getOrNull() else null
            if (n == c.name && logo == null) c else c.copy(name = n, logoUrl = logo ?: c.logoUrl)
        } else raw
        val smart = if (ContentLayout.smartGroups(playlist.id)) {
            runCatching { SmartGroups.build(appContext, raw, groupNames) }.getOrDefault(emptyList())
                .map { (g, members) ->
                    // Members with the cleaned names of [list].
                    val keys = members.mapTo(HashSet()) { it.key }
                    g to list.filter { it.key in keys }
                }
        } else emptyList()
        val by = HashMap<String?, List<LiveChannel>>(list.groupBy { it.groupId })
        smart.forEach { (g, members) -> by[g.id] = members }
        return View(stamp, src, smart.map { it.first } + groups, list, by).also { view = it }
    }

    /** Starred channels come first as their own group. */
    suspend fun groups(): List<LiveGroup> {
        ensureLoaded()
        val hidden = ContentFilter.hidden(playlist.id, ContentFilter.LIVE)
        val visible = ContentLayout.sorted(view().groups.filter { it.id !in hidden }, ContentLayout.groupOrder(playlist.id)) { it.id }
            .map { g -> ContentLayout.groupName(playlist.id, g.id)?.let { g.copy(name = it) } ?: g }
        return listOf(LiveGroup(FAVORITES_GROUP, "★ Favoriten")) + visible
    }

    /** Every provider group, including hidden ones (for Settings → Jugendschutz). */
    suspend fun allGroups(): List<LiveGroup> {
        ensureLoaded()
        return groups
    }

    /** Channels of a group, or all channels when [groupId] is null. */
    suspend fun channels(groupId: String?): List<LiveChannel> {
        ensureLoaded()
        val v = view()
        val hidden = ContentFilter.hidden(playlist.id, ContentFilter.LIVE)
        val all = v.channels.let { list -> if (hidden.isEmpty()) list else list.filter { it.groupId !in hidden } }
        if (groupId != null && groupId in hidden) return emptyList()
        if (groupId == FAVORITES_GROUP) {
            val keys = runCatching { FavoritesRepository(appContext).all() }.getOrDefault(emptyList())
                .filter { it.playlistId == playlist.id }.map { it.key }.toSet()
            return all.filter { FavoritesRepository.key(playlist.id, it.key) in keys }
        }
        if (groupId == null) return all
        val list = (v.byGroup[groupId] ?: return emptyList())
            .let { l -> if (hidden.isEmpty()) l else l.filter { it.groupId !in hidden } }
        return ContentLayout.sorted(list, ContentLayout.channelOrder(playlist.id, groupId)) { it.key }
    }

    /** Groups in the user's order with their real names (for Settings → Sender & Gruppen). */
    suspend fun orderedGroups(): List<LiveGroup> {
        ensureLoaded()
        return ContentLayout.sorted(view().groups, ContentLayout.groupOrder(playlist.id)) { it.id }
    }

    private fun setData(newGroups: List<LiveGroup>, newChannels: List<LiveChannel>) {
        groups = newGroups
        channels = newChannels
    }

    suspend fun refresh() {
        mutex.withLock {
            channels = null
            withContext(Dispatchers.IO) { cacheFile().delete() }
        }
        ensureLoaded()
    }

    private suspend fun ensureLoaded() {
        if (channels != null) return
        val snap = Catalogs.share("live|" + playlist.id + "|" + playlist.endpoint.trim().trimEnd('/')) {
            mutex.withLock {
                if (channels != null) return@withLock (groups to channels.orEmpty())
                // Jellyfin playlists bring movies and series only.
                if (playlist.kind == "JELLYFIN" || playlist.kind == "EMBY" || playlist.kind == "PLEX") {
                    setData(emptyList(), emptyList())
                    return@withLock (emptyList<LiveGroup>() to emptyList())
                }
                val started = System.currentTimeMillis()
                try {
                    if (isXtream) loadXtream() else loadM3u()
                    AppLog.i("Live", "${groups.size} Gruppen, ${channels?.size ?: 0} Sender in ${System.currentTimeMillis() - started} ms")
                    // Extra guide for channels without provider EPG, in the background.
                    channels?.let { list ->
                        val names = groups.associate { it.id to it.name }
                        Catalogs.scope.launch { runCatching { ExtraEpg.ensure(appContext, list, names) } }
                    }
                    groups to channels.orEmpty()
                } catch (e: Exception) {
                    AppLog.e("Live", "Laden fehlgeschlagen nach ${System.currentTimeMillis() - started} ms", e)
                    throw e
                }
            }
        }
        if (channels == null) setData(snap.first, snap.second)
    }

    private suspend fun loadXtream() {
        // Saved data is shown at once; if it is older than the refresh interval
        // it is updated in the background for the next visit.
        val saved = withContext(Dispatchers.IO) { readSaved(ignoreAge = true) }
        if (saved != null) {
            setData(saved.first, saved.second)
            if (withContext(Dispatchers.IO) { isExpired() }) {
                Catalogs.scope.launch {
                    runCatching { fetchXtream() }.onSuccess { (g, c) ->
                        withContext(Dispatchers.IO) { writeSaved(g, c) }
                        mutex.withLock { setData(g, c) }
                    }
                }
            }
            return
        }
        try {
            val (loadedGroups, loadedChannels) = fetchXtream()
            setData(loadedGroups, loadedChannels)
            withContext(Dispatchers.IO) { writeSaved(loadedGroups, loadedChannels) }
        } catch (error: Exception) {
            val stale = withContext(Dispatchers.IO) { readSaved(ignoreAge = true) }
            if (stale == null) throw error
            setData(stale.first, stale.second)
        }
    }

    private fun isExpired(): Boolean {
        val file = cacheFile()
        val maxAge = CatalogSettings.maxAgeMs(appContext) ?: return false
        return !file.exists() || System.currentTimeMillis() - file.lastModified() > maxAge
    }

    /** Categories and channels from the server, both requests in parallel. */
    private suspend fun fetchXtream(): Pair<List<LiveGroup>, List<LiveChannel>> = coroutineScope {
        val api = XtreamApi()
        val categories = async(Dispatchers.IO) { api.liveCategories(playlist).map { LiveGroup(it.id, it.name) } }
        val streams = async(Dispatchers.IO) { api.liveStreams(playlist, null) }
        val loadedGroups = categories.await()
        val loadedChannels = streams.await().map { stream ->
                LiveChannel(
                    key = stream.id.toString(),
                    name = stream.name,
                    logoUrl = stream.streamIcon,
                    groupId = stream.categoryId,
                    streamUrl = XtreamPlaybackUrlBuilder.build(playlist, XtreamMediaType.LIVE, stream.id, null),
                    xtreamStreamId = stream.id,
                    archiveDays = stream.archiveDays,
                    epgId = stream.epgChannelId
                )
            }
        loadedGroups to loadedChannels
    }

    private suspend fun loadM3u() {
        val entries = M3uCache.entries(appContext, playlist).filter(::isLiveEntry)
        val names = LinkedHashSet<String>()
        entries.forEach { entry -> entry.group?.takeIf(String::isNotBlank)?.let(names::add) }
        val loaded = entries.map { entry ->
            LiveChannel(
                key = entry.streamUrl,
                name = entry.title,
                logoUrl = entry.logoUrl?.takeIf(String::isNotBlank),
                groupId = entry.group?.takeIf(String::isNotBlank),
                streamUrl = entry.streamUrl,
                xtreamStreamId = null,
                epgId = entry.tvgId?.takeIf(String::isNotBlank)
            )
        }
        setData(names.map { LiveGroup(it, it) }, loaded)
    }

    /** M3U files mix everything; movies and episodes are video files or /movie/, /series/ paths. */
    private fun isLiveEntry(entry: PlaylistEntry): Boolean {
        val path = entry.streamUrl.substringBefore('?').lowercase()
        if (path.contains("/movie/") || path.contains("/series/")) return false
        return !VIDEO_FILE.containsMatchIn(path)
    }

    // ---- saved Xtream channel list ----

    private fun cacheFile(): File {
        val dir = File(appContext.filesDir, "catalog")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "live3_" + playlist.id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")
    }

    private fun readSaved(ignoreAge: Boolean = false): Pair<List<LiveGroup>, List<LiveChannel>>? {
        return try {
            val file = cacheFile()
            if (!file.exists()) return null
            val maxAge = CatalogSettings.maxAgeMs(appContext)
            if (!ignoreAge && maxAge != null && System.currentTimeMillis() - file.lastModified() > maxAge) return null
            val root = JSONObject(file.readText())
            val groupArray = root.getJSONArray("groups")
            val savedGroups = (0 until groupArray.length()).map { i ->
                val item = groupArray.getJSONObject(i)
                LiveGroup(item.getString("id"), item.getString("name"))
            }
            val channelArray = root.getJSONArray("channels")
            val savedChannels = (0 until channelArray.length()).map { i ->
                val item = channelArray.getJSONObject(i)
                val id = item.getLong("id")
                LiveChannel(
                    key = id.toString(),
                    name = item.getString("name"),
                    logoUrl = item.optString("logo").takeIf(String::isNotBlank),
                    groupId = item.optString("group").takeIf(String::isNotBlank),
                    streamUrl = XtreamPlaybackUrlBuilder.build(playlist, XtreamMediaType.LIVE, id, null),
                    xtreamStreamId = id,
                    archiveDays = item.optInt("archive", 0),
                    epgId = item.optString("epg").takeIf(String::isNotBlank)
                )
            }
            savedGroups to savedChannels
        } catch (_: Exception) {
            null
        }
    }

    private fun writeSaved(savedGroups: List<LiveGroup>, savedChannels: List<LiveChannel>) {
        try {
            val groupArray = JSONArray()
            savedGroups.forEach { groupArray.put(JSONObject().put("id", it.id).put("name", it.name)) }
            val channelArray = JSONArray()
            savedChannels.forEach { channel ->
                val id = channel.xtreamStreamId ?: return@forEach
                channelArray.put(
                    JSONObject().put("id", id).put("name", channel.name)
                        .put("logo", channel.logoUrl ?: "").put("group", channel.groupId ?: "")
                        .put("archive", channel.archiveDays).put("epg", channel.epgId ?: "")
                )
            }
            cacheFile().writeText(JSONObject().put("groups", groupArray).put("channels", channelArray).toString())
        } catch (_: Exception) {
            // A failed save must never break loading.
        }
    }

    // ---- catch-up (Xtream TV archive) ----

    @Volatile private var serverZone: java.util.TimeZone? = null

    /** Time zone of the Xtream server; catch-up start times are given in it. */
    private suspend fun serverTimeZone(): java.util.TimeZone {
        serverZone?.let { return it }
        val zone = withContext(Dispatchers.IO) {
            runCatching {
                val url = playlist.endpoint.trimEnd('/').toHttpUrl().newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", playlist.username)
                    .addQueryParameter("password", playlist.secret)
                    .build()
                http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                    JSONObject(response.body.string()).optJSONObject("server_info")?.optString("timezone")
                        ?.takeIf { it.isNotBlank() }?.let { java.util.TimeZone.getTimeZone(it) }
                }
            }.getOrNull()
        } ?: java.util.TimeZone.getDefault()
        serverZone = zone
        return zone
    }

    /** Past programmes of a catch-up channel, newest first. */
    suspend fun archive(channel: LiveChannel): List<EpgProgram> {
        val streamId = channel.xtreamStreamId ?: return emptyList()
        if (!isXtream || channel.archiveDays <= 0) return emptyList()
        val nowMs = System.currentTimeMillis()
        val oldest = nowMs - channel.archiveDays * 24L * 60L * 60L * 1000L
        return withContext(Dispatchers.IO) {
            runCatching {
                val url = playlist.endpoint.trimEnd('/').toHttpUrl().newBuilder()
                    .addPathSegment("player_api.php")
                    .addQueryParameter("username", playlist.username)
                    .addQueryParameter("password", playlist.secret)
                    .addQueryParameter("action", "get_simple_data_table")
                    .addQueryParameter("stream_id", streamId.toString())
                    .build()
                http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                    val listings = JSONObject(response.body.string()).optJSONArray("epg_listings") ?: return@use emptyList()
                    (0 until listings.length()).mapNotNull { i ->
                        val item = listings.optJSONObject(i) ?: return@mapNotNull null
                        val start = item.optString("start_timestamp").toLongOrNull()?.times(1000L) ?: return@mapNotNull null
                        val stop = item.optString("stop_timestamp").toLongOrNull()?.times(1000L) ?: return@mapNotNull null
                        if (stop > nowMs || start < oldest) return@mapNotNull null
                        val description = item.optString("description").takeIf { it.isNotBlank() }?.let(::decodeTitle)?.trim()?.ifBlank { null }
                        EpgProgram(decodeTitle(item.optString("title")), start, stop, description)
                    }.sortedByDescending { it.startMs }.distinctBy { it.startMs }
                }
            }.onFailure { AppLog.w("Catchup", "Archiv nicht ladbar: ${channel.name}", it) }.getOrDefault(emptyList())
        }
    }

    /** Stream of a past (or the running) programme from the provider's TV archive. */
    suspend fun catchupUrl(channel: LiveChannel, program: EpgProgram): String? {
        val streamId = channel.xtreamStreamId ?: return null
        if (!isXtream || channel.archiveDays <= 0) return null
        val format = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.ROOT).apply { timeZone = serverTimeZone() }
        val minutes = ((program.endMs - program.startMs) / 60_000L).coerceAtLeast(1L)
        return playlist.endpoint.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("timeshift")
            .addPathSegment(playlist.username.orEmpty())
            .addPathSegment(playlist.secret.orEmpty())
            .addPathSegment(minutes.toString())
            .addPathSegment(format.format(java.util.Date(program.startMs)))
            .addPathSegment("$streamId.ts")
            .build().toString()
    }

    // ---- programme info (Xtream short EPG) ----

    suspend fun nowNext(channel: LiveChannel): NowNext? {
        // The app ran for a long time: load the next part of the extra guide.
        if (ExtraEpg.stale()) channels?.let { list ->
            val names = groups.associate { it.id to it.name }
            Catalogs.scope.launch { runCatching { ExtraEpg.ensure(appContext, list, names) } }
        }
        val provider = providerNowNext(channel)
        // Nothing from the provider: the extra guide (Germany/Turkey) fills in.
        return if (provider == null || (provider.now == null && provider.next == null)) ExtraEpg.nowNext(channel) ?: provider else provider
    }

    private suspend fun providerNowNext(channel: LiveChannel): NowNext? {
        val streamId = channel.xtreamStreamId ?: return null
        if (!isXtream) return null
        val nowMs = System.currentTimeMillis()
        synchronized(epgCache) { epgCache[channel.key] }?.let { (savedAt, value) ->
            if (nowMs - savedAt < EPG_TTL_MS) return value
        }
        val programs = try {
            withContext(Dispatchers.IO) { fetchShortEpg(streamId) }
        } catch (_: Exception) {
            return null
        }
        val upcoming = programs.filter { it.startMs > nowMs }
        val result = NowNext(
            now = programs.firstOrNull { it.startMs <= nowMs && nowMs < it.endMs },
            next = upcoming.firstOrNull(),
            later = upcoming.drop(1).take(12)
        )
        synchronized(epgCache) { epgCache[channel.key] = nowMs to result }
        return result
    }


    private fun fetchShortEpg(streamId: Long): List<EpgProgram> {
        val url = playlist.endpoint.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", playlist.username)
            .addQueryParameter("password", playlist.secret)
            .addQueryParameter("action", "get_short_epg")
            .addQueryParameter("stream_id", streamId.toString())
            .addQueryParameter("limit", "12")
            .build()
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val text = response.body?.string() ?: return emptyList()
            val listings = JSONObject(text).optJSONArray("epg_listings") ?: return emptyList()
            val result = ArrayList<EpgProgram>()
            for (i in 0 until listings.length()) {
                val item = listings.optJSONObject(i) ?: continue
                val start = item.optString("start_timestamp").toLongOrNull() ?: continue
                val stop = item.optString("stop_timestamp").toLongOrNull() ?: continue
                val description = item.optString("description").takeIf { it.isNotBlank() }?.let(::decodeTitle)?.trim()?.ifBlank { null }
                result.add(EpgProgram(decodeTitle(item.optString("title")), start * 1000L, stop * 1000L, description))
            }
            return result.sortedBy { it.startMs }
        }
    }

    private fun decodeTitle(raw: String): String {
        return try {
            String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8).ifBlank { raw }
        } catch (_: Exception) {
            raw
        }
    }

    companion object {
        /** Id of the group that shows the starred channels. */
        const val FAVORITES_GROUP = "__favorites__"
        const val MAX_AGE_MS = 24L * 60L * 60L * 1000L
        private const val EPG_TTL_MS = 5L * 60L * 1000L
        private const val EPG_CACHE_MAX = 400
        private val VIDEO_FILE = Regex("\\.(mp4|mkv|avi|mov|wmv|flv|webm|m4v)$")
    }
}
