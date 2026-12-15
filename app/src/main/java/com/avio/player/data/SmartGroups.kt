package com.avio.player.data

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * Smart groups: recognises well-known German, Austrian, Swiss, Turkish,
 * Italian, British and Spanish channels by
 * name (ARD, ZDF, Sat.1, Sky Sport Bundesliga …) and offers them as extra
 * groups such as "Deutschland › Privat". The rules are a small table that ships
 * with the app and is refreshed from the rlim server once a day.
 * Also removes country tags like "DE:" or "|DE|" from channel names.
 */
object SmartGroups {
    private const val RULES_URL = "https://avio.cko.pp.ua/assets/smart-groups.tsv"
    private const val FILE = "smart-groups.tsv"
    private const val DAY = 24 * 60 * 60 * 1000L

    class Rule(val country: String, val category: String, val strict: Boolean, val regex: Regex)

    @Volatile private var rules: List<Rule>? = null

    private val COUNTRY_NAMES = mapOf(
        "DE" to "Deutschland", "AT" to "Österreich", "CH" to "Schweiz",
        "TR" to "Türkei", "IT" to "Italien", "UK" to "UK", "ES" to "Spanien"
    )
    private val CODES = mapOf(
        "DE" to "DE", "GER" to "DE", "DEU" to "DE", "GERMANY" to "DE", "GERMAN" to "DE", "DEUTSCHLAND" to "DE", "DEUTSCH" to "DE",
        "AT" to "AT", "AUT" to "AT", "AUSTRIA" to "AT", "OESTERREICH" to "AT", "ÖSTERREICH" to "AT",
        "CH" to "CH", "SUI" to "CH", "SWISS" to "CH", "SCHWEIZ" to "CH", "SWITZERLAND" to "CH",
        "TR" to "TR", "TUR" to "TR", "TURK" to "TR", "TÜRK" to "TR", "TURKEY" to "TR", "TURKIYE" to "TR", "TÜRKIYE" to "TR", "TURKISH" to "TR", "TÜRKEI" to "TR",
        "IT" to "IT", "ITA" to "IT", "ITALY" to "IT", "ITALIA" to "IT", "ITALIAN" to "IT", "ITALIEN" to "IT",
        "UK" to "UK", "GB" to "UK", "EN" to "UK", "ENG" to "UK", "ENGLAND" to "UK", "BRITISH" to "UK", "BRITAIN" to "UK",
        "ES" to "ES", "ESP" to "ES", "SPAIN" to "ES", "ESPANA" to "ES", "ESPAÑA" to "ES", "SPANISH" to "ES", "SPANIEN" to "ES"
    )
    /** Codes that mark a channel as foreign (no German rules for it). */
    private val FOREIGN = setOf(
        "US", "USA", "CA", "FR", "PT", "NL", "BE", "PL", "TR", "AR", "ARAB", "RU", "RO", "BG", "GR",
        "AL", "RS", "HR", "BA", "MK", "SI", "HU", "CZ", "SK", "DK", "SE", "NO", "FI", "IN", "PK", "BR", "MX", "LAT", "LATINO",
        "EX-YU", "EXYU", "KU", "KURD", "IR", "AF", "IL", "UA", "LT", "LV", "EE", "AU", "NZ", "ZA", "NG", "PH", "VN", "TH", "CN", "JP", "KR"
    )
    private val ALL_CODES = (CODES.keys + FOREIGN).sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    /** "DE: Sat.1", "|DE| Sat.1", "[DE] Sat.1", "DE - Sat.1", "DE ▎ Sat.1" → "Sat.1". */
    private val PREFIX = Regex("""^\s*[\[(|┃▎•*#]?\s*($ALL_CODES)\s*[\])|┃▎•:»\-–]+\s*""", RegexOption.IGNORE_CASE)
    private val QUALITY = Regex("""(?i)(?<![a-z0-9])(uhd|fhd|hd|sd|4k|8k|hevc|h\.?265|raw|backup|bkp|1080[pi]?|720p|2160p|50fps|60fps|vip|multi|ᴴᴰ|ʰᵈ|ᵁᴴᴰ|ᶠᴴᴰ)(?![a-z0-9])""")

    fun cleanName(name: String): String {
        var n = name
        repeat(2) { n = PREFIX.replace(n, "") }
        return n.trim().ifEmpty { name }
    }

    /** Country code in the channel name, else in its group name; "XX" = foreign; null = unknown. */
    fun country(name: String, groupName: String?): String? {
        PREFIX.find(name)?.let { m -> return code(m.groupValues[1]) }
        if (groupName != null) {
            val tokens = groupName.uppercase().split(Regex("[^A-ZÄÖÜÇŞİĞÑ0-9-]+")).filter { it.isNotEmpty() }
            tokens.firstNotNullOfOrNull { CODES[it] }?.let { return it }
            if (tokens.any { it in FOREIGN }) return "XX"
        }
        return null
    }

    private fun code(token: String): String = CODES[token.uppercase()] ?: "XX"

    /** "DE: Sat.1 HD" → "sat1". */
    fun normalize(name: String): String {
        var n = cleanName(name)
        n = QUALITY.replace(n, " ")
        n = n.lowercase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
        n = Normalizer.normalize(n, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return n.replace(Regex("[^a-z0-9]"), "")
    }

    fun parse(text: String): List<Rule> = text.lineSequence().mapNotNull { line ->
        if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
        val c = line.split('\t')
        if (c.size < 4) return@mapNotNull null
        val regex = runCatching { Regex(c[3].trim()) }.getOrNull() ?: return@mapNotNull null
        Rule(c[0].trim().uppercase(), c[1].trim(), 's' in c[2], regex)
    }.toList()

    fun rules(context: Context): List<Rule> {
        rules?.let { return it }
        val file = File(context.applicationContext.filesDir, FILE)
        val loaded = runCatching { file.takeIf { it.exists() }?.readText()?.let(::parse)?.takeIf { it.isNotEmpty() } }.getOrNull()
            ?: runCatching {
                SmartGroups::class.java.classLoader?.getResourceAsStream("avio/smart_groups.tsv")?.use { parse(it.reader().readText()) }
            }.getOrNull() ?: emptyList()
        rules = loaded
        return loaded
    }

    /** Fetches newer rules from the rlim server, at most once a day. Call off the main thread. */
    fun refresh(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE)
        if (file.exists() && System.currentTimeMillis() - file.lastModified() < DAY) return
        runCatching {
            val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
            http.newCall(Request.Builder().url(RULES_URL).build()).execute().use { r ->
                if (!r.isSuccessful) return
                val text = r.body.string()
                val parsed = parse(text)
                if (parsed.size < 5) return
                file.writeText(text)
                if (parsed.size != rules?.size || rules == null) ContentFilter.touch()
                rules = parsed
            }
        }.onFailure { AppLog.w("SmartGroups", "Regeln nicht ladbar", it) }
    }

    /** Category of one channel, e.g. ("DE", "Privat"); null when not recognised. */
    fun classify(rules: List<Rule>, name: String, groupName: String?): Pair<String, String>? {
        val country = country(name, groupName)
        if (country == "XX") return null
        val key = normalize(name)
        if (key.isEmpty()) return null
        for (r in rules) {
            if (country != null && country != r.country) continue
            if (country == null && r.strict) continue
            if (r.regex.containsMatchIn(key)) return r.country to r.category
        }
        return if (country != null && country in COUNTRY_NAMES) country to "Weitere" else null
    }

    const val PREFIX_ID = "smart:"

    /** Smart groups with their channels, in rule order ("Weitere" last). */
    fun build(context: Context, channels: List<LiveChannel>, groupNames: Map<String, String>): List<Pair<LiveGroup, List<LiveChannel>>> {
        val rules = rules(context)
        if (rules.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<Pair<String, String>, MutableList<LiveChannel>>()
        // Per country: its categories in rule order, then "Weitere".
        val countries = rules.map { it.country }.distinct()
        countries.forEach { c ->
            rules.filter { it.country == c }.map { it.category }.distinct().forEach { buckets[c to it] = ArrayList() }
            buckets[c to "Weitere"] = ArrayList()
        }
        channels.forEach { c ->
            val cat = classify(rules, c.name, c.groupId?.let { groupNames[it] }) ?: return@forEach
            buckets.getOrPut(cat) { ArrayList() }.add(c)
        }
        // "Weitere" of a country only makes sense next to recognised channels of it.
        val withHits = buckets.filter { it.key.second != "Weitere" && it.value.isNotEmpty() }.keys.map { it.first }.toSet()
        return buckets.filter { it.value.isNotEmpty() && (it.key.second != "Weitere" || it.key.first in withHits) }.map { (cat, list) ->
            val (country, category) = cat
            val countryName = COUNTRY_NAMES[country] ?: country
            val title = if (category == countryName) category else "$countryName › $category"
            LiveGroup(PREFIX_ID + country + "|" + category, title) to list
        }
    }
}
