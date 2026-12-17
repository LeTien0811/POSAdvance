import 'dart:math' as math;

import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets/pos_widgets.dart';

class DashboardScreen extends StatefulWidget {
  const DashboardScreen({
    super.key,
    required this.repository,
    this.workspaceName,
  });
  final MerchantRepository repository;
  final String? workspaceName;
  @override
  State<DashboardScreen> createState() => _DashboardScreenState();
}

class _DashboardScreenState extends State<DashboardScreen> {
  // Cache future ngoài build: rebuild (đổi theme/resize) không gọi lại API.
  late Future<DashboardSummary> _future;

  @override
  void initState() {
    super.initState();
    _future = widget.repository.dashboardSummary();
  }

  @override
  void didUpdateWidget(DashboardScreen old) {
    super.didUpdateWidget(old);
    if (old.repository != widget.repository) {
      _future = widget.repository.dashboardSummary();
    }
  }

  @override
  Widget build(BuildContext context) {
    return PosAsyncBuilder<DashboardSummary>(
      future: _future,
      builder: (context, s) {
        final cards = [
          PosStatCard(
            label: 'Doanh thu hôm nay',
            value: formatVnd(s.revenueToday),
            icon: Icons.trending_up,
            caption: '${s.orderCount} đơn hàng',
          ),
          PosStatCard(
            label: 'Đơn hàng',
            value: '${s.orderCount}',
            icon: Icons.receipt_long_outlined,
            caption: 'Trong ngày',
          ),
          PosStatCard(
            label: 'Sắp hết hàng',
            value: '${s.lowStockCount}',
            icon: Icons.inventory_2_outlined,
            caption: 'Cần nhập thêm',
          ),
        ];
        return CustomScrollView(
          slivers: [
            SliverPadding(
              padding: const EdgeInsets.all(AppSpacing.lg),
              sliver: SliverList.list(
                children: [
                  Text(
                    widget.workspaceName ?? 'Tổng quan hoạt động',
                    style: Theme.of(context).textTheme.headlineMedium,
                  ),
                  const SizedBox(height: 4),
                  Text(
                    'Doanh thu, đơn hàng và tồn kho trong ngày.',
                    style: Theme.of(context).textTheme.bodyMedium,
                  ),
                ],
              ),
            ),
            SliverPadding(
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
              sliver: PosAdaptiveSliverGrid(
                itemCount: cards.length,
                minItemWidth: 180,
                maxColumns: 3,
                itemBuilder: (context, index) => cards[index],
              ),
            ),
            SliverPadding(
              padding: const EdgeInsets.all(AppSpacing.lg),
              sliver: SliverToBoxAdapter(
                child: PosCard(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      const PosSectionHeader(title: 'Doanh thu 7 ngày'),
                      const SizedBox(height: AppSpacing.lg),
                      _RevenueBars(values: s.revenueLast7Days),
                    ],
                  ),
                ),
              ),
            ),
          ],
        );
      },
    );
  }
}

class _RevenueBars extends StatelessWidget {
  const _RevenueBars({required this.values});
  final List<int> values;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    if (values.isEmpty) return const Text('Chưa có dữ liệu doanh thu');
    final max = values.fold<int>(1, (a, b) => math.max(a, b));
    final labels = values.map((v) => '${(v / 1000000).toStringAsFixed(1)}tr').toList();
    final style = Theme.of(context).textTheme.bodySmall!;
    final scaler = MediaQuery.textScalerOf(context);
    var labelWidth = 0.0;
    for (final label in labels) {
      final painter = TextPainter(
        text: TextSpan(text: label, style: style),
        textDirection: Directionality.of(context),
        textScaler: scaler,
        maxLines: 1,
      )..layout();
      labelWidth = math.max(labelWidth, painter.width);
      painter.dispose();
    }
    return LayoutBuilder(
      builder: (context, constraints) => SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: SizedBox(
          width: math.max(constraints.maxWidth, (labelWidth + 12) * values.length),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              for (var i = 0; i < values.length; i++)
                Expanded(
                  child: Padding(
                    padding: const EdgeInsets.symmetric(horizontal: 4),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Container(
                          width: double.infinity,
                          height: (110 * values[i] / max).clamp(0.0, 110.0).toDouble(),
                          decoration: BoxDecoration(
                            color: p.brand,
                            borderRadius: const BorderRadius.vertical(top: Radius.circular(6)),
                          ),
                        ),
                        const SizedBox(height: 6),
                        Text(labels[i], style: style, softWrap: false),
                      ],
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}
