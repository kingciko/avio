import 'package:flutter/material.dart';
import '../../data/models/fixture.dart';
import '../../data/sources/xtream_source.dart';
import 'channel_picker.dart';
import 'fixture_tile.dart';

/// Full list of today's fixtures, grouped by league. Tapping opens the channel
/// picker so the user can watch it live.
class FixturesScreen extends StatelessWidget {
  final XtreamSource source;
  final Future<List<Fixture>> fixtures;
  const FixturesScreen({super.key, required this.source, required this.fixtures});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text("Today's fixtures")),
      body: FutureBuilder<List<Fixture>>(
        future: fixtures,
        builder: (context, snap) {
          if (snap.connectionState != ConnectionState.done) {
            return const Center(child: CircularProgressIndicator());
          }
          if (snap.hasError) return Center(child: Text('Error: ${snap.error}'));
          final all = snap.data ?? const [];
          if (all.isEmpty) {
            return const Center(child: Text('No fixtures found for today.'));
          }
          // Group by league, preserving time order within each.
          final groups = <String, List<Fixture>>{};
          for (final f in all) {
            groups.putIfAbsent(f.league.isEmpty ? f.sport : f.league, () => []).add(f);
          }
          final leagues = groups.keys.toList();
          return ListView.builder(
            padding: const EdgeInsets.all(12),
            itemCount: leagues.length,
            itemBuilder: (context, i) {
              final league = leagues[i];
              final items = groups[league]!;
              return Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Padding(
                    padding: const EdgeInsets.fromLTRB(8, 14, 8, 8),
                    child: Text(league,
                        style: const TextStyle(fontSize: 16, fontWeight: FontWeight.bold)),
                  ),
                  for (final f in items)
                    Padding(
                      padding: const EdgeInsets.symmetric(vertical: 3),
                      child: FixtureCard(
                        fixture: f,
                        width: double.infinity,
                        onTap: () => showChannelPicker(context, source, f),
                      ),
                    ),
                ],
              );
            },
          );
        },
      ),
    );
  }
}
