import 'package:flutter/material.dart';
import '../../data/models/category.dart';
import '../../data/models/channel.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/models/media_ref.dart';
import '../../data/sources/epg_provider.dart';
import '../player/player_screen.dart';
import '../widgets/focusable_card.dart';

/// Sentinel category meaning "no filter".
const _allCategory = Category(id: '__all__', name: 'All');

/// Live TV browser: a category rail on the left (D-pad navigable) and a
/// channel grid on the right that reloads when the category changes.
/// On narrow screens the rail becomes a horizontal chip bar.
class LiveTvScreen extends StatefulWidget {
  final IptvRepository repo;
  final EpgProvider? epg;
  final bool embedded;
  const LiveTvScreen({super.key, required this.repo, this.epg, this.embedded = false});

  @override
  State<LiveTvScreen> createState() => _LiveTvScreenState();
}

class _LiveTvScreenState extends State<LiveTvScreen> {
  late Future<List<Category>> _categories = _loadCategories();
  Category _selected = _allCategory;

  // Cache channel lists per category id so re-selecting is instant.
  final Map<String, Future<List<Channel>>> _channelCache = {};

  Future<List<Category>> _loadCategories() async {
    final cats = await widget.repo.categories();
    return [_allCategory, ...cats];
  }

  Future<List<Channel>> _channelsFor(Category c) {
    return _channelCache.putIfAbsent(
      c.id,
      () => widget.repo.channels(categoryId: c.id == _allCategory.id ? null : c.id),
    );
  }

  void _select(Category c) {
    if (c.id == _selected.id) return;
    setState(() => _selected = c);
  }

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.of(context).size.width >= 600;
    final body = FutureBuilder<List<Category>>(
        future: _categories,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) {
            return Center(child: Text('Error: ${snap.error}'));
          }
          final cats = snap.data ?? const [_allCategory];
          final grid = _ChannelGrid(
            future: _channelsFor(_selected),
            epg: widget.epg,
          );
          if (!wide) {
            return Column(
              children: [
                _CategoryChips(categories: cats, selected: _selected, onSelect: _select),
                Expanded(child: grid),
              ],
            );
          }
          return Row(
            children: [
              SizedBox(
                width: 240,
                child: _CategoryRail(categories: cats, selected: _selected, onSelect: _select),
              ),
              const VerticalDivider(width: 1),
              Expanded(child: grid),
            ],
          );
        },
    );
    if (widget.embedded) return body;
    return Scaffold(
      appBar: AppBar(title: Text('Live TV · ${_selected.name}')),
      body: body,
    );
  }
}

class _CategoryRail extends StatelessWidget {
  final List<Category> categories;
  final Category selected;
  final ValueChanged<Category> onSelect;
  const _CategoryRail({required this.categories, required this.selected, required this.onSelect});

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
              child: Row(
                children: [
                  Icon(isSel ? Icons.folder_open : Icons.folder, size: 18,
                      color: isSel ? accent : Colors.white54),
                  const SizedBox(width: 10),
                  Expanded(child: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis)),
                ],
              ),
            ),
          ),
        );
      },
    );
  }
}

class _CategoryChips extends StatelessWidget {
  final List<Category> categories;
  final Category selected;
  final ValueChanged<Category> onSelect;
  const _CategoryChips({required this.categories, required this.selected, required this.onSelect});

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

class _ChannelGrid extends StatelessWidget {
  final Future<List<Channel>> future;
  final EpgProvider? epg;
  const _ChannelGrid({required this.future, required this.epg});

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<List<Channel>>(
      future: future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const Center(child: CircularProgressIndicator());
        }
        if (snap.hasError) {
          return Center(child: Text('Error: ${snap.error}'));
        }
        final channels = snap.data ?? const [];
        if (channels.isEmpty) {
          return const Center(child: Text('No channels in this category.'));
        }
        return GridView.builder(
          padding: const EdgeInsets.all(16),
          gridDelegate: const SliverGridDelegateWithMaxCrossAxisExtent(
            maxCrossAxisExtent: 220,
            childAspectRatio: 16 / 10,
            crossAxisSpacing: 12,
            mainAxisSpacing: 12,
          ),
          itemCount: channels.length,
          itemBuilder: (context, i) {
            final c = channels[i];
            return FocusableCard(
              autofocus: i == 0,
              onSelect: () => Navigator.of(context).push(
                MaterialPageRoute(builder: (_) => PlayerScreen(media: MediaRef.live(c), epg: epg, liveChannel: c)),
              ),
              child: Padding(
                padding: const EdgeInsets.all(8),
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    if (c.logoUrl != null)
                      Expanded(child: Image.network(c.logoUrl!, fit: BoxFit.contain,
                          errorBuilder: (_, __, ___) => const Icon(Icons.tv, size: 40)))
                    else
                      const Expanded(child: Icon(Icons.tv, size: 40)),
                    const SizedBox(height: 6),
                    Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                  ],
                ),
              ),
            );
          },
        );
      },
    );
  }
}
