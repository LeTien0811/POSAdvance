import { inject, Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  PricingRowDto,
  PriceMatrixRowDto,
  PriceHistoryDetailDto,
  ScheduledPricingItem,
  BulkPriceAdjustmentRequest,
  BulkPricePreviewResponse,
  BulkPriceCommitResponse,
  MerchantBasePriceRequest,
  StoreBasePriceRequest,
} from '../../../shared/interfaces/pricing.interface';

@Injectable({
  providedIn: 'root',
})
export class PricingService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Lấy danh sách bảng giá tổng hợp (Merchant view hoặc Store view)
   */
  public getPrices(params: {
    view?: 'MERCHANT' | 'STORE';
    storeId?: string;
    scope?: string;
    categoryId?: string;
    status?: string;
    priceStatus?: string;
    merchantId?: string;
    keyword?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDirection?: string;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/pricing-management/prices', params);
  }

  /**
   * Lấy ma trận giá so sánh giữa nhiều cửa hàng (tối đa 10 cửa hàng)
   */
  public getPriceMatrix(params: {
    storeIds: string[];
    categoryId?: string;
    keyword?: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    const queryParams: any = {
      storeIds: params.storeIds.join(','),
      page: params.page ?? 0,
      size: params.size ?? 10,
    };
    if (params.categoryId) queryParams.categoryId = params.categoryId;
    if (params.keyword) queryParams.keyword = params.keyword;
    return this.apiService.get<any>('/api/v1/pricing-management/matrix', queryParams);
  }

  /**
   * Lấy lịch sử biến động giá với ngữ cảnh đầy đủ tên sản phẩm, cửa hàng, người đổi
   */
  public getPriceHistory(params: {
    productId?: string;
    storeId?: string;
    priceScope?: string;
    changeType?: string;
    fromDate?: string;
    toDate?: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/pricing-management/history', params);
  }

  /**
   * Lấy danh sách lịch giá đã lên lịch
   */
  public getScheduledPricings(params: {
    storeId?: string;
    merchantProductId?: string;
    pricingMode?: string;
    status?: string;
    page?: number;
    size?: number;
  }): Observable<any> {
    return this.apiService.get<any>('/api/v1/pricing-management/scheduled', params);
  }

  /**
   * Thiết lập lịch giá mới
   */
  public createScheduledPricing(data: any): Observable<any> {
    return this.apiService.post<any>('/api/v1/pricing-management/scheduled', data);
  }

  /**
   * Hủy lịch giá
   */
  public cancelScheduledPricing(id: string, expectedVersion?: number): Observable<any> {
    const query = expectedVersion === undefined
      ? '' : `?expectedVersion=${expectedVersion}`;
    return this.apiService.delete<any>(
      `/api/v1/pricing-management/scheduled/${id}${query}`);
  }

  /**
   * Xem trước kết quả tính toán điều chỉnh giá hàng loạt (Dry run)
   */
  public previewBulkAdjustment(
    data: BulkPriceAdjustmentRequest,
  ): Observable<{ data: BulkPricePreviewResponse; message?: string }> {
    return this.apiService.post<any>('/api/v1/pricing-management/bulk/preview', data);
  }

  /**
   * Xác nhận áp dụng điều chỉnh giá hàng loạt (All-Or-Nothing Transaction)
   */
  public commitBulkAdjustment(
    data: BulkPriceAdjustmentRequest,
  ): Observable<{ data: BulkPriceCommitResponse; message?: string }> {
    return this.apiService.post<any>('/api/v1/pricing-management/bulk/commit', data);
  }

  /**
   * Cập nhật giá gốc cấp Merchant cho một sản phẩm
   */
  public setMerchantBasePrice(data: MerchantBasePriceRequest): Observable<any> {
    return this.apiService.post<any>('/api/v1/catalog/prices/base/merchant', data);
  }

  /**
   * Cập nhật giá ghi đè cấp Store cho một sản phẩm
   */
  public setStoreBasePrice(data: StoreBasePriceRequest): Observable<any> {
    return this.apiService.post<any>('/api/v1/catalog/prices/base/store', data);
  }

  /**
   * Xóa giá ghi đè Store (Revert về giá Merchant)
   */
  public deleteStoreBasePrice(
    storeId: string,
    merchantProductId: string,
    unitCode?: string,
    expectedVersion?: number,
  ): Observable<any> {
    const query = new URLSearchParams();
    if (unitCode) query.set('unitCode', unitCode);
    if (expectedVersion !== undefined) {
      query.set('expectedVersion', String(expectedVersion));
    }
    const suffix = query.toString() ? `?${query.toString()}` : '';
    return this.apiService.delete<any>(
      `/api/v1/catalog/prices/base/store/${storeId}/${merchantProductId}${suffix}`,
    );
  }
}
