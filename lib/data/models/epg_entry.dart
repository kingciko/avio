class EpgEntry {
  final String channelId; // matches Channel.epgId
  final DateTime start;
  final DateTime stop;
  final String title;
  final String? description;
  const EpgEntry({
    required this.channelId,
    required this.start,
    required this.stop,
    required this.title,
    this.description,
  });
  bool isNowAt(DateTime t) => !t.isBefore(start) && t.isBefore(stop);
}
