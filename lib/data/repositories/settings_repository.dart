import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';
import '../../core/config.dart';

/// Simple persisted app settings (playback, boot, language).
class SettingsRepository extends ChangeNotifier {
  SettingsRepository._();
  static final SettingsRepository instance = SettingsRepository._();

  static const _kAutoplay = 'set_autoplay_next';
  static const _kBoot = 'flutter.start_on_boot'; // shared with BootReceiver
  static const _kLang = 'set_language';
  static const _kTmdb = 'set_tmdb_key';
  static const _kSports = 'set_sportsdb_key';
  static const _kRefresh = 'set_refresh_mode';

  bool autoplayNext = true;
  bool startOnBoot = false;
  String language = 'de';
  String tmdbKey = '';
  String sportsDbKey = '';

  /// How often playlist data is reloaded: 'daily', 'weekly' or 'manual'.
  String refreshMode = 'daily';
  bool _loaded = false;
  bool get loaded => _loaded;

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    autoplayNext = p.getBool(_kAutoplay) ?? true;
    startOnBoot = p.getBool(_kBoot) ?? false;
    language = p.getString(_kLang) ?? 'de';
    tmdbKey = p.getString(_kTmdb) ?? '';
    sportsDbKey = p.getString(_kSports) ?? '';
    refreshMode = p.getString(_kRefresh) ?? 'daily';
    _loaded = true;
    notifyListeners();
  }

  Future<void> setAutoplayNext(bool v) async {
    autoplayNext = v;
    notifyListeners();
    (await SharedPreferences.getInstance()).setBool(_kAutoplay, v);
  }

  Future<void> setStartOnBoot(bool v) async {
    startOnBoot = v;
    notifyListeners();
    (await SharedPreferences.getInstance()).setBool(_kBoot, v);
  }

  Future<void> setLanguage(String code) async {
    language = code;
    notifyListeners();
    (await SharedPreferences.getInstance()).setString(_kLang, code);
  }

  Future<void> setTmdbKey(String v) async {
    tmdbKey = v.trim();
    notifyListeners();
    (await SharedPreferences.getInstance()).setString(_kTmdb, tmdbKey);
  }

  Future<void> setSportsDbKey(String v) async {
    sportsDbKey = v.trim();
    notifyListeners();
    (await SharedPreferences.getInstance()).setString(_kSports, sportsDbKey);
  }

  Future<void> setRefreshMode(String mode) async {
    refreshMode = mode;
    notifyListeners();
    (await SharedPreferences.getInstance()).setString(_kRefresh, mode);
  }

  /// Maximum age of cached playlist data; null means "only refresh manually".
  Duration? get refreshMaxAge {
    switch (refreshMode) {
      case 'weekly':
        return const Duration(days: 7);
      case 'manual':
        return null;
      default:
        return const Duration(hours: 24);
    }
  }

  /// In-app key wins; otherwise the build-time --dart-define value.
  String get effectiveTmdbKey => tmdbKey.isNotEmpty ? tmdbKey : AppConfig.tmdbApiKey;
  String get effectiveSportsDbKey =>
      sportsDbKey.isNotEmpty ? sportsDbKey : AppConfig.sportsDbKey;
}
