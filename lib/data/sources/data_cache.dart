import 'dart:io';
import 'package:path_provider/path_provider.dart';

/// Small on-disk cache for playlist data (channel, movie and series lists).
/// Entries are plain files; their modification time is the "saved at" time.
class DataCache {
  DataCache._();
  static final DataCache instance = DataCache._();

  Directory? _dir;

  Future<Directory> _directory() async {
    final existing = _dir;
    if (existing != null) return existing;
    final base = await getApplicationSupportDirectory();
    final dir = Directory('${base.path}/playlist_cache');
    if (!await dir.exists()) await dir.create(recursive: true);
    _dir = dir;
    return dir;
  }

  /// Stable file name for a cache key (FNV-1a, independent of the Dart runtime).
  static String fileNameFor(String key) {
    var hash = 0x811c9dc5;
    for (final unit in key.codeUnits) {
      hash ^= unit;
      hash = (hash * 0x01000193) & 0xffffffff;
    }
    return '${hash.toRadixString(16).padLeft(8, '0')}_${key.length}.json';
  }

  /// Returns the cached text, or null if missing or older than [maxAge].
  /// With [maxAge] null the entry never expires.
  Future<String?> read(String key, {Duration? maxAge}) async {
    try {
      final file = File('${(await _directory()).path}/${fileNameFor(key)}');
      if (!await file.exists()) return null;
      if (maxAge != null) {
        final age = DateTime.now().difference(await file.lastModified());
        if (age > maxAge) return null;
      }
      return await file.readAsString();
    } catch (_) {
      return null;
    }
  }

  Future<void> write(String key, String text) async {
    try {
      final file = File('${(await _directory()).path}/${fileNameFor(key)}');
      await file.writeAsString(text, flush: true);
    } catch (_) {
      // A failed cache write must never break loading.
    }
  }

  /// Deletes all cached playlist data.
  Future<void> clear() async {
    try {
      final dir = await _directory();
      if (await dir.exists()) await dir.delete(recursive: true);
    } catch (_) {}
    _dir = null;
  }

  /// When the newest entry was saved, or null if the cache is empty.
  Future<DateTime?> lastUpdated() async {
    try {
      final dir = await _directory();
      DateTime? newest;
      await for (final entity in dir.list()) {
        if (entity is File) {
          final modified = await entity.lastModified();
          if (newest == null || modified.isAfter(newest)) newest = modified;
        }
      }
      return newest;
    } catch (_) {
      return null;
    }
  }
}
