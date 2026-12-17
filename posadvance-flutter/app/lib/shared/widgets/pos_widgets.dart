import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';

enum PosButtonVariant { primary, secondary, subtle, danger }

/// Nút chuẩn Design System web: cao 48 (md), radius 8, màu brand token.
class PosButton extends StatelessWidget {
  const PosButton({
    super.key,
    required this.label,
    this.onPressed,
    this.icon,
    this.variant = PosButtonVariant.primary,
    this.expand = false,
  });
  final String label;
  final VoidCallback? onPressed;
  final IconData? icon;
  final PosButtonVariant variant;
  final bool expand;

  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final (bg, fg, border) = switch (variant) {
      PosButtonVariant.primary => (p.brand, p.onBrand, p.brand),
      PosButtonVariant.secondary => (p.surface, p.textPrimary, p.borderDefault),
      PosButtonVariant.subtle => (
        p.surfaceSubtle,
        p.textPrimary,
        p.surfaceSubtle,
      ),
      PosButtonVariant.danger => (
        AppColors.error,
        Colors.white,
        AppColors.error,
      ),
    };
    final style = FilledButton.styleFrom(
      backgroundColor: bg,
      foregroundColor: fg,
      disabledBackgroundColor: p.surfaceSubtle,
      disabledForegroundColor: p.textMuted,
      minimumSize: const Size(0, 48),
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(AppRadius.button),
        side: BorderSide(color: border),
      ),
      textStyle: const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
    );
    final labelWidget = Text(label, textAlign: TextAlign.center);
    final button = icon == null
        ? FilledButton(onPressed: onPressed, style: style, child: labelWidget)
        : FilledButton.icon(
            onPressed: onPressed,
            icon: Icon(icon, size: 18),
            label: labelWidget,
            style: style,
          );
    return expand ? SizedBox(width: double.infinity, child: button) : button;
  }
}

class PosCard extends StatelessWidget {
  const PosCard({
    super.key,
    required this.child,
    this.padding = const EdgeInsets.all(AppSpacing.lg),
  });
  final Widget child;
  final EdgeInsets padding;
  @override
  Widget build(BuildContext context) => Card(
    child: Padding(padding: padding, child: child),
  );
}

enum PosBadgeTone { success, warning, error, info, neutral }

class PosBadge extends StatelessWidget {
  const PosBadge({
    super.key,
    required this.label,
    this.tone = PosBadgeTone.neutral,
  });
  final String label;
  final PosBadgeTone tone;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final (bg, fg) = switch (tone) {
      PosBadgeTone.success => (AppColors.successBg, AppColors.success),
      PosBadgeTone.warning => (AppColors.warningBg, AppColors.warning),
      PosBadgeTone.error => (AppColors.errorBg, AppColors.error),
      PosBadgeTone.info => (AppColors.infoBg, AppColors.info),
      PosBadgeTone.neutral => (p.brandSubtle, p.brand),
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(AppRadius.pill),
      ),
      child: Text(
        label,
        style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600, color: fg),
      ),
    );
  }
}

class PosSearchField extends StatelessWidget {
  const PosSearchField({super.key, required this.hint, this.onChanged});
  final String hint;
  final ValueChanged<String>? onChanged;
  @override
  Widget build(BuildContext context) => TextField(
    onChanged: onChanged,
    decoration: InputDecoration(
      hintText: hint,
      prefixIcon: const Icon(Icons.search, size: 20),
      isDense: true,
    ),
  );
}

class PosSectionHeader extends StatelessWidget {
  const PosSectionHeader({
    super.key,
    required this.title,
    this.actionLabel,
    this.onAction,
  });
  final String title;
  final String? actionLabel;
  final VoidCallback? onAction;
  @override
  Widget build(BuildContext context) {
    final heading = Text(title, style: Theme.of(context).textTheme.titleMedium);
    if (actionLabel == null) return heading;
    return PosAdaptivePair(
      leading: heading,
      trailing: TextButton(onPressed: onAction, child: Text(actionLabel!)),
    );
  }
}

/// Thẻ KPI Dashboard, dùng chung light/dark theo palette.
class PosStatCard extends StatelessWidget {
  const PosStatCard({
    super.key,
    required this.label,
    required this.value,
    required this.icon,
    this.caption,
  });
  final String label, value;
  final IconData icon;
  final String? caption;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return PosCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                padding: const EdgeInsets.all(8),
                decoration: BoxDecoration(
                  color: p.brandSubtle,
                  borderRadius: BorderRadius.circular(8),
                ),
                child: Icon(icon, size: 20, color: p.brand),
              ),
              const SizedBox(width: AppSpacing.sm),
              Expanded(
                child: Text(
                  label,
                  style: Theme.of(context).textTheme.bodyMedium,
                ),
              ),
            ],
          ),
          const SizedBox(height: AppSpacing.md),
          PosValueText(value, style: Theme.of(context).textTheme.headlineSmall),
          if (caption != null) ...[
            const SizedBox(height: 2),
            Text(caption!, style: Theme.of(context).textTheme.bodySmall),
          ],
        ],
      ),
    );
  }
}

class PosEmptyState extends StatelessWidget {
  const PosEmptyState({
    super.key,
    required this.icon,
    required this.title,
    this.message,
  });
  final IconData icon;
  final String title;
  final String? message;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    return Center(
      child: SingleChildScrollView(
        padding: const EdgeInsets.all(AppSpacing.xl),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(icon, size: 44, color: p.textMuted),
            const SizedBox(height: AppSpacing.md),
            Text(
              title,
              style: Theme.of(context).textTheme.titleMedium,
              textAlign: TextAlign.center,
            ),
            if (message != null) ...[
              const SizedBox(height: AppSpacing.sm),
              Text(
                message!,
                style: Theme.of(context).textTheme.bodyMedium,
                textAlign: TextAlign.center,
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class PosErrorState extends StatelessWidget {
  const PosErrorState({super.key, required this.message, this.onRetry});
  final String message;
  final VoidCallback? onRetry;
  @override
  Widget build(BuildContext context) => PosEmptyState(
    icon: Icons.cloud_off_outlined,
    title: 'Không tải được dữ liệu',
    message: message,
  );
}

/// Bọc FutureBuilder chuẩn: loading / error / data cho mọi màn hình.
class PosAsyncBuilder<T> extends StatelessWidget {
  const PosAsyncBuilder({
    super.key,
    required this.future,
    required this.builder,
  });
  final Future<T> future;
  final Widget Function(BuildContext, T) builder;
  @override
  Widget build(BuildContext context) => FutureBuilder<T>(
    future: future,
    builder: (context, snapshot) {
      // Khi tải lại (đổi từ khoá tìm kiếm), giữ dữ liệu cũ trên màn hình
      // thay vì nhấp nháy spinner và làm mất giỏ/trạng thái đang thao tác.
      if (snapshot.hasData) return builder(context, snapshot.data as T);
      if (snapshot.connectionState != ConnectionState.done) {
        return const Center(child: CircularProgressIndicator());
      }
      if (snapshot.hasError) {
        return PosErrorState(message: '${snapshot.error}');
      }
      return builder(context, snapshot.data as T);
    },
  );
}

/// Natural-height rows: no aspect-ratio constraint on content. The sliver
/// builds only visible rows and uses actual parent width, including padding.
class PosAdaptiveSliverGrid extends StatelessWidget {
  const PosAdaptiveSliverGrid({
    super.key,
    required this.itemCount,
    required this.itemBuilder,
    required this.minItemWidth,
    required this.maxColumns,
  });

  final int itemCount, maxColumns;
  final double minItemWidth;
  final IndexedWidgetBuilder itemBuilder;

  @override
  Widget build(BuildContext context) => SliverLayoutBuilder(
    builder: (context, constraints) {
      const gap = AppSpacing.md;
      final width = constraints.crossAxisExtent;
      final scale = math.max(1.0, MediaQuery.textScalerOf(context).scale(14) / 14);
      final columns = ((width + gap) / (minItemWidth * scale + gap))
          .floor()
          .clamp(1, maxColumns)
          .toInt();
      final cellWidth = math.max(0.0, (width - gap * (columns - 1)) / columns);
      return SliverList.builder(
        itemCount: (itemCount + columns - 1) ~/ columns,
        itemBuilder: (context, row) => Padding(
          padding: const EdgeInsets.only(bottom: gap),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              for (var col = 0; col < columns && row * columns + col < itemCount; col++) ...[
                if (col > 0) const SizedBox(width: gap),
                SizedBox(
                  width: cellWidth,
                  child: itemBuilder(context, row * columns + col),
                ),
              ],
            ],
          ),
        ),
      );
    },
  );
}

/// At narrow widths (or large accessibility text) keep both values readable
/// by stacking. On wide screens neither side gets unbounded horizontal space.
class PosAdaptivePair extends StatelessWidget {
  const PosAdaptivePair({
    super.key,
    required this.leading,
    required this.trailing,
  });

  final Widget leading, trailing;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final scale = math.max(1.0, MediaQuery.textScalerOf(context).scale(14) / 14);
      if (constraints.maxWidth < 420 * scale) {
        return Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          mainAxisSize: MainAxisSize.min,
          children: [leading, const SizedBox(height: AppSpacing.sm), trailing],
        );
      }
      return Row(
        crossAxisAlignment: CrossAxisAlignment.center,
        children: [
          Expanded(flex: 3, child: leading),
          const SizedBox(width: AppSpacing.md),
          Expanded(flex: 2, child: Align(alignment: Alignment.centerRight, child: trailing)),
        ],
      );
    },
  );
}

/// Avoid an orphaned currency symbol without modifying the domain formatter.
/// On very narrow constraints allow the full value to wrap instead of clipping.
class PosValueText extends StatelessWidget {
  const PosValueText(this.value, {super.key, this.style});
  final String value;
  final TextStyle? style;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final resolved = DefaultTextStyle.of(context).style.merge(style);
      final painter = TextPainter(
        text: TextSpan(text: value, style: resolved),
        textDirection: Directionality.of(context),
        textScaler: MediaQuery.textScalerOf(context),
        maxLines: 1,
      )..layout();
      final fits = painter.width <= constraints.maxWidth;
      painter.dispose();
      // Preserve exact existing text when it fits (including semantic value).
      // Otherwise permit a break at thousands separators, keeping ₫ attached.
      final display = fits || !value.endsWith(' ₫') ? value : value.replaceAll('.', '.\u200b').replaceAll(' ₫', '\u00a0₫');
      return Text(display, style: style, semanticsLabel: value);
    },
  );
}
