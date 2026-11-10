import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/core/youtube.dart';

void main() {
  test('extracts id from various forms', () {
    expect(youtubeId('dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
    expect(youtubeId('https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10s'), 'dQw4w9WgXcQ');
    expect(youtubeId('https://youtu.be/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
    expect(youtubeId('https://www.youtube.com/embed/dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
    expect(youtubeId(''), isNull);
    expect(youtubeId(null), isNull);
  });
}
