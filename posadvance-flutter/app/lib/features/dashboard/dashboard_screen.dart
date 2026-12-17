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
      builder: (context, s) => ListView(
        padding: const EdgeInsets.all(AppSpacing.lg),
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
          const SizedBox(height: AppSpacing.lg),
          GridView.count(
            crossAxisCount: MediaQuery.sizeOf(context).width >= 700 ? 3 : 2,
            shrinkWrap: true,
            physics: const NeverScrollableScrollPhysics(),
            mainAxisSpacing: AppSpacing.md,
            crossAxisSpacing: AppSpacing.md,
            childAspectRatio: 1.25,
            children: [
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
            ],
          ),
          const SizedBox(height: AppSpacing.lg),
          PosCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const PosSectionHeader(title: 'Doanh thu 7 ngày'),
                const SizedBox(height: AppSpacing.lg),
                _RevenueBars(values: s.revenueLast7Days),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _RevenueBars extends StatelessWidget {
  const _RevenueBars({required this.values});
  final List<int> values;
  @override
  Widget build(BuildContext context) {
    final p = context.palette;
    final max = values.fold<int>(1, (a, b) => a > b ? a : b);
    return SizedBox(
      height: 140,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          for (final v in values)
            Expanded(
              child: Padding(
                padding: const EdgeInsets.symmetric(horizontal: 4),
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    Container(
                      height: 110 * v / max,
                      decoration: BoxDecoration(
                        color: p.brand,
                        borderRadius: const BorderRadius.vertical(
                          top: Radius.circular(6),
                        ),
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      '${(v / 1000000).toStringAsFixed(1)}tr',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
        ],
      ),
    );
  }
}
