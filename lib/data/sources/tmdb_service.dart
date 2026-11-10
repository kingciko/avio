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
