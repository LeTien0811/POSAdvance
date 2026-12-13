import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

/** DTO thật SupplierApi.SupplierView. */
export interface SupplierView {
  id: string; merchantId: string; name: string;
  phone?: string; taxCode?: string; status: string;
}

/** Contract thật SupplierController /api/v1/suppliers (SUP-01..02). */
@Injectable({ providedIn: 'root' })
export class SuppliersService {
  private readonly api = inject(ApiService);

  list(): Observable<SupplierView[]> {
    return this.api.get<SupplierView[]>('/api/v1/suppliers');
  }

  create(name: string, phone?: string, taxCode?: string): Observable<SupplierView> {
    return this.api.post<SupplierView>('/api/v1/suppliers', { name, phone, taxCode });
  }

  deactivate(id: string): Observable<SupplierView> {
    return this.api.post<SupplierView>(`/api/v1/suppliers/${id}/deactivate`, {});
  }
}
