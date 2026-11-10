import 'dart:convert';
import 'package:http/http.dart' as http;
import '../models/fixture.dart';

/// Loads today's real fixtures from TheSportsDB (one request per sport).
class FixturesService {
  final String apiKey;
  final List<String> sports;
  final http.Client _client;
  FixturesService({required this.apiKey, required this.sports, http.Client? client})
      : _client = client ?? http.Client();

  static String _today() {
    final d = DateTime.now().toUtc();
    String two(int n) => n.toString().padLeft(2, '0');
    return '${d.year}-${two(d.month)}-${two(d.day)}';
  }

  Future<List<Fixture>> today() async {
    final date = _today();
    final all = <Fixture>[];
    // Limited concurrency: a handful of sports, run together.
    final lists = await Future.wait(sports.map((s) => _forSport(date, s)));
    for (final l in lists) {
      all.addAll(l);
    }
    all.sort((a, b) {
      final sa = a.start, sb = b.start;
      if (sa == null && sb == null) return 0;
      if (sa == null) return 1;
      if (sb == null) return -1;
      return sa.compareTo(sb);
    });
    return all;
  }

  Future<List<Fixture>> _forSport(String date, String sport) async {
    final uri = Uri.https('www.thesportsdb.com',
        '/api/v1/json/$apiKey/eventsday.php', {'d': date, 's': sport});
    try {
      final res = await _client.get(uri);
      if (res.statusCode != 200) return const [];
      final events = (jsonDecode(res.body)['events'] as List?) ?? const [];
      return events.map((e) => _fromJson(e, sport)).whereType<Fixture>().toList();
    } catch (_) {
      return const [];
    }
  }

  static Fixture? _fromJson(dynamic e, String sport) {
    if (e is! Map) return null;
    final home = '${e['strHomeTeam'] ?? ''}'.trim();
    final away = '${e['strAwayTeam'] ?? ''}'.trim();
    if (home.isEmpty && away.isEmpty) return null;
    return Fixture(
      id: '${e['idEvent'] ?? '${home}_$away'}',
      sport: sport,
      league: '${e['strLeague'] ?? ''}'.trim(),
      home: home,
      away: away,
      start: _parseStart(e),
      thumb: (e['strThumb'] as String?)?.isNotEmpty == true ? e['strThumb'] as String : null,
      status: (e['strStatus'] as String?)?.trim(),
    );
  }

  static DateTime? _parseStart(Map e) {
    final ts = '${e['strTimestamp'] ?? ''}'.trim();
    if (ts.isNotEmpty) {
      final d = DateTime.tryParse(ts.endsWith('Z') ? ts : '${ts}Z');
      if (d != null) return d.toUtc();
    }
    final date = '${e['dateEvent'] ?? ''}'.trim();
    final time = '${e['strTime'] ?? ''}'.trim(); // UTC HH:mm:ss
    if (date.isNotEmpty && time.isNotEmpty) {
      return DateTime.tryParse('${date}T$time${time.contains('Z') ? '' : 'Z'}')?.toUtc();
    }
    return null;
  }
}
