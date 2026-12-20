import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../../../../core/services/systems/api.service';
import {
  PosCatalogCategory,
  PosCatalogPage,
  PosScanResult,
} from './pos-catalog.types';

/**
 * Ba lời gọi đọc của màn bán hàng mới (6B-1a). Chuỗi Kinh Doanh do
 * Backend lấy từ WorkingContext đã xác minh; client chỉ gửi storeId
 * của Điểm đang chọn, không gửi merchantId. Quyền POS_OPERATION tại
 * đúng Điểm do Backend cưỡng chế qua CartAccess.
 */
@Injectable({ providedIn: 'root' })
export class PosCatalogApi {
  private readonly api = inject(ApiService);

  catalog(params: {
    storeId: string;
    keyword?: string;
    categoryId?: string;
    page: number;
    size: number;
  }): Observable<PosCatalogPage> {
    return this.api.get<PosCatalogPage>('/api/v1/pos/catalog', {
      storeId: params.storeId,
      keyword: params.keyword || undefined,
      categoryId: params.categoryId || undefined,
      page: params.page,
      size: params.size,
    });
  }

  categories(storeId: string): Observable<PosCatalogCategory[]> {
    return this.api.get<PosCatalogCategory[]>('/api/v1/pos/catalog/categories', {
      storeId,
    });
  }

  scan(storeId: string, code: string): Observable<PosScanResult> {
    return this.api.get<PosScanResult>('/api/v1/pos/catalog/scan', {
      storeId,
      code,
    });
  }
}
