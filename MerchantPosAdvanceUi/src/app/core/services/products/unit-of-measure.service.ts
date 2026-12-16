import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';

export type ProductKind = 'GOODS' | 'SERVICE';

export interface CanonicalUnit {
  code: string;
  displayName: string;
  symbol: string;
  unitGroup: 'COUNT' | 'PACKAGING' | 'MASS' | 'VOLUME' | 'LENGTH' | 'AREA' | 'TIME' | 'SERVICE';
  status: 'ACTIVE' | 'INACTIVE';
  decimalPrecision: number;
  allowFractional: boolean;
  standardBaseCode?: string | null;
  standardFactor?: number | null;
  version: number;
  updatedAt?: string;
}

export interface ProductKindCapability {
  mode: 'GOODS_ONLY' | 'SERVICE_ONLY' | 'MIXED' | 'UNCONFIGURED';
  configured: boolean;
  allowedKinds: ProductKind[];
  defaultKind: ProductKind | null;
  activityGroupCodes: string[];
  message?: string | null;
}

export interface ProductUnitConversion {
  id: string;
  merchantId: string;
  productId: string;
  sellingUnitCode: string;
  sellingUnitName: string;
  sellingUnitSymbol: string;
  sellingUnitGroup: string;
  decimalPrecision: number;
  allowFractional: boolean;
  baseUnitCode: string;
  conversionFactor: number;
  conversionSource: 'SYSTEM_STANDARD' | 'MERCHANT_PACKAGING';
  status: 'ACTIVE' | 'INACTIVE';
  version: number;
  referencedByOrders: boolean;
  updatedAt?: string;
}

export interface SellingUnitOption {
  unitCode: string;
  displayName: string;
  symbol: string;
  conversionFactor: number;
  isBaseUnit: boolean;
  allowFractional: boolean;
  decimalPrecision: number;
  effectivePrice: number | null;
  currencyCode: string;
  priceConfigured: boolean;
  conversionId?: string | null;
  conversionVersion?: number | null;
}

export interface ProductDependencyCounts {
  orderCount: number;
  inventoryCount: number;
  serviceTaskCount: number;
}

export interface ProductDetailResponse {
  productId: string;
  name: string;
  description?: string | null;
  sku?: string | null;
  barcode?: string | null;
  unitCode: string;
  unitDisplayName?: string | null;
  unitSymbol?: string | null;
  unitCanonical: boolean;
  categoryId?: string | null;
  categoryName?: string | null;
  productKind?: ProductKind | null;
  trackInventory: boolean;
  vatClassification?: string | null;
  status: 'ACTIVE' | 'INACTIVE';
  sourceTemplateId?: string | null;
  dependencies: ProductDependencyCounts;
  conversions: ProductUnitConversion[];
  version?: number;
}

export interface SystemProductTemplate {
  templateId: string;
  name: string;
  description?: string | null;
  sku?: string | null;
  barcode?: string | null;
  unitCode: string;
  unitDisplayName?: string | null;
  unitSymbol?: string | null;
  categoryId?: string | null;
  categoryName?: string | null;
  productKind?: ProductKind | null;
  vatClassification?: string | null;
  status: string;
  alreadyAdopted: boolean;
}

export interface AdoptTemplateRequest {
  categoryId?: string;
  productKind?: ProductKind;
  trackInventory?: boolean;
  vatClassification?: string;
  initialPrice: number;
  priceTaxBasis?: string;
  currencyCode?: string;
  sku?: string;
  barcode?: string;
  unitCode?: string;
}

/** Xác định giá trị mặc định của ProductKind từ Capability authoritative. */
export function resolveDefaultProductKind(cap: ProductKindCapability | null): ProductKind | '' {
  if (!cap || !cap.configured) return '';
  if (cap.mode === 'GOODS_ONLY') return 'GOODS';
  if (cap.mode === 'SERVICE_ONLY') return 'SERVICE';
  return cap.defaultKind ?? '';
}

/** Tạo chuỗi xem trước quy đổi số lượng dễ hiểu cho SME (ví dụ: 1 Thùng = 24 Chai). */
export function formatConversionPreview(
  sellingLabel: string,
  factor: number | null | undefined,
  baseLabel: string,
): string {
  if (!sellingLabel || !baseLabel || !factor || !Number.isFinite(factor) || factor <= 0) {
    return '';
  }
  const formatted = Number.isInteger(factor) ? String(factor) : String(Number(factor.toFixed(6)));
  return `1 ${sellingLabel} = ${formatted} ${baseLabel}`;
}

@Injectable({ providedIn: 'root' })
export class UnitOfMeasureService {
  private readonly api = inject(ApiService);

  private unwrap<T>(res: unknown): T {
    if (res && typeof res === 'object' && 'data' in (res as Record<string, unknown>)) {
      return (res as { data: T }).data;
    }
    return res as T;
  }

  listCanonicalUnits(options?: {
    keyword?: string;
    unitGroup?: string;
    includeInactive?: boolean;
  }): Observable<CanonicalUnit[]> {
    const params: Record<string, unknown> = {
      includeInactive: Boolean(options?.includeInactive),
    };
    if (options?.keyword?.trim()) params['keyword'] = options.keyword.trim();
    if (options?.unitGroup?.trim()) params['unitGroup'] = options.unitGroup.trim();
    return this.api.get<unknown>('/api/v1/units', params).pipe(
      map((res) => this.unwrap<CanonicalUnit[]>(res) ?? []),
    );
  }

  getProductCapabilities(): Observable<ProductKindCapability> {
    return this.api.get<unknown>('/api/v1/products/capabilities').pipe(
      map((res) => this.unwrap<ProductKindCapability>(res)),
    );
  }

  getProductDetail(productId: string): Observable<ProductDetailResponse> {
    return this.api.get<unknown>(`/api/v1/products/${encodeURIComponent(productId)}`).pipe(
      map((res) => this.unwrap<ProductDetailResponse>(res)),
    );
  }

  listProductConversions(productId: string, activeOnly = false): Observable<ProductUnitConversion[]> {
    return this.api
      .get<unknown>(`/api/v1/products/${encodeURIComponent(productId)}/units`, { activeOnly })
      .pipe(map((res) => this.unwrap<ProductUnitConversion[]>(res) ?? []));
  }

  createProductConversion(
    productId: string,
    payload: { sellingUnitCode: string; conversionFactor: number },
  ): Observable<ProductUnitConversion> {
    return this.api
      .post<unknown>(`/api/v1/products/${encodeURIComponent(productId)}/units`, payload)
      .pipe(map((res) => this.unwrap<ProductUnitConversion>(res)));
  }

  updateProductConversion(
    productId: string,
    conversionId: string,
    payload: { conversionFactor?: number; status?: 'ACTIVE' | 'INACTIVE'; version: number },
  ): Observable<ProductUnitConversion> {
    return this.api
      .put<unknown>(
        `/api/v1/products/${encodeURIComponent(productId)}/units/${encodeURIComponent(conversionId)}`,
        payload,
      )
      .pipe(map((res) => this.unwrap<ProductUnitConversion>(res)));
  }

  listSystemTemplates(keyword?: string): Observable<SystemProductTemplate[]> {
    const params: Record<string, unknown> = {};
    if (keyword?.trim()) params['keyword'] = keyword.trim();
    return this.api.get<unknown>('/api/v1/products/templates', params).pipe(
      map((res) => this.unwrap<SystemProductTemplate[]>(res) ?? []),
    );
  }

  adoptSystemTemplate(
    templateId: string,
    payload: AdoptTemplateRequest,
  ): Observable<{ productId: string; categoryId: string; status: string }> {
    return this.api
      .post<unknown>(`/api/v1/products/templates/${encodeURIComponent(templateId)}/adopt`, payload)
      .pipe(map((res) => this.unwrap<{ productId: string; categoryId: string; status: string }>(res)));
  }
}
