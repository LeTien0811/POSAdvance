import 'package:flutter/material.dart';

/// Design tokens đồng bộ 1-1 với `src/styles.css` của Merchant Portal web.
/// Nguồn sự thật: --color-primary-*, --surface-*, --text-*, --border-*,
/// --radius-card/btn và dark tokens `:is(.dark, .app-dark, [data-theme=dark])`.
abstract final class AppColors {
  // Brand (light): primary scale của web.
  static const primary0 = Color(0xFFEAF1EC);
  static const primary50 = Color(0xFFD6E4DB);
  static const primary100 = Color(0xFF88A794);
  static const primary200 = Color(0xFF5C846E);
  static const primary300 = Color(0xFF456A56); // --color-brand-primary
  static const primary400 = Color(0xFF365644); // hover
  static const primary500 = Color(0xFF233B2E); // active
  // Secondary teal.
  static const secondary100 = Color(0xFF14B8A6);
  static const secondary200 = Color(0xFF0F766E);
  static const secondary300 = Color(0xFF115E59);
  // Semantic.
  static const success = Color(0xFF15803D);
  static const successBg = Color(0xFFF0FDF4);
  static const warning = Color(0xFFB45309);
  static const warningBg = Color(0xFFFFFBEB);
  static const error = Color(0xFFB91C1C);
  static const errorBg = Color(0xFFFEF2F2);
  static const info = Color(0xFF1D4ED8);
  static const infoBg = Color(0xFFEFF6FF);
}

abstract final class AppSpacing {
  static const xs = 4.0, sm = 8.0, md = 12.0, lg = 16.0, xl = 24.0, xxl = 32.0;
}

abstract final class AppRadius {
  static const card = 12.0; // --radius-card: .75rem
  static const button = 8.0; // --radius-btn: .5rem
  static const buttonSmall = 6.0; // --radius-btn-sm
  static const pill = 999.0;
}

/// Surface/text/border theo theme, khớp token light/dark của web.
class AppPalette extends ThemeExtension<AppPalette> {
  const AppPalette({
    required this.canvas,
    required this.surface,
    required this.surfaceSubtle,
    required this.textPrimary,
    required this.textSecondary,
    required this.textMuted,
    required this.borderSubtle,
    required this.borderDefault,
    required this.brand,
    required this.brandHover,
    required this.brandSubtle,
    required this.onBrand,
  });
  final Color canvas,
      surface,
      surfaceSubtle,
      textPrimary,
      textSecondary,
      textMuted,
      borderSubtle,
      borderDefault,
      brand,
      brandHover,
      brandSubtle,
      onBrand;

  static const light = AppPalette(
    canvas: Color(0xFFF7F8F6),
    surface: Colors.white,
    surfaceSubtle: Color(0xFFF1F3F0),
    textPrimary: Color(0xFF171B18),
    textSecondary: Color(0xFF444C46),
    textMuted: Color(0xFF657067),
    borderSubtle: Color(0xFFE3E7E2),
    borderDefault: Color(0xFFCBD2CA),
    brand: AppColors.primary300,
    brandHover: AppColors.primary400,
    brandSubtle: AppColors.primary0,
    onBrand: Colors.white,
  );
  static const dark = AppPalette(
    canvas: Color(0xFF0B1220),
    surface: Color(0xFF172334),
    surfaceSubtle: Color(0xFF1E293B),
    textPrimary: Color(0xFFF8FAFC),
    textSecondary: Color(0xFFCBD5E1),
    textMuted: Color(0xFF94A3B8),
    borderSubtle: Color(0xFF334155),
    borderDefault: Color(0xFF475569),
    brand: AppColors.secondary200,
    brandHover: AppColors.secondary300,
    brandSubtle: Color(0xFF134E4A),
    onBrand: Colors.white,
  );

  @override
  AppPalette copyWith({
    Color? canvas,
    Color? surface,
    Color? surfaceSubtle,
    Color? textPrimary,
    Color? textSecondary,
    Color? textMuted,
    Color? borderSubtle,
    Color? borderDefault,
    Color? brand,
    Color? brandHover,
    Color? brandSubtle,
    Color? onBrand,
  }) => AppPalette(
    canvas: canvas ?? this.canvas,
    surface: surface ?? this.surface,
    surfaceSubtle: surfaceSubtle ?? this.surfaceSubtle,
    textPrimary: textPrimary ?? this.textPrimary,
    textSecondary: textSecondary ?? this.textSecondary,
    textMuted: textMuted ?? this.textMuted,
    borderSubtle: borderSubtle ?? this.borderSubtle,
    borderDefault: borderDefault ?? this.borderDefault,
    brand: brand ?? this.brand,
    brandHover: brandHover ?? this.brandHover,
    brandSubtle: brandSubtle ?? this.brandSubtle,
    onBrand: onBrand ?? this.onBrand,
  );
  @override
  AppPalette lerp(ThemeExtension<AppPalette>? other, double t) =>
      other is AppPalette ? (t < .5 ? this : other) : this;
}

extension PaletteX on BuildContext {
  AppPalette get palette => Theme.of(this).extension<AppPalette>()!;
}
