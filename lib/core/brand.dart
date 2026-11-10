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

/// The Azeyn mark: a clean, luminous play silhouette with a custom outline.
class AzeynLogo extends StatelessWidget {
  final double size;
  const AzeynLogo({super.key, this.size = 30});

  @override
  Widget build(BuildContext context) => SizedBox(
    width: size,
    height: size,
    child: CustomPaint(painter: _AzeynMarkPainter()),
  );
}

class _AzeynMarkPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final rect = Offset.zero & size;
    final shader = Azeyn.brandGradient.createShader(rect);
    final outer = Path()
      ..moveTo(size.width * .18, size.height * .12)
      ..quadraticBezierTo(size.width * .10, size.height * .08, size.width * .10, size.height * .22)
      ..lineTo(size.width * .10, size.height * .78)
      ..quadraticBezierTo(size.width * .10, size.height * .93, size.width * .24, size.height * .86)
      ..lineTo(size.width * .82, size.height * .57)
      ..quadraticBezierTo(size.width * .96, size.height * .50, size.width * .82, size.height * .43)
      ..close();
    final fill = Paint()..shader = shader..style = PaintingStyle.fill;
    final glow = Paint()..shader = shader..style = PaintingStyle.stroke
      ..strokeWidth = size.width * .08..strokeCap = StrokeCap.round
      ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 5);
    canvas.drawPath(outer, glow);
    canvas.drawPath(outer, fill);
    final cutout = Path()
      ..moveTo(size.width * .35, size.height * .31)
      ..lineTo(size.width * .35, size.height * .69)
      ..lineTo(size.width * .70, size.height * .50)
      ..close();
    canvas.drawPath(cutout, Paint()..color = Azeyn.bg);
  }

  @override
  bool shouldRepaint(covariant CustomPainter oldDelegate) => false;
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
              TextSpan(text: 'Player', style: TextStyle(color: Azeyn.lilac)),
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
