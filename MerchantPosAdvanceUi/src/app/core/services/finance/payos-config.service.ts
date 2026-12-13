import { Injectable, inject } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { StoreContextService } from '../merchants/store-context.service';
import { Observable, throwError } from 'rxjs';
import { map, timeout } from 'rxjs/operators';

export type PayosStatus = 'UNLINKED' | 'PENDING_VERIFICATION' | 'VERIFIED' | 'UNKNOWN';

export interface PayOsConfig {
  clientId: string;
  apiKey: string;
  checksumKey: string;
  environment?: 'SANDBOX' | 'PRODUCTION';
  webhookUrl?: string;
}

export interface StorePaymentSettings {
  storeId: string;
  bankCode?: string;
  bankAccountNumberMasked?: string;
  payosStatus: PayosStatus;
  webhookUrl?: string;
}

export interface PayOsSavePayload {
  clientId: string;
  apiKey: string;
  checksumKey: string;
}

export interface PayOsSaveResponse {
  success: boolean;
  storeId: string;
  payosStatus: PayosStatus;
}

@Injectable({
  providedIn: 'root',
})
export class PayOsConfigService {
  private readonly apiService = inject(ApiService);
  private readonly storeContext = inject(StoreContextService);

  /**
   * Lấy trạng thái cấu hình thanh toán và PayOS từ backend thật.
   * Tuyệt đối không dùng mock fallback khi có lỗi API (403, 500, timeout).
   */
  getConfig(storeIdParam?: string): Observable<StorePaymentSettings> {
    const storeId = storeIdParam || this.storeContext.currentStoreId();
    if (!storeId) {
      return throwError(() => new Error('NO_STORE_SELECTED'));
    }

    return this.apiService
      .get<any>(`/api/v1/finances/payment-settings/${encodeURIComponent(storeId)}`)
      .pipe(
        timeout(10000),
        map((res) => {
          const data = res && res.data ? res.data : res;
          const status = (data?.payosStatus as PayosStatus) || 'UNLINKED';
          return {
            storeId: data?.storeId || storeId,
            bankCode: data?.bankCode,
            bankAccountNumberMasked: data?.bankAccountNumberMasked,
            payosStatus: status,
            webhookUrl: data?.webhookUrl,
          };
        }),
      );
  }

  /**
   * Lưu thông tin chứng thực PayOS cho cửa hàng được chọn.
   * Backend xác thực credentials thật và mã hóa trước khi lưu.
   */
  saveConfig(config: PayOsSavePayload, storeIdParam?: string): Observable<PayOsSaveResponse> {
    const storeId = storeIdParam || this.storeContext.currentStoreId();
    if (!storeId) {
      return throwError(() => new Error('NO_STORE_SELECTED'));
    }

    const payload = {
      payosClientId: config.clientId?.trim(),
      payosApiKey: config.apiKey?.trim(),
      payosChecksumKey: config.checksumKey?.trim(),
    };

    return this.apiService
      .post<any>(`/api/v1/admin/payos/${encodeURIComponent(storeId)}`, payload)
      .pipe(
        timeout(15000),
        map((res) => {
          const data = res && res.data ? res.data : res;
          return {
            success: data?.success ?? true,
            storeId: data?.storeId || storeId,
            payosStatus: (data?.payosStatus as PayosStatus) || 'VERIFIED',
          };
        }),
      );
  }
}
