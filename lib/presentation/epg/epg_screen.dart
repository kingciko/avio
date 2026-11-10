import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/channel.dart';
import '../../data/models/category.dart';
import '../../data/models/epg_entry.dart';
import '../../data/sources/epg_provider.dart';
import '../../data/sources/xtream_source.dart';
import '../../data/repositories/iptv_repository.dart';
import '../player/live_player_screen.dart';

typedef _Row = ({Channel channel, List<EpgEntry> guide});

/// EPG: one row per channel with a horizontal programme timeline. The current
/// programme is highlighted. Tapping a channel plays it live. A category picker
/// limits how many channels are loaded (EPG is per-channel and network-heavy).
class EpgScreen extends StatefulWidget {
  final XtreamSource source;
  const EpgScreen({super.key, required this.source});

  @override
  State<EpgScreen> createState() => _EpgScreenState();
}

class _EpgScreenState extends State<EpgScreen> {
  late final Future<List<Category>> _categories = widget.source.categories();
  Category? _selected;
  Future<List<_Row>>? _rows;

  @override
  void initState() {
    super.initState();
    _categories.then((cats) {
      if (cats.isNotEmpty && mounted) _select(cats.first);
    });
  }

  void _select(Category c) {
    setState(() {
      _selected = c;
      _rows = _load(c);
    });
  }

  Future<List<_Row>> _load(Category c) async {
    final channels = (await widget.source.channels(categoryId: c.id)).take(25).toList();
    final epg = XtreamEpgProvider(widget.source);
    final rows = <_Row>[];
    for (var i = 0; i < channels.length; i += 6) {
      final batch = channels.skip(i).take(6);
      final guides = await Future.wait(batch.map((ch) async {
        final g = await epg.around(ch);
        g.sort((a, b) => a.start.compareTo(b.start));
        return (channel: ch, guide: g);
      }));
      rows.addAll(guides);
    }
    return rows;
  }

  void _play(Channel c) {
    Navigator.of(context).push(MaterialPageRoute(
      builder: (_) => LivePlayerScreen(
        channels: [c],
        index: 0,
        epg: XtreamEpgProvider(widget.source),
        repo: IptvRepository(widget.source),
      ),
    ));
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(titleSpacing: 16, title: const Text('EPG')),
      body: Column(
        children: [
          SizedBox(
            height: 52,
            child: FutureBuilder<List<Category>>(
              future: _categories,
              builder: (context, snap) {
                final cats = snap.data ?? const [];
                if (cats.isEmpty) return const SizedBox.shrink();
                return ListView.separated(
                  scrollDirection: Axis.horizontal,
                  padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
                  itemCount: cats.length,
                  separatorBuilder: (_, __) => const SizedBox(width: 8),
                  itemBuilder: (context, i) => ChoiceChip(
                    label: Text(cats[i].name),
                    selected: _selected?.id == cats[i].id,
                    onSelected: (_) => _select(cats[i]),
                  ),
                );
              },
            ),
          ),
          const Divider(height: 1),
          Expanded(
            child: _rows == null
                ? const Center(child: Text('Kategorie wählen', style: TextStyle(color: Azeyn.textSecondary)))
                : FutureBuilder<List<_Row>>(
                    future: _rows,
                    builder: (context, snap) {
                      if (snap.connectionState != ConnectionState.done) {
                        return const Center(child: CircularProgressIndicator());
                      }
                      if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
                      final rows = snap.data ?? const [];
                      if (rows.isEmpty) return const Center(child: Text('Keine Sender.'));
                      return ListView.separated(
                        padding: const EdgeInsets.symmetric(vertical: 8),
                        itemCount: rows.length,
                        separatorBuilder: (_, __) => const Divider(height: 1),
                        itemBuilder: (context, i) => _EpgRow(row: rows[i], onPlay: () => _play(rows[i].channel)),
                      );
                    },
                  ),
          ),
        ],
      ),
    );
  }
}

class _EpgRow extends StatelessWidget {
  final _Row row;
  final VoidCallback onPlay;
  const _EpgRow({required this.row, required this.onPlay});

  String _t(DateTime d) {
    final l = d.toLocal();
    return '${l.hour.toString().padLeft(2, '0')}:${l.minute.toString().padLeft(2, '0')}';
  }

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now().toUtc();
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // fixed channel column
          InkWell(
            onTap: onPlay,
            borderRadius: BorderRadius.circular(10),
            child: SizedBox(
              width: 120,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(12, 4, 8, 4),
                child: Row(
                  children: [
                    row.channel.logoUrl != null
                        ? Image.network(row.channel.logoUrl!, width: 28, height: 28,
                            errorBuilder: (_, __, ___) => const Icon(Icons.live_tv, size: 20))
                        : const Icon(Icons.live_tv, size: 20),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(row.channel.name,
                          maxLines: 2, overflow: TextOverflow.ellipsis,
                          style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                    ),
                  ],
                ),
              ),
            ),
          ),
          // programmes
          Expanded(
            child: row.guide.isEmpty
                ? const Padding(
                    padding: EdgeInsets.all(8),
                    child: Text('Keine EPG-Daten', style: TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
                  )
                : SizedBox(
                    height: 56,
                    child: ListView.separated(
                      scrollDirection: Axis.horizontal,
                      itemCount: row.guide.length,
                      separatorBuilder: (_, __) => const SizedBox(width: 8),
                      itemBuilder: (context, i) {
                        final e = row.guide[i];
                        final live = e.isNowAt(now);
                        return Container(
                          width: 150,
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                          decoration: BoxDecoration(
                            color: live ? Azeyn.violet.withValues(alpha: 0.18) : Azeyn.surface,
                            borderRadius: BorderRadius.circular(10),
                            border: Border.all(
                              color: live ? Azeyn.cyan : Colors.white.withValues(alpha: 0.07),
                              width: live ? 1.5 : 1,
                            ),
                          ),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            mainAxisAlignment: MainAxisAlignment.center,
                            children: [
                              Text('${_t(e.start)} – ${_t(e.stop)}',
                                  style: TextStyle(fontSize: 10, color: live ? Azeyn.cyan : Azeyn.textSecondary)),
                              const SizedBox(height: 2),
                              Text(e.title,
                                  maxLines: 1, overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
                            ],
                          ),
                        );
                      },
                    ),
                  ),
          ),
        ],
      ),
    );
  }
}
