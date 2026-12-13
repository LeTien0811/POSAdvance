import { Injectable, inject } from '@angular/core';
import { MessageService } from 'primeng/api';
import { NGXLogger } from '../services/systems/logger.service';

export type NotificationType = 'success' | 'info' | 'warn' | 'error';

export interface NotificationOptions {
  summary?: string;
  detail?: string;
  type?: NotificationType;
  duration?: number;
  sticky?: boolean;
  key?: string;
}

@Injectable({
  providedIn: 'root',
})
export class NotificationService {
  private readonly messageService = inject(MessageService);
  private readonly logger = inject(NGXLogger);

  private readonly defaultDuration = 4000;

  /**
   * Hiển thị thông báo Toast tập trung.
   * @param message Nội dung chi tiết thông báo
   * @param type Phân loại: 'success' | 'info' | 'warn' | 'error'
   * @param summary Tiêu đề tóm tắt (tuỳ chọn)
   * @param duration Thời gian tồn tại tính bằng ms (mặc định 4000ms)
   */
  show(
    message: string,
    type: NotificationType = 'info',
    summary?: string,
    duration: number = this.defaultDuration,
  ): void {
    const title = summary || this.resolveDefaultSummary(type);

    this.logger.debug(`[NotificationService.${type}] ${title}: ${message}`);

    this.messageService.add({
      severity: type,
      summary: title,
      detail: message,
      life: duration,
    });
  }

  /**
   * Thông báo thành công
   */
  success(message: string, summary: string = 'Thành công', duration?: number): void {
    this.show(message, 'success', summary, duration);
  }

  /**
   * Thông báo thông tin
   */
  info(message: string, summary: string = 'Thông tin', duration?: number): void {
    this.show(message, 'info', summary, duration);
  }

  /**
   * Thông báo cảnh báo
   */
  warn(message: string, summary: string = 'Cảnh báo', duration?: number): void {
    this.show(message, 'warn', summary, duration);
  }

  /**
   * Thông báo lỗi hệ thống / nghiệp vụ
   */
  error(message: string, summary: string = 'Đã xảy ra lỗi', duration: number = 6000): void {
    this.logger.error(`[NotificationService.error] ${summary}: ${message}`);
    this.show(message, 'error', summary, duration);
  }

  /**
   * Hiển thị thông báo với đầy đủ options nâng cao
   */
  custom(options: NotificationOptions): void {
    const severity = options.type || 'info';
    const summary = options.summary || this.resolveDefaultSummary(severity);

    this.messageService.add({
      severity,
      summary,
      detail: options.detail,
      life: options.sticky ? undefined : options.duration || this.defaultDuration,
      sticky: options.sticky,
      key: options.key,
    });
  }

  /**
   * Xóa tất cả hoặc thông báo theo key
   */
  clear(key?: string): void {
    this.messageService.clear(key);
  }

  private resolveDefaultSummary(type: NotificationType): string {
    switch (type) {
      case 'success':
        return 'Thành công';
      case 'info':
        return 'Thông tin';
      case 'warn':
        return 'Cảnh báo';
      case 'error':
        return 'Lỗi hệ thống';
      default:
        return 'Thông báo';
    }
  }
}
