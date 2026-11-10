import 'package:flutter/material.dart';
import '../../data/models/channel.dart';
import '../../data/sources/broadcaster_map.dart';
import '../../data/models/fixture.dart';
import '../../data/sources/epg_provider.dart';
import '../../data/sources/xtream_source.dart';
import '../../data/repositories/iptv_repository.dart';
import '../player/live_player_screen.dart';

/// Opens a sheet listing live channels that likely carry [fixture], matched from
/// the user's catalog by league + team names. Selecting one plays it live.
Future<void> showChannelPicker(BuildContext context, XtreamSource source, Fixture fixture) {
  return showModalBottomSheet<void>(
    context: context,
    backgroundColor: const Color(0xFF161B22),
    isScrollControlled: true,
    showDragHandle: true,
    builder: (ctx) => _ChannelPicker(source: source, fixture: fixture),
  );
}

class _ChannelPicker extends StatefulWidget {
  final XtreamSource source;
  final Fixture fixture;
  const _ChannelPicker({required this.source, required this.fixture});

  @override
  State<_ChannelPicker> createState() => _ChannelPickerState();
}

class _ChannelPickerState extends State<_ChannelPicker> {
  late final Future<List<ChannelMatch>> _future =
      widget.source.matchChannelsForFixture(widget.fixture);

  void _play(Channel c) {
    Navigator.of(context).pop(); // close sheet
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
    return SafeArea(
      child: ConstrainedBox(
        constraints: BoxConstraints(maxHeight: MediaQuery.of(context).size.height * 0.7),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 4, 20, 4),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(widget.fixture.title,
                      style: const TextStyle(fontSize: 18, fontWeight: FontWeight.bold)),
                  Text(widget.fixture.league,
                      style: const TextStyle(fontSize: 13, color: Colors.white54)),
                ],
              ),
            ),
            const Divider(height: 1),
            Flexible(
              child: FutureBuilder<List<ChannelMatch>>(
                future: _future,
                builder: (context, snap) {
                  if (snap.connectionState != ConnectionState.done) {
                    return const Padding(
                      padding: EdgeInsets.all(28),
                      child: Center(child: CircularProgressIndicator()),
                    );
                  }
                  final matches = snap.data ?? const [];
                  if (matches.isEmpty) {
                    return const Padding(
                      padding: EdgeInsets.all(24),
                      child: Text(
                        'No matching channels found in your catalogue.\n'
                        'Try the Live tab and its sport categories.',
                        style: TextStyle(color: Colors.white54),
                      ),
                    );
                  }
                  return ListView.builder(
                    shrinkWrap: true,
                    itemCount: matches.length,
                    itemBuilder: (context, i) {
                      final m = matches[i];
                      final c = m.channel;
                      return ListTile(
                        leading: c.logoUrl != null
                            ? Image.network(c.logoUrl!, width: 40, height: 40,
                                errorBuilder: (_, __, ___) => const Icon(Icons.live_tv))
                            : const Icon(Icons.live_tv),
                        title: Text(c.name, maxLines: 1, overflow: TextOverflow.ellipsis),
                        subtitle: m.viaBroadcaster
                            ? const Text('Likely broadcaster',
                                style: TextStyle(fontSize: 11, color: Color(0xFF3A7BFF)))
                            : null,
                        trailing: const Icon(Icons.play_arrow),
                        onTap: () => _play(c),
                      );
                    },
                  );
                },
              ),
            ),
          ],
        ),
      ),
    );
  }
}
