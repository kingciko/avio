import '../models/channel.dart';

/// A persistable reference to anything playable (live channel, movie, episode).
/// Used for favorites and continue-watching so those features work across all
/// content types with one storage format.
class MediaRef {
  final String kind; // 'live' | 'movie' | 'episode'
  final String id;
  final String name;
  final String streamUrl;
  final String? posterUrl;

  const MediaRef({
    required this.kind,
    required this.id,
    required this.name,
    required this.streamUrl,
    this.posterUrl,
  });

  /// Stable storage/lookup key.
  String get key => '$kind:$id';

  /// Live streams are not resumable (no fixed duration).
  bool get resumable => kind != 'live';

  factory MediaRef.live(Channel c) => MediaRef(
        kind: 'live', id: c.id, name: c.name, streamUrl: c.streamUrl, posterUrl: c.logoUrl);

  /// Build a Channel for the player/EPG overlay from this ref.
  Channel toChannel() => Channel(id: id, name: name, streamUrl: streamUrl, logoUrl: posterUrl);

  Map<String, dynamic> toJson() => {
        'kind': kind, 'id': id, 'name': name, 'streamUrl': streamUrl, 'posterUrl': posterUrl,
      };

  factory MediaRef.fromJson(Map<String, dynamic> j) => MediaRef(
        kind: j['kind'] as String,
        id: j['id'] as String,
        name: j['name'] as String,
        streamUrl: j['streamUrl'] as String,
        posterUrl: j['posterUrl'] as String?,
      );
}

/// A resume point for a resumable item.
class Progress {
  final MediaRef ref;
  final int positionSeconds;
  final int durationSeconds;
  final int updatedAtMs;

  const Progress({
    required this.ref,
    required this.positionSeconds,
    required this.durationSeconds,
    required this.updatedAtMs,
  });

  /// Fraction watched (0..1); 0 if duration unknown.
  double get fraction =>
      durationSeconds > 0 ? (positionSeconds / durationSeconds).clamp(0.0, 1.0) : 0.0;

  /// Considered "finished" past 95% — hidden from continue-watching.
  bool get finished => fraction >= 0.95;

  Map<String, dynamic> toJson() => {
        'ref': ref.toJson(),
        'pos': positionSeconds,
        'dur': durationSeconds,
        'at': updatedAtMs,
      };

  factory Progress.fromJson(Map<String, dynamic> j) => Progress(
        ref: MediaRef.fromJson(Map<String, dynamic>.from(j['ref'] as Map)),
        positionSeconds: j['pos'] as int,
        durationSeconds: j['dur'] as int,
        updatedAtMs: j['at'] as int,
      );
}
