/// Extracts an 11-char YouTube video id from the many shapes Xtream panels use:
/// a bare id, a watch?v= URL, a youtu.be short link, or an embed URL.
String? youtubeId(String? raw) {
  if (raw == null) return null;
  final s = raw.trim();
  if (s.isEmpty) return null;
  final idRe = RegExp(r'[A-Za-z0-9_-]{11}');
  // Bare id.
  if (RegExp(r'^[A-Za-z0-9_-]{11}$').hasMatch(s)) return s;
  // v=ID
  final v = RegExp(r'[?&]v=([A-Za-z0-9_-]{11})').firstMatch(s);
  if (v != null) return v.group(1);
  // youtu.be/ID or /embed/ID or /shorts/ID
  final path = RegExp(r'(?:youtu\.be/|/embed/|/shorts/)([A-Za-z0-9_-]{11})').firstMatch(s);
  if (path != null) return path.group(1);
  // Fallback: first 11-char token.
  final any = idRe.firstMatch(s);
  return any?.group(0);
}
