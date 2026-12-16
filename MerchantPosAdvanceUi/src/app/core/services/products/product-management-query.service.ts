import { Injectable, inject, signal } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { catchError, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  MerchantProductManagementItem,
  ProductManagementFilterParams,
  ProductManagementView,
  ProductMatrixItem,
  StoreProductManagementItem,
} from '../../../shared/interfaces/product-management.interface';

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  size: number;
  number: number;
}

/** DTO thật PricingRowDto của GET /api/v1/pricing-management/prices. */
interface PricingRowDto {
  productId: string; productName: string; sku: string; unitCode: string;
  categoryId?: string; categoryName?: string; storeId?: string;
  productStatus: string; merchantBasePrice?: number; storeBasePrice?: number;
  effectivePrice?: number; currencyCode?: string; priceSource?: string;
  hasOverride?: boolean; priceStatus?: string; priceUpdatedAt?: string;
  restrictedStoreId?: string | null;
  productKind?: 'GOODS' | 'SERVICE' | null;
  trackInventory?: boolean | null;
  vatClassification?: string | null;
  sellingUnits?: StoreProductManagementItem['sellingUnits'];
}

/** DTO thật PriceMatrixRowDto của GET /api/v1/pricing-management/matrix. */
interface PriceMatrixRowDto {
  productId: string; productName: string; sku: string; unitCode: string;
  categoryId?: string; categoryName?: string; storeId?: string;
  merchantBasePrice?: number;
  storePrices?: Record<string, { storeId?: string; storeName?: string; price?: number;
    isOverride?: boolean; priceSource?: string; status?: string }>;
}

/** Bóc envelope ApiResponse<Page<T>> của Java Backend. */
function pageOf<T>(res: unknown): PageResponse<T> {
  const data = (res as { data?: unknown })?.data ?? res;
  const page = (typeof data === 'object' && data !== null ? data : {}) as Partial<PageResponse<T>>;
  return { content: page.content ?? [], totalElements: page.totalElements ?? 0,
    totalPages: page.totalPages ?? 0, size: page.size ?? 0, number: page.number ?? 0 };
}

/** Map PricingRowDto sang item quản trị; trường Backend không trả để trống, không bịa tồn kho. */
function toMerchantItem(row: PricingRowDto): MerchantProductManagementItem {
  return { productId: row.productId, merchantId: '', name: row.productName, sku: row.sku,
    unitCode: row.unitCode, categoryId: row.categoryId, categoryName: row.categoryName,
    vatClassification: row.vatClassification ?? null,
    productKind: row.productKind ?? null,
    status: row.productStatus, trackInventory: row.trackInventory === true,
    productScope: row.restrictedStoreId ? 'STORE_SPECIFIC' : 'MERCHANT_WIDE',
    storeId: row.storeId, restrictedStoreId: row.restrictedStoreId ?? null,
    merchantBasePrice: row.merchantBasePrice,
    priceConfigured: row.effectivePrice != null, currencyCode: row.currencyCode,
    stockStatus: row.trackInventory === false ? 'UNTRACKED' : 'NOT_INITIALIZED',
    updatedAt: row.priceUpdatedAt };
}

function toStoreItem(row: PricingRowDto): StoreProductManagementItem {
  const scopeMismatch = row.priceSource === 'STORE_SCOPE_MISMATCH';
  return { productId: row.productId, merchantId: '', storeId: row.storeId ?? '',
    restrictedStoreId: row.restrictedStoreId ?? null,
    name: row.productName, sku: row.sku, unitCode: row.unitCode,
    categoryId: row.categoryId, categoryName: row.categoryName,
    vatClassification: row.vatClassification ?? null,
    productKind: row.productKind ?? null,
    trackInventory: row.trackInventory ?? undefined,
    productStatus: row.productStatus,
    productScope: row.restrictedStoreId ? 'STORE_SPECIFIC' : 'MERCHANT_WIDE',
    isAvailableAtStore: row.productStatus === 'ACTIVE' && !scopeMismatch,
    storeSettingStatus: scopeMismatch
      ? 'STORE_SCOPE_MISMATCH'
      : row.hasOverride ? 'OVERRIDDEN_ENABLED' : 'DEFAULT_ENABLED',
    storeTrackingMode: row.trackInventory === true
      ? 'TRACKED'
      : row.trackInventory === false ? 'UNTRACKED' : 'UNKNOWN',
    merchantBasePrice: row.merchantBasePrice,
    effectiveDisplayPrice: scopeMismatch ? undefined : row.effectivePrice,
    priceConfigured: !scopeMismatch && row.effectivePrice != null, currencyCode: row.currencyCode,
    stockStatus: row.trackInventory === false ? 'UNTRACKED' : 'NOT_INITIALIZED',
    isSellable: !scopeMismatch && row.effectivePrice != null,
    notSellableReason: scopeMismatch
      ? 'STORE_SCOPE_MISMATCH'
      : row.effectivePrice == null ? 'PRICE_NOT_CONFIGURED' : undefined,
    sellingUnits: row.sellingUnits ?? [],
    updatedAt: row.priceUpdatedAt };
}

/**
 * Truy vấn sản phẩm/giá theo contract thật PricingManagementController
 * (BUG-004): /api/v1/pricing-management/prices|matrix, tham số
 * sortBy/sortDirection. Route cũ /product-management/* không tồn tại ở
 * Backend/Gateway. Merchant/Store scope do WorkingContext Backend xác
 * minh; lỗi 403 hiển thị access-denied, không nuốt thành danh sách rỗng.
 * Response của context cũ bị loại bằng generation counter.
 */
@Injectable({ providedIn: 'root' })
export class ProductManagementQueryService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);
  private generation = 0;

  private readonly _activeView = signal<ProductManagementView>('MERCHANT');
  private readonly _merchantProducts = signal<MerchantProductManagementItem[]>([]);
  private readonly _storeProducts = signal<StoreProductManagementItem[]>([]);
  private readonly _matrixProducts = signal<ProductMatrixItem[]>([]);
  private readonly _totalRecords = signal<number>(0);
  private readonly _isLoading = signal<boolean>(false);

  public readonly activeView = this._activeView.asReadonly();
  public readonly merchantProducts = this._merchantProducts.asReadonly();
  public readonly storeProducts = this._storeProducts.asReadonly();
  public readonly matrixProducts = this._matrixProducts.asReadonly();
  public readonly totalRecords = this._totalRecords.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();
  readonly errorMessage = signal<string | null>(null);
  readonly accessDenied = signal(false);

  clear(): void {
    this.generation++;
    this._merchantProducts.set([]); this._storeProducts.set([]); this._matrixProducts.set([]);
    this._totalRecords.set(0); this.errorMessage.set(null); this.accessDenied.set(false);
  }

  public setActiveView(view: ProductManagementView): void { this._activeView.set(view); }

  /** Tham số trang/sort đúng DTO Backend: sortBy + sortDirection, size kẹp 1..100. */
  private pageParams(params: ProductManagementFilterParams): Record<string, unknown> {
    const [sortBy, sortDirection] = (params.sort ?? 'name,asc').split(',');
    return { page: Math.max(0, params.page ?? 0),
      size: Math.min(100, Math.max(1, params.size ?? 20)),
      sortBy: sortBy || 'name', sortDirection: sortDirection === 'desc' ? 'desc' : 'asc' };
  }

  private fail<T>(generation: number, err: { status?: number }): Observable<T> {
    if (generation === this.generation) {
      this._isLoading.set(false);
      this.accessDenied.set(err?.status === 401 || err?.status === 403);
      this.errorMessage.set(this.accessDenied()
        ? 'Bạn không có quyền xem dữ liệu sản phẩm trong ngữ cảnh hiện tại.'
        : 'Không thể tải sản phẩm. Vui lòng thử lại.');
    }
    this.logger.error('ProductManagementQueryService error:', err);
    return throwError(() => err);
  }

  public getMerchantProducts(
    params: ProductManagementFilterParams = {},
  ): Observable<MerchantProductManagementItem[]> {
    const generation = ++this.generation;
    this._isLoading.set(true); this.errorMessage.set(null); this.accessDenied.set(false);
    const query: Record<string, unknown> = { view: 'MERCHANT', ...this.pageParams(params) };
    if (params.storeId) query['storeId'] = params.storeId;
    if (params.scope) query['scope'] = params.scope;
    if (params.categoryId && params.categoryId !== 'ALL') query['categoryId'] = params.categoryId;
    if (params.status && params.status !== 'ALL') query['status'] = params.status;
    if (params.keyword?.trim()) query['keyword'] = params.keyword.trim();
    return this.apiService.get<unknown>('/api/v1/pricing-management/prices', query).pipe(
      map((res) => pageOf<PricingRowDto>(res)),
      map((page) => {
        if (generation === this.generation) this._totalRecords.set(page.totalElements);
        return page.content.map(toMerchantItem);
      }),
      tap((items) => { if (generation === this.generation) {
        this._merchantProducts.set(items); this._isLoading.set(false); } }),
      catchError((err) => this.fail<MerchantProductManagementItem[]>(generation, err)),
    );
  }

  public getStoreEffectiveProducts(
    storeId: string,
    params: ProductManagementFilterParams = {},
  ): Observable<StoreProductManagementItem[]> {
    const generation = ++this.generation;
    this._isLoading.set(true); this.errorMessage.set(null); this.accessDenied.set(false);
    const query: Record<string, unknown> = { view: 'STORE', storeId, ...this.pageParams(params) };
    if (params.categoryId && params.categoryId !== 'ALL') query['categoryId'] = params.categoryId;
    if (params.status && params.status !== 'ALL') query['status'] = params.status;
    if (params.keyword?.trim()) query['keyword'] = params.keyword.trim();
    return this.apiService.get<unknown>('/api/v1/pricing-management/prices', query).pipe(
      map((res) => pageOf<PricingRowDto>(res)),
      map((page) => {
        if (generation === this.generation) this._totalRecords.set(page.totalElements);
        return page.content.map(toStoreItem);
      }),
      tap((items) => { if (generation === this.generation) {
        this._storeProducts.set(items); this._isLoading.set(false); } }),
      catchError((err) => this.fail<StoreProductManagementItem[]>(generation, err)),
    );
  }

  public getProductMatrix(
    storeIds: string[],
    params: ProductManagementFilterParams = {},
  ): Observable<ProductMatrixItem[]> {
    const generation = ++this.generation;
    this._isLoading.set(true); this.errorMessage.set(null); this.accessDenied.set(false);
    const query: Record<string, unknown> = {
      storeIds: storeIds.join(','), ...this.pageParams(params) };
    if (params.categoryId && params.categoryId !== 'ALL') query['categoryId'] = params.categoryId;
    if (params.keyword?.trim()) query['keyword'] = params.keyword.trim();
    return this.apiService.get<unknown>('/api/v1/pricing-management/matrix', query).pipe(
      map((res) => pageOf<PriceMatrixRowDto>(res)),
      map((page) => {
        if (generation === this.generation) this._totalRecords.set(page.totalElements);
        return page.content.map((row): ProductMatrixItem => ({
          productId: row.productId, name: row.productName, sku: row.sku,
          unitCode: row.unitCode, categoryId: row.categoryId, categoryName: row.categoryName,
          productScope: 'MERCHANT_WIDE', merchantBasePrice: row.merchantBasePrice,
          priceConfigured: row.merchantBasePrice != null,
          storeConfigurations: Object.fromEntries(
            Object.entries(row.storePrices ?? {}).map(([storeId, cell]) => [storeId, {
              storeId, storeName: cell.storeName ?? storeId, isAvailableAtStore: true,
              storeSettingStatus: cell.isOverride ? 'OVERRIDDEN_ENABLED' : 'DEFAULT_ENABLED',
              storeTrackingMode: 'UNKNOWN', effectiveDisplayPrice: cell.price,
              priceConfigured: cell.price != null, stockStatus: 'NOT_INITIALIZED',
              isSellable: cell.price != null,
              notSellableReason: cell.price == null ? 'PRICE_NOT_CONFIGURED' : undefined,
            }])),
        }));
      }),
      tap((items) => { if (generation === this.generation) {
        this._matrixProducts.set(items); this._isLoading.set(false); } }),
      catchError((err) => this.fail<ProductMatrixItem[]>(generation, err)),
    );
  }

  /** Giá gốc Merchant: contract thật BasePriceController POST /base/merchant. */
  public setMerchantBasePrice(payload: {
    merchantProductId: string; baseSalePrice: number;
    currencyCode?: string; pricingMode?: string;
  }): Observable<unknown> {
    return this.apiService.post('/api/v1/catalog/prices/base/merchant', {
      merchantProductId: payload.merchantProductId,
      baseSalePrice: payload.baseSalePrice,
      currencyCode: payload.currencyCode || 'VND',
      pricingMode: payload.pricingMode || 'MANUAL',
    });
  }

  /** Giá ghi đè Store: contract thật BasePriceController POST /base/store. */
  public setStoreBasePrice(payload: {
    storeId: string; merchantProductId: string; baseSalePrice: number; currencyCode?: string;
  }): Observable<unknown> {
    return this.apiService.post('/api/v1/catalog/prices/base/store', {
      storeId: payload.storeId, merchantProductId: payload.merchantProductId,
      baseSalePrice: payload.baseSalePrice, currencyCode: payload.currencyCode || 'VND',
    });
  }

  /** Xóa giá ghi đè Store: contract thật DELETE /base/store/{storeId}/{merchantProductId}. */
  public deleteStoreBasePrice(storeId: string, merchantProductId: string): Observable<unknown> {
    return this.apiService.delete(`/api/v1/catalog/prices/base/store/${storeId}/${merchantProductId}`);
  }
}
