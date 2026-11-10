import 'package:flutter/material.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/sources/epg_provider.dart';
import '../../data/sources/xtream_source.dart';
import '../epg/epg_screen.dart';
import '../home_hub/home_hub_screen.dart';
import '../livetv/live_tv_screen.dart';
import '../playlists/playlists_screen.dart';
import '../search/search_screen.dart';
import '../series/series_screen.dart';
import '../settings/settings_screen.dart';
import '../vod/vod_screen.dart';
import 'nav_shell.dart';

/// Hub for an Xtream playlist: Home, Live TV, Movies and Series.
class MainShell extends StatefulWidget {
  final XtreamSource source;
  const MainShell({super.key, required this.source});

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> {
  late final List<Widget> _pages = [
    HomeHubScreen(source: widget.source),
    LiveTvScreen(
      repo: IptvRepository(widget.source),
      epg: XtreamEpgProvider(widget.source),
      embedded: true,
    ),
    VodScreen(source: widget.source),
    SeriesScreen(source: widget.source),
  ];

  void _open(Widget screen) {
    Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
  }

  @override
  Widget build(BuildContext context) {
    return NavShell(
      pages: _pages,
      autoHideTabs: const {1},
      destinations: const [
        NavDest(Icons.home, 'Home'),
        NavDest(Icons.live_tv, 'Live'),
        NavDest(Icons.movie, 'Movies'),
        NavDest(Icons.video_library, 'Series'),
      ],
      actions: [
        IconButton(
          tooltip: 'Suche',
          icon: const Icon(Icons.search),
          onPressed: () => _open(SearchScreen(source: widget.source)),
        ),
        IconButton(
          tooltip: 'EPG',
          icon: const Icon(Icons.grid_view_rounded),
          onPressed: () => _open(EpgScreen(source: widget.source)),
        ),
        IconButton(
          tooltip: 'Playlists',
          icon: const Icon(Icons.playlist_play),
          onPressed: () => _open(const PlaylistsScreen()),
        ),
        IconButton(
          tooltip: 'Einstellungen',
          icon: const Icon(Icons.settings_outlined),
          onPressed: () => _open(const SettingsScreen()),
        ),
      ],
    );
  }
}
