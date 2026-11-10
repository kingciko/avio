import '../models/channel.dart';
import '../models/epg_entry.dart';
import 'epg_xmltv.dart';
import 'xtream_source.dart';

/// Supplies now/next programme info for a channel. Two implementations:
/// Xtream short-EPG (per channel, live) and XMLTV (bulk file, indexed once).
abstract class EpgProvider {
  /// Returns programmes around [at], sorted by start. Empty if none/unavailable.
  Future<List<EpgEntry>> around(Channel channel, {DateTime? at});
}

/// Uses the Xtream panel's get_short_epg endpoint.
class XtreamEpgProvider implements EpgProvider {
  final XtreamSource source;
  XtreamEpgProvider(this.source);

  @override
  Future<List<EpgEntry>> around(Channel channel, {DateTime? at}) async {
    try {
      final list = await source.shortEpg(channel.id, limit: 4);
      list.sort((a, b) => a.start.compareTo(b.start));
      return list;
    } catch (_) {
      return const [];
    }
  }
}

/// Loads an XMLTV file once and indexes it by channel id (tvg-id).
class XmltvEpgProvider implements EpgProvider {
  final EpgXmltv _xmltv;
  Map<String, List<EpgEntry>>? _index;

  XmltvEpgProvider(Uri xmltvUrl) : _xmltv = EpgXmltv(xmltvUrl);

  Future<Map<String, List<EpgEntry>>> _load() async {
    if (_index != null) return _index!;
    final all = await _xmltv.fetch();
    final map = <String, List<EpgEntry>>{};
    for (final e in all) {
      (map[e.channelId] ??= []).add(e);
    }
    for (final v in map.values) {
      v.sort((a, b) => a.start.compareTo(b.start));
    }
    _index = map;
    return map;
  }

  @override
  Future<List<EpgEntry>> around(Channel channel, {DateTime? at}) async {
    final key = channel.epgId ?? channel.id;
    try {
      final idx = await _load();
      return idx[key] ?? const [];
    } catch (_) {
      return const [];
    }
  }
}

/// Convenience helpers over a programme list.
extension NowNext on List<EpgEntry> {
  EpgEntry? nowAt(DateTime t) {
    for (final e in this) {
      if (e.isNowAt(t)) return e;
    }
    return null;
  }

  EpgEntry? nextAfter(DateTime t) {
    for (final e in this) {
      if (e.start.isAfter(t)) return e;
    }
    return null;
  }
}
