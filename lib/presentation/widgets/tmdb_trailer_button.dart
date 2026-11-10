import 'package:flutter/material.dart';
import '../../data/repositories/settings_repository.dart';
import '../../data/sources/tmdb_service.dart';
import 'trailer_button.dart';

/// Resolves a trailer: prefers TMDB's official (embeddable) trailer, falls back
/// to the panel's youtube_trailer id. Hides itself when no trailer is found.
class TmdbTrailerButton extends StatefulWidget {
  final String title;
  final String? year;
  final bool isTv;
  final String? fallbackId;
  const TmdbTrailerButton({
    super.key,
    required this.title,
    required this.isTv,
    this.year,
    this.fallbackId,
  });

  @override
  State<TmdbTrailerButton> createState() => _TmdbTrailerButtonState();
}

class _TmdbTrailerButtonState extends State<TmdbTrailerButton> {
  late final Future<String?> _future = _resolve();

  Future<String?> _resolve() async {
    final key = SettingsRepository.instance.effectiveTmdbKey;
    if (key.isNotEmpty) {
      final k = await TmdbService(apiKey: key).findTrailerKey(
        title: widget.title,
        year: widget.year != null && widget.year!.length >= 4 ? widget.year!.substring(0, 4) : null,
        isTv: widget.isTv,
      );
      if (k != null) return k;
    }
    return widget.fallbackId;
  }

  @override
  Widget build(BuildContext context) {
    return FutureBuilder<String?>(
      future: _future,
      builder: (context, snap) {
        if (snap.connectionState != ConnectionState.done) {
          return const SizedBox.shrink();
        }
        return TrailerButton(trailerId: snap.data, title: widget.title);
      },
    );
  }
}
