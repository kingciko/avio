import 'dart:convert';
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

  test('library JSON excludes credential-bearing stream URLs', () {
    final media = MediaRef(
      kind: 'movie',
      id: '42',
      name: 'Test',
      streamUrl: 'https://provider.example/movie/user/secret/42.mp4',
    );
    final json = media.toJson();
    expect(json.containsKey('streamUrl'), isFalse);
    expect(jsonEncode(json), isNot(contains('secret')));
  });

  test('legacy JSON can still be restored for secure-storage migration', () {
    final legacy = <String, dynamic>{
      'kind': 'movie',
      'id': '42',
      'name': 'Test',
      'streamUrl': 'https://provider.example/movie/user/secret/42.mp4',
    };
    final restored = MediaRef.fromJson(legacy);
    expect(restored.streamUrl, legacy['streamUrl']);
  });

  test('progress JSON round-trip keeps metadata and progress', () {
    final p = Progress(ref: ref('episode'), positionSeconds: 42, durationSeconds: 100, updatedAtMs: 123);
    final back = Progress.fromJson(p.toJson());
    expect(back.ref.key, 'episode:1');
    expect(back.positionSeconds, 42);
    expect(back.ref.resumable, isTrue);
    expect(back.ref.streamUrl, isEmpty);
  });
}
