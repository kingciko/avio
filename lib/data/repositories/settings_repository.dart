import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Simple persisted app settings (playback, boot, language).
class SettingsRepository extends ChangeNotifier {
  SettingsRepository._();
  static final SettingsRepository instance = SettingsRepository._();

  static const _kAutoplay = 'set_autoplay_next';
  static const _kBoot = 'flutter.start_on_boot'; // shared with BootReceiver
  static const _kLang = 'set_language';

  bool autoplayNext = true;
  bool startOnBoot = false;
  String language = 'de';
  bool _loaded = false;
  bool get loaded => _loaded;

  Future<void> load() async {
    final p = await SharedPreferences.getInstance();
    autoplayNext = p.getBool(_kAutoplay) ?? true;
    startOnBoot = p.getBool(_kBoot) ?? false;
    language = p.getString(_kLang) ?? 'de';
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
}
