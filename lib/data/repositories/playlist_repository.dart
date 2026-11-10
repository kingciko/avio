import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/playlist.dart';

/// Stores the user's playlists (Xtream / M3U) and the default selection.
/// SharedPreferences is plain text — for production, store passwords with
/// flutter_secure_storage.
class PlaylistRepository extends ChangeNotifier {
  PlaylistRepository._();
  static final PlaylistRepository instance = PlaylistRepository._();

  static const _key = 'playlists_v1';
  final List<Playlist> _items = [];
  bool _loaded = false;

  List<Playlist> get items => List.unmodifiable(_items);
  bool get isEmpty => _items.isEmpty;
  bool get loaded => _loaded;

  Playlist? get defaultPlaylist {
    if (_items.isEmpty) return null;
    return _items.firstWhere((p) => p.isDefault, orElse: () => _items.first);
  }

  Future<void> load() async {
    if (_loaded) return;
    final p = await SharedPreferences.getInstance();
    final raw = p.getString(_key);
    _items.clear();
    if (raw != null) {
      try {
        _items.addAll(Playlist.decode(raw));
      } catch (_) {}
    }
    _loaded = true;
    notifyListeners();
  }

  Future<void> add(Playlist playlist) async {
    final isFirst = _items.isEmpty;
    _items.add(isFirst ? playlist.copyWith(isDefault: true) : playlist);
    await _persist();
  }

  Future<void> update(Playlist playlist) async {
    final i = _items.indexWhere((p) => p.id == playlist.id);
    if (i >= 0) _items[i] = playlist;
    await _persist();
  }

  Future<void> remove(String id) async {
    final wasDefault = _items.any((p) => p.id == id && p.isDefault);
    _items.removeWhere((p) => p.id == id);
    if (wasDefault && _items.isNotEmpty) {
      _items[0] = _items[0].copyWith(isDefault: true);
    }
    await _persist();
  }

  Future<void> setDefault(String id) async {
    for (var i = 0; i < _items.length; i++) {
      _items[i] = _items[i].copyWith(isDefault: _items[i].id == id);
    }
    await _persist();
  }

  Future<void> setStatus(String id, String status) async {
    final i = _items.indexWhere((p) => p.id == id);
    if (i >= 0) {
      _items[i] = _items[i].copyWith(
        status: status,
        lastUpdatedMs: DateTime.now().millisecondsSinceEpoch,
      );
      await _persist();
    }
  }

  Future<void> _persist() async {
    final p = await SharedPreferences.getInstance();
    await p.setString(_key, Playlist.encode(_items));
    notifyListeners();
  }
}
