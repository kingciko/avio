import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/playlist.dart';
import '../../data/repositories/playlist_repository.dart';
import '../../data/sources/source_factory.dart';
import '../onboarding/add_playlist_screen.dart';

/// Manage playlists: add, edit, delete, set default, re-test connection.
class PlaylistsScreen extends StatefulWidget {
  const PlaylistsScreen({super.key});
  @override
  State<PlaylistsScreen> createState() => _PlaylistsScreenState();
}

class _PlaylistsScreenState extends State<PlaylistsScreen> {
  final _repo = PlaylistRepository.instance;
  final _testing = <String>{};

  Future<void> _refresh(Playlist p) async {
    setState(() => _testing.add(p.id));
    final err = await SourceFactory.test(p);
    await _repo.setStatus(p.id, err == null ? 'ok' : 'error:$err');
    if (mounted) setState(() => _testing.remove(p.id));
  }

  Future<void> _edit(Playlist p) async {
    await Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => AddPlaylistScreen(existing: p)),
    );
  }

  Future<void> _add() async {
    await Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => const AddPlaylistScreen()),
    );
  }

  Future<void> _confirmDelete(Playlist p) async {
    final yes = await showDialog<bool>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: const Text('Playlist löschen?'),
        content: Text('"${p.name}" wird entfernt.'),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx, false), child: const Text('Abbrechen')),
          FilledButton(
            style: FilledButton.styleFrom(backgroundColor: Azeyn.error),
            onPressed: () => Navigator.pop(ctx, true),
            child: const Text('Löschen'),
          ),
        ],
      ),
    );
    if (yes == true) await _repo.remove(p.id);
  }

  String _ago(int? ms) {
    if (ms == null) return 'nie getestet';
    final d = DateTime.now().difference(DateTime.fromMillisecondsSinceEpoch(ms));
    if (d.inMinutes < 1) return 'gerade eben';
    if (d.inMinutes < 60) return 'vor ${d.inMinutes} min';
    if (d.inHours < 24) return 'vor ${d.inHours} h';
    return 'vor ${d.inDays} T';
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(titleSpacing: 16, title: const Text('Playlists')),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: _add,
        backgroundColor: Azeyn.violet,
        icon: const Icon(Icons.add),
        label: const Text('Hinzufügen'),
      ),
      body: ListenableBuilder(
        listenable: _repo,
        builder: (context, _) {
          final items = _repo.items;
          if (items.isEmpty) {
            return const Center(
              child: Text('Noch keine Playlist.', style: TextStyle(color: Azeyn.textSecondary)),
            );
          }
          return ListView.separated(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 90),
            itemCount: items.length,
            separatorBuilder: (_, __) => const SizedBox(height: 12),
            itemBuilder: (context, i) {
              final p = items[i];
              final testing = _testing.contains(p.id);
              return Container(
                decoration: BoxDecoration(
                  color: Azeyn.surface,
                  borderRadius: BorderRadius.circular(Azeyn.radiusCard),
                  border: Border.all(
                    color: p.isDefault ? Azeyn.cyan : Colors.white.withValues(alpha: 0.07),
                    width: p.isDefault ? 2 : 1,
                  ),
                ),
                padding: const EdgeInsets.all(14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Icon(p.isXtream ? Icons.dns_outlined : Icons.link,
                            color: p.isXtream ? Azeyn.violet : Azeyn.cyan),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(p.name,
                                  maxLines: 1, overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600)),
                              Text(p.isXtream ? (p.host ?? '') : (p.m3uUrl ?? ''),
                                  maxLines: 1, overflow: TextOverflow.ellipsis,
                                  style: const TextStyle(fontSize: 12, color: Azeyn.textSecondary)),
                            ],
                          ),
                        ),
                        _StatusBadge(playlist: p, testing: testing),
                      ],
                    ),
                    const SizedBox(height: 10),
                    Row(
                      children: [
                        if (p.isDefault)
                          const _Pill(text: 'Standard', color: Azeyn.cyan)
                        else
                          TextButton(
                            onPressed: () => _repo.setDefault(p.id),
                            child: const Text('Als Standard'),
                          ),
                        Text(_ago(p.lastUpdatedMs),
                            style: const TextStyle(fontSize: 11, color: Azeyn.textSecondary)),
                        const Spacer(),
                        IconButton(
                          tooltip: 'Testen',
                          onPressed: testing ? null : () => _refresh(p),
                          icon: const Icon(Icons.wifi_tethering, size: 20),
                        ),
                        IconButton(
                          tooltip: 'Bearbeiten',
                          onPressed: () => _edit(p),
                          icon: const Icon(Icons.edit_outlined, size: 20),
                        ),
                        IconButton(
                          tooltip: 'Löschen',
                          onPressed: () => _confirmDelete(p),
                          icon: const Icon(Icons.delete_outline, size: 20, color: Azeyn.error),
                        ),
                      ],
                    ),
                  ],
                ),
              );
            },
          );
        },
      ),
    );
  }
}

class _StatusBadge extends StatelessWidget {
  final Playlist playlist;
  final bool testing;
  const _StatusBadge({required this.playlist, required this.testing});
  @override
  Widget build(BuildContext context) {
    if (testing) {
      return const SizedBox(width: 16, height: 16, child: CircularProgressIndicator(strokeWidth: 2));
    }
    if (playlist.ok) return const _Pill(text: 'Aktiv', color: Azeyn.success);
    if (playlist.hasError) return const _Pill(text: 'Fehler', color: Azeyn.error);
    return const _Pill(text: 'Offline', color: Azeyn.textSecondary);
  }
}

class _Pill extends StatelessWidget {
  final String text;
  final Color color;
  const _Pill({required this.text, required this.color});
  @override
  Widget build(BuildContext context) => Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
        decoration: BoxDecoration(
          color: color.withValues(alpha: 0.16),
          borderRadius: BorderRadius.circular(999),
          border: Border.all(color: color.withValues(alpha: 0.4)),
        ),
        child: Text(text, style: TextStyle(fontSize: 11, color: color, fontWeight: FontWeight.w600)),
      );
}
