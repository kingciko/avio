import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/data/models/fixture.dart';

void main() {
  test('fixture title and channel queries', () {
    const f = Fixture(
      id: '1', sport: 'Soccer', league: 'Bundesliga',
      home: 'Bayern München', away: 'Dortmund',
    );
    expect(f.title, 'Bayern München vs Dortmund');
    expect(f.channelQueries, ['Bundesliga', 'Bayern München', 'Dortmund']);
  });
}
