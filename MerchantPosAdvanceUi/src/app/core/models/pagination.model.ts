/**
 * FINPOS Core Pagination Models
 * Single Source of Truth cho cấu trúc phân trang Backend và bảng PrimeNG p-table.
 */

export type SortOrderDirection = 'asc' | 'desc' | 'none';

/**
 * Cấu trúc truy vấn phân trang gửi lên Backend API
 */
export interface PageQuery {
  /** Chỉ số trang, quy ước mặc định 0-indexed theo Spring Data */
  page: number;
  /** Số lượng bản ghi mỗi trang */
  size: number;
  /** Tên trường cần sắp xếp (nếu có) */
  sortField?: string;
  /** Hướng sắp xếp: asc | desc | none */
  sortOrder?: SortOrderDirection;
  /** Từ khóa tìm kiếm tổng thể */
  search?: string;
  /** Các bộ lọc trường tùy chọn */
  filters?: Record<string, unknown>;
}

/**
 * Cấu trúc kết quả phân trang chuẩn hóa cho toàn bộ Frontend FINPOS
 */
export interface PageResult<T> {
  /** Danh sách dữ liệu của trang hiện tại */
  items: T[];
  /** Tổng số bản ghi trên toàn hệ thống */
  totalElements: number;
  /** Trang hiện tại (0-indexed) */
  page: number;
  /** Kích thước trang */
  size: number;
  /** Tổng số trang */
  totalPages: number;
}

/**
 * Cấu trúc phân trang chuẩn từ Spring Boot Data Page<T>
 */
export interface SpringPageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
  numberOfElements?: number;
  first?: boolean;
  last?: boolean;
  empty?: boolean;
}
