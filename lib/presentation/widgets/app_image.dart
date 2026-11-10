import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';

/// Network image that is cached on disk, so covers and logos are downloaded
/// once and then shown instantly on later app starts.
class AppImage extends StatelessWidget {
  final String url;
  final BoxFit? fit;
  final double? width;
  final double? height;
  final Widget fallback;
  const AppImage({
    super.key,
    required this.url,
    this.fit,
    this.width,
    this.height,
    this.fallback = const SizedBox.shrink(),
  });

  @override
  Widget build(BuildContext context) {
    return CachedNetworkImage(
      imageUrl: url,
      fit: fit,
      width: width,
      height: height,
      fadeInDuration: const Duration(milliseconds: 120),
      placeholder: (context, url) => const SizedBox.shrink(),
      errorWidget: (context, url, error) => fallback,
    );
  }
}
