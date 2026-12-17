import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets/pos_widgets.dart';

class OrdersScreen extends StatefulWidget {
  const OrdersScreen({super.key, required this.repository});
  final MerchantRepository repository;
  @override
  State<OrdersScreen> createState() => _OrdersScreenState();
}

class _OrdersScreenState extends State<OrdersScreen> {
  // Cache future ngoài build: rebuild không gọi lại API.
  late Future<List<OrderItem>> _future;

  @override
  void initState() {
    super.initState();
    _future = widget.repository.orders();
  }

  @override
  void didUpdateWidget(OrdersScreen old) {
    super.didUpdateWidget(old);
    if (old.repository != widget.repository) {
      _future = widget.repository.orders();
    }
  }

  PosBadgeTone _tone(String status) => switch (status) {
    'Hoàn thành' => PosBadgeTone.success,
    'Chờ thanh toán' => PosBadgeTone.warning,
    'Đã huỷ' => PosBadgeTone.error,
    _ => PosBadgeTone.neutral,
  };

  @override
  Widget build(BuildContext context) => PosAsyncBuilder<List<OrderItem>>(
    future: _future,
    builder: (context, orders) => orders.isEmpty
        ? const PosEmptyState(
            icon: Icons.receipt_long_outlined,
            title: 'Chưa có đơn hàng',
          )
        : ListView.separated(
            padding: const EdgeInsets.all(AppSpacing.lg),
            itemCount: orders.length,
            separatorBuilder: (_, _) => const SizedBox(height: AppSpacing.md),
            itemBuilder: (context, i) {
              final o = orders[i];
              return PosCard(
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            o.code,
                            style: Theme.of(context).textTheme.titleMedium,
                          ),
                          Text(
                            '${o.customer} · ${o.createdLabel}',
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                          const SizedBox(height: AppSpacing.sm),
                          PosBadge(label: o.status, tone: _tone(o.status)),
                        ],
                      ),
                    ),
                    Text(
                      formatVnd(o.total),
                      style: const TextStyle(fontWeight: FontWeight.w700),
                    ),
                  ],
                ),
              );
            },
          ),
  );
}
