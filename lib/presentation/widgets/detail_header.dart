import 'package:flutter/material.dart';
import '../../data/models/vod.dart';

/// Backdrop + poster + title/metadata header shared by movie and series detail
/// pages. [actions] render under the metadata (Play, Favorite, ...).
class DetailHeader extends StatelessWidget {
  final String title;
  final String? posterUrl;
  final MediaMeta meta;
  final List<Widget> actions;
  const DetailHeader({
    super.key,
    required this.title,
    required this.meta,
    this.posterUrl,
    this.actions = const [],
  });

  @override
  Widget build(BuildContext context) {
    final chips = <String>[
      if (meta.releaseDate != null) meta.releaseDate!.split('-').first,
      if (meta.duration != null) meta.duration!,
      if (meta.genre != null) meta.genre!,
      if (meta.rating != null && meta.rating!.isNotEmpty) '★ ${meta.rating}',
    ];
    final backdrop = meta.backdropUrl ?? posterUrl;
    return Stack(
      children: [
        if (backdrop != null)
          Positioned.fill(
            child: ShaderMask(
              shaderCallback: (rect) => const LinearGradient(
                begin: Alignment.topCenter,
                end: Alignment.bottomCenter,
                colors: [Colors.white24, Colors.transparent],
              ).createShader(rect),
              blendMode: BlendMode.dstIn,
              child: Image.network(backdrop, fit: BoxFit.cover,
                  errorBuilder: (_, __, ___) => const SizedBox.shrink()),
            ),
          ),
        Padding(
          padding: const EdgeInsets.all(20),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              ClipRRect(
                borderRadius: BorderRadius.circular(10),
                child: SizedBox(
                  width: 120, height: 180,
                  child: posterUrl != null
                      ? Image.network(posterUrl!, fit: BoxFit.cover,
                          errorBuilder: (_, __, ___) => const ColoredBox(
                              color: Colors.white10, child: Icon(Icons.movie, size: 40)))
                      : const ColoredBox(color: Colors.white10, child: Icon(Icons.movie, size: 40)),
                ),
              ),
              const SizedBox(width: 16),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(title, style: const TextStyle(fontSize: 22, fontWeight: FontWeight.bold)),
                    const SizedBox(height: 8),
                    if (chips.isNotEmpty)
                      Wrap(
                        spacing: 8, runSpacing: 4,
                        children: chips.map((c) => Chip(
                          label: Text(c, style: const TextStyle(fontSize: 12)),
                          visualDensity: VisualDensity.compact,
                        )).toList(),
                      ),
                    const SizedBox(height: 12),
                    Wrap(spacing: 8, runSpacing: 8, children: actions),
                  ],
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// Plot + cast/director block below the header.
class DetailBody extends StatelessWidget {
  final MediaMeta meta;
  const DetailBody({super.key, required this.meta});
  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.fromLTRB(20, 0, 20, 20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (meta.plot != null) ...[
            Text(meta.plot!, style: const TextStyle(height: 1.4)),
            const SizedBox(height: 12),
          ],
          if (meta.cast != null) _kv('Cast', meta.cast!),
          if (meta.director != null) _kv('Director', meta.director!),
        ],
      ),
    );
  }

  Widget _kv(String k, String v) => Padding(
        padding: const EdgeInsets.only(bottom: 6),
        child: RichText(
          text: TextSpan(
            style: const TextStyle(color: Colors.white70),
            children: [
              TextSpan(text: '$k: ', style: const TextStyle(fontWeight: FontWeight.bold)),
              TextSpan(text: v),
            ],
          ),
        ),
      );
}
