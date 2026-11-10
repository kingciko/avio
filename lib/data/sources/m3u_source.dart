import 'package:http/http.dart' as http;
import '../models/category.dart';
import '../models/channel.dart';
import '../repositories/settings_repository.dart';
import 'data_cache.dart';
import 'playlist_source.dart';

/// Parses standard extended M3U playlists (#EXTM3U / #EXTINF).
///
/// Example line:
/// #EXTINF:-1 tvg-id="rtl.de" tvg-logo="http://.../rtl.png" group-title="DE",RTL
/// http://host:port/live/user/pass/12345.ts
class M3uSource implements PlaylistSource {
  final Uri source;
  final http.Client _client;
  List<Channel>? _cache;

  M3uSource(this.source, {http.Client? client}) : _client = client ?? http.Client();

  static final _attr = RegExp(r'([a-zA-Z0-9-]+)="([^"]*)"');

  Future<List<Channel>> _load() async {
    final cached = _cache;
    if (cached != null) return cached;
    final key = 'm3u|$source';
    final saved =
        await DataCache.instance.read(key, maxAge: SettingsRepository.instance.refreshMaxAge);
    if (saved != null) {
      return _cache = parse(saved);
    }
    try {
      final res = await _client.get(source);
      if (res.statusCode != 200) {
        throw Exception('Playlist fetch failed: HTTP ${res.statusCode}');
      }
      await DataCache.instance.write(key, res.body);
      return _cache = parse(res.body);
    } catch (_) {
      final stale = await DataCache.instance.read(key);
      if (stale != null) return _cache = parse(stale);
      rethrow;
    }
  }

  /// All entries of the playlist (cached after the first load).
  Future<List<Channel>> all() => _load();

  /// Pure parser – unit-testable without network.
  static List<Channel> parse(String body) {
    final lines = body.split(RegExp(r'\r?\n'));
    final out = <Channel>[];
    String? name, logo, group, epgId;
    for (final raw in lines) {
      final line = raw.trim();
      if (line.startsWith('#EXTINF')) {
        final attrs = {for (final m in _attr.allMatches(line)) m.group(1)!: m.group(2)!};
        logo = attrs['tvg-logo'];
        group = attrs['group-title'];
        epgId = attrs['tvg-id'];
        final comma = line.lastIndexOf(',');
        name = comma >= 0 ? line.substring(comma + 1).trim() : (epgId ?? 'Channel');
      } else if (line.isNotEmpty && !line.startsWith('#')) {
        out.add(Channel(
          id: epgId ?? line.hashCode.toString(),
          name: name ?? 'Channel',
          streamUrl: line,
          logoUrl: logo,
          group: group,
          epgId: epgId,
        ));
        name = logo = group = epgId = null;
      }
    }
    return out;
  }

  @override
  Future<List<Category>> categories() async {
    final chans = await _load();
    final groups = <String>{for (final c in chans) if (c.group != null) c.group!};
    return groups.map((g) => Category(id: g, name: g)).toList()
      ..sort((a, b) => a.name.compareTo(b.name));
  }

  @override
  Future<List<Channel>> channels({String? categoryId}) async {
    final chans = await _load();
    if (categoryId == null) return chans;
    return chans.where((c) => c.group == categoryId).toList();
  }
}
