import 'package:http/http.dart' as http;
import 'package:xml/xml_events.dart';
import '../models/epg_entry.dart';

/// Streaming XMLTV parser. EPG files are large, so we parse events instead of
/// building a full DOM. Maps <programme channel="..."> to EpgEntry.
class EpgXmltv {
  final Uri source;
  final http.Client _client;
  EpgXmltv(this.source, {http.Client? client}) : _client = client ?? http.Client();

  // XMLTV time format: 20260131183000 +0100
  static DateTime? _parseTime(String? v) {
    if (v == null || v.length < 14) return null;
    final s = v.trim();
    final base = DateTime.tryParse(
      '${s.substring(0, 4)}-${s.substring(4, 6)}-${s.substring(6, 8)}'
      'T${s.substring(8, 10)}:${s.substring(10, 12)}:${s.substring(12, 14)}',
    );
    return base?.toUtc();
  }

  Future<List<EpgEntry>> fetch() async {
    final res = await _client.get(source);
    if (res.statusCode != 200) throw Exception('EPG HTTP ${res.statusCode}');
    return parse(res.body);
  }

  static List<EpgEntry> parse(String xml) {
    final out = <EpgEntry>[];
    String? channel, start, stop, title;
    bool inTitle = false;
    for (final e in parseEvents(xml)) {
      if (e is XmlStartElementEvent && e.name == 'programme') {
        channel = e.attributes.firstWhere((a) => a.name == 'channel',
            orElse: () => XmlEventAttribute('channel', '', XmlAttributeType.DOUBLE_QUOTE)).value;
        start = e.attributes.firstWhere((a) => a.name == 'start',
            orElse: () => XmlEventAttribute('start', '', XmlAttributeType.DOUBLE_QUOTE)).value;
        stop = e.attributes.firstWhere((a) => a.name == 'stop',
            orElse: () => XmlEventAttribute('stop', '', XmlAttributeType.DOUBLE_QUOTE)).value;
        title = null;
      } else if (e is XmlStartElementEvent && e.name == 'title') {
        inTitle = true;
      } else if (e is XmlTextEvent && inTitle) {
        title = (title ?? '') + e.value;
      } else if (e is XmlEndElementEvent && e.name == 'title') {
        inTitle = false;
      } else if (e is XmlEndElementEvent && e.name == 'programme') {
        final s = _parseTime(start), st = _parseTime(stop);
        if (channel != null && channel.isNotEmpty && s != null && st != null) {
          out.add(EpgEntry(channelId: channel, start: s, stop: st, title: title?.trim() ?? ''));
        }
      }
    }
    return out;
  }
}
