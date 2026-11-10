import 'package:flutter/material.dart';
import '../player/trailer_screen.dart';

/// Shown on detail pages when a YouTube trailer id is available.
class TrailerButton extends StatelessWidget {
  final String? trailerId;
  final String title;
  const TrailerButton({super.key, required this.trailerId, required this.title});

  @override
  Widget build(BuildContext context) {
    if (trailerId == null) return const SizedBox.shrink();
    return OutlinedButton.icon(
      onPressed: () => Navigator.of(context).push(
        MaterialPageRoute(builder: (_) => TrailerScreen(videoId: trailerId!, title: title)),
      ),
      icon: const Icon(Icons.smart_display),
      label: const Text('Trailer'),
    );
  }
}
