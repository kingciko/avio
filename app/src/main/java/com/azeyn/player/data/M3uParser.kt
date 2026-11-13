package com.azeyn.player.data

data class PlaylistEntry(
    val title: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val group: String? = null,
    val tvgId: String? = null
)

object M3uParser {
    // Matches quoted EXTINF attributes such as tvg-id="channel.one".
        private val attributePattern = Regex("""([\w-]+)="([^"]*)""")

    private fun String.indexOfFirstUnquotedComma(): Int {
        var quoted = false
        for (index in indices) {
            when (this[index]) {
                '"' -> quoted = !quoted
                ',' -> if (!quoted) return index
            }
        }
        return -1
    }

    fun parse(content: String): List<PlaylistEntry> {
        val result = mutableListOf<PlaylistEntry>()
        var attrs: Map<String, String> = emptyMap()
        var title = ""

        content.lineSequence().map(String::trim).forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    attrs = attributePattern.findAll(line)
                        .associate { it.groupValues[1] to it.groupValues[2] }
                    val titleStart = line.indexOfFirstUnquotedComma()
                    title = if (titleStart >= 0) line.substring(titleStart + 1).trim()
                        else ""
                    title = title.ifBlank { attrs["tvg-name"].orEmpty() }
                }
                line.startsWith("http://", ignoreCase = true) ||
                    line.startsWith("https://", ignoreCase = true) -> {
                    result += PlaylistEntry(
                        title = title.ifBlank { line.substringAfterLast('/').substringBefore('?') },
                        streamUrl = line,
                        logoUrl = attrs["tvg-logo"],
                        group = attrs["group-title"],
                        tvgId = attrs["tvg-id"]
                    )
                    attrs = emptyMap()
                    title = ""
                }
                line.isNotBlank() && !line.startsWith("#") -> {
                    attrs = emptyMap()
                    title = ""
                }
            }
        }
        return result
    }
}
