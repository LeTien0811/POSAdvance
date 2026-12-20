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

/**
 * Lỗi thuế chặn thêm giỏ (TAX-UNLOCK-1): POS hiện banner kèm nút
 * Cấu hình thuế theo quyền, thay vì chỉ toast rồi thôi.
 */
export const TAX_BLOCKED_CODES: ReadonlySet<string> = new Set([
  'PROFILE_MISSING',
  'DIRECT_METHOD_NOT_YET_ENABLED',
  'TAX_DIRECT_BASIS_UNSUPPORTED',
]);

export function posErrorCode(error: unknown): string | null {
  return errorCodeOf(error);
}

/** Mã lỗi thuế chặn bán, null nếu lỗi không thuộc nhóm thuế. */
export function taxBlockedCode(error: unknown): string | null {
  const code = posErrorCode(error);
  return code && TAX_BLOCKED_CODES.has(code) ? code : null;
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
