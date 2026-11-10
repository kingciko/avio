import 'dart:convert';

enum PlaylistType { xtream, m3u }

/// A user-provided playlist source (Xtream Codes account or an M3U URL).
/// Credentials live here and are kept separate from the Azeyn license.
class Playlist {
  final String id;
  final String name;
  final PlaylistType type;
  // Xtream
  final String? host;      // e.g. http://host:8080
  final String? username;
  final String? password;
  // M3U
  final String? m3uUrl;

  final bool isDefault;
  final int? lastUpdatedMs;
  final String? status;    // null | 'ok' | 'error:<msg>'

  const Playlist({
    required this.id,
    required this.name,
    required this.type,
    this.host,
    this.username,
    this.password,
    this.m3uUrl,
    this.isDefault = false,
    this.lastUpdatedMs,
    this.status,
  });

  bool get isXtream => type == PlaylistType.xtream;
  bool get ok => status == 'ok';
  bool get hasError => status != null && status!.startsWith('error');
  String? get errorMessage => hasError ? status!.substring('error:'.length) : null;

  Playlist copyWith({
    String? name,
    String? host,
    String? username,
    String? password,
    String? m3uUrl,
    bool? isDefault,
    int? lastUpdatedMs,
    String? status,
  }) =>
      Playlist(
        id: id,
        name: name ?? this.name,
        type: type,
        host: host ?? this.host,
        username: username ?? this.username,
        password: password ?? this.password,
        m3uUrl: m3uUrl ?? this.m3uUrl,
        isDefault: isDefault ?? this.isDefault,
        lastUpdatedMs: lastUpdatedMs ?? this.lastUpdatedMs,
        status: status ?? this.status,
      );

  Map<String, dynamic> toJson() => {
        'id': id,
        'name': name,
        'type': type.name,
        'host': host,
        'username': username,
        'password': password,
        'm3uUrl': m3uUrl,
        'isDefault': isDefault,
        'lastUpdatedMs': lastUpdatedMs,
        'status': status,
      };

  factory Playlist.fromJson(Map<String, dynamic> j) => Playlist(
        id: j['id'] as String,
        name: j['name'] as String,
        type: PlaylistType.values.firstWhere((t) => t.name == j['type'],
            orElse: () => PlaylistType.xtream),
        host: j['host'] as String?,
        username: j['username'] as String?,
        password: j['password'] as String?,
        m3uUrl: j['m3uUrl'] as String?,
        isDefault: j['isDefault'] as bool? ?? false,
        lastUpdatedMs: j['lastUpdatedMs'] as int?,
        status: j['status'] as String?,
      );

  static String encode(List<Playlist> list) =>
      jsonEncode(list.map((p) => p.toJson()).toList());
  static List<Playlist> decode(String s) =>
      (jsonDecode(s) as List).map((e) => Playlist.fromJson(e as Map<String, dynamic>)).toList();
}
