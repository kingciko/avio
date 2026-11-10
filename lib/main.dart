import 'package:flutter/widgets.dart';
import 'package:media_kit/media_kit.dart';
import 'data/repositories/library_repository.dart';
import 'data/repositories/playlist_repository.dart';
import 'data/repositories/settings_repository.dart';
import 'app.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  MediaKit.ensureInitialized(); // registers the native video backend
  LibraryRepository.instance.load(); // restore favorites + continue watching
  PlaylistRepository.instance.load(); // restore saved playlists
  SettingsRepository.instance.load(); // restore settings
  runApp(const AzeynApp());
}
