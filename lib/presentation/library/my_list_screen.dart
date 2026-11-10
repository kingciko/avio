import 'package:flutter/material.dart';
import '../../core/brand.dart';
import '../../data/models/media_ref.dart';
import '../../data/repositories/library_repository.dart';
import '../player/player_screen.dart';
import '../widgets/app_image.dart';

/// "Meine Liste": favorites and continue-watching in one place.
class MyListScreen extends StatelessWidget {
  const MyListScreen({super.key});

  void _play(BuildContext context, MediaRef ref) {
    Navigator.of(context).push(
      MaterialPageRoute(builder: (_) => PlayerScreen(media: ref)),
    );
  }

  @override
  Widget build(BuildContext context) {
    final lib = LibraryRepository.instance;
    return Scaffold(
      appBar: AppBar(titleSpacing: 16, title: const Text('Meine Liste')),
      body: ListenableBuilder(
        listenable: lib,
        builder: (context, _) {
          final favs = lib.favorites;
          final cont = lib.continueWatching;
          if (favs.isEmpty && cont.isEmpty) {
            return const Center(
              child: Padding(
                padding: EdgeInsets.all(24),
                child: Text(
                  'Noch nichts gemerkt.\nMarkiere Inhalte mit dem Herz oder sieh etwas an.',
                  textAlign: TextAlign.center,
                  style: TextStyle(color: Azeyn.textSecondary),
                ),
              ),
            );
          }
          return ListView(
            padding: const EdgeInsets.symmetric(vertical: 8),
            children: [
              if (cont.isNotEmpty) ...[
                _header('Weiterschauen'),
                ...cont.map((p) => ListTile(
                      leading: _thumb(p.ref),
                      title: Text(p.ref.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                      subtitle: LinearProgressIndicator(
                        value: p.fraction, minHeight: 3, backgroundColor: Colors.white12),
                      trailing: IconButton(
                        icon: const Icon(Icons.close, size: 18),
                        onPressed: () => lib.removeProgress(p.ref.key),
                      ),
                      onTap: () => _play(context, p.ref),
                    )),
              ],
              if (favs.isNotEmpty) ...[
                _header('Favoriten'),
                ...favs.map((r) => ListTile(
                      leading: _thumb(r),
                      title: Text(r.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                      trailing: IconButton(
                        icon: const Icon(Icons.favorite, color: Azeyn.error, size: 20),
                        onPressed: () => lib.toggleFavorite(r),
                      ),
                      onTap: () => _play(context, r),
                    )),
              ],
            ],
          );
        },
      ),
    );
  }

  Widget _thumb(MediaRef ref) => ClipRRect(
        borderRadius: BorderRadius.circular(6),
        child: ref.posterUrl != null
            ? AppImage(url: ref.posterUrl!, fit: BoxFit.cover, width: 40, height: 56, fallback: const Icon(Icons.tv))
            : const SizedBox(width: 40, height: 56, child: Icon(Icons.tv)),
      );

  Widget _header(String t) => Padding(
        padding: const EdgeInsets.fromLTRB(16, 12, 16, 6),
        child: Text(t, style: const TextStyle(fontSize: 13, color: Azeyn.cyan, letterSpacing: 1)),
      );
}
