package com.azeyn.player.data

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Extra programme guide from free XMLTV sources (epgshare01, rebuilt daily):
 * fills channels the provider sends no EPG for. The files are loaded at most
 * every 12 hours and kept on the device; only programmes of channels in the
 * playlists and of the next day and a half are kept in memory.
 */
object ExtraEpg {
    enum class Source(val label: String, val url: String) {
        DE("Deutschland", "https://epgshare01.online/epgshare01/epg_ripper_DE1.xml.gz"),
        TR("Türkei", "https://epgshare01.online/epgshare01/epg_ripper_TR1.xml.gz")
    }

    private const val PREFS = "azeyn_extra_epg"
    private const val MAX_AGE_MS = 12 * 60 * 60 * 1000L

    /** Bumped whenever new programme data is available, so the guide reloads. */
    var version by mutableIntStateOf(0)
        private set

    private val mutex = Mutex()
    /** XMLTV channel id -> programmes (sorted). */
    private val programmes = HashMap<String, List<EpgProgram>>()
    /** Our channel key -> XMLTV channel id. */
    private val matches = HashMap<String, String>()
    private val handledKeys = HashSet<String>()

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun enabled(context: Context, source: Source): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(source.name, true)

    fun setEnabled(context: Context, source: Source, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(source.name, on).apply()
        synchronized(programmes) { programmes.clear(); matches.clear(); handledKeys.clear() }
        version++
    }

    fun anyEnabled(context: Context) = Source.entries.any { enabled(context, it) }

    /** Number of channels that currently have extra programme data. */
    fun matchedCount(): Int = synchronized(programmes) { matches.size }

    /** Programme of [channel] from the extra guide, or null. */
    fun nowNext(channel: LiveChannel): NowNext? {
        val list = synchronized(programmes) { matches[channel.key]?.let { programmes[it] } } ?: return null
        val now = System.currentTimeMillis()
        val upcoming = list.filter { it.startMs > now }
        val result = NowNext(list.firstOrNull { it.startMs <= now && now < it.endMs }, upcoming.firstOrNull(), upcoming.drop(1).take(8))
        return if (result.now == null && result.next == null) null else result
    }

    /** Makes sure the guide covers [channels] (loads/parses the sources when needed). */
    suspend fun ensure(context: Context, channels: List<LiveChannel>, force: Boolean = false) = mutex.withLock {
        val app = context.applicationContext
        if (force) synchronized(programmes) { programmes.clear(); matches.clear(); handledKeys.clear() }
        val wanted = channels.filter { it.key !in handledKeys }
        if (wanted.isEmpty()) return@withLock
        // Channels named "TR: …" look in the Turkish guide first, all others in the German one.
        for (source in Source.entries.sortedBy { it != Source.TR }) {
            if (!enabled(app, source)) continue
            val open = wanted.filter { synchronized(programmes) { it.key !in matches } }
            if (open.isEmpty()) break
            val file = runCatching { download(app, source, force) }
                .onFailure { AppLog.w("ExtraEpg", "${source.label}: nicht ladbar", it) }.getOrNull() ?: continue
            runCatching { withContext(Dispatchers.IO) { parse(file, open) } }
                .onFailure { AppLog.w("ExtraEpg", "${source.label}: nicht lesbar", it) }
        }
        handledKeys += wanted.map { it.key }
        AppLog.i("ExtraEpg", "Zusatz-EPG für ${matchedCount()} Sender")
        version++
    }

    private suspend fun download(context: Context, source: Source, force: Boolean): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "epg").apply { mkdirs() }
        val file = File(dir, "extra_${source.name}.xml.gz")
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS) return@withContext file
        val tmp = File(dir, "extra_${source.name}.tmp")
        http.newCall(Request.Builder().url(source.url).get().build()).execute().use { response ->
            if (!response.isSuccessful) {
                if (file.exists()) return@withContext file
                throw IllegalStateException("HTTP ${response.code}")
            }
            tmp.outputStream().use { out -> response.body.byteStream().copyTo(out) }
        }
        tmp.renameTo(file)
        AppLog.i("ExtraEpg", "${source.label} geladen (${file.length() / 1024} KB)")
        file
    }

    /** Reads channels first, matches them to [open], then keeps only their programmes. */
    private fun parse(file: File, open: List<LiveChannel>) {
        val byId = HashMap<String, LiveChannel>()
        open.forEach { c -> c.epgId?.lowercase(Locale.ROOT)?.let { byId[it] = c } }
        val byName = HashMap<String, MutableList<LiveChannel>>()
        open.forEach { c -> keys(c.name).forEach { byName.getOrPut(it) { ArrayList() }.add(c) } }

        val now = System.currentTimeMillis()
        val from = now - 3 * 60 * 60 * 1000L
        val until = now + 36 * 60 * 60 * 1000L
        val wantedIds = HashMap<String, MutableList<LiveChannel>>()
        val found = HashMap<String, MutableList<EpgProgram>>()
        val format = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

        GZIPInputStream(file.inputStream().buffered()).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) when (parser.name) {
                    "channel" -> {
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        val names = ArrayList<String>()
                        val depth = parser.depth
                        var e = parser.next()
                        while (!(e == XmlPullParser.END_TAG && parser.depth == depth) && e != XmlPullParser.END_DOCUMENT) {
                            if (e == XmlPullParser.START_TAG && parser.name == "display-name") names += parser.nextText()
                            e = parser.next()
                        }
                        val hits = LinkedHashSet<LiveChannel>()
                        byId[id.lowercase(Locale.ROOT)]?.let(hits::add)
                        (names + id.substringBeforeLast('.')).flatMap(::keys).forEach { k -> byName[k]?.let(hits::addAll) }
                        if (hits.isNotEmpty()) wantedIds.getOrPut(id) { ArrayList() }.addAll(hits)
                    }
                    "programme" -> {
                        val channel = parser.getAttributeValue(null, "channel").orEmpty()
                        if (channel !in wantedIds) { skip(parser) } else {
                            val start = runCatching { format.parse(parser.getAttributeValue(null, "start").orEmpty())?.time }.getOrNull()
                            val stop = runCatching { format.parse(parser.getAttributeValue(null, "stop").orEmpty())?.time }.getOrNull()
                            var title = ""
                            var desc: String? = null
                            val depth = parser.depth
                            var e = parser.next()
                            while (!(e == XmlPullParser.END_TAG && parser.depth == depth) && e != XmlPullParser.END_DOCUMENT) {
                                if (e == XmlPullParser.START_TAG) when (parser.name) {
                                    "title" -> if (title.isEmpty()) title = parser.nextText().trim()
                                    "desc" -> if (desc == null) desc = parser.nextText().trim().take(400).ifBlank { null }
                                }
                                e = parser.next()
                            }
                            if (start != null && stop != null && stop > from && start < until && title.isNotEmpty()) {
                                found.getOrPut(channel) { ArrayList() }.add(EpgProgram(title, start, stop, desc))
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        synchronized(programmes) {
            found.forEach { (id, list) -> programmes[id] = list.sortedBy { it.startMs } }
            wantedIds.forEach { (id, chans) -> if (id in found) chans.forEach { c -> matches.putIfAbsent(c.key, id) } }
        }
    }

    private fun skip(parser: XmlPullParser) {
        val depth = parser.depth
        var e = parser.next()
        while (!(e == XmlPullParser.END_TAG && parser.depth == depth) && e != XmlPullParser.END_DOCUMENT) e = parser.next()
    }

    private val prefix = Regex("^\\s*(\\[[^]]*]|\\|[^|]*\\||[A-Za-z]{2,4}\\s*[:|]|[A-Za-z]{2,3}\\s+-)\\s*")
    private val noise = Regex("\\b(uhd|fhd|hd|sd|4k|8k|hevc|h265|h264|1080p|720p|50fps|60fps|raw|backup|vip|orig|ᴴᴰ)\\b")

    /** Comparable forms of a channel name (provider prefix, quality and accents removed). */
    internal fun keys(name: String): List<String> {
        var t = name.lowercase(Locale.ROOT)
        repeat(2) { t = prefix.replace(t, "") }
        t = t.replace("ı", "i").replace("ß", "ss")
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = noise.replace(t, " ")
        val base = t.replace(Regex("[^a-z0-9]+"), "")
        if (base.isEmpty()) return emptyList()
        val noTv = base.removeSuffix("tv").removePrefix("tv")
        return listOf(base, noTv).filter { it.length >= 2 }.distinct()
    }
}
