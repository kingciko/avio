import 'dart:async';
import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/channel.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/vod.dart';
import '../../data/sources/epg_provider.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
import '../series/series_detail_screen.dart';
import '../vod/movie_detail_screen.dart';

/// Global search across Live TV, Movies and Series (Xtream). Debounced; results
/// are grouped by type.
class SearchScreen extends StatefulWidget {
  final XtreamSource source;
  const SearchScreen({super.key, required this.source});

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  final _ctrl = TextEditingController();
  Timer? _debounce;
  bool _busy = false;
  List<Channel> _live = const [];
  List<VodItem> _movies = const [];
  List<Series> _series = const [];
  String _query = '';

  void _onChanged(String v) {
    _debounce?.cancel();
    _debounce = Timer(const Duration(milliseconds: 400), () => _run(v.trim()));
  }

  Future<void> _run(String q) async {
    setState(() => _query = q);
    if (q.length < 2) {
      setState(() { _live = const []; _movies = const []; _series = const []; });
      return;
    }
    setState(() => _busy = true);
    try {
      final liveF = widget.source.searchLiveChannels(q);
      final moviesF = widget.source.searchVod(q);
      final seriesF = widget.source.searchSeries(q);
      final live = await liveF;
      final movies = await moviesF;
      final series = await seriesF;
      if (!mounted) return;
      setState(() {
        _live = live;
        _movies = movies;
        _series = series;
      });
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _ctrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final empty = _live.isEmpty && _movies.isEmpty && _series.isEmpty;
    return Scaffold(
      appBar: AppBar(
        titleSpacing: 12,
        title: TextField(
          controller: _ctrl,
          autofocus: true,
          onChanged: _onChanged,
          textInputAction: TextInputAction.search,
          decoration: const InputDecoration(
            hintText: 'Sender, Filme, Serien suchen…',
            border: InputBorder.none,
          ),
        ),
        actions: [
          if (_ctrl.text.isNotEmpty)
            IconButton(
              icon: const Icon(Icons.clear),
              onPressed: () { _ctrl.clear(); _run(''); },
            ),
        ],
      ),
      body: _busy && empty
          ? const Center(child: CircularProgressIndicator())
          : empty
              ? Center(
                  child: Text(
                    _query.length < 2 ? 'Mindestens 2 Zeichen eingeben.' : 'Keine Treffer.',
                    style: const TextStyle(color: Azeyn.textSecondary),
                  ),
                )
              : ListView(
                  padding: const EdgeInsets.symmetric(vertical: 8),
                  children: [
                    if (_live.isNotEmpty) ...[
                      _header('Live TV'),
                      ..._live.map((c) => ListTile(
                            leading: c.logoUrl != null
                                ? Image.network(c.logoUrl!, width: 36, height: 36,
                                    errorBuilder: (_, __, ___) => const Icon(Icons.live_tv))
                                : const Icon(Icons.live_tv),
                            title: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                            trailing: const Icon(Icons.play_arrow),
                            onTap: () => Navigator.of(context).push(MaterialPageRoute(
                              builder: (_) => PlayerScreen(
                                media: MediaRef.live(c),
                                epg: XtreamEpgProvider(widget.source),
                                liveChannel: c,
                              ),
                            )),
                          )),
                    ],
                    if (_movies.isNotEmpty) ...[
                      _header('Filme'),
                      ..._movies.map((m) => ListTile(
                            leading: m.posterUrl != null
                                ? Image.network(m.posterUrl!, width: 36, height: 50, fit: BoxFit.cover,
                                    errorBuilder: (_, __, ___) => const Icon(Icons.movie))
                                : const Icon(Icons.movie),
                            title: Text(m.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                            onTap: () => Navigator.of(context).push(MaterialPageRoute(
                              builder: (_) => MovieDetailScreen(source: widget.source, item: m),
                            )),
                          )),
                    ],
                    if (_series.isNotEmpty) ...[
                      _header('Serien'),
                      ..._series.map((sr) => ListTile(
                            leading: sr.posterUrl != null
                                ? Image.network(sr.posterUrl!, width: 36, height: 50, fit: BoxFit.cover,
                                    errorBuilder: (_, __, ___) => const Icon(Icons.video_library))
                                : const Icon(Icons.video_library),
                            title: Text(sr.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                            onTap: () => Navigator.of(context).push(MaterialPageRoute(
                              builder: (_) => SeriesDetailScreen(source: widget.source, series: sr),
                            )),
                          )),
                    ],
                  ],
                ),
    );
  }

  Widget _header(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 6),
        child: Text(t, style: const TextStyle(fontSize: 13, color: Azeyn.cyan, letterSpacing: 1)),
      );
}
