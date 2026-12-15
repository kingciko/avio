package com.avio.player.data

import android.content.Context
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

enum class VodKind { MOVIES, SERIES }

data class VodGroup(val id: String, val name: String)

/** A movie or a series in a catalog grid. */
data class VodItem(
    val key: String,
    val name: String,
    val posterUrl: String?,
    val groupId: String?,
    /** Unix seconds the provider added/changed it, 0 if unknown. */
    val added: Long,
    val rating: String?,
    /** Xtream stream id (movie) or series id. */
    val xtreamId: Long?,
    val extension: String?,
    /** Direct stream for M3U movies. */
    val streamUrl: String?,
    /** Episodes of an M3U series (grouped by title). */
    val m3uEpisodes: List<PlaylistEntry> = emptyList()
)

data class VodMeta(
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val year: String? = null,
    val duration: String? = null,
    val rating: String? = null,
    val backdropUrl: String? = null,
    /** YouTube video id or link from the provider. */
    val trailer: String? = null,
    /** TMDB id of the movie or series, if the provider sends it. */
    val tmdbId: String? = null,
    /** All playable versions the server offers (Jellyfin); the viewer picks one. */
    val sources: List<StreamChoice> = emptyList()
)

data class StreamChoice(val label: String, val url: String)

data class VodEpisode(val title: String, val season: Int, val number: Int, val streamUrl: String, val key: String, val plot: String? = null)

data class VodSeason(val number: Int, val episodes: List<VodEpisode>)

/**
 * Movies or series of one playlist.
 *
 * Xtream lists are saved on the device (ids and names only, never
 * credentials) and reused for [MAX_AGE_MS]. M3U playlists are split into
 * movies and series by stream path, file type and "S01 E02" style titles.
 */
class VodCatalog(context: Context, val playlist: PlaylistConfig, val kind: VodKind) {
    private val appContext = context.applicationContext
    private val isXtream = playlist.kind == "XTREAM"
    // Emby speaks the same API as Jellyfin.
    private val isJellyfin = playlist.kind == "JELLYFIN" || playlist.kind == "EMBY"
    private val isPlex = playlist.kind == "PLEX"
    /** Jellyfin, Emby or Plex: titles can be downloaded. */
    val isMediaServer get() = isJellyfin || isPlex
    private val mutex = Mutex()
    private var groups: List<VodGroup> = emptyList()
    private var items: List<VodItem>? = null
    private var byGroup: Map<String?, List<VodItem>> = emptyMap()
    private var newestFirst: List<VodItem> = emptyList()
    private val movieInfo = HashMap<String, Pair<VodMeta, String>>()
    private val seriesInfo = HashMap<String, Pair<VodMeta, List<VodSeason>>>()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()

    private val section get() = if (kind == VodKind.SERIES) ContentFilter.SERIES else ContentFilter.MOVIES
    private fun hiddenGroups() = ContentFilter.hidden(playlist.id, section)
    private fun List<VodItem>.visible(): List<VodItem> {
        val hidden = hiddenGroups()
        return if (hidden.isEmpty()) this else filter { it.groupId !in hidden }
    }

    suspend fun groups(): List<VodGroup> {
        ensureLoaded()
        val hidden = hiddenGroups()
        return ContentLayout.arrange(playlist.id, section, groups.filter { it.id !in hidden }, { it.id }, { it.name })
    }

    /** Every group, including hidden ones (for Settings → Jugendschutz). */
    suspend fun allGroups(): List<VodGroup> {
        ensureLoaded()
        return groups
    }

    suspend fun items(groupId: String?): List<VodItem> {
        ensureLoaded()
        if (groupId != null && groupId in hiddenGroups()) return emptyList()
        val all = items ?: emptyList()
        return if (groupId == null) all.visible() else byGroup[groupId] ?: emptyList()
    }

    private fun setData(newGroups: List<VodGroup>, newItems: List<VodItem>) {
        groups = newGroups
        items = newItems
        byGroup = newItems.groupBy { it.groupId }
        newestFirst = emptyList()
        titleIndex = null
    }

    @Volatile private var titleIndex: Map<String, VodItem>? = null
    @Volatile private var titleIndexVersion = -1

    /** Library titles by comparable name (provider prefixes and years removed). */
    suspend fun titleIndex(): Map<String, VodItem> {
        ensureLoaded()
        if (titleIndexVersion == ContentFilter.version) titleIndex?.let { return it }
        val built = withContext(Dispatchers.Default) {
            (items ?: emptyList()).visible().associateBy { LibraryTitles.key(it.name) }
        }
        titleIndex = built
        titleIndexVersion = ContentFilter.version
        return built
    }

    /** Newest first, by the provider's "added" time. */
    suspend fun newest(limit: Int): List<VodItem> {
        ensureLoaded()
        if (newestFirst.isEmpty()) newestFirst = (items ?: emptyList()).sortedByDescending { it.added }
        return newestFirst.visible().take(limit)
    }

    private suspend fun ensureLoaded() {
        if (items != null) return
        val snap = Catalogs.share("vod|" + kind.name + "|" + playlist.id + "|" + playlist.endpoint.trim().trimEnd('/')) {
            mutex.withLock {
                if (items != null) return@withLock (groups to items.orEmpty())
                val started = System.currentTimeMillis()
                try {
                    when {
                        isPlex -> loadPlex()
                        isJellyfin -> loadJellyfin()
                        isXtream -> loadXtream()
                        else -> loadM3u()
                    }
                    AppLog.i(kind.name, "${groups.size} Gruppen, ${items?.size ?: 0} Titel in ${System.currentTimeMillis() - started} ms")
                    groups to items.orEmpty()
                } catch (e: Exception) {
                    AppLog.e(kind.name, "Laden fehlgeschlagen nach ${System.currentTimeMillis() - started} ms", e)
                    throw e
                }
            }
        }
        if (items == null) setData(snap.first, snap.second)
    }

    // ---- Xtream ----

    private suspend fun loadXtream() {
        // Saved data is shown at once and refreshed in the background when old.
        val saved = withContext(Dispatchers.IO) { readSaved(true) }
        if (saved != null) {
            setData(saved.first, saved.second)
            if (withContext(Dispatchers.IO) { readSaved(false) == null }) {
                Catalogs.scope.launch {
                    runCatching { fetchXtream() }.onSuccess { (g, list) ->
                        withContext(Dispatchers.IO) { writeSaved(g, list) }
                        mutex.withLock { setData(g, list) }
                    }
                }
            }
            return
        }
        try {
            val loaded = fetchXtream()
            setData(loaded.first, loaded.second)
            withContext(Dispatchers.IO) { writeSaved(loaded.first, loaded.second) }
        } catch (error: Exception) {
            val stale = withContext(Dispatchers.IO) { readSaved(true) } ?: throw error
            setData(stale.first, stale.second)
        }
    }

    /** Categories and the full list from the server, both requests in parallel. */
    private suspend fun fetchXtream(): Pair<List<VodGroup>, List<VodItem>> = coroutineScope {
        val categoryAction = if (kind == VodKind.MOVIES) "get_vod_categories" else "get_series_categories"
        val listAction = if (kind == VodKind.MOVIES) "get_vod_streams" else "get_series"
        val categoriesText = async(Dispatchers.IO) { fetch(categoryAction) }
        val listText = async(Dispatchers.IO) { fetch(listAction) }
        val categoriesRaw = categoriesText.await()
        val listRaw = listText.await()
        withContext(Dispatchers.Default) {
                val categories = JSONArray(categoriesRaw)
                val list = JSONArray(listRaw)
                val g = (0 until categories.length()).mapNotNull { i ->
                    val o = categories.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("category_id").takeIf(String::isNotBlank) ?: return@mapNotNull null
                    VodGroup(id, o.optString("category_name", "Unbenannt"))
                }
                val it = (0 until list.length()).mapNotNull { i -> xtreamItem(list.optJSONObject(i)) }
                g to it
        }
    }

    private fun xtreamItem(o: JSONObject?): VodItem? {
        o ?: return null
        val id = if (kind == VodKind.MOVIES) o.optLong("stream_id", -1L) else o.optLong("series_id", -1L)
        if (id <= 0) return null
        val poster = if (kind == VodKind.MOVIES) o.optString("stream_icon") else o.optString("cover")
        val added = if (kind == VodKind.MOVIES) o.optString("added") else o.optString("last_modified")
        return VodItem(
            key = id.toString(),
            name = o.optString("name", "Unbenannt"),
            posterUrl = poster.takeIf(String::isNotBlank),
            groupId = o.optString("category_id").takeIf(String::isNotBlank),
            added = added.toLongOrNull() ?: 0L,
            rating = o.optString("rating").takeIf { it.isNotBlank() && it != "0" },
            xtreamId = id,
            extension = o.optString("container_extension").takeIf(String::isNotBlank),
            streamUrl = null
        )
    }

    private fun fetch(action: String, extra: Pair<String, String>? = null): String {
        val url = playlist.endpoint.trimEnd('/').toHttpUrl().newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", playlist.username)
            .addQueryParameter("password", playlist.secret)
            .addQueryParameter("action", action)
            .apply { extra?.let { addQueryParameter(it.first, it.second) } }
            .build()
        http.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("Server antwortet mit HTTP ${response.code}.")
            return response.body?.string() ?: throw java.io.IOException("Leere Antwort vom Server.")
        }
    }

    private fun cacheFile(): File {
        val dir = File(appContext.filesDir, "catalog")
        if (!dir.exists()) dir.mkdirs()
        val safeId = playlist.id.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir, "${kind.name.lowercase()}_$safeId.json")
    }

    private fun readSaved(ignoreAge: Boolean): Pair<List<VodGroup>, List<VodItem>>? {
        return try {
            val file = cacheFile()
            if (!file.exists()) return null
            val maxAge = CatalogSettings.maxAgeMs(appContext)
            if (!ignoreAge && maxAge != null && System.currentTimeMillis() - file.lastModified() > maxAge) return null
            val root = JSONObject(file.readText())
            val g = root.getJSONArray("groups")
            val savedGroups = (0 until g.length()).map { i ->
                val o = g.getJSONObject(i)
                VodGroup(o.getString("id"), o.getString("name"))
            }
            val a = root.getJSONArray("items")
            val savedItems = (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val id = o.getLong("id")
                VodItem(
                    key = id.toString(),
                    name = o.getString("name"),
                    posterUrl = o.optString("poster").takeIf(String::isNotBlank),
                    groupId = o.optString("group").takeIf(String::isNotBlank),
                    added = o.optLong("added", 0L),
                    rating = o.optString("rating").takeIf(String::isNotBlank),
                    xtreamId = id,
                    extension = o.optString("ext").takeIf(String::isNotBlank),
                    streamUrl = null
                )
            }
            savedGroups to savedItems
        } catch (_: Exception) {
            null
        }
    }

    private fun writeSaved(g: List<VodGroup>, list: List<VodItem>) {
        try {
            val groupArray = JSONArray()
            g.forEach { groupArray.put(JSONObject().put("id", it.id).put("name", it.name)) }
            val itemArray = JSONArray()
            list.forEach { item ->
                val id = item.xtreamId ?: return@forEach
                itemArray.put(
                    JSONObject().put("id", id).put("name", item.name).put("poster", item.posterUrl ?: "")
                        .put("group", item.groupId ?: "").put("added", item.added)
                        .put("rating", item.rating ?: "").put("ext", item.extension ?: "")
                )
            }
            cacheFile().writeText(JSONObject().put("groups", groupArray).put("items", itemArray).toString())
        } catch (_: Exception) {
            // A failed save must never break loading.
        }
    }

    // ---- M3U ----

    private suspend fun loadM3u() {
        val entries = M3uCache.entries(appContext, playlist).filter { entryKind(it) == kind }
        val names = LinkedHashSet<String>()
        entries.forEach { e -> e.group?.takeIf(String::isNotBlank)?.let(names::add) }
        val loaded = if (kind == VodKind.MOVIES) {
            entries.map { e ->
                VodItem(e.streamUrl, e.title, e.logoUrl, e.group, 0L, null, null, null, e.streamUrl)
            }
        } else {
            entries.groupBy { seriesTitle(it.title) }.map { (title, episodes) ->
                val sorted = episodes.sortedBy { it.title }
                VodItem(
                    key = "m3u-series:$title",
                    name = title,
                    posterUrl = sorted.first().logoUrl,
                    groupId = sorted.first().group,
                    added = 0L,
                    rating = null,
                    xtreamId = null,
                    extension = null,
                    streamUrl = null,
                    m3uEpisodes = sorted
                )
            }.sortedBy { it.name }
        }
        setData(names.map { VodGroup(it, it) }, loaded)
    }

    // ---- Jellyfin ----

    private suspend fun loadJellyfin() {
        val jf = JellyfinClient(playlist)
        val token = jf.session().token
        val list = jf.items(if (kind == VodKind.MOVIES) "Movie" else "Series", JellyfinClient.viewOf(playlist))
        val loaded = withContext(Dispatchers.Default) {
            (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { jellyfinItem(jf, it, token) } }
        }
        val groupNames = loaded.mapNotNull { it.groupId }.distinct().sorted()
        setData(groupNames.map { VodGroup(it, it) }, loaded)
    }

    private fun jellyfinItem(jf: JellyfinClient, o: JSONObject, token: String): VodItem? {
        val id = o.optString("Id").takeIf { it.isNotBlank() } ?: return null
        val genre = o.optJSONArray("Genres")?.optString(0)?.takeIf { it.isNotBlank() } ?: "Sonstige"
        val hasPoster = o.optJSONObject("ImageTags")?.has("Primary") == true
        return VodItem(
            key = "jf:$id",
            name = o.optString("Name"),
            posterUrl = if (hasPoster) jf.image(id) else null,
            groupId = genre,
            added = runCatching { java.time.Instant.parse(o.optString("DateCreated")).epochSecond }.getOrDefault(0L),
            rating = o.optDouble("CommunityRating").takeIf { !it.isNaN() && it > 0 }?.let { "%.1f".format(java.util.Locale.ROOT, it) },
            xtreamId = null,
            extension = null,
            streamUrl = if (kind == VodKind.MOVIES) jf.stream(id, token) else null
        )
    }

    /**
     * Title search. Jellyfin / Emby: asked on the server (online search on AIOStreams);
     * if that fails, and for every other source, the loaded list is filtered.
     */
    suspend fun search(query: String, limit: Int = 60): List<VodItem> {
        if (isJellyfin) {
            val online = runCatching {
                val jf = JellyfinClient(playlist)
                val token = jf.session().token
                val list = jf.search(query.trim(), if (kind == VodKind.MOVIES) "Movie" else "Series", limit)
                (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { jellyfinItem(jf, it, token) } }
            }.onFailure { AppLog.w("Jellyfin", "Online-Suche fehlgeschlagen", it) }.getOrNull()
            if (online != null) return online
        }
        val q = com.avio.player.ui.searchKey(query)
        return items(null).filter { com.avio.player.ui.searchKey(it.name).contains(q) }.take(limit)
    }

    private fun jellyfinMeta(jf: JellyfinClient, o: JSONObject): VodMeta {
        val id = o.optString("Id")
        val people = o.optJSONArray("People") ?: JSONArray()
        fun names(type: String) = (0 until people.length()).mapNotNull { people.optJSONObject(it) }
            .filter { it.optString("Type") == type }.map { it.optString("Name") }.filter { it.isNotBlank() }
        val minutes = (o.optLong("RunTimeTicks") / 600_000_000L).toInt()
        return VodMeta(
            plot = o.optString("Overview").takeIf { it.isNotBlank() },
            genre = o.optJSONArray("Genres")?.let { g -> (0 until g.length()).map { g.optString(it) }.joinToString(", ") }?.takeIf { it.isNotBlank() },
            cast = names("Actor").take(15).joinToString(", ").takeIf { it.isNotBlank() },
            director = names("Director").joinToString(", ").takeIf { it.isNotBlank() },
            year = o.optInt("ProductionYear").takeIf { it > 0 }?.toString(),
            duration = if (minutes > 0) (if (minutes >= 60) "${minutes / 60} Std ${minutes % 60} Min" else "$minutes Min") else null,
            rating = o.optDouble("CommunityRating").takeIf { !it.isNaN() && it > 0 }?.let { "%.1f".format(java.util.Locale.ROOT, it) },
            backdropUrl = if ((o.optJSONArray("BackdropImageTags")?.length() ?: 0) > 0) jf.image(id, "Backdrop/0", 1080) else null,
            trailer = o.optJSONArray("RemoteTrailers")?.optJSONObject(0)?.optString("Url")?.takeIf { it.isNotBlank() },
            tmdbId = o.optJSONObject("ProviderIds")?.optString("Tmdb")?.takeIf { it.isNotBlank() }
        )
    }

    private suspend fun jellyfinMovie(item: VodItem): Pair<VodMeta, String> {
        val jf = JellyfinClient(playlist)
        val id = item.key.removePrefix("jf:")
        val meta = runCatching { jellyfinMeta(jf, jf.item(id)) }.getOrDefault(VodMeta())
        // Every version the server offers, exactly as it lists them.
        val sources = runCatching { jf.sources(id) }
            .onFailure { AppLog.w("Jellyfin", "Quellen nicht lesbar", it) }
            .getOrDefault(emptyList())
        AppLog.i("Jellyfin", "${sources.size} Quelle(n) für ${item.name}")
        return meta.copy(sources = sources) to (sources.firstOrNull()?.url ?: item.streamUrl ?: jf.stream(id, jf.session().token))
    }

    private suspend fun jellyfinSeries(item: VodItem): Pair<VodMeta, List<VodSeason>> {
        val jf = JellyfinClient(playlist)
        val id = item.key.removePrefix("jf:")
        val token = jf.session().token
        val meta = runCatching { jellyfinMeta(jf, jf.item(id)) }.getOrDefault(VodMeta())
        val list = jf.episodes(id)
        val episodes = (0 until list.length()).mapNotNull { i ->
            val e = list.optJSONObject(i) ?: return@mapNotNull null
            val epId = e.optString("Id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val number = e.optInt("IndexNumber", i + 1)
            VodEpisode(e.optString("Name", "Folge $number"), e.optInt("ParentIndexNumber", 1), number, jf.stream(epId, token), epId,
                e.optString("Overview").takeIf { it.isNotBlank() })
        }
        val seasons = episodes.groupBy { it.season }.toSortedMap().map { (n, eps) -> VodSeason(n, eps.sortedBy { it.number }) }
        return meta to seasons
    }

    // ---- Plex ----

    private fun plex() = PlexClient(playlist, MediaServers.plexClientId(appContext))

    private suspend fun loadPlex() {
        val px = plex()
        val section = JellyfinClient.viewOf(playlist) ?: throw IllegalStateException("Plex-Bibliothek fehlt.")
        val list = px.items(section)
        val loaded = withContext(Dispatchers.Default) {
            (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                val key = o.optString("ratingKey").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val genre = o.optJSONArray("Genre")?.optJSONObject(0)?.optString("tag")?.takeIf { it.isNotBlank() } ?: "Sonstige"
                val firstPart = o.optJSONArray("Media")?.optJSONObject(0)?.optJSONArray("Part")?.optJSONObject(0)?.optString("key")
                val score = o.optDouble("audienceRating").takeIf { !it.isNaN() && it > 0 } ?: o.optDouble("rating").takeIf { !it.isNaN() && it > 0 }
                VodItem(
                    key = "px:$key",
                    name = o.optString("title"),
                    posterUrl = px.image(o.optString("thumb")),
                    groupId = genre,
                    added = o.optLong("addedAt"),
                    rating = score?.let { "%.1f".format(java.util.Locale.ROOT, it) },
                    xtreamId = null,
                    extension = null,
                    streamUrl = if (kind == VodKind.MOVIES && !firstPart.isNullOrBlank()) px.part(firstPart) else null
                )
            }
        }
        val groupNames = loaded.mapNotNull { it.groupId }.distinct().sorted()
        setData(groupNames.map { VodGroup(it, it) }, loaded)
    }

    private fun plexMeta(px: PlexClient, o: JSONObject): VodMeta {
        fun tags(name: String) = o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("tag") } }
            ?.filter { it.isNotBlank() }.orEmpty()
        val minutes = (o.optLong("duration") / 60_000L).toInt()
        val tmdb = o.optJSONArray("Guid")?.let { g -> (0 until g.length()).mapNotNull { g.optJSONObject(it)?.optString("id") } }
            ?.firstOrNull { it.startsWith("tmdb://") }?.removePrefix("tmdb://")
        return VodMeta(
            plot = o.optString("summary").takeIf { it.isNotBlank() },
            genre = tags("Genre").joinToString(", ").takeIf { it.isNotBlank() },
            cast = tags("Role").take(15).joinToString(", ").takeIf { it.isNotBlank() },
            director = tags("Director").joinToString(", ").takeIf { it.isNotBlank() },
            year = o.optInt("year").takeIf { it > 0 }?.toString(),
            duration = if (minutes > 0) (if (minutes >= 60) "${minutes / 60} Std ${minutes % 60} Min" else "$minutes Min") else null,
            rating = (o.optDouble("audienceRating").takeIf { !it.isNaN() && it > 0 } ?: o.optDouble("rating").takeIf { !it.isNaN() && it > 0 })
                ?.let { "%.1f".format(java.util.Locale.ROOT, it) },
            backdropUrl = px.image(o.optString("art")),
            tmdbId = tmdb
        )
    }

    private suspend fun plexMovie(item: VodItem): Pair<VodMeta, String> {
        val px = plex()
        val o = px.metadata(item.key.removePrefix("px:"))
        val sources = px.sources(o)
        AppLog.i("Plex", "${sources.size} Version(en) für ${item.name}")
        val url = sources.firstOrNull()?.url ?: item.streamUrl ?: throw IllegalStateException("Keine abspielbare Datei.")
        return plexMeta(px, o).copy(sources = sources) to url
    }

    private suspend fun plexSeries(item: VodItem): Pair<VodMeta, List<VodSeason>> {
        val px = plex()
        val key = item.key.removePrefix("px:")
        val meta = runCatching { plexMeta(px, px.metadata(key)) }.getOrDefault(VodMeta())
        val list = px.episodes(key)
        val episodes = (0 until list.length()).mapNotNull { i ->
            val e = list.optJSONObject(i) ?: return@mapNotNull null
            val part = e.optJSONArray("Media")?.optJSONObject(0)?.optJSONArray("Part")?.optJSONObject(0)?.optString("key")
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val number = e.optInt("index", i + 1)
            VodEpisode(e.optString("title", "Folge $number"), e.optInt("parentIndex", 1), number, px.part(part), e.optString("ratingKey"),
                e.optString("summary").takeIf { it.isNotBlank() })
        }
        val seasons = episodes.groupBy { it.season }.toSortedMap().map { (n, eps) -> VodSeason(n, eps.sortedBy { it.number }) }
        return meta to seasons
    }

    // ---- details ----

    /** Movie details and the playable stream URL. */
    suspend fun movieDetails(item: VodItem): Pair<VodMeta, String> {
        synchronized(movieInfo) { movieInfo[item.key] }?.let { return it }
        return loadMovieDetails(item).also { result -> synchronized(movieInfo) { movieInfo[item.key] = result } }
    }

    private suspend fun loadMovieDetails(item: VodItem): Pair<VodMeta, String> {
        if (isJellyfin) return jellyfinMovie(item)
        if (isPlex) return plexMovie(item)
        val direct = item.streamUrl
        if (direct != null) return VodMeta() to direct
        val id = item.xtreamId ?: throw IllegalStateException("Film ohne ID.")
        return withContext(Dispatchers.IO) {
            var extension = item.extension
            val meta = try {
                val root = JSONObject(fetch("get_vod_info", "vod_id" to id.toString()))
                root.optJSONObject("movie_data")?.optString("container_extension")
                    ?.takeIf(String::isNotBlank)?.let { extension = it }
                metaFrom(root.optJSONObject("info"))
            } catch (_: Exception) {
                VodMeta()
            }
            meta to XtreamPlaybackUrlBuilder.build(playlist, XtreamMediaType.MOVIE, id, extension)
        }
    }

    /** Series details with seasons and playable episodes. */
    suspend fun seriesDetails(item: VodItem): Pair<VodMeta, List<VodSeason>> {
        synchronized(seriesInfo) { seriesInfo[item.key] }?.let { return it }
        return loadSeriesDetails(item).also { result -> synchronized(seriesInfo) { seriesInfo[item.key] = result } }
    }

    private suspend fun loadSeriesDetails(item: VodItem): Pair<VodMeta, List<VodSeason>> {
        if (isJellyfin) return jellyfinSeries(item)
        if (isPlex) return plexSeries(item)
        if (item.m3uEpisodes.isNotEmpty()) {
            val episodes = item.m3uEpisodes.mapIndexed { i, e ->
                val (season, number) = episodeNumbers(e.title) ?: (1 to i + 1)
                VodEpisode(e.title, season, number, e.streamUrl, e.streamUrl)
            }
            val seasons = episodes.groupBy { it.season }.toSortedMap()
                .map { (n, list) -> VodSeason(n, list.sortedBy { it.number }) }
            return VodMeta() to seasons
        }
        val id = item.xtreamId ?: throw IllegalStateException("Serie ohne ID.")
        return withContext(Dispatchers.IO) {
            val root = JSONObject(fetch("get_series_info", "series_id" to id.toString()))
            val meta = metaFrom(root.optJSONObject("info"))
            val groupsJson = root.optJSONObject("episodes") ?: JSONObject()
            val seasons = ArrayList<VodSeason>()
            val keys = groupsJson.keys()
            while (keys.hasNext()) {
                val seasonKey = keys.next()
                val seasonNumber = seasonKey.toIntOrNull() ?: continue
                val array = groupsJson.optJSONArray(seasonKey) ?: continue
                val episodes = (0 until array.length()).mapNotNull { i ->
                    val e = array.optJSONObject(i) ?: return@mapNotNull null
                    val episodeId = e.optString("id").toLongOrNull() ?: return@mapNotNull null
                    if (episodeId <= 0) return@mapNotNull null
                    val number = e.optInt("episode_num", i + 1)
                    val url = XtreamPlaybackUrlBuilder.build(
                        playlist, XtreamMediaType.SERIES_EPISODE, episodeId,
                        e.optString("container_extension").takeIf(String::isNotBlank)
                    )
                    VodEpisode(e.optString("title", "Folge $number"), seasonNumber, number, url, episodeId.toString(),
                        e.optJSONObject("info")?.optString("plot")?.takeIf { it.isNotBlank() && it != "null" })
                }.sortedBy { it.number }
                seasons.add(VodSeason(seasonNumber, episodes))
            }
            meta to seasons.sortedBy { it.number }
        }
    }

    private fun metaFrom(info: JSONObject?): VodMeta {
        info ?: return VodMeta()
        fun s(vararg names: String): String? =
            names.asSequence().map { info.optString(it) }.firstOrNull { it.isNotBlank() && it != "null" }
        val backdrop = info.optJSONArray("backdrop_path")?.optString(0)?.takeIf(String::isNotBlank)
        return VodMeta(
            plot = s("plot", "description"),
            genre = s("genre"),
            cast = s("cast", "actors"),
            director = s("director"),
            year = s("releasedate", "releaseDate", "release_date")?.take(4),
            duration = s("duration"),
            rating = s("rating")?.takeIf { it != "0" },
            backdropUrl = backdrop ?: s("movie_image", "cover"),
            trailer = s("youtube_trailer", "trailer"),
            tmdbId = s("tmdb", "tmdb_id")?.takeIf { id -> id.all(Char::isDigit) && id != "0" }
        )
    }

    companion object {
        const val MAX_AGE_MS = 24L * 60L * 60L * 1000L
        private val VIDEO_FILE = Regex("\\.(mp4|mkv|avi|mov|wmv|flv|webm|m4v)$")
        private val EPISODE = Regex("[Ss](\\d{1,2})\\s*[Ee](\\d{1,3})")

        fun entryKind(entry: PlaylistEntry): VodKind? {
            val path = entry.streamUrl.substringBefore('?').lowercase()
            return when {
                path.contains("/series/") -> VodKind.SERIES
                path.contains("/movie/") -> VodKind.MOVIES
                VIDEO_FILE.containsMatchIn(path) ->
                    if (EPISODE.containsMatchIn(entry.title)) VodKind.SERIES else VodKind.MOVIES
                else -> null
            }
        }

        fun seriesTitle(title: String): String =
            title.replace(Regex("\\s*[Ss]\\d{1,2}\\s*[Ee]\\d{1,3}.*$"), "").trim().ifBlank { title }

        fun episodeNumbers(title: String): Pair<Int, Int>? {
            val m = EPISODE.find(title) ?: return null
            return m.groupValues[1].toInt() to m.groupValues[2].toInt()
        }
    }
}
