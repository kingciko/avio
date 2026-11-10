import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/playlist.dart';

/// Stores playlists and the default selection. Xtream passwords are kept in the
/// platform secure storage (Android Keystore), never in SharedPreferences; the
/// prefs JSON holds everything else with the password stripped.
class PlaylistRepository extends ChangeNotifier {
  PlaylistRepository._();
  static final PlaylistRepository instance = PlaylistRepository._();

  static const _key = 'playlists_v1';
  static const _secure = FlutterSecureStorage(
    aOptions: AndroidOptions(encryptedSharedPreferences: true),
  );
  static String _pwKey(String id) => 'pl_pw_$id';

  final List<Playlist> _items = [];
  bool _loaded = false;

  List<Playlist> get items => List.unmodifiable(_items);
  bool get isEmpty => _items.isEmpty;
  bool get loaded => _loaded;

  /// Bumped to make the app rebuild its screens with freshly loaded data.
  int get reloadToken => _reloadToken;
  int _reloadToken = 0;

  void requestReload() {
    _reloadToken++;
    notifyListeners();
  }

  Playlist? get defaultPlaylist {
    if (_items.isEmpty) return null;
    return _items.firstWhere((p) => p.isDefault, orElse: () => _items.first);
  }

  Future<void> load() async {
    if (_loaded) return;
    final p = await SharedPreferences.getInstance();
    _items.clear();
    final raw = p.getString(_key);
    var needsMigration = false;
    if (raw != null) {
      try {
        for (final pl in Playlist.decode(raw)) {
          if (!pl.isXtream) { _items.add(pl); continue; }
          final sec = await _secure.read(key: _pwKey(pl.id));
          if (sec != null && sec.isNotEmpty) {
            _items.add(pl.copyWith(password: sec));
          } else if ((pl.password ?? '').isNotEmpty) {
            // Migrate an old plaintext password into secure storage.
            await _secure.write(key: _pwKey(pl.id), value: pl.password);
            _items.add(pl);
            needsMigration = true;
          } else {
            _items.add(pl);
          }
        }
      } catch (_) {}
    }
    _loaded = true;
    if (needsMigration) await _persist(); // re-write prefs with passwords stripped
    notifyListeners();
  }

  Future<void> add(Playlist playlist) async {
    final isFirst = _items.isEmpty;
    final pl = isFirst ? playlist.copyWith(isDefault: true) : playlist;
    if (pl.isXtream) await _secure.write(key: _pwKey(pl.id), value: pl.password ?? '');
    _items.add(pl);
    await _persist();
  }

  Future<void> update(Playlist playlist) async {
    final i = _items.indexWhere((p) => p.id == playlist.id);
    if (i >= 0) {
      if (playlist.isXtream) {
        await _secure.write(key: _pwKey(playlist.id), value: playlist.password ?? '');
      }
      _items[i] = playlist;
    }
    await _persist();
  }

  Future<void> remove(String id) async {
    final wasDefault = _items.any((p) => p.id == id && p.isDefault);
    _items.removeWhere((p) => p.id == id);
    await _secure.delete(key: _pwKey(id));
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
    // Strip passwords from the prefs copy; they live in secure storage.
    final stripped = _items.map((pl) => pl.isXtream ? pl.copyWith(password: '') : pl).toList();
    await p.setString(_key, Playlist.encode(stripped));
    notifyListeners();
  }
}
