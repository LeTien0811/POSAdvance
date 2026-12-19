/**
 * Gợi ý nhập liệu danh mục dùng chung System Portal và Merchant Portal.
 * Mã ngành mẫu khớp danh sách ngành hiện có của Merchant Portal
 * (INDUSTRY_CATEGORIES); đây chỉ là gợi ý chọn nhanh, người dùng vẫn
 * nhập tay mã khác được và Backend vẫn là nơi chốt kiểm tra cuối cùng.
 */
export interface CategoryActivityCodeOption {
  readonly code: string;
  readonly label: string;
}

export const CATEGORY_ACTIVITY_CODE_OPTIONS: readonly CategoryActivityCodeOption[] = [
  { code: 'FNB', label: 'Nhà hàng, Quán ăn, Cà phê & Đồ uống' },
  { code: 'RETAIL_FASHION', label: 'Thời trang, Phụ kiện & Mỹ phẩm' },
  { code: 'RETAIL_GROCERY', label: 'Tạp hóa, Siêu thị mini & Thực phẩm' },
  { code: 'RETAIL_ELECTRONICS', label: 'Điện máy, Công nghệ & Phụ kiện' },
  { code: 'RETAIL_GENERAL', label: 'Bán lẻ hàng hóa khác' },
  { code: 'SERVICE_BEAUTY', label: 'Spa, Cắt tóc & Chăm sóc sắc đẹp' },
  { code: 'SERVICE_REPAIR', label: 'Sửa chữa & Bảo dưỡng' },
  { code: 'SERVICE_HOSPITALITY', label: 'Lưu trú & Du lịch' },
  { code: 'OTHER', label: 'Ngành nghề khác' },
];

/**
 * Sinh mã danh mục gợi ý từ tên: bỏ dấu tiếng Việt (kể cả đ/Đ), viết
 * hoa, ký tự không phải chữ/số thành gạch dưới, gộp gạch dưới liên
 * tiếp và cắt tối đa 64 ký tự khớp giới hạn cột code. Tiền tố SYS_
 * dành cho danh mục hệ thống; không tiền tố mà tên tự sinh ra bắt đầu
 * SYS_ thì thêm DM_ phía trước để mã Chuỗi Kinh Doanh không phạm
 * tiền tố hệ thống. Tên không còn ký tự dùng được thì trả tiền tố
 * (SYS_) hoặc chuỗi rỗng để người dùng tự nhập.
 */
export function suggestCategoryCode(name: string, prefix = ''): string {
  const slug = name
    .replace(/[đĐ]/g, 'd')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .replace(/_+/g, '_');
  if (!slug) return prefix;
  const body = prefix && slug.startsWith(prefix) ? slug.slice(prefix.length) : slug;
  const guarded = !prefix && body.startsWith('SYS_') ? 'DM_' + body : prefix + body;
  return guarded.slice(0, 64).replace(/_+$/g, '');
}
