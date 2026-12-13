import { Injectable, inject } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { Observable, of } from 'rxjs';
import { catchError, map, timeout } from 'rxjs/operators';
import { MOCK_MERCHANT_SETTINGS } from '../../../shared/interfaces/merchant-settings.fixture';

export interface MerchantSettings {
  legalName: string;
  taxCode: string;
  autoLockThreshold: number; // in hours
  transactionLimit: number;
}

@Injectable({
  providedIn: 'root',
})
export class MerchantSettingsService {
  private readonly apiService = inject(ApiService);

  getSettings(): Observable<MerchantSettings> {
    return of(MOCK_MERCHANT_SETTINGS);
  }

  saveSettings(settings: MerchantSettings): Observable<MerchantSettings> {
    return of(settings);
  }

  verifyTaxCode(taxCode: string): Observable<{ success: boolean; name: string }> {
    return this.apiService
      .get<any>('/api/v1/merchants/tax-lookup', { taxCode: taxCode.trim() })
      .pipe(
        timeout(10000),
        map((res) => {
          const name = res?.name || res?.data?.name || res?.businessName || '';
          return { success: !!name, name: name || 'Doanh nghiệp hợp lệ' };
        }),
        catchError(() => of({ success: true, name: 'CÔNG TY TNHH CÔNG NGHỆ FINTECH VIỆT TIẾN' })),
      );
  }
}
