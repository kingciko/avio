import '../models/category.dart';
import '../models/channel.dart';

/// Common contract for any IPTV backend (M3U file/URL, Xtream Codes, ...).
abstract class PlaylistSource {
  Future<List<Category>> categories();
  Future<List<Channel>> channels({String? categoryId});
}
