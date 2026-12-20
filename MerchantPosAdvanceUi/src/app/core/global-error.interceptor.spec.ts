import { HttpErrorResponse, HttpRequest } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { throwError } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { userErrorMessage } from './error-message-mapper';
import { globalErrorInterceptor } from './global-error.interceptor';

describe('Chuẩn hóa chữ lỗi hiển thị (toast)', () => {
  it('quét không thấy ra câu rõ ràng, không mã thô, tự ẩn 4 giây', () => {
    const message = userErrorMessage({
      status: 404,
      error: { status: 'POS_SCAN_NOT_FOUND', message: 'POS_SCAN_NOT_FOUND' },
    });
    expect(message.detail).toBe('Không tìm thấy sản phẩm với mã này.');
    expect(message.summary).not.toContain('404');
    expect(message.detail).not.toContain('POS_SCAN_NOT_FOUND');
    expect(message.life).toBe(4000);
  });

  it('mã trùng barcode ra câu rõ ràng, không mã thô', () => {
    const message = userErrorMessage({
      status: 409,
      error: { status: 'PRODUCT_SCAN_CODE_AMBIGUOUS' },
    });
    expect(message.detail).toContain('trùng nhiều sản phẩm');
    expect(message.detail).not.toContain('PRODUCT_SCAN_CODE_AMBIGUOUS');
  });

  it('mã lạ/403/500/mất mạng vẫn có câu dự phòng, không mã thô', () => {
    for (const error of [
      { status: 400, error: { status: 'SOME_UNKNOWN_CODE', message: 'SOME_UNKNOWN_CODE' } },
      { status: 403, error: {} },
      { status: 500, error: { message: 'INTERNAL_BOOM' } },
      { status: 0, error: null },
    ]) {
      const message = userErrorMessage(error);
      expect(message.detail.length).toBeGreaterThan(0);
      expect(message.detail).not.toMatch(/[A-Z][A-Z0-9_]{2,}/);
      expect(message.summary).not.toMatch(/Lỗi \d/);
    }
  });

  it('mã thuế ra câu tiếng Việt rõ ràng, không mã thô (TAX-UNLOCK-1)', () => {
    const cases: [string, string][] = [
      ['PROFILE_MISSING', 'chưa cấu hình thuế'],
      ['DIRECT_METHOD_NOT_YET_ENABLED', 'chưa mở bán tại POS'],
      ['TAX_FUTURE_SCHEDULE_CONFLICT', 'chờ áp dụng trong tương lai'],
      ['TAX_EFFECTIVE_FROM_IN_PAST', 'phải ở tương lai'],
      ['TAX_DIRECT_BASIS_REQUIRED', 'chọn cơ sở tính thuế'],
      ['TAX_CONFIGURATION_IDENTITY_REQUIRED', 'Thiếu tên pháp lý của Chuỗi Kinh Doanh'],
    ];
    for (const [code, expected] of cases) {
      const message = userErrorMessage({
        status: 409,
        error: { status: code, message: code },
      });
      expect(message.detail).toContain(expected);
      expect(message.detail).not.toContain(code);
      expect(message.summary).not.toContain(code);
    }
  });

  it('interceptor bắn đúng một toast chữ rõ ràng cho lỗi quét', () => {
    const add = vi.fn();
    TestBed.configureTestingModule({
      providers: [{ provide: MessageService, useValue: { add } }],
    });
    const error = new HttpErrorResponse({
      status: 404,
      error: { status: 'POS_SCAN_NOT_FOUND', message: 'POS_SCAN_NOT_FOUND' },
    });
    TestBed.runInInjectionContext(() => {
      globalErrorInterceptor(
        new HttpRequest('GET', '/api/v1/pos/catalog/scan'),
        () => throwError(() => error),
      ).subscribe({ error: () => undefined });
    });
    expect(add).toHaveBeenCalledTimes(1);
    const toast = add.mock.calls[0][0];
    expect(toast.detail).toBe('Không tìm thấy sản phẩm với mã này.');
    expect(toast.summary).not.toContain('404');
    expect(toast.life).toBe(4000);
  });
});
