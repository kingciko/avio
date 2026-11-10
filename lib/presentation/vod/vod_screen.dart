import 'package:flutter/material.dart';
import '../../data/models/vod.dart';
import '../../data/sources/xtream_source.dart';
import 'movie_detail_screen.dart';
import '../widgets/category_browser.dart';

/// Movie catalogue. Categories + poster grid; selecting a movie opens its
/// detail page (plot, cast, ...) with Play/Resume and Favorite.
class VodScreen extends StatelessWidget {
  final XtreamSource source;
  const VodScreen({super.key, required this.source});

  @override
  Widget build(BuildContext context) {
    return CategoryBrowser<VodItem>(
      title: 'Movies',
      maxCellExtent: 160,
      cellAspectRatio: 2 / 3.4,
      loadCategories: source.vodCategories,
      loadItems: (catId) => source.vodItems(categoryId: catId),
      itemBuilder: (context, m) => PosterCard(
        title: m.name,
        posterUrl: m.posterUrl,
        subtitle: m.rating != null && m.rating!.isNotEmpty ? '★ ${m.rating}' : null,
        onSelect: () => Navigator.of(context).push(
          MaterialPageRoute(builder: (_) => MovieDetailScreen(source: source, item: m)),
        ),
      ),
    );
  }
}
