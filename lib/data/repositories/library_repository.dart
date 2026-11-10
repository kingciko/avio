import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/media_ref.dart';

/// Persists library metadata in preferences and stream URLs in Android Keystore
/// via flutter_secure_storage. Legacy plaintext URLs are migrated on load.
class LibraryRepository extends ChangeNotifier {
  LibraryRepository._();
  static final LibraryRepository instance = LibraryRepository._();

  static const _kFav = 'lib_favorites';
  static const _kProg = 'lib_progress';
  static const _secure = FlutterSecureStorage(
    aOptions: AndroidOptions(encryptedSharedPreferences: true),
  );
  static const saveInterval = Duration(seconds: 5);

  final Map<String, MediaRef> _favorites = {};
  final Map<String, Progress> _progress = {};
  bool _loaded = false;

  static String _urlKey(String key) => 'azeyn_media_url_${_hash(key)}';

  static String _hash(String value) {
    var hash = 0x811c9dc5;
    for (final unit in value.codeUnits) {
      hash ^= unit;
      hash = (hash * 0x01000193) & 0xffffffff;
    }
    return '${hash.toRadixString(16).padLeft(8, '0')}_${value.length}';
  }

  Future<MediaRef?> _restoreRef(Map<String, dynamic> json) async {
    final legacy = json['streamUrl'] as String?;
    final kind = json['kind'] as String?;
    final id = json['id'] as String?;
    if (kind == null || id == null) return null;
    final key = '$kind:$id';
    var url = await _secure.read(key: _urlKey(key));
    if ((url == null || url.isEmpty) && legacy != null && legacy.isNotEmpty) {
      url = legacy;
      await _secure.write(key: _urlKey(key), value: url);
    }
    if (url == null || url.isEmpty) return null;
    return MediaRef.fromJson(json, secureStreamUrl: url);
  }

  Future<void> load() async {
    if (_loaded) return;
    final p = await SharedPreferences.getInstance();
    _favorites.clear();
    for (final s in p.getStringList(_kFav) ?? const []) {
      try {
        final ref = await _restoreRef(jsonDecode(s) as Map<String, dynamic>);
        if (ref != null) _favorites[ref.key] = ref;
      } catch (_) {}
    }
    _progress.clear();
    for (final s in p.getStringList(_kProg) ?? const []) {
      try {
        final json = jsonDecode(s) as Map<String, dynamic>;
        final refJson = Map<String, dynamic>.from(json['ref'] as Map);
        final ref = await _restoreRef(refJson);
        if (ref != null) {
          final progress = Progress.fromJson(json, restoredRef: ref);
          _progress[progress.ref.key] = progress;
        }
      } catch (_) {}
    }
    _loaded = true;
    // Rewrite old entries without streamUrl after secure migration.
    await _persistFavorites();
    await _persistProgress();
    notifyListeners();
  }

  List<MediaRef> get favorites => _favorites.values.toList().reversed.toList();
  bool isFavorite(String key) => _favorites.containsKey(key);

  Future<void> toggleFavorite(MediaRef ref) async {
    if (_favorites.containsKey(ref.key)) {
      _favorites.remove(ref.key);
    } else {
      _favorites[ref.key] = ref;
    }
    notifyListeners();
    await _persistFavorites();
  }

  Future<void> _secureRef(MediaRef ref) async {
    if (ref.streamUrl.isNotEmpty) {
      await _secure.write(key: _urlKey(ref.key), value: ref.streamUrl);
    }
  }

  Future<void> _persistFavorites() async {
    final p = await SharedPreferences.getInstance();
    for (final ref in _favorites.values) {
      await _secureRef(ref);
    }
    await p.setStringList(_kFav, _favorites.values.map((r) => jsonEncode(r.toJson())).toList());
  }

  List<Progress> get continueWatching {
    final list = _progress.values.where((p) => !p.finished).toList();
    list.sort((a, b) => b.updatedAtMs.compareTo(a.updatedAtMs));
    return list;
  }

  int? resumeSecondsFor(String key) {
    final pr = _progress[key];
    if (pr == null || pr.finished) return null;
    return pr.positionSeconds > 10 ? pr.positionSeconds : null;
  }

  Future<void> saveProgress(MediaRef ref, int positionSeconds, int durationSeconds) async {
    if (!ref.resumable) return;
    _progress[ref.key] = Progress(
      ref: ref,
      positionSeconds: positionSeconds,
      durationSeconds: durationSeconds,
      updatedAtMs: DateTime.now().millisecondsSinceEpoch,
    );
    await _persistProgress();
  }

  Future<void> removeProgress(String key) async {
    _progress.remove(key);
    notifyListeners();
    await _persistProgress();
  }

  Future<void> _persistProgress() async {
    final p = await SharedPreferences.getInstance();
    for (final progress in _progress.values) {
      await _secureRef(progress.ref);
    }
    await p.setStringList(
      _kProg,
      _progress.values.map((pr) => jsonEncode(pr.toJson())).toList(),
    );
  }
}
