/// Model hiển thị của Foundation. Khi có API contract chính thức, DTO thật
/// sẽ map về các model này trong tầng data; UI không đổi.
class DashboardSummary {
  const DashboardSummary({
    required this.revenueToday,
    required this.orderCount,
    required this.lowStockCount,
    required this.revenueLast7Days,
  });
  final int revenueToday; // VND, số nguyên
  final int orderCount;
  final int lowStockCount;
  final List<int> revenueLast7Days;
}

class ProductItem {
  const ProductItem({
    required this.id,
    required this.name,
    required this.sku,
    required this.price,
    required this.stock,
    this.category = '',
  });
  final String id, name, sku, category;
  final int price, stock;
}

class OrderItem {
  const OrderItem({
    required this.id,
    required this.code,
    required this.customer,
    required this.total,
    required this.status,
    required this.createdLabel,
  });
  final String id, code, customer, status, createdLabel;
  final int total;
}

class StockItem {
  const StockItem({
    required this.productName,
    required this.sku,
    required this.onHand,
    required this.reserved,
  });
  final String productName, sku;
  final int onHand, reserved;
  int get available => onHand - reserved;
  bool get isLow => available <= 5;
}

/// Repository nghiệp vụ: bản thật chờ API contract, bản mock ở data/mock.
abstract interface class MerchantRepository {
  Future<DashboardSummary> dashboardSummary();
  Future<List<ProductItem>> products({String query = ''});
  Future<List<OrderItem>> orders();
  Future<List<StockItem>> stock();
}
