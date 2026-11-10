import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/channel.dart';
import '../../data/models/media_ref.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/sources/m3u_library.dart';
import '../../data/sources/m3u_source.dart';
import '../home_hub/home_hub_screen.dart';
import '../livetv/live_tv_screen.dart';
import '../player/player_screen.dart';
import '../playlists/playlists_screen.dart';
import '../settings/settings_screen.dart';
import '../widgets/category_browser.dart';
import '../widgets/focusable_card.dart';

/// Shell for an M3U playlist with the same sections as Xtream: Home, Live,
/// Movies and Series. Entries are sorted into sections by [m3uKindOf].
class M3uShell extends StatefulWidget {
  final M3uSource source;
  const M3uShell({super.key, required this.source});

  @override
  State<M3uShell> createState() => _M3uShellState();
}

class _M3uShellState extends State<M3uShell> {
  int _index = 0;
  late final M3uKindSource _live = M3uKindSource(widget.source, M3uKind.live);
  late final M3uKindSource _movies = M3uKindSource(widget.source, M3uKind.movie);
  late final M3uKindSource _series = M3uKindSource(widget.source, M3uKind.series);

  late final List<Widget> _pages = [
    const HomeHubScreen(),
    LiveTvScreen(repo: IptvRepository(_live), embedded: true),
    _M3uMovies(source: _movies),
    _M3uSeriesTab(source: _series),
  ];

  bool _wide(BuildContext context) => MediaQuery.sizeOf(context).width >= 720;

  void _open(Widget screen) {
    Navigator.of(context).push(MaterialPageRoute(builder: (_) => screen));
  }

  @override
  Widget build(BuildContext context) {
    final stack = IndexedStack(index: _index, children: _pages);
    final wide = _wide(context);
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 16,
        title: const AzeynHeader(showClaim: true),
        actions: [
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
      ),
      body: wide
          ? Row(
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
                    NavigationRailDestination(
                        icon: Icon(Icons.video_library), label: Text('Series')),
                  ],
                ),
                const VerticalDivider(width: 1),
                Expanded(child: stack),
              ],
            )
          : stack,
      bottomNavigationBar: wide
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
}

MediaRef _mediaFor(Channel c, String kind, {String? poster}) => MediaRef(
      kind: kind,
      id: c.streamUrl.hashCode.toString(),
      name: c.name,
      streamUrl: c.streamUrl,
      posterUrl: poster ?? c.logoUrl,
    );

class _M3uMovies extends StatelessWidget {
  final M3uKindSource source;
  const _M3uMovies({required this.source});

  @override
  Widget build(BuildContext context) {
    return CategoryBrowser<Channel>(
      title: 'Movies',
      maxCellExtent: 160,
      cellAspectRatio: 2 / 3.4,
      loadCategories: source.categories,
      loadItems: (categoryId) => source.channels(categoryId: categoryId),
      itemBuilder: (context, movie) => PosterCard(
        title: movie.name,
        posterUrl: movie.logoUrl,
        onSelect: () => Navigator.of(context).push(MaterialPageRoute(
          builder: (_) => PlayerScreen(media: _mediaFor(movie, 'movie')),
        )),
      ),
    );
  }
}

class _M3uSeriesTab extends StatelessWidget {
  final M3uKindSource source;
  const _M3uSeriesTab({required this.source});

  @override
  Widget build(BuildContext context) {
    return CategoryBrowser<M3uSeries>(
      title: 'Series',
      maxCellExtent: 160,
      cellAspectRatio: 2 / 3.4,
      loadCategories: source.categories,
      loadItems: (categoryId) => source.series(categoryId: categoryId),
      itemBuilder: (context, series) => PosterCard(
        title: series.name,
        posterUrl: series.posterUrl,
        subtitle: '${series.episodes.length} Folgen',
        onSelect: () => Navigator.of(context).push(MaterialPageRoute(
          builder: (_) => _M3uEpisodesScreen(series: series),
        )),
      ),
    );
  }
}

class _M3uEpisodesScreen extends StatelessWidget {
  final M3uSeries series;
  const _M3uEpisodesScreen({required this.series});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(titleSpacing: 16, title: Text(series.name)),
      body: ListView.builder(
        padding: const EdgeInsets.all(12),
        itemCount: series.episodes.length,
        itemBuilder: (context, i) {
          final episode = series.episodes[i];
          return Padding(
            padding: const EdgeInsets.symmetric(vertical: 3),
            child: FocusableCard(
              autofocus: i == 0,
              onSelect: () => Navigator.of(context).push(MaterialPageRoute(
                builder: (_) => PlayerScreen(
                  media: _mediaFor(episode, 'episode', poster: series.posterUrl),
                ),
              )),
              child: ListTile(
                leading: CircleAvatar(child: Text('${i + 1}')),
                title: Text(episode.name, maxLines: 2, overflow: TextOverflow.ellipsis),
                trailing: const Icon(Icons.play_arrow),
              ),
            ),
          );
        },
      ),
    );
  }
}
