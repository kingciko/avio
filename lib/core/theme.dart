import 'package:flutter/material.dart';
import 'package:google_fonts/google_fonts.dart';
import 'brand.dart';

/// Azeyn Player theme: deep navy surfaces, violet primary, cyan accents, Inter.
ThemeData buildTheme() {
  const scheme = ColorScheme.dark(
    primary: Azeyn.violet,
    onPrimary: Colors.white,
    secondary: Azeyn.cyan,
    onSecondary: Color(0xFF00121A),
    surface: Azeyn.surface,
    onSurface: Azeyn.textPrimary,
    error: Azeyn.error,
  );

  final base = ThemeData(
    useMaterial3: true,
    brightness: Brightness.dark,
    colorScheme: scheme,
    scaffoldBackgroundColor: Azeyn.bg,
    canvasColor: Azeyn.bg,
  );

  return base.copyWith(
    textTheme: GoogleFonts.interTextTheme(base.textTheme).apply(
      bodyColor: Azeyn.textPrimary,
      displayColor: Azeyn.textPrimary,
    ),
    appBarTheme: const AppBarTheme(
      backgroundColor: Azeyn.bg,
      surfaceTintColor: Colors.transparent,
      elevation: 0,
      centerTitle: false,
    ),
    cardColor: Azeyn.surface,
    dividerColor: Colors.white.withValues(alpha: 0.06),
    progressIndicatorTheme: const ProgressIndicatorThemeData(color: Azeyn.cyan),
    navigationBarTheme: NavigationBarThemeData(
      backgroundColor: Azeyn.surface,
      indicatorColor: Azeyn.violet.withValues(alpha: 0.22),
      labelTextStyle: const WidgetStatePropertyAll(
        TextStyle(fontSize: 11, color: Azeyn.textSecondary),
      ),
      iconTheme: WidgetStateProperty.resolveWith((states) =>
          IconThemeData(color: states.contains(WidgetState.selected) ? Azeyn.cyan : Azeyn.textSecondary)),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: FilledButton.styleFrom(
        backgroundColor: Azeyn.violet,
        foregroundColor: Colors.white,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(Azeyn.radiusButton)),
        padding: const EdgeInsets.symmetric(horizontal: 20, vertical: 14),
      ),
    ),
    // Secondary buttons are tonal (filled), no outline.
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: OutlinedButton.styleFrom(
        foregroundColor: Azeyn.textPrimary,
        backgroundColor: Azeyn.surfaceElevated,
        side: BorderSide.none,
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(Azeyn.radiusButton)),
        padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 14),
      ),
    ),
    textButtonTheme: TextButtonThemeData(
      style: TextButton.styleFrom(foregroundColor: Azeyn.cyan),
    ),
    chipTheme: base.chipTheme.copyWith(
      backgroundColor: Azeyn.surfaceElevated,
      selectedColor: Azeyn.violet,
      side: BorderSide.none,
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(999)),
    ),
    snackBarTheme: const SnackBarThemeData(backgroundColor: Azeyn.surfaceElevated),
  );
}
