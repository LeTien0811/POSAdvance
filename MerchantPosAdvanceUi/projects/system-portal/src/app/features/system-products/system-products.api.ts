import { HttpClient, HttpHeaders, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { ImageUploaderValue } from '@pos-advance/shared';
import { Observable, concatMap, map, of, throwError } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemViewAction } from '../../core/system-session.service';

/** Trạng thái mẫu sản phẩm hệ thống; không hard-delete, chỉ ACTIVE ↔ INACTIVE. */
export type SystemProductStatus = 'ACTIVE' | 'INACTIVE';

/** Loại sản phẩm hiện hữu ở Backend (ProductKind), mẫu được để trống. */
export const PRODUCT_KIND_OPTIONS = [
  { code: 'GOODS', label: 'Hàng hóa' },
  { code: 'SERVICE', label: 'Dịch vụ' },
] as const;

export const PRODUCT_KIND_LABELS: Record<string, string> = {
  GOODS: 'Hàng hóa',
  SERVICE: 'Dịch vụ',
};

/**
 * Một mẫu sản phẩm hệ thống theo SystemProductView (Đợt 3B Commit 2b).
 * baseUomCode/vatClassificationCode/productKind được null trên mẫu để
 * bổ sung dần; adoptionCount chỉ là thông tin tổng hợp, không lộ
 * Chuỗi Kinh Doanh nào đã nhận mẫu.
 */
export interface SystemProductItem {
  readonly productId: string;
  readonly templateCode: string;
  readonly name: string;
  readonly description: string | null;
  readonly businessActivityCode: string | null;
  readonly imageUrl: string | null;
  readonly categoryId: string | null;
  readonly categoryCode: string | null;
  readonly categoryName: string | null;
  readonly baseUomCode: string | null;
  readonly baseUomName: string | null;
  readonly vatClassificationCode: string | null;
  readonly vatClassificationName: string | null;
  readonly productKind: string | null;
  readonly status: string;
  readonly version: number;
  readonly adoptionCount: number;
  readonly activeAdoptionCount: number;
  readonly createdAt: string | null;
  readonly updatedAt: string | null;
}

/**
 * Payload tạo/sửa mẫu theo UpsertSystemProductRequest. Ảnh ba trạng
 * thái: ATTACH kèm imagePublicId (ảnh mới upload miền SYSTEM), KEEP
 * giữ ảnh cũ trong DB (chỉ khi sửa), REMOVE gỡ tham chiếu ảnh.
 * Tạo mới bắt buộc templateCode SYS_; sửa gửi lại mã hiện tại (bất
 * biến) kèm expectedVersion. reason bắt buộc 1..500 sau trim.
 */
export interface SystemProductUpsertPayload {
  readonly templateCode: string;
  readonly name: string;
  readonly description: string | null;
  readonly businessActivityCode: string | null;
  readonly categoryId: string;
  readonly baseUomCode: string | null;
  readonly vatClassificationCode: string | null;
  readonly productKind: string | null;
  readonly imageAction: 'ATTACH' | 'KEEP' | 'REMOVE';
  readonly imagePublicId: string | null;
  readonly imageSecureUrl: string | null;
  readonly expectedVersion?: number;
  readonly reason: string;
}

export interface SystemProductStatusPayload {
  readonly status: SystemProductStatus;
  readonly reason: string;
  readonly expectedVersion: number;
}

export interface SystemProductPage {
  readonly rows: readonly SystemProductItem[];
  readonly total: number;
}

/** Phụ thuộc tổng hợp của mẫu, không lộ dữ liệu tenant. */
export interface SystemProductDependencies {
  readonly productId: string;
  readonly adoptionCount: number;
  readonly activeAdoptionCount: number;
  readonly conversionCount: number;
  readonly storeSettingCount: number;
  readonly totalCount: number;
  readonly inUse: boolean;
}

/** Lượt nhận mẫu tổng hợp, không lộ Chuỗi Kinh Doanh nào đã nhận. */
export interface SystemProductAdoptions {
  readonly productId: string;
  readonly adoptionCount: number;
  readonly activeAdoptionCount: number;
  readonly inactiveAdoptionCount: number;
}

export interface SystemProductAccess {
  readonly canRead: boolean;
  readonly canManage: boolean;
}

/**
 * Ánh xạ quyền trong ViewActionCatalogue Backend: SYSTEM_PRODUCT_READ
 * → SYSTEM_PRODUCTS/READ, SYSTEM_PRODUCT_MANAGE → SYSTEM_PRODUCTS/
 * MANAGE (không có mã legacy SYSTEM cho Product). Chỉ là lớp giao
 * diện, Backend vẫn ép SYSTEM_PRODUCT_* từng API.
 */
export function systemProductAccess(
  views: readonly SystemViewAction[],
): SystemProductAccess {
  const actions = views.find((view) => view.id === 'SYSTEM_PRODUCTS')?.actions ?? [];
  const canManage = actions.includes('MANAGE');
  return { canRead: canManage || actions.includes('READ'), canManage };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): SystemProductItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['productId'] !== 'string') {
    throw new Error('Backend trả mẫu sản phẩm không đúng hợp đồng.');
  }
  return data as unknown as SystemProductItem;
}

function toPage(payload: unknown): SystemProductPage {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách mẫu sản phẩm không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly SystemProductItem[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

function errorCode(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  if (!isRecord(body)) return '';
  // Backend đặt mã nghiệp vụ ở message (ví dụ
  // PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS) còn status chỉ là mã HTTP
  // rút gọn: ưu tiên message dạng mã để diễn giải đúng.
  const message = body['message'];
  if (typeof message === 'string' && /^[A-Z][A-Z0-9_]+$/.test(message)) {
    return message;
  }
  for (const key of ['code', 'errorCode', 'error', 'status']) {
    const value = body[key];
    if (typeof value === 'string' && value) return value;
  }
  return typeof message === 'string' ? message : '';
}

/** Diễn giải lỗi Backend thành thông báo tiếng Việt theo mã lỗi 2b. */
export function describeSystemProductError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  switch (errorCode(error)) {
    case 'PRODUCT_TEMPLATE_CODE_REQUIRED':
      return 'Cần nhập mã mẫu sản phẩm (400).';
    case 'PRODUCT_TEMPLATE_CODE_SYS_PREFIX_REQUIRED':
      return 'Mã mẫu sản phẩm hệ thống phải bắt đầu bằng SYS_ và tối đa 64 ký tự (400).';
    case 'PRODUCT_TEMPLATE_CODE_ALREADY_EXISTS':
      return 'Mã mẫu đã tồn tại (409). Chọn mã SYS_ khác rồi lưu lại.';
    case 'PRODUCT_TEMPLATE_CODE_IMMUTABLE':
      return 'Mã mẫu bất biến sau khi tạo, không sửa được (400).';
    case 'PRODUCT_CATEGORY_REQUIRED':
      return 'Cần chọn danh mục hệ thống cho mẫu (400).';
    case 'PRODUCT_KIND_INVALID':
      return 'Loại sản phẩm chưa hợp lệ (400). Chỉ chọn Hàng hóa, Dịch vụ hoặc để trống.';
    case 'PRODUCT_IMAGE_ACTION_INVALID':
    case 'PRODUCT_IMAGE_PUBLIC_ID_REQUIRED':
    case 'PRODUCT_IMAGE_KEEP_NOT_ALLOWED_ON_CREATE':
      return 'Trạng thái ảnh chưa hợp lệ (400). Tải ảnh lên lại hoặc gỡ ảnh rồi lưu.';
    case 'PRODUCT_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản kỳ vọng (400). Tải lại danh sách rồi thử lại.';
    case 'PRODUCT_VERSION_CONFLICT':
      return 'Mẫu vừa được người khác cập nhật (409). Đóng hộp thoại, tải lại danh sách rồi thử lại.';
    case 'PRODUCT_REASON_REQUIRED':
      return 'Cần nhập lý do từ 1 đến 500 ký tự (400).';
    case 'PRODUCT_NOT_FOUND':
      return 'Không tìm thấy mẫu sản phẩm (404). Danh sách có thể đã thay đổi.';
    case 'PRODUCT_ACCESS_DENIED':
    case 'SYSTEM_PERMISSION_DENIED':
    case 'PERMISSION_DENIED':
      return 'Tài khoản không có quyền quản trị mẫu sản phẩm hệ thống (403). Cần quyền SYSTEM_PRODUCT_MANAGE.';
    case 'BAD_FIELD':
      return 'Dữ liệu nhập chưa hợp lệ (400). Kiểm tra tên, mã mẫu, mô tả và lý do.';
    default:
      if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
      if (status === 403) {
        return 'Không đủ quyền quản trị mẫu sản phẩm hệ thống (403).';
      }
      if (status === 404) return 'Không tìm thấy mẫu sản phẩm (404).';
      if (status === 409) {
        return 'Xung đột dữ liệu (409). Tải lại danh sách rồi thử lại.';
      }
      return status
        ? 'Không xử lý được yêu cầu mẫu sản phẩm (HTTP ' + status + ').'
        : 'Không kết nối được Backend để xử lý mẫu sản phẩm.';
  }
}

/**
 * Nạp toàn bộ các trang của một danh mục chọn (Category/UOM/VAT hệ
 * thống) cho dropdown: dừng đúng tổng Backend báo, khử trùng theo
 * khóa, thiếu dòng (trang rỗng trước khi đủ tổng hoặc vượt trần
 * trang) thì báo lỗi để trang khóa lưu kèm thử lại, không lưu với
 * danh mục chọn chưa trọn.
 */
export function collectAllPages<T>(
  fetchPage: (page: number, size: number) => Observable<{
    readonly rows: readonly T[];
    readonly total: number;
  }>,
  keyOf: (row: T) => string,
  size = 100,
  maxPages = 50,
): Observable<readonly T[]> {
  const collected = new Map<string, T>();
  const step = (page: number): Observable<readonly T[]> =>
    fetchPage(page, size).pipe(concatMap((result) => {
      for (const row of result.rows) {
        if (!collected.has(keyOf(row))) collected.set(keyOf(row), row);
      }
      if (collected.size >= result.total) {
        return of([...collected.values()]);
      }
      if (result.rows.length === 0 || page + 1 >= maxPages) {
        return throwError(() => new Error(
          'Danh mục chọn tải chưa đủ (' + collected.size + '/'
          + result.total + '), chưa lưu được. Hãy thử tải lại.'));
      }
      return step(page + 1);
    }));
  return step(0);
}

/**
 * API client mẫu sản phẩm hệ thống: GET/POST /api/v1/system/products,
 * GET/PUT /{id}, PATCH /{id}/status, GET /{id}/dependencies,
 * GET /{id}/adoptions và upload ảnh miền SYSTEM
 * POST /api/v1/system/media/product-images (multipart part "file",
 * header Idempotency-Key do uploader sinh). Header miền SYSTEM do
 * interceptor của portal gắn; Backend ép SYSTEM_PRODUCT_READ/MANAGE.
 */
@Injectable({ providedIn: 'root' })
export class SystemProductsApi {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.backendUrl + '/api/v1/system/products';

  list(keyword: string, status: string, businessActivityCode: string,
    page: number, size: number): Observable<SystemProductPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    if (status) params = params.set('status', status);
    if (businessActivityCode) {
      params = params.set('businessActivityCode', businessActivityCode);
    }
    return this.http.get<unknown>(this.baseUrl, { params }).pipe(map(toPage));
  }

  detail(productId: string): Observable<SystemProductItem> {
    return this.http.get<unknown>(
      this.baseUrl + '/' + encodeURIComponent(productId)).pipe(map(toItem));
  }

  create(payload: SystemProductUpsertPayload): Observable<SystemProductItem> {
    return this.http.post<unknown>(this.baseUrl, payload).pipe(map(toItem));
  }

  update(productId: string,
    payload: SystemProductUpsertPayload): Observable<SystemProductItem> {
    return this.http.put<unknown>(
      this.baseUrl + '/' + encodeURIComponent(productId), payload).pipe(map(toItem));
  }

  changeStatus(productId: string,
    payload: SystemProductStatusPayload): Observable<SystemProductItem> {
    return this.http.patch<unknown>(
      this.baseUrl + '/' + encodeURIComponent(productId) + '/status',
      payload).pipe(map(toItem));
  }

  dependencies(productId: string): Observable<SystemProductDependencies> {
    return this.http.get<unknown>(
      this.baseUrl + '/' + encodeURIComponent(productId) + '/dependencies',
    ).pipe(map((payload) => {
      const data = unwrapData(payload);
      if (!isRecord(data) || typeof data['totalCount'] !== 'number') {
        throw new Error('Backend trả phụ thuộc mẫu sản phẩm không đúng hợp đồng.');
      }
      return data as unknown as SystemProductDependencies;
    }));
  }

  adoptions(productId: string): Observable<SystemProductAdoptions> {
    return this.http.get<unknown>(
      this.baseUrl + '/' + encodeURIComponent(productId) + '/adoptions',
    ).pipe(map((payload) => {
      const data = unwrapData(payload);
      if (!isRecord(data) || typeof data['adoptionCount'] !== 'number') {
        throw new Error('Backend trả lượt nhận mẫu không đúng hợp đồng.');
      }
      return data as unknown as SystemProductAdoptions;
    }));
  }

  /**
   * Handler upload cho app-image-uploader miền SYSTEM: trả đúng
   * { publicId, secureUrl } để form gửi ATTACH lên Backend
   * verifyAndAttach khi lưu mẫu.
   */
  uploadImage(file: File, idempotencyKey: string): Observable<ImageUploaderValue> {
    const form = new FormData();
    form.append('file', file);
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.http.post<unknown>(
      environment.backendUrl + '/api/v1/system/media/product-images',
      form, { headers },
    ).pipe(map((payload) => {
      const data = unwrapData(payload);
      if (!isRecord(data) || typeof data['publicId'] !== 'string'
        || typeof data['secureUrl'] !== 'string') {
        throw new Error('Backend trả ảnh tải lên không đúng hợp đồng.');
      }
      return {
        publicId: data['publicId'] as string,
        secureUrl: data['secureUrl'] as string,
      };
    }));
  }
}
