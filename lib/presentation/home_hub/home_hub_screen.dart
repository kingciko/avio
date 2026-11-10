import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../core/config.dart';
import '../../data/models/fixture.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/vod.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/repositories/settings_repository.dart';
import '../../data/sources/fixtures_service.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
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
        return ListView(
          padding: const EdgeInsets.symmetric(vertical: 16),
          children: [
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
