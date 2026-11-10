import 'package:flutter/material.dart';
import 'core/constants.dart';
import 'core/theme.dart';
import 'data/models/playlist.dart';
import 'data/repositories/playlist_repository.dart';
import 'data/repositories/settings_repository.dart';
import 'data/sources/source_factory.dart';
import 'presentation/onboarding/add_playlist_screen.dart';
import 'presentation/shell/m3u_shell.dart';
import 'presentation/shell/main_shell.dart';

class AzeynApp extends StatelessWidget {
  const AzeynApp({super.key});
  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: AppInfo.appName,
      theme: buildTheme(),
      debugShowCheckedModeBanner: false,
      home: const AppRoot(),
    );
  }
}

/// Decides the start destination: onboarding when there are no playlists,
/// otherwise the shell for the default playlist. Rebuilds the shell only when
/// the default playlist actually changes.
class AppRoot extends StatefulWidget {
  const AppRoot({super.key});
  @override
  State<AppRoot> createState() => _AppRootState();
}

class _AppRootState extends State<AppRoot> {
  final _repo = PlaylistRepository.instance;
  String? _builtId;
  Widget? _built;

  @override
  void initState() {
    super.initState();
    _repo.load();
  }

  Widget _launch(Playlist p) {
    final key = '${p.id}#${_repo.reloadToken}';
    if (_builtId == key && _built != null) return _built!;
    _builtId = key;
    if (p.isXtream) {
      _built = MainShell(key: ValueKey(key), source: SourceFactory.xtream(p));
    } else {
      _built = M3uShell(key: ValueKey(key), source: SourceFactory.m3u(p));
    }
    return _built!;
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: Listenable.merge([_repo, SettingsRepository.instance]),
      builder: (context, _) {
        // Settings carry the refresh interval, so wait for them before loading data.
        if (!_repo.loaded || !SettingsRepository.instance.loaded) {
          return const Scaffold(body: Center(child: CircularProgressIndicator()));
        }
        if (_repo.isEmpty) {
          _builtId = null;
          _built = null;
          return const AddPlaylistScreen();
        }
        return _launch(_repo.defaultPlaylist!);
      },
    );
  }
}
