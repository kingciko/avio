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
    HomeHubScreen(source: widget.source),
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
      body: _buildBody(context),
      bottomNavigationBar: _wide(context)
          ? null
          : NavigationBar(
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

  bool _wide(BuildContext context) => MediaQuery.sizeOf(context).width >= 720;

  Widget _buildBody(BuildContext context) {
    final stack = IndexedStack(index: _index, children: _pages);
    if (!_wide(context)) return stack;
    // Tablet / large screens: side navigation rail instead of a bottom bar.
    return Row(
      children: [
        NavigationRail(
          selectedIndex: _index,
          onDestinationSelected: (i) => setState(() => _index = i),
          labelType: NavigationRailLabelType.all,
          backgroundColor: Azeyn.surface,
          indicatorColor: Azeyn.violet.withValues(alpha: 0.22),
          selectedIconTheme: const IconThemeData(color: Azeyn.cyan),
          destinations: const [
            NavigationRailDestination(icon: Icon(Icons.home), label: Text('Home')),
            NavigationRailDestination(icon: Icon(Icons.live_tv), label: Text('Live')),
            NavigationRailDestination(icon: Icon(Icons.movie), label: Text('Movies')),
            NavigationRailDestination(icon: Icon(Icons.video_library), label: Text('Series')),
          ],
        ),
        const VerticalDivider(width: 1),
        Expanded(child: stack),
      ],
    );
  }
}
