import 'dart:io';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:path_provider/path_provider.dart';

/// Encrypted on-device cache for playlist/API data. Provider responses and M3U
/// bodies may contain token-bearing stream URLs, so cache values are stored
/// through Android Keystore-backed secure storage rather than plaintext files.
class DataCache {
  DataCache._();
  static final DataCache instance = DataCache._();

  static const _secure = FlutterSecureStorage(
    aOptions: AndroidOptions(encryptedSharedPreferences: true),
  );
  static const _valuePrefix = 'azeyn_cache_value_';
  static const _timePrefix = 'azeyn_cache_time_';
  Future<void>? _legacyCleanup;

  Future<void> _removeLegacyPlaintextCache() =>
      _legacyCleanup ??= _deleteLegacyPlaintextCache();

  Future<void> _deleteLegacyPlaintextCache() async {
    try {
      final support = await getApplicationSupportDirectory();
      final legacy = Directory('${support.path}/playlist_cache');
      if (await legacy.exists()) await legacy.delete(recursive: true);
    } catch (_) {
      // A legacy cleanup failure must not prevent playback or cache access.
    }
  }

  static String fileNameFor(String key) {
    var hash = 0x811c9dc5;
    for (final unit in key.codeUnits) {
      hash ^= unit;
      hash = (hash * 0x01000193) & 0xffffffff;
    }
    return '${hash.toRadixString(16).padLeft(8, '0')}_${key.length}.json';
  }

  String _valueKey(String key) => '$_valuePrefix${fileNameFor(key)}';
  String _timeKey(String key) => '$_timePrefix${fileNameFor(key)}';

  Future<String?> read(String key, {Duration? maxAge}) async {
    try {
      await _removeLegacyPlaintextCache();
      final time = await _secure.read(key: _timeKey(key));
      if (maxAge != null) {
        final savedAt = int.tryParse(time ?? '');
        if (savedAt == null ||
            DateTime.now().difference(DateTime.fromMillisecondsSinceEpoch(savedAt)) > maxAge) {
          return null;
        }
      }
      return await _secure.read(key: _valueKey(key));
    } catch (_) {
      return null;
    }
  }

  Future<void> write(String key, String text) async {
    try {
      await _removeLegacyPlaintextCache();
      final now = DateTime.now().millisecondsSinceEpoch.toString();
      await _secure.write(key: _valueKey(key), value: text);
      await _secure.write(key: _timeKey(key), value: now);
    } catch (_) {
      // A failed cache write must never break playlist loading.
    }
  }

  Future<void> clear() async {
    try {
      await _removeLegacyPlaintextCache();
      final all = await _secure.readAll();
      for (final key in all.keys) {
        if (key.startsWith(_valuePrefix) || key.startsWith(_timePrefix)) {
          await _secure.delete(key: key);
        }
      }
    } catch (_) {}
  }

  Future<DateTime?> lastUpdated() async {
    try {
      await _removeLegacyPlaintextCache();
      final all = await _secure.readAll();
      DateTime? newest;
      for (final entry in all.entries) {
        if (!entry.key.startsWith(_timePrefix)) continue;
        final ms = int.tryParse(entry.value);
        if (ms == null) continue;
        final modified = DateTime.fromMillisecondsSinceEpoch(ms);
        if (newest == null || modified.isAfter(newest)) newest = modified;
      }
      return newest;
    } catch (_) {
      return null;
    }
  }
}
