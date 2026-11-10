import 'package:flutter/material.dart';
import '../../data/models/fixture.dart';
import '../widgets/focusable_card.dart';

String fixtureTime(DateTime? t) {
  if (t == null) return '--:--';
  final l = t.toLocal();
  return '${l.hour.toString().padLeft(2, '0')}:${l.minute.toString().padLeft(2, '0')}';
}

/// Compact fixture card (time, teams, league) used in rows and lists.
class FixtureCard extends StatelessWidget {
  final Fixture fixture;
  final VoidCallback onTap;
  final bool autofocus;
  final double width;
  const FixtureCard({
    super.key,
    required this.fixture,
    required this.onTap,
    this.autofocus = false,
    this.width = 260,
  });

  @override
  Widget build(BuildContext context) {
    final live = (fixture.status ?? '').toLowerCase().contains('live') ||
        (fixture.status == '1H' || fixture.status == '2H' || fixture.status == 'HT');
    return SizedBox(
      width: width,
      child: FocusableCard(
        autofocus: autofocus,
        onSelect: onTap,
        child: Padding(
          padding: const EdgeInsets.all(12),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            mainAxisAlignment: MainAxisAlignment.center,
            children: [
              Row(
                children: [
                  if (live)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                      decoration: BoxDecoration(
                          color: const Color(0xFFFF4D52), borderRadius: BorderRadius.circular(4)),
                      child: const Text('LIVE',
                          style: TextStyle(fontSize: 10, fontWeight: FontWeight.bold)),
                    )
                  else
                    Text(fixtureTime(fixture.start),
                        style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w600)),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(fixture.sport,
                        maxLines: 1, overflow: TextOverflow.ellipsis,
                        textAlign: TextAlign.right,
                        style: const TextStyle(fontSize: 11, color: Colors.white38)),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Text(fixture.title,
                  maxLines: 2, overflow: TextOverflow.ellipsis,
                  style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600)),
              const SizedBox(height: 4),
              Row(
                children: [
                  Expanded(
                    child: Text(fixture.league,
                        maxLines: 1, overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 12, color: Colors.white54)),
                  ),
                  const Icon(Icons.live_tv, size: 16, color: Colors.white38),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}
