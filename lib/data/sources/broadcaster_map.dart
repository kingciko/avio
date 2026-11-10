import '../models/channel.dart';

/// Maps a competition/league to the broadcasters that typically carry it, as
/// channel-name hints. Used to rank live channels for a fixture far better than
/// team-name matching alone.
///
/// This is a best-effort, editable table skewed to the DACH region plus common
/// international rights holders. Rights change per season and country — tune the
/// entries for your provider's channel naming. Keys are matched as lowercase
/// substrings of the fixture's league name.
class BroadcasterMap {
  static const Map<String, List<String>> table = {
    // --- Football / Soccer (Germany-centric) ---
    'bundesliga': ['Sky Sport Bundesliga', 'Sky Sport Top', 'DAZN'],
    '2. bundesliga': ['Sky Sport', 'Sat.1'],
    'dfb': ['ARD', 'ZDF', 'Sky Sport'],
    'pokal': ['Sky Sport', 'ARD', 'ZDF'],
    'champions league': ['DAZN', 'Amazon Prime', 'Sky Sport'],
    'europa league': ['RTL', 'DAZN'],
    'conference league': ['RTL', 'DAZN'],
    'premier league': ['Sky Sports', 'TNT Sports'],
    'la liga': ['DAZN', 'LaLiga'],
    'laliga': ['DAZN', 'LaLiga'],
    'serie a': ['DAZN', 'Sky Sport'],
    'ligue 1': ['DAZN'],
    'eredivisie': ['ESPN'],
    'primeira': ['Sport TV'],
    'mls': ['Apple', 'MLS'],
    'world cup': ['ARD', 'ZDF', 'MagentaTV'],
    'nations league': ['RTL', 'DAZN'],
    'euro': ['ARD', 'ZDF', 'MagentaTV'],

    // --- US sports ---
    'nba': ['NBA TV', 'DAZN', 'Sky Sport'],
    'nfl': ['DAZN', 'RTL', 'ran', 'NFL Network'],
    'nhl': ['NHL', 'DAZN', 'Sky Sport'],
    'mlb': ['MLB', 'DAZN'],

    // --- Motorsport ---
    'formula 1': ['Sky Sport F1', 'RTL'],
    'formula1': ['Sky Sport F1', 'RTL'],
    'f1': ['Sky Sport F1', 'RTL'],
    'motogp': ['ServusTV', 'DAZN'],

    // --- Combat / other ---
    'ufc': ['DAZN', 'TNT Sports'],
    'boxing': ['DAZN', 'Sky Sport'],
    'tennis': ['Sky Sport Tennis', 'DAZN'],
    'atp': ['Sky Sport Tennis', 'DAZN'],
    'wta': ['Sky Sport Tennis', 'DAZN'],
    'golf': ['Sky Sport Golf'],
    'handball': ['Dyn', 'Sky Sport'],
  };

  /// Broadcaster hints for a league name (normalized substring match).
  static List<String> hintsForLeague(String league) {
    final n = league.toLowerCase();
    final hints = <String>{};
    table.forEach((key, vals) {
      if (n.contains(key)) hints.addAll(vals);
    });
    return hints.toList();
  }
}

/// A ranked channel candidate for a fixture, with why it matched.
class ChannelMatch {
  final Channel channel;
  final bool viaBroadcaster; // matched a known rights-holder, not just a name token
  const ChannelMatch({required this.channel, required this.viaBroadcaster});
}
