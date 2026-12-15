package com.avio.player.data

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
    /** Countries epgshare01 publishes a guide for (code used in its file names). */
    private val countries = mapOf(
        "DE" to "Deutschland", "AT" to "Österreich", "CH" to "Schweiz", "TR" to "Türkei", "UK" to "Großbritannien",
        "US" to "USA", "CA" to "Kanada", "IE" to "Irland", "AU" to "Australien", "FR" to "Frankreich", "BE" to "Belgien",
        "NL" to "Niederlande", "ES" to "Spanien", "PT" to "Portugal", "IT" to "Italien", "PL" to "Polen", "GR" to "Griechenland",
        "SE" to "Schweden", "NO" to "Norwegen", "DK" to "Dänemark", "FI" to "Finnland", "RO" to "Rumänien", "HU" to "Ungarn",
        "CZ" to "Tschechien", "SK" to "Slowakei", "HR" to "Kroatien", "RS" to "Serbien", "BG" to "Bulgarien", "AL" to "Albanien",
        "BA" to "Bosnien", "MK" to "Nordmazedonien", "SI" to "Slowenien"
    )
    /** Other spellings providers use for those countries. */
    private val aliases = mapOf("GB" to "UK", "EN" to "UK", "ENG" to "UK", "USA" to "US", "GER" to "DE", "TUR" to "TR",
        "FRA" to "FR", "ESP" to "ES", "ITA" to "IT", "NED" to "NL", "POL" to "PL", "POR" to "PT", "ALB" to "AL", "SWE" to "SE")

    private fun url(code: String) = "https://epgshare01.online/epgshare01/epg_ripper_${code}1.xml.gz"

    fun countryName(code: String) = countries[code] ?: code

    private val countryPrefix = Regex("^\\s*[\\[|(]?\\s*([A-Za-z]{2,3})\\s*[\\]|):-]")

    /** Country of a channel from its own name ("TR: ATV") or its group ("DE | Sport"). */
    fun countryOf(vararg texts: String?): String? {
        for (t in texts) {
            val code = countryPrefix.find(t ?: continue)?.groupValues?.get(1)?.uppercase(Locale.ROOT) ?: continue
            val c = aliases[code] ?: code
            if (c in countries) return c
        }
        return null
    }

    /** Countries found in the last playlists (shown in the settings). */
    var detected by androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())
        private set

    private const val PREFS = "azeyn_extra_epg"
    private const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
    private const val MISSING_MS = 24 * 60 * 60 * 1000L

    private fun missingUntil(context: Context, code: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("missing_$code", 0L)

    /** epgshare01 / the AVIO server has no file for this country. Don't ask again today. */
    private fun rememberMissing(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("missing_$code", System.currentTimeMillis() + MISSING_MS).apply()
    }

    /** Bumped whenever new programme data is available, so the guide reloads. */
    var version by mutableIntStateOf(0)
        private set

    private val mutex = Mutex()
    /** XMLTV channel id -> programmes (sorted). */
    private val programmes = HashMap<String, List<EpgProgram>>()
    /** Our channel key -> XMLTV channel id. */
    private val matches = HashMap<String, String>()
    /** XMLTV channel id -> logo address from the guide. */
    private val logos = HashMap<String, String>()

    /** Logo from the extra guide for [channel], or null. */
    fun logo(channel: LiveChannel): String? = synchronized(programmes) { matches[channel.key]?.let { logos[it] } }
    private val handledKeys = HashSet<String>()
    /** After this time the kept programmes run out; see [stale]. */
    @Volatile
    private var staleAt = Long.MAX_VALUE

    /** The guide in memory ends in under two hours: call [ensure] again. */
    fun stale(): Boolean = System.currentTimeMillis() > staleAt && !mutex.isLocked

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    /** Always on: fills only channels without programme data from the provider. */
    @Suppress("UNUSED_PARAMETER")
    fun enabled(context: Context): Boolean = true

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        synchronized(programmes) { programmes.clear(); matches.clear(); handledKeys.clear() }
        version++
    }

    fun anyEnabled(context: Context) = enabled(context)

    /** Number of channels that currently have extra programme data. */
    fun matchedCount(): Int = synchronized(programmes) { matches.size }

    /** Programme of [channel] from the extra guide, or null. */
    fun nowNext(channel: LiveChannel): NowNext? {
        val list = synchronized(programmes) { matches[channel.key]?.let { programmes[it] } } ?: return null
        val now = System.currentTimeMillis()
        val upcoming = list.filter { it.startMs > now }
        val result = NowNext(list.firstOrNull { it.startMs <= now && now < it.endMs }, upcoming.firstOrNull(), upcoming.drop(1).take(12))
        return if (result.now == null && result.next == null) null else result
    }

    /** Makes sure the guide covers [channels] (loads/parses the sources when needed). */
    /**
     * Makes sure the guide covers [channels]: finds out which countries the
     * playlist has (from channel and group names), loads only those guides and
     * matches each channel in the guide of its own country first.
     * [groupNames] maps group id to group name.
     */
    suspend fun ensure(context: Context, channels: List<LiveChannel>, groupNames: Map<String, String> = emptyMap(), force: Boolean = false) = mutex.withLock {
        val app = context.applicationContext
        if (!enabled(app)) return@withLock
        // Force, or the kept time window runs out soon: read the guides again
        // (the files on the device are reused while they are fresh).
        if (force || System.currentTimeMillis() > staleAt) synchronized(programmes) { programmes.clear(); matches.clear(); logos.clear(); handledKeys.clear() }
        trim()
        val wanted = channels.filter { it.key !in handledKeys }
        if (wanted.isEmpty()) return@withLock
        val window = Window.of(com.avio.player.ui.DevicePerf.constrained(app))
        staleAt = window.until - 2 * 60 * 60 * 1000L
        val countryOf = wanted.associate { it.key to countryOf(it.name, groupNames[it.groupId]) }
        // Countries with at least a few channels, most channels first.
        val codes = countryOf.values.filterNotNull().groupingBy { it }.eachCount()
            .filter { it.value >= 3 }.entries.sortedByDescending { it.value }.map { it.key }
        detected = (detected + codes).distinct()
        AppLog.i("ExtraEpg", "Länder in der Playlist: ${codes.joinToString()}")
        for (code in codes) {
            if (missingUntil(app, code) > System.currentTimeMillis()) continue
            // Channels of this country, plus those without a recognisable country.
            val open = wanted.filter { c ->
                synchronized(programmes) { c.key !in matches } && (countryOf[c.key] == code || countryOf[c.key] == null)
            }
            if (open.isEmpty()) continue
            // Prepared by the AVIO server (small JSON), else the full XMLTV file directly.
            val cloud = fromServer(app, code, force)
            if (cloud != null && runCatching { withContext(Dispatchers.IO) { parseCompact(cloud, open, window) } }.isSuccess) continue
            val file = download(app, code, force) ?: continue
            runCatching { withContext(Dispatchers.IO) { parse(file, open, window) } }
                .onFailure { AppLog.w("ExtraEpg", "${countryName(code)}: nicht lesbar", it) }
        }
        handledKeys += wanted.map { it.key }
        AppLog.i("ExtraEpg", "Zusatz-EPG für ${matchedCount()} Sender")
        version++
    }

    private suspend fun download(context: Context, code: String, force: Boolean): File? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "epg").apply { mkdirs() }
        val file = File(dir, "extra_${code}.xml.gz")
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS) return@withContext file
        val tmp = File(dir, "extra_${code}.tmp")
        http.newCall(Request.Builder().url(url(code)).get().build()).execute().use { response ->
            if (!response.isSuccessful) {
                if (file.exists()) return@withContext file
                if (response.code == 404) {
                    rememberMissing(context, code)
                    AppLog.w("ExtraEpg", "${countryName(code)}: kein Guide (HTTP 404)")
                    return@withContext null
                }
                AppLog.w("ExtraEpg", "${countryName(code)}: HTTP ${response.code}")
                return@withContext null
            }
            tmp.outputStream().use { out -> response.body.byteStream().copyTo(out) }
        }
        tmp.renameTo(file)
        AppLog.i("ExtraEpg", "${countryName(code)} geladen (${file.length() / 1024} KB)")
        file
    }

    /** Compact guide from the AVIO server, kept 6 hours on the device. */
    private suspend fun fromServer(context: Context, code: String, force: Boolean): File? {
        val dir = File(context.filesDir, "epg").apply { mkdirs() }
        val file = File(dir, "cloud_${code}.json")
        if (!force && file.exists() && System.currentTimeMillis() - file.lastModified() < 6 * 60 * 60 * 1000L) return file
        if (missingUntil(context, code) > System.currentTimeMillis()) return null
        val text = AvioCloud.call("epg", org.json.JSONObject().put("country", code), source = "epg-$code")
        if (text == null) return file.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() < MAX_AGE_MS * 2 }
        withContext(Dispatchers.IO) {
            val tmp = File(dir, "cloud_${code}.tmp")
            tmp.writeText(text)
            tmp.renameTo(file)
        }
        AppLog.i("ExtraEpg", "${countryName(code)} vom rlim-Server (${file.length() / 1024} KB)")
        return file
    }

    /**
     * Which programmes are kept in memory: from 3 hours ago to a day and a half
     * ahead (12 hours on weak devices), descriptions shortened, repeated titles
     * shared. Keeps the guide small with big playlists on 1 GB boxes.
     */
    private class Window(val from: Long, val until: Long, val descMax: Int) {
        private val texts = HashMap<String, String>()
        fun keep(start: Long, stop: Long) = stop > from && start < until
        fun text(value: String): String = texts.getOrPut(value) { value }
        fun desc(value: String?): String? = value?.trim()?.take(descMax)?.ifBlank { null }
        companion object {
            fun of(low: Boolean): Window {
                val now = System.currentTimeMillis()
                return Window(now - 3 * 60 * 60 * 1000L, now + (if (low) 12 else 36) * 60 * 60 * 1000L, if (low) 200 else 400)
            }
        }
    }

    /** Drops programmes that ended more than an hour ago (also on low memory). */
    fun trim() {
        val limit = System.currentTimeMillis() - 60 * 60 * 1000L
        synchronized(programmes) {
            val it = programmes.entries.iterator()
            while (it.hasNext()) {
                val e = it.next()
                if (e.value.firstOrNull()?.let { p -> p.endMs < limit } == true) {
                    val rest = e.value.filter { p -> p.endMs >= limit }
                    if (rest.isEmpty()) it.remove() else e.setValue(rest)
                }
            }
        }
    }

    /** {channels: [{id, names, icon}], programmes: {id: [[startSec, stopSec, title, desc]]}} */
    private fun parseCompact(file: File, open: List<LiveChannel>, window: Window) {
        val byId = HashMap<String, LiveChannel>()
        open.forEach { c -> c.epgId?.lowercase(Locale.ROOT)?.let { byId[it] = c } }
        val byName = HashMap<String, MutableList<LiveChannel>>()
        open.forEach { c -> keys(c.name).forEach { byName.getOrPut(it) { ArrayList() }.add(c) } }
        val wantedIds = HashMap<String, MutableList<LiveChannel>>()
        val channelIcons = HashMap<String, String>()
        val found = HashMap<String, MutableList<EpgProgram>>()
        android.util.JsonReader(file.bufferedReader()).use { r ->
            r.beginObject()
            while (r.hasNext()) when (r.nextName()) {
                "channels" -> {
                    r.beginArray()
                    while (r.hasNext()) {
                        var id = ""
                        val names = ArrayList<String>()
                        var icon: String? = null
                        r.beginObject()
                        while (r.hasNext()) when (r.nextName()) {
                            "id" -> id = r.nextString()
                            "names" -> { r.beginArray(); while (r.hasNext()) names += r.nextString(); r.endArray() }
                            "icon" -> icon = if (r.peek() == android.util.JsonToken.NULL) { r.nextNull(); null } else r.nextString()
                            else -> r.skipValue()
                        }
                        r.endObject()
                        icon?.takeIf { it.startsWith("http") }?.let { channelIcons[id] = it }
                        val hits = LinkedHashSet<LiveChannel>()
                        byId[id.lowercase(Locale.ROOT)]?.let(hits::add)
                        (names + id.substringBeforeLast('.')).flatMap(::keys).forEach { k -> byName[k]?.let(hits::addAll) }
                        if (hits.isNotEmpty()) wantedIds.getOrPut(id) { ArrayList() }.addAll(hits)
                    }
                    r.endArray()
                }
                "programmes" -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        val id = r.nextName()
                        if (id !in wantedIds) { r.skipValue(); continue }
                        val list = found.getOrPut(id) { ArrayList() }
                        r.beginArray()
                        while (r.hasNext()) {
                            r.beginArray()
                            val start = r.nextLong() * 1000
                            val stop = r.nextLong() * 1000
                            val title = r.nextString()
                            val desc = if (r.peek() == android.util.JsonToken.NULL) { r.nextNull(); null } else r.nextString()
                            while (r.hasNext()) r.skipValue()
                            r.endArray()
                            if (window.keep(start, stop)) list += EpgProgram(window.text(title), start, stop, window.desc(desc))
                        }
                        r.endArray()
                    }
                    r.endObject()
                }
                else -> r.skipValue()
            }
            r.endObject()
        }
        synchronized(programmes) {
            found.forEach { (id, list) -> programmes[id] = list.sortedBy { it.startMs } }
            wantedIds.forEach { (id, chans) ->
                if (id in found || id in channelIcons) chans.forEach { c -> matches.putIfAbsent(c.key, id) }
                channelIcons[id]?.let { logos[id] = it }
            }
        }
    }

    /** Reads channels first, matches them to [open], then keeps only their programmes. */
    private fun parse(file: File, open: List<LiveChannel>, window: Window) {
        val byId = HashMap<String, LiveChannel>()
        open.forEach { c -> c.epgId?.lowercase(Locale.ROOT)?.let { byId[it] = c } }
        val byName = HashMap<String, MutableList<LiveChannel>>()
        open.forEach { c -> keys(c.name).forEach { byName.getOrPut(it) { ArrayList() }.add(c) } }

        val wantedIds = HashMap<String, MutableList<LiveChannel>>()
        val channelIcons = HashMap<String, String>()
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
                        var icon: String? = null
                        val depth = parser.depth
                        var e = parser.next()
                        while (!(e == XmlPullParser.END_TAG && parser.depth == depth) && e != XmlPullParser.END_DOCUMENT) {
                            if (e == XmlPullParser.START_TAG && parser.name == "display-name") names += parser.nextText()
                            else if (e == XmlPullParser.START_TAG && parser.name == "icon") {
                                icon = parser.getAttributeValue(null, "src")?.takeIf { it.startsWith("http") }
                            }
                            e = parser.next()
                        }
                        if (icon != null) channelIcons[id] = icon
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
                                    "desc" -> if (desc == null) desc = window.desc(parser.nextText())
                                }
                                e = parser.next()
                            }
                            if (start != null && stop != null && window.keep(start, stop) && title.isNotEmpty()) {
                                found.getOrPut(channel) { ArrayList() }.add(EpgProgram(window.text(title), start, stop, desc))
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        synchronized(programmes) {
            found.forEach { (id, list) -> programmes[id] = list.sortedBy { it.startMs } }
            wantedIds.forEach { (id, chans) ->
                // Matched by programme, or at least by logo.
                if (id in found || id in channelIcons) chans.forEach { c -> matches.putIfAbsent(c.key, id) }
                channelIcons[id]?.let { logos[id] = it }
            }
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
