import 'package:flutter/material.dart';
import '../../data/models/channel.dart';
import '../../data/models/epg_entry.dart';
import '../../data/sources/epg_provider.dart';

/// Bottom now/next overlay. Loads programmes for [channel] from [provider] and
/// shows the current show with a progress bar plus what's up next.
class EpgOverlay extends StatefulWidget {
  final Channel channel;
  final EpgProvider provider;
  const EpgOverlay({super.key, required this.channel, required this.provider});

  @override
  State<EpgOverlay> createState() => _EpgOverlayState();
}

class _EpgOverlayState extends State<EpgOverlay> {
  late final Future<List<EpgEntry>> _future = widget.provider.around(widget.channel);

  String _fmt(DateTime t) {
    final l = t.toLocal();
    final h = l.hour.toString().padLeft(2, '0');
    final m = l.minute.toString().padLeft(2, '0');
    return '$h:$m';
  }

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now().toUtc();
    return FutureBuilder<List<EpgEntry>>(
      future: _future,
      builder: (context, snap) {
        final list = snap.data ?? const <EpgEntry>[];
        final current = list.nowAt(now);
        final next = list.nextAfter(now);
        return Container(
          width: double.infinity,
          padding: const EdgeInsets.fromLTRB(20, 16, 20, 20),
          decoration: const BoxDecoration(
            gradient: LinearGradient(
              begin: Alignment.bottomCenter,
              end: Alignment.topCenter,
              colors: [Colors.black87, Colors.transparent],
            ),
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(widget.channel.name,
                  style: const TextStyle(fontSize: 20, fontWeight: FontWeight.bold)),
              const SizedBox(height: 8),
              if (snap.connectionState != ConnectionState.done)
                const Text('Loading guide…', style: TextStyle(color: Colors.white70))
              else if (current == null && next == null)
                const Text('No guide data', style: TextStyle(color: Colors.white54))
              else ...[
                if (current != null) ...[
                  Text('${_fmt(current.start)}–${_fmt(current.stop)}   ${current.title}',
                      style: const TextStyle(fontSize: 16)),
                  const SizedBox(height: 6),
                  LinearProgressIndicator(
                    value: _progress(current, now),
                    backgroundColor: Colors.white24,
                  ),
                ],
                if (next != null) ...[
                  const SizedBox(height: 10),
                  Text('Next: ${_fmt(next.start)}   ${next.title}',
                      style: const TextStyle(color: Colors.white70)),
                ],
              ],
            ],
          ),
        );
      },
    );
  }

  double _progress(EpgEntry e, DateTime now) {
    final total = e.stop.difference(e.start).inSeconds;
    if (total <= 0) return 0;
    final done = now.difference(e.start).inSeconds;
    return (done / total).clamp(0.0, 1.0);
  }
}
