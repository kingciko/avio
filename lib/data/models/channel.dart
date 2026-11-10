/// A single playable entry (live channel or VOD item).
class Channel {
  final String id;         // tvg-id or stream id
  final String name;
  final String streamUrl;
  final String? logoUrl;   // tvg-logo
  final String? group;     // group-title / category
  final String? epgId;     // tvg-id, maps to EPG

  const Channel({
    required this.id,
    required this.name,
    required this.streamUrl,
    this.logoUrl,
    this.group,
    this.epgId,
  });
}
