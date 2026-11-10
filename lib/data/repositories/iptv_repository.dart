import '../models/category.dart';
import '../models/channel.dart';
import '../sources/playlist_source.dart';

/// Thin facade the UI talks to. Swap the underlying source (M3U / Xtream)
/// without touching the presentation layer.
class IptvRepository {
  PlaylistSource _source;
  IptvRepository(this._source);

  void useSource(PlaylistSource source) => _source = source;

  Future<List<Category>> categories() => _source.categories();
  Future<List<Channel>> channels({String? categoryId}) =>
      _source.channels(categoryId: categoryId);
}
