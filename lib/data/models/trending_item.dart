/// A trending title from TMDB (movie or tv). Metadata only — not a stream.
class TrendingItem {
  final int id;
  final String title;
  final String mediaType; // 'movie' | 'tv'
  final String? posterUrl;
  final String? backdropUrl;
  final String? overview;
  final double? rating;
  final String? year;
  const TrendingItem({
    required this.id,
    required this.title,
    required this.mediaType,
    this.posterUrl,
    this.backdropUrl,
    this.overview,
    this.rating,
    this.year,
  });
}
