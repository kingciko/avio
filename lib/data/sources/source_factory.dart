import 'package:http/http.dart' as http;
import '../models/playlist.dart';
import 'm3u_source.dart';
import 'xtream_source.dart';

/// Builds runtime sources from a Playlist and tests connectivity.
class SourceFactory {
  static Uri _xtreamBase(String host) {
    var t = host.trim();
    if (!t.startsWith('http://') && !t.startsWith('https://')) t = 'http://$t';
    final u = Uri.parse(t);
    return u.hasPort ? u : u.replace(port: 80);
  }

  static XtreamSource xtream(Playlist p) => XtreamSource(
        base: _xtreamBase(p.host!),
        username: p.username!,
        password: p.password!,
      );

  static M3uSource m3u(Playlist p) => M3uSource(Uri.parse(p.m3uUrl!.trim()));

  /// Returns null on success, or an error message.
  static Future<String?> test(Playlist p) async {
    try {
      if (p.isXtream) {
        await xtream(p).login();
      } else {
        final res = await http.Client().get(Uri.parse(p.m3uUrl!.trim()));
        if (res.statusCode != 200) return 'HTTP ${res.statusCode}';
        if (!res.body.contains('#EXTM3U') && !res.body.contains('#EXTINF')) {
          return 'Not an M3U playlist';
        }
      }
      return null;
    } catch (e) {
      return '$e';
    }
  }
}
