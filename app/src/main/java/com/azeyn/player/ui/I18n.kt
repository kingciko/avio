package com.azeyn.player.ui

import java.util.Locale

/**
 * App texts are written in German; [tr] returns the text in the app language
 * (Settings → Darstellung → Sprache, else the system language). Languages
 * without a translation fall back to English, unknown texts stay as they are.
 */
fun tr(german: String): String {
    val lang = Locale.getDefault().language
    if (lang == "de" || german.isEmpty()) return german
    val index = I18n.languages.indexOf(lang).let { if (it < 0) 0 else it }
    return I18n.table[german]?.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: german
}

object I18n {
    /** Column order of [table]. */
    val languages = listOf("en", "it", "es", "tr", "ar", "fr")

    val table: Map<String, Array<String>> by lazy { I18nTable.entries }
}
