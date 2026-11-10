import 'package:flutter/material.dart';
import '../../data/models/media_ref.dart';
import '../../data/models/vod.dart';
import '../../data/repositories/library_repository.dart';
import '../../data/sources/xtream_source.dart';
import '../player/player_screen.dart';
import '../widgets/detail_header.dart';
import '../widgets/tmdb_trailer_button.dart';

/// Movie detail page: metadata from get_vod_info, with Play (resume-aware) and
/// Favorite actions.
class MovieDetailScreen extends StatefulWidget {
  final XtreamSource source;
  final VodItem item;
  const MovieDetailScreen({super.key, required this.source, required this.item});

  @override
  State<MovieDetailScreen> createState() => _MovieDetailScreenState();
}

class _MovieDetailScreenState extends State<MovieDetailScreen> {
  late final Future<VodDetail> _future = widget.source.vodInfo(widget.item);
  final _lib = LibraryRepository.instance;

  MediaRef _ref(VodDetail d) => MediaRef(
        kind: 'movie',
        id: d.item.id,
        name: d.item.name,
        streamUrl: d.streamUrl,
        posterUrl: d.item.posterUrl,
      );

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(widget.item.name)),
      body: FutureBuilder<VodDetail>(
        future: _future,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
          final d = snap.data!;
          final ref = _ref(d);
          final resume = _lib.resumeSecondsFor(ref.key);
          return ListView(
            children: [
              DetailHeader(
                title: d.item.name,
                posterUrl: d.item.posterUrl,
                meta: d.meta,
                actions: [
                  FilledButton.icon(
                    autofocus: true,
                    onPressed: () => Navigator.of(context).push(
                      MaterialPageRoute(builder: (_) => PlayerScreen(media: ref)),
                    ),
                    icon: Icon(resume != null ? Icons.play_circle : Icons.play_arrow),
                    label: Text(resume != null ? 'Resume' : 'Play'),
                  ),
                  ListenableBuilder(
                    listenable: _lib,
                    builder: (context, _) {
                      final fav = _lib.isFavorite(ref.key);
                      return OutlinedButton.icon(
                        onPressed: () => _lib.toggleFavorite(ref),
                        icon: Icon(fav ? Icons.favorite : Icons.favorite_border,
                            color: fav ? Colors.redAccent : null),
                        label: Text(fav ? 'Favorited' : 'Favorite'),
                      );
                    },
                  ),
                  TmdbTrailerButton(title: d.item.name, year: d.meta.releaseDate, isTv: false, fallbackId: d.meta.trailerId),
                ],
              ),
              DetailBody(meta: d.meta),
            ],
          );
        },
      ),
    );
  }
}
