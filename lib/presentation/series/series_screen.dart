import 'package:flutter/material.dart';
import '../../data/models/vod.dart';
import '../../data/sources/xtream_source.dart';
import '../widgets/category_browser.dart';
import 'series_detail_screen.dart';

/// Series catalogue. Selecting a series opens its seasons/episodes.
class SeriesScreen extends StatelessWidget {
  final XtreamSource source;
  const SeriesScreen({super.key, required this.source});

  @override
  Widget build(BuildContext context) {
    return CategoryBrowser<Series>(
      title: 'Series',
      maxCellExtent: 160,
      cellAspectRatio: 2 / 3.4,
      loadCategories: source.seriesCategories,
      loadItems: (catId) => source.seriesList(categoryId: catId),
      itemBuilder: (context, s) => PosterCard(
        title: s.name,
        posterUrl: s.posterUrl,
        onSelect: () => Navigator.of(context).push(
          MaterialPageRoute(builder: (_) => SeriesDetailScreen(source: source, series: s)),
        ),
      ),
    );
  }
}
