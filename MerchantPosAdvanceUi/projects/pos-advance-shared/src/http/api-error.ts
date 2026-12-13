import { HttpErrorResponse } from '@angular/common/http';

/**
 * Trích thông điệp lỗi an toàn để hiển thị.
 * Không lộ chi tiết kỹ thuật thô; Backend vẫn là nơi quyết định
 * permission và tenant scope, giao diện chỉ phản ánh kết quả.
 */
export function toDisplayErrorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 401) return 'Phiên đăng nhập đã hết hạn.';
    if (error.status === 403) return 'Bạn không có quyền thực hiện thao tác này.';
    if (error.status === 503) return 'Dịch vụ phụ thuộc chưa sẵn sàng.';
    const body = error.error as { message?: unknown } | null;
    if (body && typeof body.message === 'string' && body.message.length > 0) {
      return body.message;
    }
  }
  return 'Có lỗi xảy ra trong quá trình xử lý.';
}
