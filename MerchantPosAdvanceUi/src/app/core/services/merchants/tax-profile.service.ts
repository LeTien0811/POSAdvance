import { HttpContext, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { map, timeout } from 'rxjs';
import { SILENT_AUTH_CHECK } from '../../auth-http-context';
import {
  TaxApiResponse,
  TaxConfiguration,
  TaxConfigurationRequest,
  TaxCurrentConfiguration,
  TaxProfileTimeline,
  TaxProfileVersion,
} from '../../../shared/interfaces/tax-profile.interface';
import { ApiService } from '../systems/api.service';

/**
 * Cấu hình thuế cấp Chuỗi Kinh Doanh (TAX-UNLOCK-1): đọc cấu hình
 * đang áp dụng và lưu trực tiếp, không qua bản nháp/phê duyệt.
 * Mọi lời gọi tắt toast toàn cục (silent) vì trang tự hiện lỗi
 * gắn với form; lỗi HTTP giữ nguyên để trang đọc mã lỗi và phân
 * loại mạng/4xx/5xx cho vòng đời Idempotency-Key.
 */
@Injectable({ providedIn: 'root' })
export class TaxProfileService {
  private readonly api = inject(ApiService);
  private readonly base = '/api/v1/tax/profiles';

  /** Bóc wrapper {success,data} nếu có; giữ nguyên lỗi HTTP. */
  private unwrap<T>(response: TaxApiResponse<T> | T): T {
    const wrapped = response as TaxApiResponse<T>;
    if (wrapped && typeof wrapped === 'object' && 'success' in wrapped) {
      if (!wrapped.success) {
        const code = wrapped.errorCode ?? 'TAX_RESPONSE_UNAVAILABLE';
        throw Object.assign(new Error(code), { error: { status: code } });
      }
      return wrapped.data;
    }
    return response as T;
  }

  /** Cấu hình đang áp dụng; chưa cấu hình trả configured=false. */
  current() {
    type CurrentWire = TaxCurrentConfiguration | (TaxConfiguration & { configured: boolean });
    return this.api
      .get<TaxApiResponse<CurrentWire>>(`${this.base}/current`, {}, undefined, {
        silent: true,
      })
      .pipe(
        timeout(20000),
        map((r): TaxCurrentConfiguration => {
          const current = this.unwrap(r);
          if ('configuration' in current) return current;
          return {
            configured: current.configured,
            merchantId: current.merchantId,
            configuration: current.configured ? current : null,
          };
        }),
      );
  }

  /**
   * Lưu cấu hình trực tiếp. effectiveFrom=null là áp dụng ngay,
   * ISO tương lai là hẹn áp dụng; không gửi effectiveTo.
   */
  saveConfiguration(request: TaxConfigurationRequest, idempotencyKey: string) {
    const headers = new HttpHeaders().set('Idempotency-Key', idempotencyKey);
    const context = new HttpContext().set(SILENT_AUTH_CHECK, true);
    return this.api
      .post<TaxApiResponse<TaxConfiguration>>(`${this.base}/configuration`, request, headers, {
        context,
      })
      .pipe(
        timeout(20000),
        map((r) => this.unwrap(r)),
      );
  }

  history(page: number, size: number) {
    return this.api
      .get<TaxApiResponse<{ content: TaxProfileVersion[]; totalElements: number }>>(
        this.base,
        { page, size },
        undefined,
        { silent: true },
      )
      .pipe(
        timeout(20000),
        map((r) => this.unwrap(r)),
      );
  }

  /** Đọc cấu hình thừa hưởng tại Điểm (chỉ đọc, giữ tương thích). */
  inherited(storeId: string, at: string) {
    return this.api
      .get<TaxApiResponse<TaxProfileVersion>>(
        `${this.base}/stores/${encodeURIComponent(storeId)}`,
        { at },
        undefined,
        { silent: true },
      )
      .pipe(
        timeout(20000),
        map((r) => this.unwrap(r)),
      );
  }

  timeline() {
    return this.api
      .get<TaxApiResponse<TaxProfileTimeline>>(`${this.base}/timeline`, {}, undefined, {
        silent: true,
      })
      .pipe(
        timeout(20000),
        map((r) => this.unwrap(r)),
      );
  }
}
