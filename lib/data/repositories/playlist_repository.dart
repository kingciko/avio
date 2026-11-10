import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../models/playlist.dart';

/// Stores playlist credentials and token-bearing M3U URLs in platform secure
/// storage. SharedPreferences contains only non-secret playlist metadata.
class PlaylistRepository extends ChangeNotifier {
  PlaylistRepository._();
  static final PlaylistRepository instance = PlaylistRepository._();

  static const _key = 'playlists_v1';
  static const _secure = FlutterSecureStorage(
    aOptions: AndroidOptions(encryptedSharedPreferences: true),
  );
  static String _pwKey(String id) => 'pl_pw_$id';
  static String _m3uKey(String id) => 'pl_m3u_$id';

  final List<Playlist> _items = [];
  bool _loaded = false;

  List<Playlist> get items => List.unmodifiable(_items);
  bool get isEmpty => _items.isEmpty;
  bool get loaded => _loaded;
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
          if (pl.isXtream) {
            final sec = await _secure.read(key: _pwKey(pl.id));
            if (sec != null && sec.isNotEmpty) {
              _items.add(pl.copyWith(password: sec));
            } else if ((pl.password ?? '').isNotEmpty) {
              await _secure.write(key: _pwKey(pl.id), value: pl.password);
              _items.add(pl);
              needsMigration = true;
            } else {
              _items.add(pl);
            }
          } else {
            final sec = await _secure.read(key: _m3uKey(pl.id));
            if (sec != null && sec.isNotEmpty) {
              _items.add(pl.copyWith(m3uUrl: sec));
            } else if ((pl.m3uUrl ?? '').isNotEmpty) {
              await _secure.write(key: _m3uKey(pl.id), value: pl.m3uUrl);
              _items.add(pl);
              needsMigration = true;
            } else {
              _items.add(pl);
            }
          }
        }
      } catch (_) {}
    }
    _loaded = true;
    if (needsMigration) await _persist();
    notifyListeners();
  }

  Future<void> add(Playlist playlist) async {
    final isFirst = _items.isEmpty;
    final pl = isFirst ? playlist.copyWith(isDefault: true) : playlist;
    await _storeSecrets(pl);
    _items.add(pl);
    await _persist();
  }

  Future<void> update(Playlist playlist) async {
    final i = _items.indexWhere((p) => p.id == playlist.id);
    if (i >= 0) {
      await _storeSecrets(playlist);
      _items[i] = playlist;
    }
    await _persist();
  }

  Future<void> _storeSecrets(Playlist playlist) async {
    if (playlist.isXtream) {
      await _secure.write(key: _pwKey(playlist.id), value: playlist.password ?? '');
    } else {
      await _secure.write(key: _m3uKey(playlist.id), value: playlist.m3uUrl ?? '');
    }
  }

  Future<void> remove(String id) async {
    final wasDefault = _items.any((p) => p.id == id && p.isDefault);
    _items.removeWhere((p) => p.id == id);
    await _secure.delete(key: _pwKey(id));
    await _secure.delete(key: _m3uKey(id));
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
    final stripped = _items.map((pl) {
      if (pl.isXtream) return pl.copyWith(password: '');
      return pl.copyWith(m3uUrl: '');
    }).toList();
    await p.setString(_key, Playlist.encode(stripped));
    notifyListeners();
  }
}
