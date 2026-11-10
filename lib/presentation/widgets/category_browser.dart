import 'package:flutter/material.dart';
import '../../data/models/category.dart';
import '../widgets/focusable_card.dart';

const kAllCategory = Category(id: '__all__', name: 'All');

/// Reusable "category rail + content grid" scaffold shared by Live TV, Movies
/// and Series. Loads categories once, caches content per category, and renders
/// a D-pad rail on wide screens / chips on phones. [itemBuilder] draws one cell.
class CategoryBrowser<T> extends StatefulWidget {
  final String title;
  final Future<List<Category>> Function() loadCategories;
  final Future<List<T>> Function(String? categoryId) loadItems;
  final Widget Function(BuildContext, T) itemBuilder;
  final double maxCellExtent;
  final double cellAspectRatio;

  const CategoryBrowser({
    super.key,
    required this.title,
    required this.loadCategories,
    required this.loadItems,
    required this.itemBuilder,
    this.maxCellExtent = 220,
    this.cellAspectRatio = 16 / 10,
  });

  @override
  State<CategoryBrowser<T>> createState() => _CategoryBrowserState<T>();
}

class _CategoryBrowserState<T> extends State<CategoryBrowser<T>> {
  late final Future<List<Category>> _categories = _load();
  final Map<String, Future<List<T>>> _cache = {};
  Category _selected = kAllCategory;

  Future<List<Category>> _load() async {
    final cats = await widget.loadCategories();
    return [kAllCategory, ...cats];
  }

  Future<List<T>> _itemsFor(Category c) => _cache.putIfAbsent(
        c.id,
        () => widget.loadItems(c.id == kAllCategory.id ? null : c.id),
      );

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.of(context).size.width >= 600;
    return FutureBuilder<List<Category>>(
      future: _categories,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Center(child: CircularProgressIndicator());
        }
        if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
        final cats = snap.data ?? const [kAllCategory];
        final grid = _Grid<T>(
          future: _itemsFor(_selected),
          itemBuilder: widget.itemBuilder,
          maxCellExtent: widget.maxCellExtent,
          cellAspectRatio: widget.cellAspectRatio,
        );
        if (!wide) {
          return Column(children: [
            _Chips(categories: cats, selected: _selected, onSelect: (c) => setState(() => _selected = c)),
            Expanded(child: grid),
          ]);
        }
        return Row(children: [
          SizedBox(
            width: 240,
            child: _Rail(categories: cats, selected: _selected, onSelect: (c) => setState(() => _selected = c)),
          ),
          const VerticalDivider(width: 1),
          Expanded(child: grid),
        ]);
      },
    );
  }
}

class _Grid<T> extends StatelessWidget {
  final Future<List<T>> future;
  final Widget Function(BuildContext, T) itemBuilder;
  final double maxCellExtent;
  final double cellAspectRatio;
  const _Grid({
    required this.future,
    required this.itemBuilder,
    required this.maxCellExtent,
    required this.cellAspectRatio,
  });

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<T>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Center(child: CircularProgressIndicator());
        }
        if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
        final items = snap.data ?? const [];
        if (items.isEmpty) return const Center(child: Text('Nothing here.'));
        return GridView.builder(
          padding: const EdgeInsets.all(16),
          gridDelegate: SliverGridDelegateWithMaxCrossAxisExtent(
            maxCrossAxisExtent: maxCellExtent,
            childAspectRatio: cellAspectRatio,
            crossAxisSpacing: 12,
            mainAxisSpacing: 12,
          ),
          itemCount: items.length,
          itemBuilder: (context, i) => itemBuilder(context, items[i]),
        );
      },
    );
  }
}

class _Rail extends StatelessWidget {
  final List<Category> categories;
  final Category selected;
  final ValueChanged<Category> onSelect;
  const _Rail({required this.categories, required this.selected, required this.onSelect});

  @override
  Widget build(BuildContext context) {
    final accent = Theme.of(context).colorScheme.primary;
    return ListView.builder(
      padding: const EdgeInsets.symmetric(vertical: 8),
      itemCount: categories.length,
      itemBuilder: (context, i) {
        final c = categories[i];
        final isSel = c.id == selected.id;
        return Padding(
          padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
          child: FocusableCard(
            autofocus: i == 0,
            onSelect: () => onSelect(c),
            child: Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
              decoration: BoxDecoration(
                color: isSel ? accent.withValues(alpha: 0.18) : null,
                borderRadius: BorderRadius.circular(10),
              ),
              child: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
            ),
          ),
        );
      },
    );
  }
}

class _Chips extends StatelessWidget {
  final List<Category> categories;
  final Category selected;
  final ValueChanged<Category> onSelect;
  const _Chips({required this.categories, required this.selected, required this.onSelect});

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 56,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
        itemCount: categories.length,
        separatorBuilder: (_, __) => const SizedBox(width: 8),
        itemBuilder: (context, i) {
          final c = categories[i];
          return ChoiceChip(
            label: Text(c.name),
            selected: c.id == selected.id,
            onSelected: (_) => onSelect(c),
          );
        },
      ),
    );
  }
}

/// Shared poster cell for movies and series.
class PosterCard extends StatelessWidget {
  final String title;
  final String? posterUrl;
  final String? subtitle;
  final VoidCallback onSelect;
  final bool autofocus;
  const PosterCard({
    super.key,
    required this.title,
    required this.onSelect,
    this.posterUrl,
    this.subtitle,
    this.autofocus = false,
  });

  @override
  Widget build(BuildContext context) {
    return FocusableCard(
      autofocus: autofocus,
      onSelect: onSelect,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Expanded(
            child: ClipRRect(
              borderRadius: const BorderRadius.vertical(top: Radius.circular(10)),
              child: posterUrl != null
                  ? Image.network(posterUrl!, fit: BoxFit.cover,
                      errorBuilder: (_, __, ___) => const ColoredBox(
                          color: Colors.white10, child: Icon(Icons.movie, size: 40)))
                  : const ColoredBox(color: Colors.white10, child: Icon(Icons.movie, size: 40)),
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(6),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(title, maxLines: 1, overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 13)),
                if (subtitle != null)
                  Text(subtitle!, maxLines: 1, overflow: TextOverflow.ellipsis,
                      style: const TextStyle(fontSize: 11, color: Colors.white54)),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
