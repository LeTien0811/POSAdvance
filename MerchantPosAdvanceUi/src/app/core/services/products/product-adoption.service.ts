import { inject, Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { finalize, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  PriceApprovalRequest,
  PriceSyncDiffDto,
  ProductAdoptionPreviewDto,
  ProductAdoptionRequest,
} from '../../../shared/interfaces/product-adoption.interface';

@Injectable({
  providedIn: 'root',
})
export class ProductAdoptionService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly adoptionUrl = '/api/v1/products/adoption';
  private readonly priceSyncUrl = '/api/v1/pricing-management/sync-diff';

  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Xem trước thông tin sản phẩm chuẩn bị tiếp nhận vào cửa hàng
   */
  public previewAdoption(
    sourceProductId: string,
    targetStoreId: string,
  ): Observable<ProductAdoptionPreviewDto> {
    this._isLoading.set(true);
    return this.apiService
      .get<ProductAdoptionPreviewDto>(`${this.adoptionUrl}/preview`, {
        sourceProductId,
        targetStoreId,
      })
      .pipe(finalize(() => this._isLoading.set(false)));
  }

  /**
   * Tiếp nhận sản phẩm từ danh mục Merchant/Hệ thống vào cửa hàng
   */
  public adoptProduct(
    request: ProductAdoptionRequest,
  ): Observable<{ success: boolean; productId: string; message: string }> {
    this._isLoading.set(true);
    return this.apiService
      .post<{ success: boolean; productId: string; message: string }>(
        this.adoptionUrl,
        request,
      )
      .pipe(finalize(() => this._isLoading.set(false)));
  }

  /**
   * Lấy danh sách chênh lệch giá giữa danh mục Merchant và cấu hình tại Cửa hàng
   */
  public getPriceSyncDiffs(storeId?: string): Observable<PriceSyncDiffDto[]> {
    this._isLoading.set(true);
    const params = storeId ? { storeId } : undefined;
    return this.apiService
      .get<PriceSyncDiffDto[]>(this.priceSyncUrl, params)
      .pipe(finalize(() => this._isLoading.set(false)));
  }

  /**
   * Phê duyệt hoặc từ chối đồng bộ giá cho cửa hàng
   */
  public resolvePriceSync(
    approval: PriceApprovalRequest,
  ): Observable<{ success: boolean; message: string }> {
    this._isLoading.set(true);
    return this.apiService
      .post<{ success: boolean; message: string }>(
        `${this.priceSyncUrl}/resolve`,
        approval,
      )
      .pipe(finalize(() => this._isLoading.set(false)));
  }
}
