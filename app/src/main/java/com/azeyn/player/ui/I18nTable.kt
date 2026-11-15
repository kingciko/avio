package com.azeyn.player.ui

/**
 * Translations from the bundled table `avio/i18n.tsv` (one line per text:
 * German, English, Italian, Spanish, Turkish, Arabic, French; tab-separated).
 */
internal object I18nTable {
    val entries: Map<String, Array<String>> by lazy {
        val stream = I18nTable::class.java.classLoader?.getResourceAsStream("avio/i18n.tsv")
            ?: return@lazy emptyMap()
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { line ->
                val cols = line.split('\t').map { it.replace("\\n", "\n") }
                if (cols.size < 7 || cols[0].isEmpty()) null
                else cols[0] to cols.subList(1, 7).toTypedArray()
            }.toMap()
        }
    }
}
