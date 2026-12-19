import { inject, Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { finalize } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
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
}
