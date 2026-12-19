import { Injectable, inject } from '@angular/core';
import { map, timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import {
  AdoptProductTemplateRequest, ProductTemplate,
} from '../../../shared/interfaces/product-template.interface';

/**
 * Thư viện Sản phẩm mẫu sau hợp nhất một bảng (Đợt 3B Commit 4):
 * đọc GET /api/v1/products/templates và nhận mẫu một bước
 * POST /api/v1/products/adopt của Backend 2c. Không còn caller
 * endpoint mẫu cũ, để Commit 5 gỡ endpoint ghi cũ khi audit sạch.
 * Trang chính dùng MerchantProductsApi kèm WorkingContext của tab;
 * service này giữ chữ ký cũ cho caller còn lại.
 */
@Injectable({ providedIn: 'root' })
export class ProductTemplateService {
  private readonly api = inject(ApiService);

  list(keyword: string, _categoryId: string, _page: number, _size: number,
    businessActivityCode = '') {
    const params: Record<string, string> = {};
    if (keyword) params['keyword'] = keyword;
    if (businessActivityCode) params['businessActivityCode'] = businessActivityCode;
    return this.api
      .get<{ data?: ProductTemplate[] } | ProductTemplate[]>(
        '/api/v1/products/templates', params)
      .pipe(
        timeout(20000),
        map((res) => (Array.isArray(res) ? res : res?.data ?? [])),
      );
  }

  /** Nhận mẫu một bước; trùng mẫu Backend trả 409. */
  adopt(templateId: string, body: AdoptProductTemplateRequest) {
    return this.api.post<unknown>('/api/v1/products/adopt', {
      templateId,
      sku: body.sku,
      barcode: body.barcode,
      categoryId: body.categoryId,
      baseUomCode: body.unitCode,
      vatClassification: body.vatClassification,
      productKind: body.productKind,
      trackInventory: body.trackInventory,
      initialPrice: body.initialPrice,
      priceTaxBasis: body.priceTaxBasis,
      currencyCode: body.currencyCode,
      imageAction: 'KEEP',
      imagePublicId: null,
    }).pipe(timeout(30000));
  }
}
