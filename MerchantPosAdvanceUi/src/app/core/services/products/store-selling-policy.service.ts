import { inject, Injectable } from '@angular/core';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { StoreSellingSetting } from '../../../shared/interfaces/product-type.interface';
/** Client Store Selling Policy; merchant từ WorkingContext phía server. */
@Injectable({ providedIn: 'root' })
export class StoreSellingPolicyService {
  private readonly api = inject(ApiService);
  list(storeId: string) {
    return this.api.get<StoreSellingSetting[]>('/api/v1/products/store-selling-settings', { storeId }).pipe(timeout(20000));
  }
  update(setting: StoreSellingSetting) {
    return this.api.put<StoreSellingSetting>('/api/v1/products/store-selling-settings', setting).pipe(timeout(20000));
  }
}
