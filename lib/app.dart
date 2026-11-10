import 'package:flutter/material.dart';
import 'core/brand.dart';
import 'core/constants.dart';
import 'core/theme.dart';
import 'data/models/playlist.dart';
import 'data/repositories/iptv_repository.dart';
import 'data/repositories/playlist_repository.dart';
import 'data/sources/source_factory.dart';
import 'presentation/livetv/live_tv_screen.dart';
import 'presentation/onboarding/add_playlist_screen.dart';
import 'presentation/playlists/playlists_screen.dart';
import 'presentation/settings/settings_screen.dart';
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
    if (_builtId == p.id && _built != null) return _built!;
    _builtId = p.id;
    if (p.isXtream) {
      _built = MainShell(source: SourceFactory.xtream(p));
    } else {
      _built = _M3uShell(repo: IptvRepository(SourceFactory.m3u(p)), title: p.name);
    }
    return _built!;
  }

  @override
  Widget build(BuildContext context) {
    return ListenableBuilder(
      listenable: _repo,
      builder: (context, _) {
        if (!_repo.loaded) {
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

/// Minimal shell for an M3U playlist: live TV only (no VOD/series API).
class _M3uShell extends StatelessWidget {
  final IptvRepository repo;
  final String title;
  const _M3uShell({required this.repo, required this.title});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 16,
        title: const AzeynHeader(showClaim: true),
        actions: [
          IconButton(
            tooltip: 'Playlists',
            icon: const Icon(Icons.playlist_play),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => const PlaylistsScreen()),
            ),
          ),
          IconButton(
            tooltip: 'Einstellungen',
            icon: const Icon(Icons.settings_outlined),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => const SettingsScreen()),
            ),
          ),
        ],
      ),
      body: LiveTvScreen(repo: repo, embedded: true),
    );
  }
}
