import type { SystemPermission } from './staff-access.model';

/** WP-02: nhãn tiếng Việt cho permission; code kỹ thuật chỉ hiển thị phụ. */
export const PERMISSION_RESOURCE_LABELS: Record<string, string> = {
  WORKSPACE: 'Không gian làm việc & Tổng quan', MERCHANT: 'Doanh nghiệp', STORE: 'Cửa hàng',
  MEMBERSHIP: 'Thành viên & Nhân sự', AUTHORIZATION: 'Phân quyền & Vai trò', GROUP: 'Tập đoàn / Nhóm doanh nghiệp',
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
  CUSTOMER_DIRECTORY: 'Xem danh sách khách hàng', CUSTOMER_OPERATION: 'Thao tác khách hàng',
  SUPPLIER_DIRECTORY: 'Xem danh sách nhà cung cấp', SUPPLIER_OPERATION: 'Thao tác nhà cung cấp',
  LOYALTY_DIRECTORY: 'Xem chương trình tích điểm', LOYALTY_OPERATION: 'Thao tác tích điểm',
  SYSTEM_AUDIT_READ: 'Xem nhật ký hệ thống',
};
export function permissionGroupLabel(resource: string): string {
  return PERMISSION_RESOURCE_LABELS[resource] ?? resource;
}
/** Nhãn chính: map code -> mô tả backend -> hành động + nhóm -> code (fallback cuối). */
export function permissionLabel(p: Pick<SystemPermission, 'code' | 'resource' | 'action' | 'description'>): string {
  if (PERMISSION_CODE_LABELS[p.code]) return PERMISSION_CODE_LABELS[p.code];
  if (p.description?.trim()) return p.description.trim();
  const action = PERMISSION_ACTION_LABELS[p.action];
  if (action) return `${action} — ${permissionGroupLabel(p.resource)}`;
  return p.code;
}
