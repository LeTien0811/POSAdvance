/**
 * Chuẩn hóa lỗi HTTP thành câu tiếng Việt rõ ràng cho người dùng.
 * Mã lỗi máy đọc nằm ở err.error.status (contract ErrorResponse) và
 * chỉ dùng để tra bảng dịch; tuyệt đối không hiện mã thô hay
 * error.error.message (Backend mang mã máy đọc làm message) lên toast.
 * Mã chưa có trong bảng dịch thì hiện câu dự phòng dễ hiểu, vẫn có
 * toast để người dùng nhận biết lỗi.
 */
export interface UserErrorMessage {
  summary: string;
  detail: string;
  /** Thời gian toast tự ẩn (ms). */
  life: number;
}

const ERROR_MESSAGES: Readonly<Record<string, UserErrorMessage>> = {
  POS_SCAN_NOT_FOUND: {
    summary: 'Không tìm thấy sản phẩm',
    detail: 'Không tìm thấy sản phẩm với mã này.',
    life: 4000,
  },
  PRODUCT_SCAN_CODE_AMBIGUOUS: {
    summary: 'Mã bị trùng',
    detail:
      'Mã này đang trùng nhiều sản phẩm. Kiểm tra lại mã vạch/SKU trước khi bán.',
    life: 4000,
  },
  PRICE_NOT_CONFIGURED: {
    summary: 'Chưa có giá bán',
    detail: 'Sản phẩm chưa được cấu hình giá bán.',
    life: 5000,
  },
  INSUFFICIENT_STOCK: {
    summary: 'Không đủ tồn kho',
    detail: 'Tồn kho không đủ để bán số lượng này.',
    life: 5000,
  },
  CART_PRODUCT_NOT_SELLABLE_AT_STORE: {
    summary: 'Chưa bán được tại quầy',
    detail:
      'Sản phẩm đang tắt bán hoặc ẩn khỏi quầy tại Điểm Kinh Doanh này.',
    life: 5000,
  },
  WORKSPACE_CONTEXT_INVALID: {
    summary: 'Ngữ cảnh không hợp lệ',
    detail: 'Ngữ cảnh Điểm Kinh Doanh không hợp lệ. Chọn lại Điểm rồi thử lại.',
    life: 5000,
  },
  WORKSPACE_CONTEXT_REVOKED: {
    summary: 'Quyền đã thay đổi',
    detail:
      'Quyền tại Điểm Kinh Doanh này đã thay đổi. Tải lại trang hoặc chọn Điểm khác.',
    life: 5000,
  },
};

/** Đọc mã lỗi nghiệp vụ từ err.error.status, không đọc message thô. */
export function errorCodeOf(error: unknown): string | null {
  const code = (error as { error?: { status?: unknown } } | null)?.error?.status;
  return typeof code === 'string' && code.length > 0 ? code : null;
}

/** Câu hiển thị cho một mã lỗi đã biết, null nếu chưa có trong bảng dịch. */
export function knownErrorMessage(code: string | null): UserErrorMessage | null {
  return code ? (ERROR_MESSAGES[code] ?? null) : null;
}

/**
 * Câu hiển thị cho mọi lỗi HTTP: mã đã biết ra đúng câu tiếng Việt,
 * còn lại ra câu dự phòng theo loại lỗi. Không bao giờ trả mã máy đọc.
 */
export function userErrorMessage(error: unknown): UserErrorMessage {
  const known = knownErrorMessage(errorCodeOf(error));
  if (known) {
    return known;
  }
  const httpStatus = (error as { status?: unknown } | null)?.status;
  if (httpStatus === 0) {
    return {
      summary: 'Mất kết nối',
      detail: 'Mất kết nối tới máy chủ. Kiểm tra mạng rồi thử lại.',
      life: 5000,
    };
  }
  if (httpStatus === 403) {
    return {
      summary: 'Chưa có quyền',
      detail: 'Tài khoản chưa có quyền thực hiện thao tác này.',
      life: 5000,
    };
  }
  if (typeof httpStatus === 'number' && httpStatus >= 500) {
    return {
      summary: 'Máy chủ đang gặp sự cố',
      detail: 'Có lỗi xảy ra, vui lòng thử lại sau ít phút.',
      life: 5000,
    };
  }
  return {
    summary: 'Có lỗi xảy ra',
    detail: 'Có lỗi xảy ra, vui lòng thử lại.',
    life: 5000,
  };
}
