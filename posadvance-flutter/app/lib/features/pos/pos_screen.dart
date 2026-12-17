import 'package:flutter/material.dart';

import '../../core/theme/app_tokens.dart';
import '../../domain/models.dart';
import '../../shared/format.dart';
import '../../shared/widgets/pos_widgets.dart';

/// Màn hình POS Foundation: lưới sản phẩm + giỏ hàng cục bộ.
/// Thanh toán thật chờ contract Order/Payment (docs/API_CONTRACTS_NEEDED.md).
class PosScreen extends StatefulWidget {
  const PosScreen({super.key, required this.repository});
  final MerchantRepository repository;
  @override
  State<PosScreen> createState() => _PosScreenState();
}

class _PosScreenState extends State<PosScreen> {
  // Giỏ giữ snapshot sản phẩm: lọc tìm kiếm ẩn sản phẩm khỏi lưới nhưng
  // tổng tiền giỏ không được mất phần đã chọn.
  final _cart = <String, (ProductItem, int)>{};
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

  int get _total =>
      _cart.values.fold(0, (sum, line) => sum + line.$1.price * line.$2);

  @override
  Widget build(BuildContext context) {
    return CustomScrollView(
      slivers: [
        SliverToBoxAdapter(
          child: Padding(
            padding: const EdgeInsets.all(AppSpacing.lg),
            child: PosSearchField(
              hint: 'Tìm sản phẩm hoặc SKU',
              onChanged: _onQueryChanged,
            ),
          ),
        ),
        SliverToBoxAdapter(
          child: Padding(
            padding: const EdgeInsets.fromLTRB(AppSpacing.lg, 0, AppSpacing.lg, AppSpacing.md),
            child: PosCard(
              child: PosAdaptivePair(
                leading: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('Tổng cộng', style: Theme.of(context).textTheme.bodyMedium),
                    PosValueText(formatVnd(_total), style: Theme.of(context).textTheme.headlineSmall),
                  ],
                ),
                trailing: PosButton(
                  label: 'Thanh toán',
                  icon: Icons.point_of_sale,
                  onPressed: _cart.isEmpty
                      ? null
                      : () {
                          ScaffoldMessenger.of(context).showSnackBar(
                            const SnackBar(content: Text('Chờ API contract Order/Payment để thanh toán thật.')),
                          );
                        },
                ),
              ),
            ),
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
                child: PosEmptyState(icon: Icons.search_off, title: 'Không tìm thấy sản phẩm'),
              );
            }
            return SliverPadding(
              padding: const EdgeInsets.symmetric(horizontal: AppSpacing.lg),
              sliver: PosAdaptiveSliverGrid(
                itemCount: products.length,
                minItemWidth: 200,
                maxColumns: 4,
                itemBuilder: (context, i) {
                  final p = products[i];
                  final qty = _cart[p.id]?.$2 ?? 0;
                  return PosCard(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(p.name, style: Theme.of(context).textTheme.titleMedium),
                        PosValueText(
                          formatVnd(p.price),
                          style: TextStyle(color: context.palette.brand, fontWeight: FontWeight.w700),
                        ),
                        const SizedBox(height: AppSpacing.sm),
                        Row(
                          children: [
                            IconButton.filledTonal(
                              tooltip: 'Giảm số lượng ${p.name}',
                              onPressed: qty == 0
                                  ? null
                                  : () => setState(() {
                                      if (qty == 1) {
                                        _cart.remove(p.id);
                                      } else {
                                        _cart[p.id] = (p, qty - 1);
                                      }
                                    }),
                              icon: const Icon(Icons.remove, size: 18),
                            ),
                            Expanded(child: Text('$qty', textAlign: TextAlign.center)),
                            IconButton.filled(
                              tooltip: 'Tăng số lượng ${p.name}',
                              onPressed: () => setState(() => _cart[p.id] = (p, qty + 1)),
                              icon: const Icon(Icons.add, size: 18),
                            ),
                          ],
                        ),
                      ],
                    ),
                  );
                },
              ),
            );
          },
        ),
        const SliverToBoxAdapter(child: SizedBox(height: AppSpacing.lg)),
      ],
    );
  }
}
