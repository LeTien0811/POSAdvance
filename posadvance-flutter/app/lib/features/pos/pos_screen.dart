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
    setState(() => _future = widget.repository.products(query: v));
  }

  int get _total =>
      _cart.values.fold(0, (sum, line) => sum + line.$1.price * line.$2);

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Padding(
          padding: const EdgeInsets.all(AppSpacing.lg),
          child: PosSearchField(
            hint: 'Tìm sản phẩm hoặc SKU',
            onChanged: _onQueryChanged,
          ),
        ),
        Expanded(
          child: PosAsyncBuilder<List<ProductItem>>(
            future: _future,
            builder: (context, products) {
              if (products.isEmpty) {
                return const PosEmptyState(
                  icon: Icons.search_off,
                  title: 'Không tìm thấy sản phẩm',
                );
              }
              return Column(
                children: [
                  Expanded(
                    child: GridView.builder(
                      padding: const EdgeInsets.symmetric(
                        horizontal: AppSpacing.lg,
                      ),
                      gridDelegate: SliverGridDelegateWithFixedCrossAxisCount(
                        crossAxisCount: MediaQuery.sizeOf(context).width >= 700
                            ? 4
                            : 2,
                        mainAxisSpacing: AppSpacing.md,
                        crossAxisSpacing: AppSpacing.md,
                        childAspectRatio: 1.05,
                      ),
                      itemCount: products.length,
                      itemBuilder: (context, i) {
                        final p = products[i];
                        final qty = _cart[p.id]?.$2 ?? 0;
                        return PosCard(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Expanded(
                                child: Text(
                                  p.name,
                                  style: Theme.of(context)
                                      .textTheme
                                      .titleMedium,
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                ),
                              ),
                              Text(
                                formatVnd(p.price),
                                style: TextStyle(
                                  color: context.palette.brand,
                                  fontWeight: FontWeight.w700,
                                ),
                              ),
                              const SizedBox(height: AppSpacing.sm),
                              Row(
                                children: [
                                  IconButton.filledTonal(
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
                                  Expanded(
                                    child: Text(
                                      '$qty',
                                      textAlign: TextAlign.center,
                                    ),
                                  ),
                                  IconButton.filled(
                                    onPressed: () => setState(
                                      () => _cart[p.id] = (p, qty + 1),
                                    ),
                                    icon: const Icon(Icons.add, size: 18),
                                  ),
                                ],
                              ),
                            ],
                          ),
                        );
                      },
                    ),
                  ),
                  SafeArea(
                    child: Padding(
                      padding: const EdgeInsets.all(AppSpacing.lg),
                      child: Row(
                        children: [
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  'Tổng cộng',
                                  style: Theme.of(context).textTheme.bodyMedium,
                                ),
                                Text(
                                  formatVnd(_total),
                                  style: Theme.of(context)
                                      .textTheme
                                      .headlineSmall,
                                ),
                              ],
                            ),
                          ),
                          PosButton(
                            label: 'Thanh toán',
                            icon: Icons.point_of_sale,
                            onPressed: _cart.isEmpty
                                ? null
                                : () {
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      const SnackBar(
                                        content: Text(
                                          'Chờ API contract Order/Payment để thanh toán thật.',
                                        ),
                                      ),
                                    );
                                  },
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
              );
            },
          ),
        ),
      ],
    );
  }
}
