import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/sources/epg_provider.dart';
import '../../data/sources/xtream_source.dart';
import '../home_hub/home_hub_screen.dart';
import '../playlists/playlists_screen.dart';
import '../epg/epg_screen.dart';
import '../search/search_screen.dart';
import '../settings/settings_screen.dart';
import '../livetv/live_tv_screen.dart';
import '../series/series_screen.dart';
import '../vod/vod_screen.dart';

/// Post-login hub for an Xtream session: Live TV, Movies and Series tabs.
/// Each tab is kept alive so switching back preserves scroll/selection.
class MainShell extends StatefulWidget {
  final XtreamSource source;
  const MainShell({super.key, required this.source});

  @override
  State<MainShell> createState() => _MainShellState();
}

class _MainShellState extends State<MainShell> {
  int _index = 0;
  late final List<Widget> _pages = [
    HomeHubScreen(source: widget.source, onQuickNav: (i) => setState(() => _index = i)),
    LiveTvScreen(
      repo: IptvRepository(widget.source),
      epg: XtreamEpgProvider(widget.source),
      embedded: true,
    ),
    VodScreen(source: widget.source),
    SeriesScreen(source: widget.source),
  ];

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 16,
        title: const AzeynHeader(showClaim: true),
        actions: [
          IconButton(
            tooltip: 'Suche',
            icon: const Icon(Icons.search),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => SearchScreen(source: widget.source)),
            ),
          ),
          IconButton(
            tooltip: 'EPG',
            icon: const Icon(Icons.grid_view_rounded),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => EpgScreen(source: widget.source)),
            ),
          ),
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
      body: IndexedStack(index: _index, children: _pages),
      bottomNavigationBar: NavigationBar(
        selectedIndex: _index,
        onDestinationSelected: (i) => setState(() => _index = i),
        destinations: const [
          NavigationDestination(icon: Icon(Icons.home), label: 'Home'),
          NavigationDestination(icon: Icon(Icons.live_tv), label: 'Live'),
          NavigationDestination(icon: Icon(Icons.movie), label: 'Movies'),
          NavigationDestination(icon: Icon(Icons.video_library), label: 'Series'),
        ],
      ),
    );
  }
}
