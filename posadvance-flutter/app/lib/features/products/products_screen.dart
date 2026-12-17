import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets/pos_widgets.dart';

class ProductsScreen extends StatefulWidget {
  const ProductsScreen({super.key, required this.repository});
  final MerchantRepository repository;
  @override
  State<ProductsScreen> createState() => _ProductsScreenState();
}

class _ProductsScreenState extends State<ProductsScreen> {
  late Future<List<ProductItem>> _future;

  @override
  void initState() {
    super.initState();
    _future = widget.repository.products();
  }

  void _onQueryChanged(String v) {
    setState(() => _future = widget.repository.products(query: v));
  }

  @override
  Widget build(BuildContext context) => Column(
    children: [
      Padding(
        padding: const EdgeInsets.all(AppSpacing.lg),
        child: PosSearchField(
          hint: 'Tìm theo tên hoặc SKU',
          onChanged: _onQueryChanged,
        ),
      ),
      Expanded(
        child: PosAsyncBuilder<List<ProductItem>>(
          future: _future,
          builder: (context, products) => products.isEmpty
              ? const PosEmptyState(
                  icon: Icons.inventory_2_outlined,
                  title: 'Không có sản phẩm',
                )
              : ListView.separated(
                  padding: const EdgeInsets.fromLTRB(
                    AppSpacing.lg,
                    0,
                    AppSpacing.lg,
                    AppSpacing.lg,
                  ),
                  itemCount: products.length,
                  separatorBuilder: (_, _) =>
                      const SizedBox(height: AppSpacing.md),
                  itemBuilder: (context, i) {
                    final p = products[i];
                    return PosCard(
                      child: Row(
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  p.name,
                                  style: Theme.of(context)
                                      .textTheme
                                      .titleMedium,
                                ),
                                Text(
                                  '${p.sku} · ${p.category} · Tồn ${p.stock}',
                                  style: Theme.of(context).textTheme.bodyMedium,
                                ),
                              ],
                            ),
                          ),
                          Text(
                            formatVnd(p.price),
                            style: const TextStyle(fontWeight: FontWeight.w700),
                          ),
                        ],
                      ),
                    );
                  },
                ),
        ),
      ),
    ],
  );
}
