import { Injectable, isDevMode } from '@angular/core';

/**
 * Dịch vụ ghi log tập trung NGXLogger cho ứng dụng Angular.
 * Tự động tắt mức log DEBUG khi chạy trong môi trường Production.
 */
@Injectable({
  providedIn: 'root',
})
export class NGXLogger {
  /**
   * Log thông tin mức độ DEBUG (chỉ hiển thị ở chế độ Development).
   * @param message Thông điệp cần ghi log.
   * @param additional Các tham số bổ sung.
   */
  debug(message: string, ...additional: unknown[]): void {
    if (isDevMode()) {
      console.debug(`[DEBUG] ${message}`, ...additional);
    }
  }

  /**
   * Log thông tin mức độ INFO.
   * @param message Thông điệp cần ghi log.
   * @param additional Các tham số bổ sung.
   */
  info(message: string, ...additional: unknown[]): void {
    console.info(`[INFO] ${message}`, ...additional);
  }

  /**
   * Log thông tin mức độ WARN (Cảnh báo).
   * @param message Thông điệp cần ghi log.
   * @param additional Các tham số bổ sung.
   */
  warn(message: string, ...additional: unknown[]): void {
    console.warn(`[WARN] ${message}`, ...additional);
  }

  /**
   * Log thông tin mức độ ERROR (Lỗi).
   * @param message Thông điệp cần ghi log.
   * @param additional Các tham số bổ sung.
   */
  error(message: string, ...additional: unknown[]): void {
    console.error(`[ERROR] ${message}`, ...additional);
  }
}
