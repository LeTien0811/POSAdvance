import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/widgets/pos_widgets.dart';

class InventoryScreen extends StatefulWidget {
  const InventoryScreen({super.key, required this.repository});
  final MerchantRepository repository;
  @override
  State<InventoryScreen> createState() => _InventoryScreenState();
}

class _InventoryScreenState extends State<InventoryScreen> {
  // Cache future ngoài build: rebuild không gọi lại API.
  late Future<List<StockItem>> _future;

  @override
  void initState() {
    super.initState();
    _future = widget.repository.stock();
  }

  @override
  void didUpdateWidget(InventoryScreen old) {
    super.didUpdateWidget(old);
    if (old.repository != widget.repository) {
      _future = widget.repository.stock();
    }
  }

  @override
  Widget build(BuildContext context) => PosAsyncBuilder<List<StockItem>>(
    future: _future,
    builder: (context, items) => ListView.separated(
      padding: const EdgeInsets.all(AppSpacing.lg),
      itemCount: items.length,
      separatorBuilder: (_, _) => const SizedBox(height: AppSpacing.md),
      itemBuilder: (context, i) {
        final s = items[i];
        return PosCard(
          child: Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      s.productName,
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    Text(
                      '${s.sku} · Tồn ${s.onHand} · Đang giữ ${s.reserved}',
                      style: Theme.of(context).textTheme.bodyMedium,
                    ),
                  ],
                ),
              ),
              Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  Text(
                    '${s.available}',
                    style: Theme.of(context).textTheme.headlineSmall,
                  ),
                  if (s.isLow)
                    const PosBadge(
                      label: 'Sắp hết',
                      tone: PosBadgeTone.warning,
                    ),
                ],
              ),
            ],
          ),
        );
      },
    ),
  );
}
