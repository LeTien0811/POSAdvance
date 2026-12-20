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
  CART_LINE_UNIT_CONFLICT: {
    summary: 'Đơn vị đã có dòng riêng',
    detail:
      'Đơn vị này đã có một dòng riêng trong giỏ. Sửa số lượng ở dòng đó.',
    life: 5000,
  },
  CART_INVALID_QUANTITY: {
    summary: 'Số lượng chưa đúng',
    detail: 'Số lượng chưa đúng. Kiểm tra lại rồi thử lại.',
    life: 5000,
  },
  CART_LINE_UNAVAILABLE: {
    summary: 'Dòng giỏ đã thay đổi',
    detail: 'Dòng giỏ đã thay đổi. Giỏ đã được tải lại, kiểm tra rồi thử lại.',
    life: 5000,
  },
  CART_FROZEN_EXPIRED: {
    summary: 'Giỏ chốt đã hết hạn',
    detail: 'Giỏ chốt đã hết hạn giữ hàng. Kiểm tra lại giỏ rồi chốt lại.',
    life: 5000,
  },
  CART_ALREADY_CONSUMED: {
    summary: 'Giỏ đã thanh toán',
    detail: 'Giỏ này đã thanh toán xong. Bắt đầu giỏ mới cho khách tiếp theo.',
    life: 5000,
  },
  CART_EMPTY: {
    summary: 'Giỏ đang trống',
    detail: 'Giỏ đang trống, thêm sản phẩm trước khi tiếp tục.',
    life: 5000,
  },
  PROFILE_MISSING: {
    summary: 'Chưa cấu hình thuế',
    detail:
      'Chuỗi Kinh Doanh chưa cấu hình thuế nên chưa thêm được hàng vào giỏ.',
    life: 6000,
  },
  DIRECT_METHOD_NOT_YET_ENABLED: {
    summary: 'Phương pháp trực tiếp chưa mở bán',
    detail:
      'Hồ sơ thuế trực tiếp này chưa đáp ứng điều kiện bán tại POS. Hãy kiểm tra cơ sở tính và quy tắc thuế đang áp dụng.',
    life: 6000,
  },
  TAX_DIRECT_BASIS_UNSUPPORTED: {
    summary: 'Cơ sở tính thuế chưa hỗ trợ',
    detail: 'POS chỉ hỗ trợ phương pháp trực tiếp trên doanh thu; cơ sở giá trị gia tăng chưa hỗ trợ.',
    life: 6000,
  },
  TURNOVER_ACTIVITY_MAPPING_REQUIRED: {
    summary: 'Sản phẩm thiếu cấu hình thuế',
    detail: 'Sản phẩm chưa có hoạt động tính thuế trực tiếp được xác nhận. Liên hệ người quản lý danh mục; không dùng thuế suất của Khấu trừ thay thế.',
    life: 6000,
  },
  TURNOVER_VAT_RULE_REQUIRED: {
    summary: 'Chưa có quy tắc thuế áp dụng',
    detail: 'Không xác định được đúng một quy tắc thuế trực tiếp còn hiệu lực cho hoạt động này. Liên hệ người quản lý; không dùng mức 0 thay thế.',
    life: 6000,
  },
  TURNOVER_POS_EVIDENCE_INVALID: {
    summary: 'Không xác nhận được thông tin tính thuế',
    detail: 'Thông tin làm căn cứ tính thuế trực tiếp chưa hợp lệ. Không tiếp tục thanh toán; kiểm tra lại giỏ hoặc liên hệ người quản lý.',
    life: 6000,
  },
  TAX_FUTURE_SCHEDULE_CONFLICT: {
    summary: 'Đã có cấu hình chờ áp dụng',
    detail:
      'Đã có một cấu hình thuế đang chờ áp dụng trong tương lai. Kiểm tra lại thời điểm áp dụng rồi thử lại.',
    life: 6000,
  },
  TAX_EFFECTIVE_FROM_IN_PAST: {
    summary: 'Thời điểm áp dụng chưa đúng',
    detail: 'Thời điểm áp dụng phải ở tương lai, hoặc chọn áp dụng ngay.',
    life: 6000,
  },
  TAX_DIRECT_BASIS_REQUIRED: {
    summary: 'Thiếu cơ sở tính thuế',
    detail: 'Chọn phương pháp trực tiếp thì phải chọn cơ sở tính thuế.',
    life: 6000,
  },
  TAX_CONFIGURATION_IDENTITY_REQUIRED: {
    summary: 'Thiếu thông tin Chuỗi Kinh Doanh',
    detail:
      'Thiếu tên pháp lý của Chuỗi Kinh Doanh. Bổ sung tên pháp lý rồi lưu lại.',
    life: 6000,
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
  const body = (error as { error?: { status?: unknown; errorCode?: unknown } } | null)
    ?.error;
  const code = body?.status ?? body?.errorCode;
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
