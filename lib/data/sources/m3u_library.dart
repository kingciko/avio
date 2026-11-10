import '../models/category.dart';
import '../models/channel.dart';
import 'm3u_source.dart';
import 'playlist_source.dart';

/// An M3U file is one flat list. These helpers sort its entries into live TV,
/// movies and series so the app can show the same sections as for Xtream.
enum M3uKind { live, movie, series }

final RegExp _episodePattern = RegExp(r'[Ss]\d{1,2}\s*[Ee]\d{1,3}');
final RegExp _videoFile = RegExp(r'\.(mp4|mkv|avi|mov|wmv|flv|webm|m4v)$');

M3uKind m3uKindOf(Channel c) {
  final url = c.streamUrl.toLowerCase();
  final path = Uri.tryParse(url)?.path ?? url;
  if (path.contains('/series/')) return M3uKind.series;
  if (path.contains('/movie/')) return M3uKind.movie;
  if (_videoFile.hasMatch(path)) {
    return _episodePattern.hasMatch(c.name) ? M3uKind.series : M3uKind.movie;
  }
  return M3uKind.live;
}

/// A series reconstructed from episode entries that share a title.
class M3uSeries {
  final String name;
  final String? posterUrl;
  final String? group;
  final List<Channel> episodes;
  const M3uSeries({
    required this.name,
    required this.episodes,
    this.posterUrl,
    this.group,
  });
}

String _seriesTitle(String entryName) {
  final cut = entryName.replaceFirst(RegExp(r'\s*[Ss]\d{1,2}\s*[Ee]\d{1,3}.*$'), '').trim();
  return cut.isEmpty ? entryName : cut;
}

List<M3uSeries> groupM3uSeries(List<Channel> episodes) {
  final byTitle = <String, List<Channel>>{};
  for (final e in episodes) {
    byTitle.putIfAbsent(_seriesTitle(e.name), () => []).add(e);
  }
  final out = <M3uSeries>[];
  byTitle.forEach((title, eps) {
    eps.sort((a, b) => a.name.compareTo(b.name));
    out.add(M3uSeries(
      name: title,
      episodes: eps,
      posterUrl: eps.first.logoUrl,
      group: eps.first.group,
    ));
  });
  out.sort((a, b) => a.name.compareTo(b.name));
  return out;
}

/// A view of one kind (live / movie / series) of an M3U playlist.
class M3uKindSource implements PlaylistSource {
  final M3uSource base;
  final M3uKind kind;
  M3uKindSource(this.base, this.kind);

  Future<List<Channel>> _entries() async {
    final all = await base.all();
    return all.where((c) => m3uKindOf(c) == kind).toList();
  }

  @override
  Future<List<Category>> categories() async {
    final entries = await _entries();
    final groups = <String>{};
    for (final c in entries) {
      final g = c.group;
      if (g != null && g.isNotEmpty) groups.add(g);
    }
    final list = groups.map((g) => Category(id: g, name: g)).toList();
    list.sort((a, b) => a.name.compareTo(b.name));
    return list;
  }

  @override
  Future<List<Channel>> channels({String? categoryId}) async {
    final entries = await _entries();
    if (categoryId == null) return entries;
    return entries.where((c) => c.group == categoryId).toList();
  }

  /// Series of this playlist (only meaningful for [M3uKind.series]).
  Future<List<M3uSeries>> series({String? categoryId}) async {
    return groupM3uSeries(await channels(categoryId: categoryId));
  }
}
