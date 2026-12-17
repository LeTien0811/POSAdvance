import 'package:flutter/material.dart';

/// Danh mục module đồng bộ nhãn với navigation Merchant Portal web
/// (dashboard.navigation.ts). Hiển thị hay không do Backend quyết định qua
/// allowedFeatureIds (View/Action) — app không hardcode quyền người dùng.
class NavModule {
  const NavModule(this.id, this.label, this.icon, this.description);
  final String id, label, description;
  final IconData icon;
}

const navModules = <NavModule>[
  NavModule(
    'dashboard',
    'Tổng quan',
    Icons.dashboard_outlined,
    'Tổng quan hoạt động',
  ),
  NavModule(
    'pos',
    'Bán hàng (POS)',
    Icons.point_of_sale,
    'Tạo đơn hàng tại quầy',
  ),
  NavModule(
    'orders',
    'Đơn hàng',
    Icons.receipt_long_outlined,
    'Danh sách đơn hàng',
  ),
  NavModule(
    'products',
    'Sản phẩm',
    Icons.inventory_2_outlined,
    'Danh sách sản phẩm',
  ),
  NavModule(
    'inventory',
    'Kho hàng',
    Icons.warehouse_outlined,
    'Tồn kho theo cửa hàng',
  ),
  NavModule('categories', 'Danh mục', Icons.sell_outlined, 'Quản lý danh mục'),
  NavModule(
    'pricing',
    'Giá & Khuyến mãi',
    Icons.percent_outlined,
    'Giá bán và khuyến mãi',
  ),
  NavModule(
    'finance',
    'Tài chính',
    Icons.account_balance_wallet_outlined,
    'Dòng tiền, đối soát, ca tiền mặt',
  ),
  NavModule(
    'customer-debt',
    'Sổ nợ khách hàng',
    Icons.menu_book_outlined,
    'Dư nợ và phân bổ thu nợ',
  ),
  NavModule(
    'customers',
    'Khách hàng',
    Icons.people_outline,
    'Danh bạ khách hàng',
  ),
  NavModule(
    'staff',
    'Nhân sự & Phân quyền',
    Icons.badge_outlined,
    'Nhân viên, lời mời, vai trò',
  ),
  NavModule(
    'stores',
    'Cửa hàng',
    Icons.storefront_outlined,
    'Quản lý cửa hàng',
  ),
  NavModule(
    'policies',
    'Chính sách vận hành',
    Icons.policy_outlined,
    'Chính sách và quy định',
  ),
  NavModule(
    'tax',
    'Kế toán & Thuế',
    Icons.calculate_outlined,
    'Sổ cái, hồ sơ thuế, dữ liệu thuế nháp',
  ),
  NavModule(
    'work-queue',
    'Việc cần xử lý',
    Icons.task_alt_outlined,
    'Hàng đợi phê duyệt',
  ),
  NavModule(
    'targets',
    'Chỉ tiêu',
    Icons.flag_outlined,
    'Chỉ tiêu và hiệu suất',
  ),
  NavModule(
    'ai-assistant',
    'AI Assistant',
    Icons.smart_toy_outlined,
    'Trợ lý AI có trích dẫn',
  ),
  NavModule(
    'settings',
    'Cài đặt',
    Icons.settings_outlined,
    'Hồ sơ doanh nghiệp',
  ),
];

/// Lọc navigation theo quyền Backend cấp. Không cấp = không hiển thị.
/// Chuẩn hoá id Backend (view UPPERCASE cũ) về kebab-case của catalog,
/// phòng khi Backend chưa map. Không tự mở module ngoài danh sách cấp.
const _backendViewAliases = <String, String>{
  'PRODUCTS': 'products', 'POS': 'pos', 'ORDERS': 'orders',
  'CATEGORIES': 'categories', 'PRICING': 'pricing', 'INVENTORY': 'inventory',
  'STOCK': 'inventory', 'FINANCE': 'finance', 'CUSTOMERS': 'customers',
  'STAFF': 'staff', 'ROLES': 'staff', 'STORES': 'stores',
  'POLICIES': 'policies', 'ACCOUNTING': 'tax',
  'MERCHANT_SETTINGS': 'settings', 'KPI': 'targets',
  'WORKSPACE_OPS': 'dashboard', 'CASH_SHIFTS': 'finance',
  'SALES_RETURNS': 'orders', 'SUPPLIERS': 'inventory',
};

Set<String> normalizeFeatureIds(Set<String> ids) =>
    ids.map((id) => _backendViewAliases[id] ?? id).toSet();

List<NavModule> visibleModules(Set<String> allowedFeatureIds) {
  final allowed = normalizeFeatureIds(allowedFeatureIds);
  return navModules.where((m) => allowed.contains(m.id)).toList();
}
