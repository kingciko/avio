import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/trending_item.dart';

/// Fetches "trending" titles from TMDB. Requires a caller-supplied API key.
/// Images come from the TMDB image CDN. The app must be allowed to reach
/// api.themoviedb.org and image.tmdb.org.
class TmdbService {
  final String apiKey;
  final http.Client _client;
  final String language;
  TmdbService({required this.apiKey, this.language = 'de-DE', http.Client? client})
      : _client = client ?? http.Client();

  static const _imgBase = 'https://image.tmdb.org/t/p/w342';
  static const _backdropBase = 'https://image.tmdb.org/t/p/w780';

  bool get enabled => apiKey.isNotEmpty;

  /// Trending movies + tv for the given window ('day' or 'week').
  Future<List<TrendingItem>> trending({String window = 'week'}) async {
    if (!enabled) return const [];
    final uri = Uri.https('api.themoviedb.org', '/3/trending/all/$window', {
      'api_key': apiKey,
      'language': language,
    });
    final res = await _client.get(uri);
    if (res.statusCode != 200) {
      throw Exception('TMDB HTTP ${res.statusCode}');
    }
    final results = (jsonDecode(res.body)['results'] as List?) ?? const [];
    return results.map(_fromJson).whereType<TrendingItem>().toList();
  }

  /// Finds an embeddable official YouTube trailer key for a title via TMDB.
  /// Searches movie/tv by title (+year), then reads its videos. Prefers an
  /// official "Trailer"; returns null if none found. TMDB only references
  /// YouTube videos — it does not host them.
  Future<String?> findTrailerKey({
    required String title,
    String? year,
    required bool isTv,
  }) async {
    if (!enabled) return null;
    try {
      final kind = isTv ? 'tv' : 'movie';
      final search = Uri.https('api.themoviedb.org', '/3/search/$kind', {
        'api_key': apiKey,
        'query': title,
        if (year != null && year.isNotEmpty)
          (isTv ? 'first_air_date_year' : 'year'): year,
      });
      final sres = await _client.get(search);
      if (sres.statusCode != 200) return null;
      final results = (jsonDecode(sres.body)['results'] as List?) ?? const [];
      if (results.isEmpty) return null;
      final id = (results.first['id'] as num?)?.toInt();
      if (id == null) return null;

      final vids = Uri.https('api.themoviedb.org', '/3/$kind/$id/videos', {
        'api_key': apiKey,
        'include_video_language': 'de,en,null',
      });
      final vres = await _client.get(vids);
      if (vres.statusCode != 200) return null;
      final list = (jsonDecode(vres.body)['results'] as List?) ?? const [];
      final youtube = list.where((v) => '${v['site']}' == 'YouTube').toList();
      if (youtube.isEmpty) return null;
      // Prefer an official Trailer, else any Trailer, else any YouTube video.
      Map? pick;
      for (final v in youtube) {
        if ('${v['type']}' == 'Trailer' && v['official'] == true) { pick = v; break; }
      }
      pick ??= youtube.firstWhere((v) => '${v['type']}' == 'Trailer', orElse: () => youtube.first);
      final key = pick?['key'];
      return key is String && key.isNotEmpty ? key : null;
    } catch (_) {
      return null;
    }
  }

  static TrendingItem? _fromJson(dynamic e) {
    if (e is! Map) return null;
    final type = '${e['media_type']}';
    if (type != 'movie' && type != 'tv') return null;
    final title = (e['title'] ?? e['name'] ?? '').toString();
    if (title.isEmpty) return null;
    final poster = e['poster_path'];
    final date = (e['release_date'] ?? e['first_air_date'] ?? '').toString();
    final vote = e['vote_average'];
    return TrendingItem(
      id: (e['id'] as num?)?.toInt() ?? 0,
      title: title,
      mediaType: type,
      posterUrl: poster is String && poster.isNotEmpty ? '$_imgBase$poster' : null,
      backdropUrl: e['backdrop_path'] is String && (e['backdrop_path'] as String).isNotEmpty
          ? '$_backdropBase${e['backdrop_path']}' : null,
      overview: (e['overview'] as String?)?.trim().isNotEmpty == true ? e['overview'] as String : null,
      rating: vote is num ? vote.toDouble() : null,
      year: date.length >= 4 ? date.substring(0, 4) : null,
    );
  }
}
