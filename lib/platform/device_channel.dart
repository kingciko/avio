import 'package:flutter/services.dart';
import '../core/constants.dart';

/// Dart side of the native MethodChannel. Mirrors the handlers implemented in
/// Android MainActivity.kt. Fire-and-forget calls swallow platform errors so a
/// missing native handler never crashes the UI.
class DeviceChannel {
  static const _ch = MethodChannel(AppInfo.deviceChannel);

  /// Device MAC addresses (eth0/wlan0) – often used as an IPTV device id.
  static Future<Map<String, String>> macAddresses() async {
    final res = await _ch.invokeMapMethod<String, String>('macAddresses');
    return res ?? const {};
  }

  static Future<void> injectKey(String key) =>
      _invoke('injectKeyEvent', {'key': key});

  static Future<void> adjustVolume(String direction) =>
      _invoke('adjustVolume', {'direction': direction});

  static Future<int> mediaPerformanceClass() async =>
      (await _ch.invokeMethod<int>('mediaPerformanceClass')) ?? 0;

  static Future<void> forceCloseApp() => _invoke('forceCloseApp');

  static Future<void> _invoke(String m, [Map<String, dynamic>? a]) async {
    try {
      await _ch.invokeMethod(m, a);
    } on PlatformException {
      // Native handler not available on this build/platform – ignore.
    }
  }
}
