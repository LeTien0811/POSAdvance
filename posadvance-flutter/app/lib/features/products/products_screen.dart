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
    final next = widget.repository.products(query: v);
    setState(() {
      _future = next;
    });
  }

  @override
  Widget build(BuildContext context) => CustomScrollView(
    slivers: [
      SliverToBoxAdapter(
        child: Padding(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: PosSearchField(hint: 'Tìm theo tên hoặc SKU', onChanged: _onQueryChanged),
        ),
      ),
      FutureBuilder<List<ProductItem>>(
        future: _future,
        builder: (context, snapshot) {
          if (!snapshot.hasData) {
            return SliverToBoxAdapter(
              child: snapshot.hasError
                  ? PosErrorState(message: '${snapshot.error}')
                  : const Center(child: CircularProgressIndicator()),
            );
          }
          final products = snapshot.data!;
          if (products.isEmpty) {
            return const SliverToBoxAdapter(
              child: PosEmptyState(icon: Icons.inventory_2_outlined, title: 'Không có sản phẩm'),
            );
          }
          return SliverPadding(
            padding: const EdgeInsets.fromLTRB(AppSpacing.lg, 0, AppSpacing.lg, AppSpacing.lg),
            sliver: SliverList.builder(
              itemCount: products.length,
              itemBuilder: (context, i) {
                final p = products[i];
                return Padding(
                  padding: const EdgeInsets.only(bottom: AppSpacing.md),
                  child: PosCard(
                    child: PosAdaptivePair(
                      leading: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(p.name, style: Theme.of(context).textTheme.titleMedium),
                          Text(
                            '${p.sku} · ${p.category} · Tồn ${p.stock}',
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                        ],
                      ),
                      trailing: PosValueText(
                        formatVnd(p.price),
                        style: const TextStyle(fontWeight: FontWeight.w700),
                      ),
                    ),
                  ),
                );
              },
            ),
          );
        },
      ),
    ],
  );
}
