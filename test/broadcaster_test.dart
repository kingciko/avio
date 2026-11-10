import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/data/sources/broadcaster_map.dart';

void main() {
  test('league maps to broadcasters', () {
    expect(BroadcasterMap.hintsForLeague('German Bundesliga'), contains('DAZN'));
    expect(BroadcasterMap.hintsForLeague('UEFA Champions League'), contains('Amazon Prime'));
    expect(BroadcasterMap.hintsForLeague('NBA'), contains('NBA TV'));
    expect(BroadcasterMap.hintsForLeague('Unknown Kickabout League'), isEmpty);
  });
}
