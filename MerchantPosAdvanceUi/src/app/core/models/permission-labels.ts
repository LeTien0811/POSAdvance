import type { SystemPermission } from './staff-access.model';

/** WP-02: nhãn tiếng Việt cho permission; code kỹ thuật chỉ hiển thị phụ. */
export const PERMISSION_RESOURCE_LABELS: Record<string, string> = {
  WORKSPACE: 'Không gian làm việc & Tổng quan', MERCHANT: 'Doanh nghiệp', STORE: 'Cửa hàng',
  MEMBERSHIP: 'Thành viên & Nhân sự', MEMBER: 'Thành viên', MEMBER_ROLE: 'Vai trò thành viên', AUTHORIZATION: 'Phân quyền & Vai trò', GROUP: 'Tập đoàn / Nhóm doanh nghiệp',
  CATEGORY: 'Danh mục ngành hàng', PRODUCT: 'Sản phẩm & Hàng hóa', PRICING: 'Giá bán & Khuyến mãi',
  INVENTORY: 'Kho hàng & Tồn kho', STOCK: 'Nhập xuất & Điều chuyển kho', ORDER: 'Bán hàng & Đơn hàng',
  FINANCE: 'Tài chính & Thanh toán', ACCOUNTING: 'Kế toán & Hồ sơ thuế', TAX: 'Thuế & Kê khai',
  POLICY: 'Chính sách vận hành', KPI: 'Chỉ tiêu & Hiệu suất', CUSTOMER: 'Khách hàng',
  SUPPLIER: 'Nhà cung cấp', LOYALTY: 'Tích điểm khách hàng', MACHINE: 'Trợ lý AI', DOCUMENT: 'Tài liệu',
  REPORTING: 'Báo cáo', SYSTEM: 'Quản trị hệ thống',
};
export const PERMISSION_ACTION_LABELS: Record<string, string> = {
  READ: 'Xem', CREATE: 'Tạo mới', UPDATE: 'Chỉnh sửa', DELETE: 'Xóa', MANAGE: 'Quản lý',
  MANAGEMENT: 'Quản lý', DIRECTORY: 'Xem danh sách', OPERATION: 'Thao tác nghiệp vụ',
  APPROVE: 'Phê duyệt', CANCEL: 'Hủy', EXPORT: 'Xuất dữ liệu', IMPORT: 'Nhập dữ liệu',
  USE: 'Sử dụng', SEARCH: 'Tìm kiếm', DOWNLOAD: 'Tải xuống', RECONCILE: 'Đối soát',
  ACTIVATE: 'Kích hoạt', ARCHIVE: 'Lưu trữ', PUBLISH: 'Công bố', REVIEW: 'Rà soát',
};
export const PERMISSION_CODE_LABELS: Record<string, string> = {
  ROLE_MANAGEMENT: 'Quản lý vai trò & phân quyền', AUTHORIZATION_AUDIT: 'Xem lịch sử phân quyền',
  GROUP_DIRECTORY: 'Xem thông tin nhóm doanh nghiệp', GROUP_MANAGEMENT: 'Quản lý nhóm doanh nghiệp',
  MERCHANT_MANAGEMENT: 'Quản lý doanh nghiệp', STORE_MANAGEMENT: 'Quản lý cửa hàng',
  PRODUCT_MANAGEMENT: 'Quản lý sản phẩm', CATEGORY_MANAGEMENT: 'Quản lý danh mục',
  CATEGORY_READ: 'Xem danh mục', CATEGORY_MANAGE: 'Quản lý danh mục của doanh nghiệp',
  SYSTEM_CATEGORY_READ: 'Xem danh mục hệ thống', SYSTEM_CATEGORY_MANAGE: 'Quản lý danh mục hệ thống',
  PRODUCT_MANAGE: 'Quản lý sản phẩm của doanh nghiệp',
  SYSTEM_PRODUCT_READ: 'Xem sản phẩm mẫu hệ thống', SYSTEM_PRODUCT_MANAGE: 'Quản lý sản phẩm mẫu hệ thống',
  STORE_PRODUCT_OVERRIDE: 'Điều chỉnh cài đặt bán sản phẩm tại điểm kinh doanh',
  STORE_PRODUCT_READ: 'Xem cài đặt bán sản phẩm tại điểm kinh doanh',
  UOM_READ: 'Xem đơn vị tính của doanh nghiệp', UOM_MANAGE: 'Quản lý đơn vị tính của doanh nghiệp',
  SYSTEM_UOM_READ: 'Xem đơn vị tính hệ thống', SYSTEM_UOM_MANAGE: 'Quản lý đơn vị tính hệ thống',
  SYSTEM_VAT_READ: 'Xem phân loại thuế GTGT hệ thống', SYSTEM_VAT_MANAGE: 'Quản lý phân loại thuế GTGT hệ thống',
  CUSTOMER_DIRECTORY: 'Xem danh sách khách hàng', CUSTOMER_OPERATION: 'Thao tác khách hàng',
  SUPPLIER_DIRECTORY: 'Xem danh sách nhà cung cấp', SUPPLIER_OPERATION: 'Thao tác nhà cung cấp',
  LOYALTY_DIRECTORY: 'Xem chương trình tích điểm', LOYALTY_OPERATION: 'Thao tác tích điểm',
  SYSTEM_AUDIT_READ: 'Xem nhật ký hệ thống',
  MEMBERSHIP_INVITATION: 'Mời thành viên', ROLE_ASSIGNMENT: 'Gán vai trò cho thành viên',
  ROLE_DIRECTORY: 'Xem danh sách vai trò',
  MEMBER_ROLE_READ: 'Xem vai trò & phân quyền', MEMBER_ROLE_MANAGE: 'Quản lý vai trò & phân quyền',
  MEMBER_READ: 'Xem danh sách thành viên', MEMBER_MANAGE: 'Quản lý thành viên', ORDER_CREATE: 'Tạo đơn hàng', ORDER_READ: 'Xem đơn hàng',
  ORDER_READ_OWN: 'Xem đơn hàng của mình', ORDER_READ_STORE: 'Xem toàn bộ đơn hàng tại cửa hàng',
  ORDER_UPDATE: 'Cập nhật đơn hàng', ORDER_CANCEL: 'Hủy đơn hàng',
  ORDER_PAYMENT_CONFIRM_OWN: 'Xác nhận thanh toán đơn của mình',
  PRODUCT_READ: 'Xem sản phẩm', PRICING_READ: 'Xem giá bán', PRICING_MANAGE: 'Quản lý giá bán', INVENTORY_READ: 'Xem tồn kho',
  ACCOUNTING_REPORT: 'Xem báo cáo kế toán', PAYMENT_DIRECTORY: 'Xem danh sách thanh toán',
  PAYMENT_OPERATION: 'Thao tác thanh toán', PAYMENT_CONFIGURATION: 'Cấu hình thanh toán',
};
export function permissionGroupLabel(resource: string): string {
  return PERMISSION_RESOURCE_LABELS[resource] ?? resource;
}
/** Nhãn chính: map code -> mô tả backend -> hành động + nhóm -> code (fallback cuối). */
export const PERMISSION_SCOPE_LABELS: Record<string, string> = {
  GROUP: 'Nhóm doanh nghiệp', MERCHANT: 'Doanh nghiệp', STORE: 'Cửa hàng',
  BUSINESS: 'Hệ thống kinh doanh', SYSTEM: 'Hệ thống',
};
export function permissionScopeLabel(scope?: string | null): string {
  return scope ? (PERMISSION_SCOPE_LABELS[scope] ?? scope) : 'Chưa phân loại phạm vi';
}
/** Mô tả chỉ hiển thị khi là mô tả thật, không trùng code/nhãn (seed cũ description=code). */
export function permissionDescription(p: Pick<SystemPermission, 'code' | 'resource' | 'action' | 'description'>): string | null {
  const d = p.description?.trim();
  if (!d || d === p.code || d === permissionLabel(p)) return null;
  return d;
}
export function permissionLabel(p: Pick<SystemPermission, 'code' | 'resource' | 'action' | 'description'>): string {
  if (PERMISSION_CODE_LABELS[p.code]) return PERMISSION_CODE_LABELS[p.code];
  const desc = p.description?.trim();
  if (desc && desc !== p.code) return desc;
  const action = PERMISSION_ACTION_LABELS[p.action];
  if (action) return `${action} — ${permissionGroupLabel(p.resource)}`;
  return p.code;
}
