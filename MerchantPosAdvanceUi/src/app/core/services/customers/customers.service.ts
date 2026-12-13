import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

/** DTO thật CustomerApi.CustomerView; Merchant do WorkingContext quyết định. */
export interface CustomerView {
  id: string; merchantId: string; name: string; phone: string; ambiguousPhone: boolean;
}

/** DTO thật CustomerApi.LookupResult: không gộp khách chỉ theo số điện thoại. */
export interface CustomerLookupResult {
  exactMatches: CustomerView[];
  samePhoneDifferentName: CustomerView[];
}

/** Contract thật CustomerController /api/v1/customers (CUS-01..04). */
@Injectable({ providedIn: 'root' })
export class CustomersService {
  private readonly api = inject(ApiService);

  lookup(name: string, phone: string): Observable<CustomerLookupResult> {
    return this.api.post<CustomerLookupResult>('/api/v1/customers/lookup',
      { name, phone, confirmed: false });
  }

  /** confirmed=true mới tạo khách; trùng mơ hồ Backend trả 409 để UI hỏi lại. */
  resolve(name: string, phone: string, confirmed: boolean): Observable<CustomerView> {
    return this.api.post<CustomerView>('/api/v1/customers/resolve',
      { name, phone, confirmed });
  }
}
