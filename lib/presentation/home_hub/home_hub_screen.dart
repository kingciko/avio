import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../core/config.dart';
import '../../data/models/fixture.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/trending_item.dart';
import '../../data/models/vod.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/sources/fixtures_service.dart';
import '../../data/sources/tmdb_service.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
import '../sport/channel_picker.dart';
import '../sport/fixture_tile.dart';
import '../sport/fixtures_screen.dart';
import '../series/series_detail_screen.dart';
import '../vod/movie_detail_screen.dart';
import '../widgets/focusable_card.dart';

/// Landing tab: today's real sports fixtures (each links to a live channel),
/// a TMDB "Trending now" row, and "Continue watching". Rows hide when empty.
class HomeHubScreen extends StatefulWidget {
  final XtreamSource? source;
  final void Function(int tab)? onQuickNav;
  const HomeHubScreen({super.key, this.source, this.onQuickNav});

  @override
  State<HomeHubScreen> createState() => _HomeHubScreenState();
}

class _HomeHubScreenState extends State<HomeHubScreen> {
  Future<List<Fixture>>? _fixtures;
  Future<List<TrendingItem>>? _trending;
  Future<List<VodItem>>? _newMovies;
  Future<List<Series>>? _newSeries;

  @override
  void initState() {
    super.initState();
    if (widget.source != null) {
      _fixtures = FixturesService(
        apiKey: AppConfig.sportsDbKey,
        sports: AppConfig.sportsToday,
      ).today();
      if (AppConfig.hasTmdb) {
        _trending = TmdbService(apiKey: AppConfig.tmdbApiKey).trending();
      }
      _newMovies = widget.source!.vodItems();
      _newSeries = widget.source!.seriesList();
    }
  }

  void _play(MediaRef ref) {
    Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => PlayerScreen(media: ref)),
    );
  }

  Future<void> _openTrending(TrendingItem t) async {
    final src = widget.source;
    if (src == null) return;
    final messenger = ScaffoldMessenger.of(context);
    final navigator = Navigator.of(context);
    messenger.showSnackBar(SnackBar(content: Text('Searching catalogue for "${t.title}"…')));
    try {
      final matches = await src.searchVod(t.title);
      messenger.hideCurrentSnackBar();
      if (matches.isEmpty) {
        messenger.showSnackBar(SnackBar(content: Text('Not in your catalogue: ${t.title}')));
        return;
      }
      navigator.push(MaterialPageRoute(
        builder: (_) => MovieDetailScreen(source: src, item: matches.first),
      ));
    } catch (e) {
      messenger.showSnackBar(SnackBar(content: Text('Search failed: $e')));
    }
  }

  @override
  Widget build(BuildContext context) {
    final lib = LibraryRepository.instance;
    return ListenableBuilder(
      listenable: lib,
      builder: (context, _) {
        final cont = lib.continueWatching;
        return ListView(
          padding: const EdgeInsets.symmetric(vertical: 16),
          children: [
            if (_trending != null) _HeroSection(future: _trending!, onOpen: _openTrending),
            if (widget.onQuickNav != null) _QuickAccess(onNav: widget.onQuickNav!),
            if (_fixtures != null && widget.source != null)
              _FixturesSection(
                future: _fixtures!,
                onTapFixture: (f) => showChannelPicker(context, widget.source!, f),
                onSeeAll: () => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => FixturesScreen(source: widget.source!, fixtures: _fixtures!),
                )),
              ),
            if (_trending != null)
              _TrendingSection(future: _trending!, onOpen: _openTrending),
            if (_newMovies != null)
              _PosterRow<VodItem>(
                title: 'Neu auf VOD',
                future: _newMovies!,
                poster: (m) => m.posterUrl,
                label: (m) => m.name,
                onTap: (m) => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => MovieDetailScreen(source: widget.source!, item: m))),
              ),
            if (_newSeries != null)
              _PosterRow<Series>(
                title: 'Neue Serien',
                future: _newSeries!,
                poster: (sr) => sr.posterUrl,
                label: (sr) => sr.name,
                onTap: (sr) => Navigator.of(context).push(MaterialPageRoute(
                  builder: (_) => SeriesDetailScreen(source: widget.source!, series: sr))),
              ),
            if (cont.isNotEmpty) ...[
              const _SectionTitle('Continue watching'),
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
            if (_fixtures == null && _trending == null && cont.isEmpty)
              const Padding(
                padding: EdgeInsets.all(24),
                child: Text(
                  'Nothing here yet.\nPlay something — your progress shows up here.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Colors.white54),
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
        if (snap.connectionState != ConnectionState.done) {
          return const Padding(
            padding: EdgeInsets.all(20),
            child: Row(children: [
              SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
              SizedBox(width: 12),
              Text('Loading fixtures…', style: TextStyle(color: Colors.white54)),
            ]),
          );
        }
        final all = snap.data ?? const [];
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
                    child: Text('⚽ Today\'s fixtures',
                        style: TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
                  ),
                  TextButton(onPressed: onSeeAll, child: const Text('See all')),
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
                  autofocus: i == 0,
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

class _TrendingSection extends StatelessWidget {
  final Future<List<TrendingItem>> future;
  final ValueChanged<TrendingItem> onOpen;
  const _TrendingSection({required this.future, required this.onOpen});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<TrendingItem>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Padding(
            padding: EdgeInsets.all(20),
            child: Row(children: [
              SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2)),
              SizedBox(width: 12),
              Text('Loading trending…', style: TextStyle(color: Colors.white54)),
            ]),
          );
        }
        final items = snap.data ?? const [];
        if (items.isEmpty) return const SizedBox.shrink();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const _SectionTitle('Trending now'),
            SizedBox(
              height: 210,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                itemCount: items.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (context, i) => _TrendingCard(
                  item: items[i],
                  autofocus: i == 0,
                  onOpen: () => onOpen(items[i]),
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

class _TrendingCard extends StatelessWidget {
  final TrendingItem item;
  final VoidCallback onOpen;
  final bool autofocus;
  const _TrendingCard({required this.item, required this.onOpen, this.autofocus = false});

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 120,
      child: FocusableCard(
        autofocus: autofocus,
        onSelect: onOpen,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(
              child: Stack(
                fit: StackFit.expand,
                children: [
                  ClipRRect(
                    borderRadius: const BorderRadius.vertical(top: Radius.circular(10)),
                    child: item.posterUrl != null
                        ? Image.network(item.posterUrl!, fit: BoxFit.cover,
                            errorBuilder: (_, __, ___) => const ColoredBox(
                                color: Colors.white10, child: Icon(Icons.movie)))
                        : const ColoredBox(color: Colors.white10, child: Icon(Icons.movie)),
                  ),
                  if (item.rating != null)
                    Positioned(
                      top: 4, left: 4,
                      child: Container(
                        padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                        decoration: BoxDecoration(
                            color: Colors.black54, borderRadius: BorderRadius.circular(6)),
                        child: Text('★ ${item.rating!.toStringAsFixed(1)}',
                            style: const TextStyle(fontSize: 11)),
                      ),
                    ),
                  Positioned(
                    top: 4, right: 4,
                    child: Container(
                      padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 2),
                      decoration: BoxDecoration(
                          color: Colors.black54, borderRadius: BorderRadius.circular(6)),
                      child: Text(item.mediaType == 'tv' ? 'TV' : 'Film',
                          style: const TextStyle(fontSize: 10, color: Colors.white70)),
                    ),
                  ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(6),
              child: Text(
                item.year != null ? '${item.title} (${item.year})' : item.title,
                maxLines: 2, overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 12),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _HeroSection extends StatelessWidget {
  final Future<List<TrendingItem>> future;
  final ValueChanged<TrendingItem> onOpen;
  const _HeroSection({required this.future, required this.onOpen});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<TrendingItem>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) return const SizedBox.shrink();
        final items = snap.data ?? const [];
        TrendingItem? hero;
        for (final it in items) {
          if (it.backdropUrl != null) { hero = it; break; }
        }
        if (hero == null) return const SizedBox.shrink();
        final h = hero;
        return Padding(
          padding: const EdgeInsets.fromLTRB(16, 4, 16, 8),
          child: FocusableCard(
            onSelect: () => onOpen(h),
            child: SizedBox(
              height: 200,
              child: Stack(
                fit: StackFit.expand,
                children: [
                  Image.network(h.backdropUrl!, fit: BoxFit.cover,
                      errorBuilder: (_, __, ___) => const ColoredBox(color: Azeyn.surfaceElevated)),
                  DecoratedBox(
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment.centerLeft,
                        end: Alignment.centerRight,
                        colors: [Azeyn.bg.withValues(alpha: 0.92), Azeyn.bg.withValues(alpha: 0.2), Colors.transparent],
                      ),
                    ),
                  ),
                  DecoratedBox(
                    decoration: BoxDecoration(
                      gradient: LinearGradient(
                        begin: Alignment.bottomCenter,
                        end: Alignment.topCenter,
                        colors: [Azeyn.bg.withValues(alpha: 0.9), Colors.transparent],
                        stops: const [0, 0.6],
                      ),
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.all(18),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.end,
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(h.title,
                            maxLines: 2, overflow: TextOverflow.ellipsis,
                            style: const TextStyle(fontSize: 24, fontWeight: FontWeight.w800)),
                        const SizedBox(height: 6),
                        Row(
                          children: [
                            _badge(h.mediaType == 'tv' ? 'Serie' : 'Film'),
                            if (h.year != null) ...[const SizedBox(width: 8), _badge(h.year!)],
                            if (h.rating != null) ...[
                              const SizedBox(width: 8),
                              _badge('★ ${h.rating!.toStringAsFixed(1)}', accent: true),
                            ],
                          ],
                        ),
                        const SizedBox(height: 12),
                        Row(
                          children: [
                            FilledButton.icon(
                              onPressed: () => onOpen(h),
                              icon: const Icon(Icons.play_arrow),
                              label: const Text('Ansehen'),
                            ),
                            const SizedBox(width: 10),
                            OutlinedButton.icon(
                              onPressed: () => onOpen(h),
                              icon: const Icon(Icons.info_outline, size: 18),
                              label: const Text('Details'),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        );
      },
    );
  }

  Widget _badge(String text, {bool accent = false}) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
        decoration: BoxDecoration(
          color: Colors.black.withValues(alpha: 0.4),
          borderRadius: BorderRadius.circular(6),
          border: Border.all(color: (accent ? Azeyn.cyan : Colors.white).withValues(alpha: 0.3)),
        ),
        child: Text(text, style: TextStyle(fontSize: 11, color: accent ? Azeyn.cyan : Colors.white)),
      );
}

class _QuickAccess extends StatelessWidget {
  final void Function(int tab) onNav;
  const _QuickAccess({required this.onNav});

  @override
  Widget build(BuildContext context) {
    final items = [
      (_QA(Icons.live_tv, 'Live TV', 'Sender & EPG', Azeyn.cyan, 1)),
      (_QA(Icons.movie_outlined, 'Filme', 'VOD', Azeyn.violet, 2)),
      (_QA(Icons.video_library_outlined, 'Serien', 'Staffeln', Azeyn.lilac, 3)),
    ];
    return Padding(
      padding: const EdgeInsets.fromLTRB(16, 4, 16, 6),
      child: Row(
        children: [
          for (var i = 0; i < items.length; i++) ...[
            if (i > 0) const SizedBox(width: 12),
            Expanded(child: _QuickCard(item: items[i], onTap: () => onNav(items[i].tab))),
          ],
        ],
      ),
    );
  }
}

class _QA {
  final IconData icon;
  final String title;
  final String subtitle;
  final Color accent;
  final int tab;
  const _QA(this.icon, this.title, this.subtitle, this.accent, this.tab);
}

class _QuickCard extends StatelessWidget {
  final _QA item;
  final VoidCallback onTap;
  const _QuickCard({required this.item, required this.onTap});

  @override
  Widget build(BuildContext context) {
    return FocusableCard(
      onSelect: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
        decoration: BoxDecoration(
          gradient: LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [item.accent.withValues(alpha: 0.22), Azeyn.surface],
          ),
          borderRadius: BorderRadius.circular(Azeyn.radiusCard),
        ),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Icon(item.icon, color: item.accent, size: 24),
            const SizedBox(height: 10),
            Text(item.title,
                maxLines: 1, overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
            Text(item.subtitle,
                maxLines: 1, overflow: TextOverflow.ellipsis,
                style: const TextStyle(fontSize: 11, color: Azeyn.textSecondary)),
          ],
        ),
      ),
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
        if (snap.connectionState != ConnectionState.done) return const SizedBox.shrink();
        final items = (snap.data ?? const []).take(20).toList();
        if (items.isEmpty) return const SizedBox.shrink();
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            _SectionTitle(title),
            SizedBox(
              height: 200,
              child: ListView.separated(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                itemCount: items.length,
                separatorBuilder: (_, __) => const SizedBox(width: 12),
                itemBuilder: (context, i) {
                  final it = items[i];
                  final p = poster(it);
                  return SizedBox(
                    width: 120,
                    child: FocusableCard(
                      autofocus: i == 0,
                      onSelect: () => onTap(it),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Expanded(
                            child: ClipRRect(
                              borderRadius: const BorderRadius.vertical(top: Radius.circular(10)),
                              child: p != null
                                  ? Image.network(p, fit: BoxFit.cover,
                                      errorBuilder: (_, __, ___) => const ColoredBox(
                                          color: Azeyn.surfaceElevated, child: Icon(Icons.movie)))
                                  : const ColoredBox(color: Azeyn.surfaceElevated, child: Icon(Icons.movie)),
                            ),
                          ),
                          Padding(
                            padding: const EdgeInsets.all(6),
                            child: Text(label(it),
                                maxLines: 2, overflow: TextOverflow.ellipsis,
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
        height: 170,
        child: ListView.separated(
          scrollDirection: Axis.horizontal,
          padding: const EdgeInsets.symmetric(horizontal: 16),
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
                  ClipRRect(
                    borderRadius: const BorderRadius.vertical(top: Radius.circular(10)),
                    child: ref.posterUrl != null
                        ? Image.network(ref.posterUrl!, fit: BoxFit.cover,
                            errorBuilder: (_, __, ___) => const ColoredBox(
                                color: Colors.white10, child: Icon(Icons.tv)))
                        : const ColoredBox(color: Colors.white10, child: Icon(Icons.tv)),
                  ),
                  Positioned(
                    top: 2, right: 2,
                    child: IconButton(
                      icon: const Icon(Icons.close, size: 18),
                      style: IconButton.styleFrom(backgroundColor: Colors.black45),
                      onPressed: onRemove,
                    ),
                  ),
                  if (progress != null && progress! > 0)
                    Positioned(
                      left: 0, right: 0, bottom: 0,
                      child: LinearProgressIndicator(
                        value: progress, minHeight: 4, backgroundColor: Colors.black38),
                    ),
                ],
              ),
            ),
            Padding(
              padding: const EdgeInsets.all(6),
              child: Text(ref.name,
                  maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 12)),
            ),
          ],
        ),
      ),
    );
  }
}
