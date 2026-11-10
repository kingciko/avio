import 'package:flutter/material.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/vod.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
import '../widgets/detail_header.dart';
import '../widgets/tmdb_trailer_button.dart';
import '../widgets/focusable_card.dart';

/// Loads a series' seasons/episodes and lets the user pick a season and play an
/// episode. Season picker on the left, episode list on the right.
class SeriesDetailScreen extends StatefulWidget {
  final XtreamSource source;
  final Series series;
  const SeriesDetailScreen({super.key, required this.source, required this.series});

  @override
  State<SeriesDetailScreen> createState() => _SeriesDetailScreenState();
}

class _SeriesDetailScreenState extends State<SeriesDetailScreen> {
  late final Future<SeriesDetail> _future = widget.source.seriesInfo(widget.series);
  int? _season;

  void _play(Episode e) {
    final media = MediaRef(
      kind: 'episode',
      id: e.id,
      name: '${widget.series.name} · S${e.season}E${e.episode}',
      streamUrl: widget.source.episodeUrl(e.id, e.ext),
      posterUrl: widget.series.posterUrl,
    );
    Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => PlayerScreen(media: media)),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(widget.series.name)),
      body: FutureBuilder<SeriesDetail>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
          final detail = snap.data!;
          final seasons = detail.seasonNumbers;
          if (seasons.isEmpty) {
            return const Center(child: Text('No episodes found.'));
          }
          final season = _season ?? seasons.first;
          final episodes = detail.seasons[season] ?? const [];
          final seasonEpisodes = Row(
            children: [
              SizedBox(
                width: 160,
                child: ListView.builder(
                  padding: const EdgeInsets.all(8),
                  itemCount: seasons.length,
                  itemBuilder: (context, i) {
                    final s = seasons[i];
                    final sel = s == season;
                    return Padding(
                      padding: const EdgeInsets.symmetric(vertical: 2),
                      child: FocusableCard(
                        autofocus: i == 0,
                        onSelect: () => setState(() => _season = s),
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                          decoration: BoxDecoration(
                            color: sel
                                ? Theme.of(context).colorScheme.primary.withValues(alpha: 0.18)
                                : null,
                            borderRadius: BorderRadius.circular(10),
                          ),
                          child: Text('Season $s'),
                        ),
                      ),
                    );
                  },
                ),
              ),
              const VerticalDivider(width: 1),
              Expanded(
                child: ListView.builder(
                  padding: const EdgeInsets.all(8),
                  itemCount: episodes.length,
                  itemBuilder: (context, i) {
                    final e = episodes[i];
                    return Padding(
                      padding: const EdgeInsets.symmetric(vertical: 2),
                      child: FocusableCard(
                        onSelect: () => _play(e),
                        child: ListTile(
                          leading: CircleAvatar(child: Text('${e.episode}')),
                          title: Text(e.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                          trailing: const Icon(Icons.play_arrow),
                        ),
                      ),
                    );
                  },
                ),
              ),
            ],
          );
          return ListView(
            children: [
              DetailHeader(
                title: widget.series.name,
                posterUrl: widget.series.posterUrl,
                meta: detail.meta,
                actions: [
                  TmdbTrailerButton(title: widget.series.name, year: detail.meta.releaseDate, isTv: true, fallbackId: detail.meta.trailerId),
                ],
              ),
              DetailBody(meta: detail.meta),
              const Divider(height: 1),
              SizedBox(height: 420, child: seasonEpisodes),
            ],
          );
        },
      ),
    );
  }
}
