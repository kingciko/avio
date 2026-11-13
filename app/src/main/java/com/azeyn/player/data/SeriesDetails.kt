package com.azeyn.player.data

data class XtreamEpisode(
    val id: Long,
    val title: String,
    val containerExtension: String?,
    val season: Int?,
    val episodeNumber: Int?
)

data class XtreamSeason(
    val seasonNumber: Int,
    val name: String,
    val episodes: List<XtreamEpisode>
)
