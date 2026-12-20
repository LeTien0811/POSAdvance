import {
  errorCodeOf,
  knownErrorMessage,
} from '../../../../core/error-message-mapper';

/**
 * Câu tiếng Việt cho lỗi tại quầy, dùng chung bảng dịch ở core để
 * không lệch chữ với toast toàn cục. Đọc mã từ err.error.status,
 * không hiện mã lỗi thô cho thu ngân.
 */
const SELLABLE_REASON_MESSAGES: Readonly<Record<string, string>> = {
  PRODUCT_INACTIVE: 'Sản phẩm đã ngưng hoạt động.',
  CATEGORY_INACTIVE: 'Danh mục của sản phẩm đã ngưng.',
  STORE_NOT_SELLING: 'Sản phẩm đang tắt bán tại Điểm Kinh Doanh này.',
  POS_HIDDEN: 'Sản phẩm đang ẩn khỏi quầy tại Điểm Kinh Doanh này.',
  PRODUCT_NOT_SELLABLE: 'Sản phẩm chưa đủ điều kiện bán tại quầy.',
};

export function posErrorCode(error: unknown): string | null {
  return errorCodeOf(error);
}

export function mapPosError(error: unknown, fallback: string): string {
  const known = knownErrorMessage(posErrorCode(error));
  if (known) {
    return known.detail;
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
