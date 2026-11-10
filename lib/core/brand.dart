import 'package:flutter/material.dart';

/// Azeyn Player brand system (from the official UI/UX concept).
class Azeyn {
  // Core palette
  static const bg = Color(0xFF080B14);
  static const surface = Color(0xFF111827);
  static const surfaceElevated = Color(0xFF182238);
  static const cyan = Color(0xFF00D4FF);      // focus, live, active accents
  static const violet = Color(0xFF7A00FF);    // primary actions
  static const lilac = Color(0xFF8A2BE2);     // secondary accents
  static const textPrimary = Color(0xFFFFFFFF);
  static const textSecondary = Color(0xFFAAB4C8);
  static const success = Color(0xFF28D7A0);
  static const error = Color(0xFFFF5577);

  /// Brand gradient (violet → cyan) used on the logo and primary accents.
  static const brandGradient = LinearGradient(
    begin: Alignment.topLeft,
    end: Alignment.bottomRight,
    colors: [violet, cyan],
  );

  static const radiusCard = 16.0;
  static const radiusButton = 14.0;
}

/// The Azeyn play-mark: a rounded square with a gradient and a play triangle.
class AzeynLogo extends StatelessWidget {
  final double size;
  const AzeynLogo({super.key, this.size = 30});

  @override
  Widget build(BuildContext context) {
    return Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        gradient: Azeyn.brandGradient,
        borderRadius: BorderRadius.circular(size * 0.28),
        boxShadow: [
          BoxShadow(color: Azeyn.cyan.withValues(alpha: 0.35), blurRadius: size * 0.5, spreadRadius: -size * 0.1),
        ],
      ),
      child: Icon(Icons.play_arrow_rounded, color: Colors.white, size: size * 0.66),
    );
  }
}

/// Wordmark "Azeyn Player" with the two-tone treatment, optional claim.
class AzeynWordmark extends StatelessWidget {
  final bool showClaim;
  final double size;
  const AzeynWordmark({super.key, this.showClaim = false, this.size = 20});

  @override
  Widget build(BuildContext context) {
    return Column(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        RichText(
          text: TextSpan(
            style: TextStyle(fontSize: size, fontWeight: FontWeight.w700, letterSpacing: 0.2),
            children: const [
              TextSpan(text: 'Azeyn ', style: TextStyle(color: Azeyn.textPrimary)),
              TextSpan(text: 'Player', style: TextStyle(color: Azeyn.cyan)),
            ],
          ),
        ),
        if (showClaim)
          Padding(
            padding: const EdgeInsets.only(top: 1),
            child: Text('VIDEO PLAYER · IPTV · VOD',
                style: TextStyle(fontSize: size * 0.4, letterSpacing: 2, color: Azeyn.textSecondary)),
          ),
      ],
    );
  }
}

/// Header row: logo + wordmark. Use in app bars.
class AzeynHeader extends StatelessWidget {
  final bool showClaim;
  const AzeynHeader({super.key, this.showClaim = false});
  @override
  Widget build(BuildContext context) => Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          const AzeynLogo(size: 30),
          const SizedBox(width: 10),
          AzeynWordmark(showClaim: showClaim),
        ],
      );
}
