import '../../domain/models.dart';

/// DỮ LIỆU MOCK — chỉ dùng khi POSADVANCE_MOCK=true ở bản dev/test.
/// Release build ép tắt mock trong AppConfig. Không dùng cho production.
class MockMerchantRepository implements MerchantRepository {
  static const _products = [
    ProductItem(
      id: 'p1',
      name: 'Cà phê hạt Arabica 500g',
      sku: 'CF-ARA-500',
      price: 185000,
      stock: 42,
      category: 'Đồ uống',
    ),
    ProductItem(
      id: 'p2',
      name: 'Trà ô long hộp 250g',
      sku: 'TE-OLO-250',
      price: 120000,
      stock: 8,
      category: 'Đồ uống',
    ),
    ProductItem(
      id: 'p3',
      name: 'Sữa tươi tiệt trùng 1L',
      sku: 'DA-MILK-1L',
      price: 34000,
      stock: 120,
      category: 'Thực phẩm',
    ),
    ProductItem(
      id: 'p4',
      name: 'Bánh quy bơ 300g',
      sku: 'SN-COO-300',
      price: 56000,
      stock: 3,
      category: 'Đồ ăn nhẹ',
    ),
    ProductItem(
      id: 'p5',
      name: 'Nước suối 500ml (thùng 24)',
      sku: 'DR-WAT-24',
      price: 96000,
      stock: 65,
      category: 'Đồ uống',
    ),
  ];

  @override
  Future<DashboardSummary> dashboardSummary() async => const DashboardSummary(
    revenueToday: 12840000,
    orderCount: 86,
    lowStockCount: 2,
    revenueLast7Days: [
      8200000,
      9100000,
      7600000,
      10400000,
      11800000,
      13200000,
      12840000,
    ],
  );

  @override
  Future<List<ProductItem>> products({String query = ''}) async {
    final q = query.trim().toLowerCase();
    if (q.isEmpty) return _products;
    return _products
        .where(
          (p) =>
              p.name.toLowerCase().contains(q) ||
              p.sku.toLowerCase().contains(q),
        )
        .toList();
  }

  @override
  Future<List<OrderItem>> orders() async => const [
    OrderItem(
      id: 'o1',
      code: 'DH-20261213-086',
      customer: 'Khách lẻ',
      total: 185000,
      status: 'Hoàn thành',
      createdLabel: 'Hôm nay 09:42',
    ),
    OrderItem(
      id: 'o2',
      code: 'DH-20261213-085',
      customer: 'Nguyễn Văn A',
      total: 432000,
      status: 'Hoàn thành',
      createdLabel: 'Hôm nay 09:15',
    ),
    OrderItem(
      id: 'o3',
      code: 'DH-20261213-084',
      customer: 'Trần Thị B',
      total: 96000,
      status: 'Chờ thanh toán',
      createdLabel: 'Hôm nay 08:57',
    ),
    OrderItem(
      id: 'o4',
      code: 'DH-20261212-231',
      customer: 'Khách lẻ',
      total: 56000,
      status: 'Đã huỷ',
      createdLabel: 'Hôm qua 20:11',
    ),
  ];

  @override
  Future<List<StockItem>> stock() async => const [
    StockItem(
      productName: 'Cà phê hạt Arabica 500g',
      sku: 'CF-ARA-500',
      onHand: 42,
      reserved: 2,
    ),
    StockItem(
      productName: 'Trà ô long hộp 250g',
      sku: 'TE-OLO-250',
      onHand: 8,
      reserved: 0,
    ),
    StockItem(
      productName: 'Bánh quy bơ 300g',
      sku: 'SN-COO-300',
      onHand: 3,
      reserved: 1,
    ),
    StockItem(
      productName: 'Sữa tươi tiệt trùng 1L',
      sku: 'DA-MILK-1L',
      onHand: 120,
      reserved: 10,
    ),
  ];
}

/// Feature id mock cấp cho dev để xem đủ navigation.
/// Bản thật lấy từ View/Action của Backend, không dùng danh sách này.
const mockAllowedFeatureIds = {
  'dashboard',
  'pos',
  'orders',
  'products',
  'inventory',
  'finance',
  'categories',
  'pricing',
  'customers',
  'customer-debt',
  'staff',
  'stores',
  'policies',
  'tax',
  'ai-assistant',
  'settings',
  'work-queue',
  'targets',
};
