/// A real scheduled sports match from TheSportsDB.
class Fixture {
  final String id;
  final String sport;    // Soccer, Basketball, ...
  final String league;
  final String home;
  final String away;
  final DateTime? start; // kickoff (UTC) if known
  final String? thumb;
  final String? status;

  const Fixture({
    required this.id,
    required this.sport,
    required this.league,
    required this.home,
    required this.away,
    this.start,
    this.thumb,
    this.status,
  });

  String get title => (home.isNotEmpty && away.isNotEmpty) ? '$home vs $away' : '$home$away';

  /// Candidate search terms to find a broadcasting channel in the user's catalog.
  List<String> get channelQueries => [
        league,
        home,
        away,
      ].where((e) => e.trim().isNotEmpty).toList();
}
