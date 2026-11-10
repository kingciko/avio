import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/data/sources/m3u_source.dart';

void main() {
  test('parses EXTINF attributes and stream url', () {
    const body = '''
#EXTM3U
#EXTINF:-1 tvg-id="rtl.de" tvg-logo="http://x/rtl.png" group-title="DE",RTL HD
http://host:8080/live/u/p/101.ts
#EXTINF:-1 tvg-id="ard.de" group-title="DE",Das Erste
http://host:8080/live/u/p/102.ts
''';
    final channels = M3uSource.parse(body);
    expect(channels.length, 2);
    expect(channels.first.name, 'RTL HD');
    expect(channels.first.epgId, 'rtl.de');
    expect(channels.first.logoUrl, 'http://x/rtl.png');
    expect(channels.first.group, 'DE');
    expect(channels.first.streamUrl, 'http://host:8080/live/u/p/101.ts');
    expect(channels.last.name, 'Das Erste');
  });
}
