import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/category.dart';
import '../../data/models/channel.dart';
import '../../data/models/epg_entry.dart';
import '../../data/repositories/iptv_repository.dart';
import '../../data/sources/epg_provider.dart';
import '../player/live_player_screen.dart';
import '../widgets/focusable_card.dart';
import '../widgets/app_image.dart';

/// Sentinel category meaning "no filter".
const _allCategory = Category(id: '__all__', name: 'All');

/// Live TV browser: groups on the left, channels as a list on the right. Each
/// channel row shows what is on right now (when the playlist has EPG data).
/// Moving onto a group with the remote shows its channels immediately.
class LiveTvScreen extends StatefulWidget {
  final IptvRepository repo;
  final EpgProvider? epg;
  final bool embedded;
  const LiveTvScreen({super.key, required this.repo, this.epg, this.embedded = false});

  @override
  State<LiveTvScreen> createState() => _LiveTvScreenState();
}

class _LiveTvScreenState extends State<LiveTvScreen> {
  late final Future<List<Category>> _categories = _loadCategories();
  Category _selected = _allCategory;

  final Map<String, Future<List<Channel>>> _channelCache = {};
  final Map<String, Future<List<EpgEntry>>> _epgCache = {};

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

  Future<List<EpgEntry>>? _epgFor(Channel c) {
    final epg = widget.epg;
    if (epg == null) return null;
    return _epgCache.putIfAbsent(c.id, () => epg.around(c));
  }

  void _select(Category c) {
    if (c.id == _selected.id) return;
    setState(() => _selected = c);
  }

  void _openPlayer(List<Channel> channels, int index) {
    Navigator.of(context).push(MaterialPageRoute(
      builder: (_) => LivePlayerScreen(
        channels: channels,
        index: index,
        epg: widget.epg,
        repo: widget.repo,
        category: _selected.id == _allCategory.id ? null : _selected,
      ),
    ));
  }

  @override
  Widget build(BuildContext context) {
    final wide = MediaQuery.sizeOf(context).width >= 600;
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
        final list = _ChannelList(
          key: ValueKey(_selected.id),
          future: _channelsFor(_selected),
          epgFor: _epgFor,
          onOpen: _openPlayer,
        );
        if (!wide) {
          return Column(
            children: [
              _CategoryChips(categories: cats, selected: _selected, onSelect: _select),
              Expanded(child: list),
            ],
          );
        }
        return Row(
          children: [
            SizedBox(
              width: 280,
              child: _CategoryRail(categories: cats, selected: _selected, onSelect: _select),
            ),
            const VerticalDivider(width: 1),
            Expanded(child: list),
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

/// Group list. Focusing a group selects it right away. When focus enters the
/// list from outside it is sent to the selected group first, so moving left
/// from the channels does not switch groups by accident.
class _CategoryRail extends StatefulWidget {
  final List<Category> categories;
  final Category selected;
  final ValueChanged<Category> onSelect;
  const _CategoryRail({required this.categories, required this.selected, required this.onSelect});

  @override
  State<_CategoryRail> createState() => _CategoryRailState();
}

class _CategoryRailState extends State<_CategoryRail> {
  // One persistent node per group. Swapping nodes on the focused row would
  // drop focus, which made the cursor jump away and left rows highlighted.
  final Map<String, FocusNode> _nodes = {};

  FocusNode _nodeFor(String id) => _nodes.putIfAbsent(id, () => FocusNode(debugLabel: 'group-$id'));
  bool _hadFocus = false;
  bool _redirecting = false;

  @override
  void dispose() {
    for (final n in _nodes.values) {
      n.dispose();
    }
    super.dispose();
  }

  void _onRailFocusChange(bool hasFocus) {
    if (hasFocus && !_hadFocus) {
      _redirecting = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (!mounted) return;
        final node = _nodes[widget.selected.id];
        if (node != null && node.context != null) node.requestFocus();
        _redirecting = false;
      });
    }
    _hadFocus = hasFocus;
  }

  void _onItemFocus(Category c) {
    Future.microtask(() {
      if (mounted && !_redirecting) widget.onSelect(c);
    });
  }

  @override
  Widget build(BuildContext context) {
    return Focus(
      canRequestFocus: false,
      skipTraversal: true,
      onFocusChange: _onRailFocusChange,
      child: ListView.builder(
        padding: const EdgeInsets.symmetric(vertical: 8),
        itemCount: widget.categories.length,
        itemBuilder: (context, i) {
          final c = widget.categories[i];
          final isSel = c.id == widget.selected.id;
          return Padding(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
            child: FocusableCard(
              scaleOnFocus: false,
              focusNode: _nodeFor(c.id),
              onFocus: () => _onItemFocus(c),
              onSelect: () => widget.onSelect(c),
              child: Container(
                padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
                color: isSel ? Azeyn.violet.withValues(alpha: 0.28) : null,
                child: Row(
                  children: [
                    Icon(isSel ? Icons.folder_open : Icons.folder,
                        size: 18, color: isSel ? Azeyn.cyan : Azeyn.textSecondary),
                    const SizedBox(width: 10),
                    Expanded(
                      child: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                    ),
                  ],
                ),
              ),
            ),
          );
        },
      ),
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

class _ChannelList extends StatelessWidget {
  final Future<List<Channel>> future;
  final Future<List<EpgEntry>>? Function(Channel) epgFor;
  final void Function(List<Channel> channels, int index) onOpen;
  const _ChannelList({
    super.key,
    required this.future,
    required this.epgFor,
    required this.onOpen,
  });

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
        final channels = snap.data ?? const <Channel>[];
        if (channels.isEmpty) {
          return const Center(child: Text('Keine Sender in dieser Gruppe.'));
        }
        return ListView.builder(
          padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
          itemCount: channels.length,
          itemBuilder: (context, i) {
            final c = channels[i];
            return Padding(
              padding: const EdgeInsets.symmetric(vertical: 3),
              child: FocusableCard(
                scaleOnFocus: false,
                onSelect: () => onOpen(channels, i),
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  child: Row(
                    children: [
                      SizedBox(
                        width: 44,
                        child: Text('${i + 1}',
                            style: const TextStyle(color: Azeyn.textSecondary, fontSize: 13)),
                      ),
                      SizedBox(
                        width: 48,
                        height: 48,
                        child: c.logoUrl != null
                            ? AppImage(url: c.logoUrl!, fit: BoxFit.contain, fallback: const Icon(Icons.tv))
                            : const Icon(Icons.tv),
                      ),
                      const SizedBox(width: 14),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Text(c.name,
                                maxLines: 1,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
                            _NowLine(future: epgFor(c)),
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
      },
    );
  }
}

/// "On now" line with progress for a channel row.
class _NowLine extends StatelessWidget {
  final Future<List<EpgEntry>>? future;
  const _NowLine({required this.future});

  @override
  Widget build(BuildContext context) {
    final f = future;
    if (f == null) return const SizedBox.shrink();
    return FutureBuilder<List<EpgEntry>>(
      future: f,
      builder: (context, snap) {
        final now = DateTime.now().toUtc();
        final current = (snap.data ?? const <EpgEntry>[]).nowAt(now);
        if (current == null) {
          return const Padding(
            padding: EdgeInsets.only(top: 3),
            child: Text('Keine Programminfo',
                style: TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
          );
        }
        final total = current.stop.difference(current.start).inSeconds;
        final done = now.difference(current.start).inSeconds;
        final double fraction = total > 0 ? (done / total).clamp(0.0, 1.0).toDouble() : 0.0;
        return Padding(
          padding: const EdgeInsets.only(top: 3),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisSize: MainAxisSize.min,
            children: [
              Text(current.title,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
              const SizedBox(height: 4),
              LinearProgressIndicator(
                value: fraction,
                minHeight: 3,
                backgroundColor: Colors.white12,
              ),
            ],
          ),
        );
      },
    );
  }
}
