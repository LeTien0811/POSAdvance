import 'package:flutter/material.dart';

import 'app_tokens.dart';

/// ThemeData từ token web: font Inter (fallback hệ thống nếu chưa bundle font),
/// text scale h1 32/h2 24/h3 20/body 16/small 14/xs 12 như --text-* của web.
abstract final class AppTheme {
  static ThemeData light() => _build(AppPalette.light, Brightness.light);
  static ThemeData dark() => _build(AppPalette.dark, Brightness.dark);

  static ThemeData _build(AppPalette p, Brightness brightness) {
    final scheme = ColorScheme.fromSeed(
      seedColor: p.brand,
      brightness: brightness,
      primary: p.brand,
      onPrimary: p.onBrand,
      surface: p.surface,
      onSurface: p.textPrimary,
      error: AppColors.error,
    );
    TextStyle ts(double size, FontWeight w, Color c) =>
        TextStyle(fontSize: size, fontWeight: w, color: c, height: 1.35);
    return ThemeData(
      useMaterial3: true,
      brightness: brightness,
      colorScheme: scheme,
      scaffoldBackgroundColor: p.canvas,
      fontFamily: 'Inter',
      fontFamilyFallback: const ['Roboto', 'Segoe UI', 'sans-serif'],
      extensions: [p],
      textTheme: TextTheme(
        headlineLarge: ts(32, FontWeight.w700, p.textPrimary),
        headlineMedium: ts(24, FontWeight.w700, p.textPrimary),
        headlineSmall: ts(20, FontWeight.w600, p.textPrimary),
        titleMedium: ts(16, FontWeight.w600, p.textPrimary),
        bodyLarge: ts(16, FontWeight.w400, p.textPrimary),
        bodyMedium: ts(14, FontWeight.w400, p.textSecondary),
        bodySmall: ts(12, FontWeight.w400, p.textMuted),
        labelLarge: ts(14, FontWeight.w600, p.textPrimary),
      ),
      appBarTheme: AppBarTheme(
        backgroundColor: p.surface,
        foregroundColor: p.textPrimary,
        elevation: 0,
        scrolledUnderElevation: 0,
        shape: Border(bottom: BorderSide(color: p.borderSubtle)),
        titleTextStyle: ts(18, FontWeight.w700, p.textPrimary),
      ),
      cardTheme: CardThemeData(
        color: p.surface,
        elevation: 0,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(AppRadius.card),
          side: BorderSide(color: p.borderSubtle),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: p.surface,
        hintStyle: TextStyle(color: p.textMuted, fontSize: 14),
        contentPadding: const EdgeInsets.symmetric(
          horizontal: 12,
          vertical: 12,
        ),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.button),
          borderSide: BorderSide(color: p.borderDefault),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.button),
          borderSide: BorderSide(color: p.borderDefault),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(AppRadius.button),
          borderSide: BorderSide(color: p.brand, width: 1.6),
        ),
      ),
      navigationBarTheme: NavigationBarThemeData(
        backgroundColor: p.surface,
        indicatorColor: p.brandSubtle,
        labelTextStyle: WidgetStatePropertyAll(
          ts(12, FontWeight.w600, p.textSecondary),
        ),
      ),
      dividerColor: p.borderSubtle,
    );
  }
}
