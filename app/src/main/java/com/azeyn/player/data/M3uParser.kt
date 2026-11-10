package com.azeyn.player.data

data class PlaylistEntry(
    val title:String,
    val streamUrl:String,
    val logoUrl:String?=null,
    val group:String?=null,
    val tvgId:String?=null
)

object M3uParser {
    private val attributePattern=Regex("""([\w-]+)="([^"]*)"""")

    fun parse(content:String):List<PlaylistEntry> {
        val result=mutableListOf<PlaylistEntry>()
        var attrs:Map<String,String> = emptyMap()
        var title=""
        content.lineSequence().map(String::trim).forEach { line ->
            when {
                line.startsWith("#EXTINF",true) -> {
                    attrs=attributePattern.findAll(line).associate { it.groupValues[1] to it.groupValues[2] }
                    title=line.substringAfterLast(',').trim().ifBlank { attrs["tvg-name"].orEmpty() }
                }
                line.startsWith("http://",true)||line.startsWith("https://",true) -> {
                    result+=PlaylistEntry(title.ifBlank { line.substringAfterLast('/').substringBefore('?') },line,
                        attrs["tvg-logo"],attrs["group-title"],attrs["tvg-id"])
                    attrs=emptyMap()
                    title=""
                }
                line.isNotBlank() && !line.startsWith("#") -> {
                    attrs=emptyMap()
                    title=""
                }
            }
        }
        return result
    }
}
