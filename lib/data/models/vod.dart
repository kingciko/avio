/// A video-on-demand movie entry from an Xtream panel.
class VodItem {
  final String id;          // vod/stream id
  final String name;
  final String? posterUrl;  // stream_icon / cover
  final String ext;         // container_extension (mp4/mkv/...)
  final String? categoryId;
  final String? rating;

  /// Unix time the panel added this movie (0 = unknown).
  final int added;
  const VodItem({
    required this.id,
    required this.name,
    required this.ext,
    this.posterUrl,
    this.categoryId,
    this.rating,
    this.added = 0,
  });
}

/// A series listing entry (no episodes yet — those come from seriesInfo).
class Series {
  final String id;          // series_id
  final String name;
  final String? posterUrl;  // cover
  final String? categoryId;
  final String? plot;

  /// Unix time the panel last changed this series (0 = unknown).
  final int added;
  const Series({
    required this.id,
    required this.name,
    this.posterUrl,
    this.categoryId,
    this.plot,
    this.added = 0,
  });
}

/// A single playable episode within a series.
class Episode {
  final String id;          // episode id (used in the /series/ stream url)
  final String title;
  final int season;
  final int episode;
  final String ext;         // container_extension
  const Episode({
    required this.id,
    required this.title,
    required this.season,
    required this.episode,
    required this.ext,
  });
}

/// Series detail: seasons mapped to their episodes, ready for a season picker.
class SeriesDetail {
  final Series series;
  final Map<int, List<Episode>> seasons; // season number -> episodes
  final MediaMeta meta;
  const SeriesDetail({required this.series, required this.seasons, this.meta = const MediaMeta()});
  List<int> get seasonNumbers => seasons.keys.toList()..sort();
}

/// Shared descriptive metadata for a movie or series detail page.
class MediaMeta {
  final String? plot;
  final String? genre;
  final String? cast;
  final String? director;
  final String? releaseDate;
  final String? duration;
  final String? rating;
  final String? backdropUrl;
  final String? trailerId; // YouTube video id, if any
  const MediaMeta({
    this.plot,
    this.genre,
    this.cast,
    this.director,
    this.releaseDate,
    this.duration,
    this.rating,
    this.backdropUrl,
    this.trailerId,
  });
}

/// A movie with full detail (from get_vod_info) plus the resolved stream url.
class VodDetail {
  final VodItem item;
  final String streamUrl;
  final MediaMeta meta;
  const VodDetail({required this.item, required this.streamUrl, required this.meta});
}
