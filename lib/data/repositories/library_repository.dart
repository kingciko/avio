import 'dart:convert';
import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/media_ref.dart';

/// Persists favorites and continue-watching progress and notifies the UI on
/// change. Singleton so every screen sees the same state. Storage is plain
/// SharedPreferences JSON — fine for non-sensitive library data.
class LibraryRepository extends ChangeNotifier {
  LibraryRepository._();
  static final LibraryRepository instance = LibraryRepository._();

  static const _kFav = 'lib_favorites';
  static const _kProg = 'lib_progress';
  // Save at most this often while playing.
  static const saveInterval = Duration(seconds: 5);

  final Map<String, MediaRef> _favorites = {};   // key -> ref (insertion order)
  final Map<String, Progress> _progress = {};     // key -> progress

  bool _loaded = false;

  Future<void> load() async {
    if (_loaded) return;
    final p = await SharedPreferences.getInstance();
    _favorites.clear();
    for (final s in p.getStringList(_kFav) ?? const []) {
      try {
        final ref = MediaRef.fromJson(jsonDecode(s) as Map<String, dynamic>);
        _favorites[ref.key] = ref;
      } catch (_) {}
    }
    _progress.clear();
    for (final s in p.getStringList(_kProg) ?? const []) {
      try {
        final pr = Progress.fromJson(jsonDecode(s) as Map<String, dynamic>);
        _progress[pr.ref.key] = pr;
      } catch (_) {}
    }
    _loaded = true;
    notifyListeners();
  }

  // ---- Favorites ----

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

  Future<void> _persistFavorites() async {
    final p = await SharedPreferences.getInstance();
    await p.setStringList(_kFav, _favorites.values.map((r) => jsonEncode(r.toJson())).toList());
  }

  // ---- Continue watching ----

  /// Items still in progress, newest first, excluding finished ones.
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
    // Don't notify on every tick to avoid rebuild storms; persist quietly.
    await _persistProgress();
  }

  Future<void> removeProgress(String key) async {
    _progress.remove(key);
    notifyListeners();
    await _persistProgress();
  }

  Future<void> _persistProgress() async {
    final p = await SharedPreferences.getInstance();
    await p.setStringList(_kProg, _progress.values.map((pr) => jsonEncode(pr.toJson())).toList());
  }
}
