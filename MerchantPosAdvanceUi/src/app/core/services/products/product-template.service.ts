import { Injectable, inject } from '@angular/core';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import {
  AdoptProductTemplateRequest, ProductTemplate,
} from '../../../shared/interfaces/product-template.interface';

/** WP-04: catalog mẫu canonical product_templates; không gửi merchantId. */
@Injectable({ providedIn: 'root' })
export class ProductTemplateService {
  private readonly api = inject(ApiService);

  list(keyword: string, categoryId: string, page: number, size: number, businessActivityCode = '') {
    const params: Record<string, string | number> = { page, size };
    if (keyword) params['keyword'] = keyword;
    if (categoryId) params['categoryId'] = categoryId;
    if (businessActivityCode) params['businessActivityCode'] = businessActivityCode;
    return this.api.get<ProductTemplate[]>('/api/v1/product-templates', params).pipe(timeout(20000));
  }

  /** Adopt tạo Product thật qua AtomicProductCreateApi; trùng mẫu trả 409. */
  adopt(templateId: string, body: AdoptProductTemplateRequest) {
    return this.api.post<unknown>(`/api/v1/product-templates/${templateId}/adopt`, body).pipe(timeout(30000));
  }
}
