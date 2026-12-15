package com.avio.player.data

/**
 * Clean channel logos with a transparent background from the free collection
 * github.com/tv-logo/tv-logos (DE, AT, CH, TR, IT, UK, ES). The app ships an
 * index (country, name key, path); the images load from GitHub when shown.
 */
object TvLogos {
    private const val BASE = "https://raw.githubusercontent.com/tv-logo/tv-logos/main/countries/"
    private val ORDER = listOf("DE", "AT", "CH", "TR", "IT", "UK", "ES")
    /** Common short names → the names the collection uses. */
    private val ALIASES = listOf(
        "pro7" to "prosieben", "kabel1" to "kabeleins", "rtl2" to "rtlzwei", "rtlii" to "rtlzwei",
        "sat1" to "sat1", "daserste" to "daserste", "ardonline" to "ard", "n24" to "welt"
    )

    @Volatile private var index: Map<String, Map<String, String>>? = null

    private fun index(): Map<String, Map<String, String>> {
        index?.let { return it }
        val map = HashMap<String, HashMap<String, String>>()
        runCatching {
            TvLogos::class.java.classLoader?.getResourceAsStream("avio/tv_logos.tsv")?.bufferedReader()?.useLines { lines ->
                lines.forEach { line ->
                    if (line.startsWith("#")) return@forEach
                    val c = line.split('\t')
                    if (c.size >= 3) map.getOrPut(c[0]) { HashMap() }[c[1]] = c[2]
                }
            }
        }
        return map.also { index = it }
    }

    private fun keys(key: String): List<String> {
        val out = linkedSetOf(key)
        ALIASES.forEach { (from, to) -> if (key.startsWith(from)) out += to + key.removePrefix(from) }
        // "Sky Sport Bundesliga 1" may only exist without the number, and the other way round.
        out.toList().forEach { k -> k.trimEnd { it.isDigit() }.takeIf { it.length >= 3 && it != k }?.let { out += it } }
        return out.toList()
    }

    /** Logo URL for a channel, or null when the collection has none. */
    fun find(name: String, groupName: String?): String? {
        val idx = index()
        if (idx.isEmpty()) return null
        val country = SmartGroups.country(name, groupName)
        if (country == "XX") return null
        val key = SmartGroups.normalize(name)
        if (key.length < 2) return null
        val countries = if (country != null && country in idx) listOf(country) else ORDER
        for (c in countries) {
            val byKey = idx[c] ?: continue
            for (k in keys(key)) byKey[k]?.let { return BASE + it }
        }
        return null
    }
}
