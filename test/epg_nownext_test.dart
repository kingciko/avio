import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/data/models/epg_entry.dart';
import 'package:azeyn_player/data/sources/epg_provider.dart';

void main() {
  final base = DateTime.utc(2026, 1, 31, 18, 0);
  final guide = [
    EpgEntry(channelId: 'c', start: base, stop: base.add(const Duration(minutes: 30)), title: 'News'),
    EpgEntry(channelId: 'c', start: base.add(const Duration(minutes: 30)), stop: base.add(const Duration(minutes: 90)), title: 'Movie'),
  ];

  test('nowAt finds the current programme', () {
    final now = base.add(const Duration(minutes: 10));
    expect(guide.nowAt(now)?.title, 'News');
  });

  test('nextAfter finds the upcoming programme', () {
    final now = base.add(const Duration(minutes: 10));
    expect(guide.nextAfter(now)?.title, 'Movie');
  });

  test('no match outside the guide window', () {
    final later = base.add(const Duration(hours: 5));
    expect(guide.nowAt(later), isNull);
    expect(guide.nextAfter(later), isNull);
  });
}
