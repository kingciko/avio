import 'package:flutter_test/flutter_test.dart';
import 'package:azeyn_player/data/models/media_ref.dart';

void main() {
  MediaRef ref(String kind) =>
      MediaRef(kind: kind, id: '1', name: 'X', streamUrl: 'http://x/1');

  test('live refs are not resumable', () {
    expect(ref('live').resumable, isFalse);
    expect(ref('movie').resumable, isTrue);
  });

  test('progress fraction and finished threshold', () {
    final p = Progress(ref: ref('movie'), positionSeconds: 570, durationSeconds: 600, updatedAtMs: 0);
    expect(p.fraction, closeTo(0.95, 0.001));
    expect(p.finished, isTrue);
    final q = Progress(ref: ref('movie'), positionSeconds: 60, durationSeconds: 600, updatedAtMs: 0);
    expect(q.finished, isFalse);
  });

  test('json round-trip', () {
    final p = Progress(ref: ref('episode'), positionSeconds: 42, durationSeconds: 100, updatedAtMs: 123);
    final back = Progress.fromJson(p.toJson());
    expect(back.ref.key, 'episode:1');
    expect(back.positionSeconds, 42);
    expect(back.ref.resumable, isTrue);
  });
}
