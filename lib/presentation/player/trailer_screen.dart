import 'dart:async';
import 'package:flutter/material.dart';
import 'package:url_launcher/url_launcher.dart';
import 'package:youtube_player_iframe/youtube_player_iframe.dart';
import '../../core/brand.dart';

/// Plays a YouTube trailer by video id in an embedded iframe player.
/// Some videos disable embedding (YouTube error 150/152/101) — in that case a
/// fallback offers to open the trailer in the YouTube app / browser.
class TrailerScreen extends StatefulWidget {
  final String videoId;
  final String title;
  const TrailerScreen({super.key, required this.videoId, required this.title});

  @override
  State<TrailerScreen> createState() => _TrailerScreenState();
}

class _TrailerScreenState extends State<TrailerScreen> {
  late final YoutubePlayerController _controller = YoutubePlayerController.fromVideoId(
    videoId: widget.videoId,
    autoPlay: true,
    params: const YoutubePlayerParams(
      showControls: true,
      showFullscreenButton: true,
      mute: false,
    ),
  );
  StreamSubscription? _sub;
  bool _embedFailed = false;

  @override
  void initState() {
    super.initState();
    _sub = _controller.stream.listen((value) {
      if (value.error != YoutubeError.none && mounted && !_embedFailed) {
        setState(() => _embedFailed = true);
      }
    });
  }

  Future<void> _openExternally() async {
    final uri = Uri.parse('https://www.youtube.com/watch?v=${widget.videoId}');
    final ok = await launchUrl(uri, mode: LaunchMode.externalApplication);
    if (!ok && mounted) {
      // last resort: default handler
      await launchUrl(uri);
    }
  }

  @override
  void dispose() {
    _sub?.cancel();
    _controller.close();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: Colors.black,
      appBar: AppBar(
        title: Text('Trailer · ${widget.title}', maxLines: 1, overflow: TextOverflow.ellipsis),
        actions: [
          IconButton(
            tooltip: 'Auf YouTube öffnen',
            icon: const Icon(Icons.open_in_new),
            onPressed: _openExternally,
          ),
        ],
      ),
      body: Center(
        child: _embedFailed
            ? _Fallback(onOpen: _openExternally)
            : YoutubePlayer(controller: _controller, aspectRatio: 16 / 9),
      ),
    );
  }
}

class _Fallback extends StatelessWidget {
  final VoidCallback onOpen;
  const _Fallback({required this.onOpen});
  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.all(24),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          const Icon(Icons.ondemand_video, size: 48, color: Azeyn.textSecondary),
          const SizedBox(height: 14),
          const Text(
            'Dieser Trailer kann hier nicht eingebettet werden.',
            textAlign: TextAlign.center,
            style: TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
          ),
          const SizedBox(height: 6),
          const Text(
            'Der Videobesitzer hat das Einbetten deaktiviert. In der YouTube-App '
            'lässt er sich meist trotzdem abspielen.',
            textAlign: TextAlign.center,
            style: TextStyle(fontSize: 13, color: Azeyn.textSecondary, height: 1.4),
          ),
          const SizedBox(height: 18),
          FilledButton.icon(
            onPressed: onOpen,
            icon: const Icon(Icons.open_in_new),
            label: const Text('Auf YouTube öffnen'),
          ),
        ],
      ),
    );
  }
}
