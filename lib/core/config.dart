/// Build-time configuration.
///
/// Provide a free TMDB API key (https://www.themoviedb.org/settings/api) at run
/// time with: flutter run --dart-define=TMDB_API_KEY=your_key
/// When empty, the "Trending" row is hidden.
class AppConfig {
  static const tmdbApiKey = String.fromEnvironment('TMDB_API_KEY', defaultValue: '');
  static bool get hasTmdb => tmdbApiKey.isNotEmpty;

  /// TheSportsDB API key for live sports fixtures. '3' is the shared test key
  /// (rate-limited); pass your own with --dart-define=SPORTSDB_KEY=your_key.
  static const sportsDbKey = String.fromEnvironment('SPORTSDB_KEY', defaultValue: '3');

  /// Which sports to pull today's fixtures for (TheSportsDB sport names).
  static const sportsToday = <String>[
    'Soccer', 'Basketball', 'Ice Hockey', 'American Football', 'Fighting',
  ];
}
