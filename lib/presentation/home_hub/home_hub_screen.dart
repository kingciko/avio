import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../core/config.dart';
import '../../data/models/fixture.dart';
import '../../data/models/channel.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/vod.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/repositories/settings_repository.dart';
import '../../data/sources/fixtures_service.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
import '../livetv/live_tv_screen.dart';
import '../vod/vod_screen.dart';
import '../series/series_screen.dart';
import '../playlists/playlists_screen.dart';
import '../../data/repositories/iptv_repository.dart';
import '../series/series_detail_screen.dart';
import '../sport/channel_picker.dart';
import '../sport/fixture_tile.dart';
import '../sport/fixtures_screen.dart';
import '../vod/movie_detail_screen.dart';
import '../widgets/app_image.dart';
import '../widgets/focusable_card.dart';

/// Landing tab: continue watching, today's sports fixtures, and the movies and
/// series most recently added to the playlist. Rows hide when empty.
class HomeHubScreen extends StatefulWidget {
  final XtreamSource? source;
  const HomeHubScreen({super.key, this.source});

  @override
  State<HomeHubScreen> createState() => _HomeHubScreenState();
}

class _HomeHubScreenState extends State<HomeHubScreen> {
  static const int _rowLength = 20;

  Future<List<Fixture>>? _fixtures;
  Future<List<VodItem>>? _newMovies;
  Future<List<Channel>>? _livePreview;
  Future<List<Series>>? _newSeries;
  bool _builtSource = false;
  String? _usedSportsKey;

  Future<List<VodItem>> _loadNewMovies(XtreamSource source) async {
    final all = [...await source.vodItems()];
    all.sort((a, b) => b.added.compareTo(a.added));
    return all.take(_rowLength).toList();
  }

  Future<List<Series>> _loadNewSeries(XtreamSource source) async {
    final all = [...await source.seriesList()];
    all.sort((a, b) => b.added.compareTo(a.added));
    return all.take(_rowLength).toList();
  }

  void _syncFutures(SettingsRepository settings) {
    final source = widget.source;
    if (source == null) return;
    if (!_builtSource) {
      _builtSource = true;
      _newMovies = _loadNewMovies(source);
      _livePreview = source.allLiveChannels();
      _newSeries = _loadNewSeries(source);
    }
    final sportsKey = settings.effectiveSportsDbKey;
    if (sportsKey != _usedSportsKey) {
      _usedSportsKey = sportsKey;
      _fixtures = FixturesService(apiKey: sportsKey, sports: AppConfig.sportsToday).today();
    }
  }

  void _play(MediaRef ref) {
    Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => PlayerScreen(media: ref)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final lib = LibraryRepository.instance;
    final settings = SettingsRepository.instance;
    final source = widget.source;
    return ListenableBuilder(
      listenable: Listenable.merge([lib, settings]),
      builder: (context, _) {
        _syncFutures(settings);
        final cont = lib.continueWatching;
        final fixtures = _fixtures;
        final newMovies = _newMovies;
        final newSeries = _newSeries;
        final livePreview = _livePreview;
        return ListView(
          padding: const EdgeInsets.symmetric(vertical: 16),
          children: [
            if (source != null && newMovies != null)
              _FeaturedHero(
                future: newMovies!,
                onPlay: (item) => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => MovieDetailScreen(source: source, item: item),
                )),
              ),
            _QuickAccessRow(
              onLive: () => Navigator.of(context).push(MaterialPageRoute(
                builder: (_) => source == null
                    ? const PlaylistsScreen()
                    : LiveTvScreen(repo: IptvRepository(source), embedded: false),
              )),
              onMovies: () => Navigator.of(context).push(MaterialPageRoute(
                builder: (_) => source == null ? const SizedBox.shrink() : VodScreen(source: source),
              )),
              onSeries: () => Navigator.of(context).push(MaterialPageRoute(
                builder: (_) => source == null ? const SizedBox.shrink() : SeriesScreen(source: source),
              )),
            ),
            if (livePreview != null)
              _LivePreviewRow(future: livePreview),
            if (cont.isNotEmpty) ...[
              const _SectionTitle('Weiterschauen'),
              _Row(children: [
                for (var i = 0; i < cont.length; i++)
                  _Tile(
                    ref: cont[i].ref,
                    progress: cont[i].fraction,
                    autofocus: i == 0,
                    onPlay: () => _play(cont[i].ref),
                    onRemove: () => lib.removeProgress(cont[i].ref.key),
                  ),
              ]),
            ],
            if (fixtures != null && source != null)
              _FixturesSection(
                future: fixtures,
                onTapFixture: (f) => showChannelPicker(context, source, f),
                onSeeAll: () => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => FixturesScreen(source: source, fixtures: fixtures),
                )),
              ),
            if (newMovies != null && source != null)
              _PosterRow<VodItem>(
                title: 'Neu hinzugefügte Filme',
                future: newMovies,
                poster: (m) => m.posterUrl,
                label: (m) => m.name,
                onTap: (m) => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => MovieDetailScreen(source: source, item: m),
                )),
              ),
            if (newSeries != null && source != null)
              _PosterRow<Series>(
                title: 'Neu hinzugefügte Serien',
                future: newSeries,
                poster: (sr) => sr.posterUrl,
                label: (sr) => sr.name,
                onTap: (sr) => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => SeriesDetailScreen(source: source, series: sr),
                )),
              ),
            if (source == null && cont.isEmpty)
              const Padding(
                padding: EdgeInsets.all(24),
                child: Text(
                  'Noch nichts hier.\nSieh dir etwas an – dann kannst du hier weiterschauen.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Azeyn.textSecondary),
                ),
              ),
          ],
        );
      },
    );
  }
}

class _FeaturedHero extends StatelessWidget {
  final Future<List<VodItem>> future;
  final ValueChanged<VodItem> onPlay;
  const _FeaturedHero({required this.future, required this.onPlay});

  @override
  Widget build(BuildContext context) => FutureBuilder<List<VodItem>>(
    future: future,
    builder: (context, snap) {
      final items = snap.data ?? const <VodItem>[];
      if (items.isEmpty) return const SizedBox.shrink();
      final item = items.first;
      return Padding(
        padding: const EdgeInsets.fromLTRB(18, 8, 18, 12),
        child: SizedBox(
          height: MediaQuery.sizeOf(context).width >= 720 ? 300 : 250,
          child: ClipRRect(
            borderRadius: BorderRadius.circular(22),
            child: Stack(fit: StackFit.expand, children: [
              if (item.posterUrl != null)
                AppImage(url: item.posterUrl!, fit: BoxFit.cover,
                  fallback: const ColoredBox(color: Azeyn.surfaceElevated)),
              const DecoratedBox(decoration: BoxDecoration(
                gradient: LinearGradient(begin: Alignment.centerRight, end: Alignment.centerLeft,
                  colors: [Colors.transparent, Color(0xDD080B14), Color(0xFF080B14)]))),
              Padding(
                padding: const EdgeInsets.all(22),
                child: Align(alignment: Alignment.centerLeft,
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 460),
                    child: Column(mainAxisAlignment: MainAxisAlignment.center,
                      crossAxisAlignment: CrossAxisAlignment.start, children: [
                        const Row(mainAxisSize: MainAxisSize.min, children: [
                          Icon(Icons.auto_awesome, color: Azeyn.cyan, size: 16),
                          SizedBox(width: 7),
                          Text('JETZT ENTDECKEN', style: TextStyle(color: Azeyn.cyan,
                            letterSpacing: 1.5, fontSize: 11, fontWeight: FontWeight.w700)),
                        ]),
                        const SizedBox(height: 10),
                        Text(item.name, maxLines: 2, overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 28, height: 1.08,
                            fontWeight: FontWeight.w800)),
                        const SizedBox(height: 8),
                        const Text('Deine Unterhaltung. Deine Auswahl.',
                          style: TextStyle(color: Azeyn.textSecondary)),
                        const SizedBox(height: 18),
                        FilledButton.icon(onPressed: () => onPlay(item),
                          icon: const Icon(Icons.play_arrow_rounded),
                          label: const Text('Jetzt ansehen')),
                      ]),
                  ),
                ),
              ),
            ]),
          ),
        ),
      );
    },
  );
}

class _QuickAccessRow extends StatelessWidget {
  final VoidCallback onLive, onMovies, onSeries;
  const _QuickAccessRow({required this.onLive, required this.onMovies, required this.onSeries});
  @override
  Widget build(BuildContext context) {
    final entries = [
      ('Live TV', 'Sender & EPG', Icons.live_tv_rounded, Azeyn.cyan, onLive),
      ('Filme', 'Deine Mediathek', Icons.movie_creation_outlined, Azeyn.lilac, onMovies),
      ('Serien', 'Staffeln & Folgen', Icons.video_library_outlined, const Color(0xFF638BFF), onSeries),
    ];
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 8, 16, 12),
      child: LayoutBuilder(builder: (context, box) {
        final compact = box.maxWidth < 480;
        return Row(children: [
          for (var i = 0; i < entries.length; i++) ...[
            if (i > 0) const SizedBox(width: 10),
            Expanded(child: InkWell(
              onTap: entries[i].$5,
              borderRadius: BorderRadius.circular(16),
              child: Container(
                padding: EdgeInsets.symmetric(horizontal: compact ? 10 : 16, vertical: 15),
                decoration: BoxDecoration(color: Azeyn.surface,
                  borderRadius: BorderRadius.circular(16),
                  border: Border.all(color: entries[i].$4.withValues(alpha: .32))),
                child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                  Icon(entries[i].$3, color: entries[i].$4, size: 25),
                  const SizedBox(height: 10),
                  Text(entries[i].$1, style: const TextStyle(fontWeight: FontWeight.w700)),
                  if (!compact) Text(entries[i].$2, style: const TextStyle(
                    fontSize: 11, color: Azeyn.textSecondary)),
                ]),
              ),
            )),
          ],
        ]);
      }),
    );
  }
}

class _LivePreviewRow extends StatelessWidget {
  final Future<List<Channel>> future;
  const _LivePreviewRow({required this.future});
  @override
  Widget build(BuildContext context) => FutureBuilder<List<Channel>>(
    future: future,
    builder: (context, snap) {
      final channels = snap.data ?? const <Channel>[];
      if (channels.isEmpty) return const SizedBox.shrink();
      final preview = channels.take(8).toList();
      return Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
        const _SectionTitle('Live TV · Sender entdecken'),
        SizedBox(height: 94, child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 16),
          itemCount: preview.length,
          separatorBuilder: (_, __) => const SizedBox(width: 10),
          itemBuilder: (context, i) {
            final channel = preview[i];
            return Container(width: 190, padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(color: Azeyn.surface,
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: Colors.white.withValues(alpha: .07))),
              child: Row(children: [
                Container(width: 48, height: 48, decoration: BoxDecoration(
                  color: Azeyn.surfaceElevated, borderRadius: BorderRadius.circular(12)),
                  child: channel.logoUrl == null
                    ? const Icon(Icons.live_tv, color: Azeyn.cyan)
                    : ClipRRect(borderRadius: BorderRadius.circular(12),
                        child: AppImage(url: channel.logoUrl!, fit: BoxFit.contain,
                          fallback: const Icon(Icons.live_tv, color: Azeyn.cyan))),
                ),
                const SizedBox(width: 10),
                Expanded(child: Text(channel.name, maxLines: 2,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontWeight: FontWeight.w600))),
              ]),
            );
          },
        )),
      ]);
    },
  );
}

/// Today's fixtures: a header with "See all" and a horizontal preview row.
class _FixturesSection extends StatelessWidget {
  final Future<List<Fixture>> future;
  final ValueChanged<Fixture> onTapFixture;
  final VoidCallback onSeeAll;
  const _FixturesSection({
    required this.future,
    required this.onTapFixture,
    required this.onSeeAll,
  });

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<Fixture>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) return const SizedBox.shrink();
        final all = snap.data ?? const <Fixture>[];
        if (all.isEmpty) return const SizedBox.shrink();
        final preview = all.take(12).toList();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 14, 8, 10),
              child: Row(
                children: [
                  const Expanded(
                    child: Text('Sport heute',
                        style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
                  ),
                  TextButton(onPressed: onSeeAll, child: const Text('Alle')),
                ],
              ),
            ),
            SizedBox(
              height: 128,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                itemCount: preview.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (context, i) => FixtureCard(
                  fixture: preview[i],
                  onTap: () => onTapFixture(preview[i]),
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

class _PosterRow<T> extends StatelessWidget {
  final String title;
  final Future<List<T>> future;
  final String? Function(T) poster;
  final String Function(T) label;
  final void Function(T) onTap;
  const _PosterRow({
    required this.title,
    required this.future,
    required this.poster,
    required this.label,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<T>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _SectionTitle(title),
              const SizedBox(
                height: 60,
                child: Center(child: CircularProgressIndicator(strokeWidth: 2)),
              ),
            ],
          );
        }
        final items = snap.data ?? <T>[];
        if (items.isEmpty) return const SizedBox.shrink();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            _SectionTitle(title),
            SizedBox(
              height: 220,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
                itemCount: items.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (context, i) {
                  final it = items[i];
                  final p = poster(it);
                  return SizedBox(
                    width: 124,
                    child: FocusableCard(
                      onSelect: () => onTap(it),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Expanded(
                            child: p != null
                                ? AppImage(
                                    url: p,
                                    fit: BoxFit.cover,
                                    fallback: const ColoredBox(
                                        color: Azeyn.surfaceElevated, child: Icon(Icons.movie)),
                                  )
                                : const ColoredBox(
                                    color: Azeyn.surfaceElevated, child: Icon(Icons.movie)),
                          ),
                          Padding(
                            padding: const EdgeInsets.all(6),
                            child: Text(label(it),
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 12)),
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          ],
        );
      },
    );
  }
}

class _SectionTitle extends StatelessWidget {
  final String text;
  const _SectionTitle(this.text);

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 14, 16, 10),
        child: Text(text, style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
      );
}

class _Row extends StatelessWidget {
  final List<Widget> children;
  const _Row({required this.children});

  @override
  Widget build(BuildContext context) => SizedBox(
        height: 186,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
          itemCount: children.length,
          separatorBuilder: (_, __) => const SizedBox(width: 12),
          itemBuilder: (context, i) => children[i],
        ),
      );
}

class _Tile extends StatelessWidget {
  final MediaRef ref;
  final double? progress;
  final VoidCallback onPlay;
  final VoidCallback onRemove;
  final bool autofocus;
  const _Tile({
    required this.ref,
    required this.onPlay,
    required this.onRemove,
    this.progress,
    this.autofocus = false,
  });

  @override
  Widget build(BuildContext context) {
    final poster = ref.posterUrl;
    final value = progress;
    return SizedBox(
      width: 130,
      child: FocusableCard(
        autofocus: autofocus,
        onSelect: onPlay,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(
              child: Stack(
                fit: StackFit.expand,
                children: [
                  poster != null
                      ? AppImage(
                          url: poster,
                          fit: BoxFit.cover,
                          fallback: const ColoredBox(
                              color: Azeyn.surfaceElevated, child: Icon(Icons.tv)),
                        )
                      : const ColoredBox(color: Azeyn.surfaceElevated, child: Icon(Icons.tv)),
                  Positioned(
                    top: 2,
                    right: 2,
                    child: ExcludeFocus(
                      child: IconButton(
                        icon: const Icon(Icons.close, size: 18),
                        style: IconButton.styleFrom(backgroundColor: Colors.black45),
                        onPressed: onRemove,
                      ),
                    ),
                  ),
                  if (value != null && value > 0)
                    Positioned(
                      left: 0,
                      right: 0,
                      bottom: 0,
                      child: LinearProgressIndicator(
                          value: value, minHeight: 4, backgroundColor: Colors.black38),
                    ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(6),
              child: Text(ref.name,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 12)),
            ),
          ],
        ),
      ),
    );
  }
}
