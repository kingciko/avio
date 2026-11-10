import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/category.dart';
import '../models/channel.dart';
import '../models/fixture.dart';
import '../repositories/settings_repository.dart';
import 'broadcaster_map.dart';
import 'data_cache.dart';
import '../models/epg_entry.dart';
import '../../core/youtube.dart';
import '../models/vod.dart';
import 'playlist_source.dart';

/// Xtream Codes panel API client.
///
/// Auth + listing goes through player_api.php; the actual stream URL for live
/// TV follows the pattern: {scheme}://{host}:{port}/live/{user}/{pass}/{id}.ts
class XtreamSource implements PlaylistSource {
  final Uri base;      // e.g. http://host:port
  final String username;
  final String password;
  final http.Client _client;

  XtreamSource({
    required this.base,
    required this.username,
    required this.password,
    http.Client? client,
  }) : _client = client ?? http.Client();

  Uri _api(Map<String, String> params) => base.replace(
        path: '/player_api.php',
        queryParameters: {
          'username': username,
          'password': password,
          ...params,
        },
      );

  /// Playlist data that is cached on disk and only reloaded after the refresh
  /// interval from Settings. Login and EPG are always fetched live.
  static const Set<String> _cachedActions = {
    'get_live_categories',
    'get_live_streams',
    'get_vod_categories',
    'get_vod_streams',
    'get_series_categories',
    'get_series',
    'get_vod_info',
    'get_series_info',
  };

  String? _cacheKey(Map<String, String> params) {
    final action = params['action'];
    if (action == null || !_cachedActions.contains(action)) return null;
    final names = params.keys.toList()..sort();
    final query = names.map((n) => '$n=${params[n]}').join('&');
    return 'xtream|${base.host}:${base.port}|$username|$query';
  }

  Future<dynamic> _get(Map<String, String> params) async {
    final key = _cacheKey(params);
    if (key != null) {
      final cached = await DataCache.instance
          .read(key, maxAge: SettingsRepository.instance.refreshMaxAge);
      if (cached != null) {
        try {
          return jsonDecode(cached);
        } catch (_) {
          // Corrupt entry: fall through and reload.
        }
      }
    }
    try {
      final res = await _client.get(_api(params));
      if (res.statusCode != 200) {
        throw Exception('Xtream API HTTP ${res.statusCode}');
      }
      final decoded = jsonDecode(res.body);
      if (key != null) await DataCache.instance.write(key, res.body);
      return decoded;
    } catch (_) {
      // Offline or server error: fall back to older saved data if there is any.
      if (key != null) {
        final stale = await DataCache.instance.read(key);
        if (stale != null) return jsonDecode(stale);
      }
      rethrow;
    }
  }

  /// Validates credentials; returns the raw user/server info map.
  Future<Map<String, dynamic>> login() async {
    final data = await _get({}) as Map<String, dynamic>;
    final auth = (data['user_info']?['auth'] ?? 0) == 1;
    if (!auth) throw Exception('Xtream login rejected');
    return data;
  }

  String liveStreamUrl(String streamId, {String ext = 'ts'}) =>
      '${base.scheme}://${base.host}:${base.port}/live/$username/$password/$streamId.$ext';

  @override
  Future<List<Category>> categories() async {
    final list = await _get({'action': 'get_live_categories'}) as List;
    return list
        .map((e) => Category(
              id: '${e['category_id']}',
              name: '${e['category_name']}',
            ))
        .toList();
  }

  @override
  Future<List<Channel>> channels({String? categoryId}) async {
    final list = await _get({
      'action': 'get_live_streams',
      if (categoryId != null) 'category_id': categoryId,
    }) as List;
    return list.map((e) {
      final id = '${e['stream_id']}';
      return Channel(
        id: id,
        name: '${e['name']}',
        streamUrl: liveStreamUrl(id),
        logoUrl: e['stream_icon'] as String?,
        group: '${e['category_id']}',
        epgId: e['epg_channel_id'] as String?,
      );
    }).toList();
  }

  /// Short EPG (now/next...) for a single live stream via get_short_epg.
  /// Titles/descriptions are base64-encoded in the panel response.
  Future<List<EpgEntry>> shortEpg(String streamId, {int limit = 2}) async {
    final data = await _get({
      'action': 'get_short_epg',
      'stream_id': streamId,
      'limit': '$limit',
    });
    final listings = (data is Map ? data['epg_listings'] : null) as List? ?? const [];
    final out = <EpgEntry>[];
    for (final e in listings) {
      final start = _fromUnix(e['start_timestamp']);
      final stop = _fromUnix(e['stop_timestamp']);
      if (start == null || stop == null) continue;
      out.add(EpgEntry(
        channelId: streamId,
        start: start,
        stop: stop,
        title: _b64(e['title']),
        description: _b64(e['description']),
      ));
    }
    return out;
  }

  // ---- VOD (movies) ----

  Future<List<Category>> vodCategories() async {
    final list = await _get({'action': 'get_vod_categories'}) as List;
    return list
        .map((e) => Category(id: '${e['category_id']}', name: '${e['category_name']}'))
        .toList();
  }

  Future<List<VodItem>> vodItems({String? categoryId}) async {
    final list = await _get({
      'action': 'get_vod_streams',
      if (categoryId != null) 'category_id': categoryId,
    }) as List;
    return list.map((e) {
      return VodItem(
        id: '${e['stream_id']}',
        name: '${e['name']}',
        ext: '${e['container_extension'] ?? 'mp4'}',
        posterUrl: e['stream_icon'] as String?,
        categoryId: '${e['category_id']}',
        rating: e['rating']?.toString(),
        added: int.tryParse('${e['added'] ?? ''}') ?? 0,
      );
    }).toList();
  }

  String movieUrl(String id, String ext) =>
      '${base.scheme}://${base.host}:${base.port}/movie/$username/$password/$id.$ext';

  List<Channel>? _allLiveCache;

  /// Returns all live channels, cached (used for fixture→channel matching).
  Future<List<Channel>> allLiveChannels() async {
    return _allLiveCache ??= await channels();
  }

  /// Ranks live channels for a fixture. Broadcaster hints from BroadcasterMap
  /// (the rights holders for that league) score highest; league and team name
  /// tokens contribute too. Returns matches best-first, broadcaster hits flagged.
  Future<List<ChannelMatch>> matchChannelsForFixture(Fixture fixture, {int limit = 15}) async {
    final all = await allLiveChannels();
    final hintTokens = <String>{};
    for (final h in BroadcasterMap.hintsForLeague(fixture.league)) {
      hintTokens.addAll(_normalize(h).split(' ').where((t) => t.length >= 3));
    }
    final nameTokens = <String>{};
    for (final term in fixture.channelQueries) {
      nameTokens.addAll(_normalize(term).split(' ').where((t) => t.length >= 3));
    }
    if (hintTokens.isEmpty && nameTokens.isEmpty) return const [];

    final scored = <Channel, int>{};
    final viaBroadcaster = <Channel, bool>{};
    for (final ch in all) {
      final name = _normalize(ch.name);
      var score = 0;
      var via = false;
      for (final t in hintTokens) {
        if (name.contains(t)) { score += 3; via = true; }
      }
      for (final t in nameTokens) {
        if (name.contains(t)) score += 1;
      }
      if (score > 0) {
        scored[ch] = score;
        viaBroadcaster[ch] = via;
      }
    }
    final ranked = scored.keys.toList()..sort((a, b) => scored[b]!.compareTo(scored[a]!));
    return ranked
        .take(limit)
        .map((ch) => ChannelMatch(channel: ch, viaBroadcaster: viaBroadcaster[ch] ?? false))
        .toList();
  }

  /// Free-text search over live channel names (normalized substring).
  Future<List<Channel>> searchLiveChannels(String query, {int limit = 15}) async {
    final all = await allLiveChannels();
    final q = _normalize(query);
    if (q.isEmpty) return const [];
    return all.where((c) => _normalize(c.name).contains(q)).take(limit).toList();
  }

  List<VodItem>? _allVodCache;

  /// Searches the full VOD catalogue by normalized title substring. Caches the
  /// complete movie list on first use (Xtream has no server-side search).
  Future<List<VodItem>> searchVod(String query, {int limit = 12}) async {
    _allVodCache ??= await vodItems();
    final q = _normalize(query);
    if (q.isEmpty) return const [];
    return _allVodCache!.where((v) => _normalize(v.name).contains(q)).take(limit).toList();
  }

  List<Series>? _allSeriesCache;

  /// Searches the full series catalogue by normalized title substring.
  Future<List<Series>> searchSeries(String query, {int limit = 12}) async {
    _allSeriesCache ??= await seriesList();
    final q = _normalize(query);
    if (q.isEmpty) return const [];
    return _allSeriesCache!.where((v) => _normalize(v.name).contains(q)).take(limit).toList();
  }

  static String _normalize(String s) => s
      .toLowerCase()
      .replaceAll('ä', 'ae').replaceAll('ö', 'oe').replaceAll('ü', 'ue')
      .replaceAll('ß', 'ss')
      .replaceAll(RegExp(r'[^a-z0-9]+'), ' ')
      .trim();

  /// Full movie detail via get_vod_info (plot, cast, genre, ...).
  Future<VodDetail> vodInfo(VodItem item) async {
    final data = await _get({'action': 'get_vod_info', 'vod_id': item.id});
    final info = (data is Map ? data['info'] : null) as Map? ?? const {};
    final movie = (data is Map ? data['movie_data'] : null) as Map? ?? const {};
    final ext = '${movie['container_extension'] ?? item.ext}';
    return VodDetail(
      item: item,
      streamUrl: movieUrl(item.id, ext),
      meta: MediaMeta(
        plot: _str(info['plot'] ?? info['description']),
        genre: _str(info['genre']),
        cast: _str(info['cast'] ?? info['actors']),
        director: _str(info['director']),
        releaseDate: _str(info['releasedate'] ?? info['release_date']),
        duration: _str(info['duration']),
        rating: _str(info['rating']),
        backdropUrl: _firstBackdrop(info['backdrop_path']) ?? _str(info['movie_image']),
        trailerId: youtubeId(_str(info['youtube_trailer'])),
      ),
    );
  }

  // ---- Series ----

  Future<List<Category>> seriesCategories() async {
    final list = await _get({'action': 'get_series_categories'}) as List;
    return list
        .map((e) => Category(id: '${e['category_id']}', name: '${e['category_name']}'))
        .toList();
  }

  Future<List<Series>> seriesList({String? categoryId}) async {
    final list = await _get({
      'action': 'get_series',
      if (categoryId != null) 'category_id': categoryId,
    }) as List;
    return list.map((e) {
      return Series(
        id: '${e['series_id']}',
        name: '${e['name']}',
        posterUrl: (e['cover'] ?? e['stream_icon']) as String?,
        categoryId: '${e['category_id']}',
        plot: e['plot'] as String?,
        added: int.tryParse('${e['last_modified'] ?? ''}') ?? 0,
      );
    }).toList();
  }

  /// Full series detail: seasons -> episodes, parsed from get_series_info.
  Future<SeriesDetail> seriesInfo(Series series) async {
    final data = await _get({'action': 'get_series_info', 'series_id': series.id});
    final episodesBySeason = <int, List<Episode>>{};
    final raw = (data is Map ? data['episodes'] : null);
    if (raw is Map) {
      raw.forEach((seasonKey, eps) {
        final season = int.tryParse('$seasonKey') ?? 0;
        if (eps is List) {
          for (final ep in eps) {
            final info = ep is Map ? ep : const {};
            episodesBySeason.putIfAbsent(season, () => []).add(Episode(
                  id: '${info['id']}',
                  title: '${info['title'] ?? 'Episode ${info['episode_num']}'}',
                  season: int.tryParse('${info['season'] ?? season}') ?? season,
                  episode: int.tryParse('${info['episode_num'] ?? 0}') ?? 0,
                  ext: '${info['container_extension'] ?? 'mp4'}',
                ));
          }
        }
      });
    }
    for (final v in episodesBySeason.values) {
      v.sort((a, b) => a.episode.compareTo(b.episode));
    }
    final info = (data is Map ? data['info'] : null) as Map? ?? const {};
    return SeriesDetail(
      series: series,
      seasons: episodesBySeason,
      meta: MediaMeta(
        plot: _str(info['plot'] ?? info['description']),
        genre: _str(info['genre']),
        cast: _str(info['cast'] ?? info['actors']),
        director: _str(info['director']),
        releaseDate: _str(info['releaseDate'] ?? info['releasedate']),
        rating: _str(info['rating']),
        backdropUrl: _firstBackdrop(info['backdrop_path']) ?? _str(info['cover']),
        trailerId: youtubeId(_str(info['youtube_trailer'])),
      ),
    );
  }

  String episodeUrl(String episodeId, String ext) =>
      '${base.scheme}://${base.host}:${base.port}/series/$username/$password/$episodeId.$ext';

  static DateTime? _fromUnix(dynamic v) {
    final n = int.tryParse('${v ?? ''}');
    return n == null ? null : DateTime.fromMillisecondsSinceEpoch(n * 1000, isUtc: true);
  }

  static String? _str(dynamic v) {
    if (v == null) return null;
    final s = '$v'.trim();
    return s.isEmpty ? null : s;
  }

  static String? _firstBackdrop(dynamic v) {
    if (v is List && v.isNotEmpty) return '${v.first}';
    return null;
  }

  static String _b64(dynamic v) {
    if (v == null) return '';
    try {
      return utf8.decode(base64.decode('$v'));
    } catch (_) {
      return '$v';
    }
  }
}
