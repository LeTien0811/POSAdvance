/**
 * Đọc mã lỗi nghiệp vụ từ err.error.status (contract ErrorResponse)
 * và đổi sang câu tiếng Việt cho thu ngân. Dùng chung cho 6B-1a/1b/1c,
 * không hiện mã lỗi thô một mình cho người dùng.
 */
const POS_ERROR_MESSAGES: Readonly<Record<string, string>> = {
  POS_SCAN_NOT_FOUND: 'Không tìm thấy sản phẩm với mã này.',
  PRODUCT_SCAN_CODE_AMBIGUOUS:
    'Mã này đang trùng nhiều sản phẩm. Kiểm tra lại mã vạch/SKU trước khi bán.',
  PRICE_NOT_CONFIGURED: 'Sản phẩm chưa được cấu hình giá bán.',
  INSUFFICIENT_STOCK: 'Tồn kho không đủ để bán số lượng này.',
  CART_PRODUCT_NOT_SELLABLE_AT_STORE:
    'Sản phẩm đang tắt bán hoặc ẩn khỏi quầy tại Điểm Kinh Doanh này.',
  WORKSPACE_CONTEXT_INVALID:
    'Ngữ cảnh Điểm Kinh Doanh không hợp lệ. Chọn lại Điểm rồi thử lại.',
  WORKSPACE_CONTEXT_REVOKED:
    'Quyền tại Điểm Kinh Doanh này đã thay đổi. Tải lại trang hoặc chọn Điểm khác.',
};

const SELLABLE_REASON_MESSAGES: Readonly<Record<string, string>> = {
  PRODUCT_INACTIVE: 'Sản phẩm đã ngưng hoạt động.',
  CATEGORY_INACTIVE: 'Danh mục của sản phẩm đã ngưng.',
  STORE_NOT_SELLING: 'Sản phẩm đang tắt bán tại Điểm Kinh Doanh này.',
  POS_HIDDEN: 'Sản phẩm đang ẩn khỏi quầy tại Điểm Kinh Doanh này.',
  PRODUCT_NOT_SELLABLE: 'Sản phẩm chưa đủ điều kiện bán tại quầy.',
};

export function posErrorCode(error: unknown): string | null {
  const code = (error as { error?: { status?: unknown } } | null)?.error?.status;
  return typeof code === 'string' && code.length > 0 ? code : null;
}

export function mapPosError(error: unknown, fallback: string): string {
  const code = posErrorCode(error);
  if (code && POS_ERROR_MESSAGES[code]) {
    return POS_ERROR_MESSAGES[code];
  }
  const httpStatus = (error as { status?: unknown } | null)?.status;
  if (httpStatus === 403) {
    return 'Tài khoản chưa có quyền bán hàng tại Điểm Kinh Doanh này.';
  }
  if (httpStatus === 0) {
    return 'Mất kết nối tới máy chủ. Kiểm tra mạng rồi thử lại.';
  }
  return fallback;
}

export function sellableReasonMessage(reason: string | null): string {
  if (!reason) {
    return 'Sản phẩm chưa bán được tại quầy.';
  }
  return SELLABLE_REASON_MESSAGES[reason] ?? 'Sản phẩm chưa bán được tại quầy.';
}
