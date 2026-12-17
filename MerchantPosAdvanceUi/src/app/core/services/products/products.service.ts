import { inject, Injectable, signal } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { catchError, map, tap } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  Product,
  ProductRequest,
  ProductVariantRequest,
} from '../../../shared/interfaces/product.interface';

/**
 * Lỗi dữ liệu mutation thiếu trường bắt buộc của contract thật
 * (ví dụ phân loại VAT, giá khởi tạo): báo rõ thay vì tự mặc định
 * thuế/giá hoặc giả lập thành công.
 */
export class ProductMutationValidationError extends Error {
  readonly code = 'PRODUCT_MUTATION_INVALID_INPUT';
}

/** DTO thật ProductMutationResponse của /api/v1/products. */
interface ProductMutationDto {
  productId: string; categoryId?: string; name?: string; description?: string;
  sku?: string; barcode?: string; unitCode?: string; status?: string;
}

/** taxProfileCode của form -> VatClassification backend (DEC-07). */
const VAT_CLASSIFICATION_BY_TAX_PROFILE: Record<string, string> = {
  NO_TAX: 'KCT', VAT_0: 'RATE_0', VAT_5: 'RATE_5', VAT_8: 'RATE_8', VAT_10: 'RATE_10',
  RATE_0: 'RATE_0', RATE_5: 'RATE_5', RATE_8: 'RATE_8', RATE_10: 'RATE_10',
  KCT: 'KCT', KKKNT: 'KKKNT',
};

/** DTO thật PricingRowDto của GET /api/v1/pricing-management/prices. */
interface PricingRowDto {
  productId: string; productName: string; sku: string; unitCode: string;
  categoryId?: string; categoryName?: string; storeId?: string;
  productStatus: string; priceUpdatedAt?: string;
}

/**
 * Danh sách sản phẩm đọc qua contract thật pricing-management; mutation
 * qua /api/v1/products (ProductController bọc AtomicProductCreateApi/
 * ProductWriteApi, quyền PRODUCT_MANAGEMENT). Merchant lấy từ
 * WorkingContext Backend, service không gửi merchantId/storeId.
 */
@Injectable({ providedIn: 'root' })
export class ProductService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);
  private generation = 0;

  private readonly _products = signal<Product[]>([]);
  private readonly _totalProducts = signal<number>(0);
  private readonly _isLoading = signal<boolean>(false);

  public readonly products = this._products.asReadonly();
  public readonly totalProducts = this._totalProducts.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();
  readonly errorMessage = signal<string | null>(null);
  readonly accessDenied = signal(false);

  clear(): void {
    this.generation++;
    this._products.set([]);
    this._totalProducts.set(0);
    this._isLoading.set(false);
    this.errorMessage.set(null);
    this.accessDenied.set(false);
  }

  public fetchProducts(
    page: number = 0,
    size: number = 100,
    keyword?: string,
    categoryId?: string,
    status?: string,
  ): Observable<Product[]> {
    const generation = ++this.generation;
    this._isLoading.set(true); this.errorMessage.set(null); this.accessDenied.set(false);
    const params: Record<string, unknown> = {
      view: 'MERCHANT', page: Math.max(0, page),
      size: Math.min(100, Math.max(1, size)), sortBy: 'name', sortDirection: 'asc',
    };
    if (keyword?.trim()) params['keyword'] = keyword.trim();
    if (categoryId?.trim() && categoryId !== 'ALL') params['categoryId'] = categoryId.trim();
    if (status?.trim() && status !== 'ALL') params['status'] = status.trim().toUpperCase();
    return this.apiService.get<unknown>('/api/v1/pricing-management/prices', params).pipe(
      map((res) => {
        const data = (res as { data?: unknown })?.data ?? res;
        const pageData = (typeof data === 'object' && data !== null ? data : {}) as {
          content?: PricingRowDto[]; totalElements?: number
        };
        if (generation === this.generation) {
          this._totalProducts.set(pageData.totalElements ?? 0);
        }
        return (pageData.content ?? []).map((row): Product => ({
          id: row.productId, name: row.productName, sku: row.sku, unitCode: row.unitCode,
          categoryId: row.categoryId ?? '', categoryName: row.categoryName,
          storeId: row.storeId, status: row.productStatus, updatedAt: row.priceUpdatedAt,
        }));
      }),
      tap((items) => {
        if (generation === this.generation) {
          this._products.set(items); this._isLoading.set(false);
        }
      }),
      catchError((err: { status?: number }) => {
        if (generation === this.generation) {
          this._isLoading.set(false);
          this.accessDenied.set(err?.status === 401 || err?.status === 403);
          this.errorMessage.set(this.accessDenied()
            ? 'Bạn không có quyền xem sản phẩm trong ngữ cảnh hiện tại.'
            : 'Không thể tải danh sách sản phẩm. Vui lòng thử lại.');
        }
        this.logger.error('Lỗi khi tải danh sách sản phẩm:', err);
        return throwError(() => err);
      }),
    );
  }

  public fetchTreeProducts(): Observable<Product[]> {
    return this.fetchProducts(0, 100);
  }

  /**
   * Tạo Product nguyên tử: POST /api/v1/products. Bắt buộc categoryId,
   * unitCode, giá khởi tạo > 0 và phân loại VAT (taxProfileCode của
   * form); thiếu thì báo lỗi rõ, không tự mặc định VAT/giá.
   */
  public createProduct(product: ProductRequest): Observable<Product> {
    const vatClassification = product.taxProfileCode
      ? VAT_CLASSIFICATION_BY_TAX_PROFILE[product.taxProfileCode.trim().toUpperCase()]
      : undefined;
    const initialPrice = product.initialPricing?.baseSalePrice;
    const unitCode = (product.unitCode || product.baseUnit || '').trim();
    const invalid = !product.name?.trim() ? 'Thiếu tên sản phẩm.'
      : !String(product.categoryId ?? '').trim() ? 'Thiếu danh mục sản phẩm.'
        : !unitCode ? 'Thiếu đơn vị tính gốc.'
          : !vatClassification ? 'Chưa chọn phân loại thuế GTGT (mã hồ sơ thuế) cho sản phẩm.'
            : !(typeof initialPrice === 'number' && Number.isFinite(initialPrice) && initialPrice > 0)
              ? 'Giá khởi tạo phải lớn hơn 0.'
              : product.status && product.status.toUpperCase() !== 'ACTIVE'
                ? 'Sản phẩm tạo mới luôn ở trạng thái ACTIVE.'
                : product.imageUrl || product.sourceTemplateId
                  ? 'Backend chưa hỗ trợ ảnh/mẫu nguồn khi tạo sản phẩm.'
                  : null;
    if (invalid) return this.rejectMutation(invalid);
    // storeId cố ý không gửi: Product thuộc Merchant trong WorkingContext.
    const body = {
      name: product.name.trim(),
      description: product.description?.trim() || undefined,
      sku: product.sku?.trim() || undefined,
      barcode: product.barcode?.trim() || undefined,
      unitCode,
      categoryId: String(product.categoryId).trim(),
      productKind: product.productKind,
      trackInventory: product.trackInventory ?? product.productKind !== 'SERVICE',
      vatClassification,
      initialPrice,
    };
    return this.apiService.post<unknown>('/api/v1/products', body).pipe(
      map((res) => this.toProduct(res, product)),
      catchError((err) => this.mutationError('tạo', err)),
    );
  }

  /**
   * Sửa Product: PUT /api/v1/products/{id}. Chỉ gửi trường
   * ProductWriteApi ghi được (name/description/sku/barcode/status);
   * category/unitCode/trackInventory/VAT/ảnh không có write API nên
   * không gửi và không giả lập đã lưu.
   */
  public updateProduct(
    id: string | number,
    product: Partial<ProductRequest>,
  ): Observable<Product> {
    const status = product.status?.trim().toUpperCase();
    if (status && status !== 'ACTIVE' && status !== 'INACTIVE') {
      return this.rejectMutation('Trạng thái sản phẩm chỉ nhận ACTIVE hoặc INACTIVE.');
    }
    const body: Record<string, unknown> = {};
    if (product.name?.trim()) body['name'] = product.name.trim();
    if (product.description?.trim()) body['description'] = product.description.trim();
    if (product.sku?.trim()) body['sku'] = product.sku.trim();
    if (product.barcode?.trim()) body['barcode'] = product.barcode.trim();
    if (status) body['status'] = status;
    if (product.productKind === 'GOODS' || product.productKind === 'SERVICE') {
      body['productKind'] = product.productKind;
    }
    if (typeof product.trackInventory === 'boolean') {
      body['trackInventory'] = product.productKind === 'SERVICE' ? false : product.trackInventory;
    }
    if (!String(id ?? '').trim() || Object.keys(body).length === 0) {
      return this.rejectMutation('Không có trường sản phẩm hợp lệ để cập nhật.');
    }
    return this.apiService
      .put<unknown>(`/api/v1/products/${encodeURIComponent(String(id))}`, body)
      .pipe(
        map((res) => this.toProduct(res, product)),
        catchError((err) => this.mutationError('cập nhật', err)),
      );
  }

  /** Ngừng hoạt động (không hard-delete): PATCH /api/v1/products/{id}/inactive. */
  public deleteProduct(id: string | number): Observable<string> {
    if (!String(id ?? '').trim()) {
      return this.rejectMutation('Thiếu mã sản phẩm cần ngừng hoạt động.');
    }
    return this.apiService
      .patch<unknown>(`/api/v1/products/${encodeURIComponent(String(id))}/inactive`, {})
      .pipe(
        map(() => 'Đã ngừng hoạt động sản phẩm.'),
        catchError((err) => this.mutationError('ngừng hoạt động', err)),
      );
  }

  // --- Hàm phụ trợ mutation ---

  private toProduct(res: unknown, request: Partial<ProductRequest>): Product {
    const data = ((res as { data?: unknown })?.data ?? res) as ProductMutationDto;
    return {
      id: data.productId,
      // Response tạo nguyên tử chỉ có productId/categoryId/status; tên và
      // đơn vị lấy từ request đã được Backend chấp nhận.
      name: data.name ?? request.name ?? '',
      categoryId: data.categoryId ?? request.categoryId ?? '',
      description: data.description ?? request.description,
      sku: data.sku ?? request.sku,
      barcode: data.barcode ?? request.barcode,
      unitCode: data.unitCode ?? request.unitCode ?? request.baseUnit,
      status: data.status ?? request.status,
    };
  }

  private rejectMutation<T>(message: string): Observable<T> {
    const error = new ProductMutationValidationError(message);
    this.errorMessage.set(message);
    return throwError(() => error);
  }

  private mutationError(action: string, err: { status?: number }): Observable<never> {
    this.accessDenied.set(err?.status === 401 || err?.status === 403);
    this.errorMessage.set(this.accessDenied()
      ? `Bạn không có quyền ${action} sản phẩm trong ngữ cảnh hiện tại.`
      : `Không thể ${action} sản phẩm. Vui lòng thử lại.`);
    this.logger.error(`Lỗi khi ${action} sản phẩm:`, err);
    return throwError(() => err);
  }

  /** @deprecated Sản phẩm chuẩn hóa riêng lẻ, không còn variant. */
  public createProductVariants(_v: ProductVariantRequest, _id: string | number): void {
    this.logger.warn('createProductVariants đã lỗi thời.');
  }

  /** @deprecated Sản phẩm chuẩn hóa riêng lẻ, không còn variant. */
  public updateProductVariants(_v: ProductVariantRequest, _id: string | number): void {
    this.logger.warn('updateProductVariants đã lỗi thời.');
  }

  /** @deprecated Sản phẩm chuẩn hóa riêng lẻ, không còn variant. */
  public deleteVariant(_id: string | number): void {
    this.logger.warn('deleteVariant đã lỗi thời.');
  }
}
