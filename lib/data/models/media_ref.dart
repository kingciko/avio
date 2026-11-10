import 'dart:convert';
import '../models/channel.dart';

/// A persistable reference to anything playable (live channel, movie, episode).
/// Stream URLs are deliberately excluded from ordinary JSON persistence because
/// IPTV URLs can contain provider credentials or access tokens.
class MediaRef {
  final String kind;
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

  String get key => '$kind:$id';
  bool get resumable => kind != 'live';

  factory MediaRef.live(Channel c) => MediaRef(
        kind: 'live', id: c.id, name: c.name, streamUrl: c.streamUrl, posterUrl: c.logoUrl);

  Channel toChannel() => Channel(id: id, name: name, streamUrl: streamUrl, logoUrl: posterUrl);

  /// Safe metadata representation. Pass [includeStreamUrl] only for legacy
  /// migration; new persistence must keep the URL in secure storage.
  Map<String, dynamic> toJson({bool includeStreamUrl = false}) => {
        'kind': kind,
        'id': id,
        'name': name,
        if (includeStreamUrl) 'streamUrl': streamUrl,
        'posterUrl': posterUrl,
      };

  factory MediaRef.fromJson(Map<String, dynamic> j, {String? secureStreamUrl}) {
    final legacyUrl = j['streamUrl'] as String?;
    return MediaRef(
      kind: j['kind'] as String,
      id: j['id'] as String,
      name: j['name'] as String,
      streamUrl: secureStreamUrl ?? legacyUrl ?? '',
      posterUrl: j['posterUrl'] as String?,
    );
  }
}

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

  double get fraction =>
      durationSeconds > 0 ? (positionSeconds / durationSeconds).clamp(0.0, 1.0) : 0.0;

  bool get finished => fraction >= 0.95;

  Map<String, dynamic> toJson() => {
        'ref': ref.toJson(),
        'pos': positionSeconds,
        'dur': durationSeconds,
        'at': updatedAtMs,
      };

  factory Progress.fromJson(Map<String, dynamic> j, {MediaRef? restoredRef}) => Progress(
        ref: restoredRef ?? MediaRef.fromJson(Map<String, dynamic>.from(j['ref'] as Map)),
        positionSeconds: j['pos'] as int,
        durationSeconds: j['dur'] as int,
        updatedAtMs: j['at'] as int,
      );
}
