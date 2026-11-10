import 'package:flutter/material.dart';
import '../../core/brand.dart';

/// TV-friendly focusable tile with a visible cyan focus ring and soft glow,
/// per the Azeyn design system. Scales slightly on focus.
class FocusableCard extends StatefulWidget {
  final Widget child;
  final VoidCallback onSelect;
  final bool autofocus;
  const FocusableCard({
    super.key,
    required this.child,
    required this.onSelect,
    this.autofocus = false,
  });

  @override
  State<FocusableCard> createState() => _FocusableCardState();
}

class _FocusableCardState extends State<FocusableCard> {
  bool _focused = false;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      autofocus: widget.autofocus,
      onTap: widget.onSelect,
      onFocusChange: (f) => setState(() => _focused = f),
      borderRadius: BorderRadius.circular(Azeyn.radiusCard),
      child: AnimatedScale(
        scale: _focused ? 1.06 : 1.0,
        duration: const Duration(milliseconds: 120),
        child: AnimatedContainer(
          duration: const Duration(milliseconds: 120),
          decoration: BoxDecoration(
            color: Azeyn.surface,
            borderRadius: BorderRadius.circular(Azeyn.radiusCard),
            border: Border.all(
              color: _focused ? Azeyn.cyan : Colors.white.withValues(alpha: 0.07),
              width: _focused ? 2.5 : 1,
            ),
            boxShadow: _focused
                ? [
                    BoxShadow(
                      color: Azeyn.cyan.withValues(alpha: 0.35),
                      blurRadius: 18,
                      spreadRadius: -2,
                    ),
                  ]
                : null,
          ),
          clipBehavior: Clip.antiAlias,
          child: widget.child,
        ),
      ),
    );
  }
}
