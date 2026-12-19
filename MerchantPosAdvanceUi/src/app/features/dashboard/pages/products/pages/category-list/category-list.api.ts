import { HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { WORKSPACE_CONTEXT_TARGET } from '../../../../../../core/auth-http-context';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { ApiService } from '../../../../../../core/services/systems/api.service';
import {
  INCOMPLETE_PAGE_LOAD,
  collectAllPages,
} from '../../../staff/pages/role-management/role-management.api';

export { INCOMPLETE_PAGE_LOAD, collectAllPages };

/** Cấp tổ chức theo WorkingContext đã xác thực của tab. */
export type CategoryContextType = 'GROUP' | 'MERCHANT' | 'STORE';

/** Không gian làm việc hiện tại: một computed contextType + contextId. */
export interface CategoryWorkspaceRef {
  readonly type: CategoryContextType;
  readonly id: string;
}

/** Nguồn Category trên hai tab Merchant Portal (contract 2c). */
export type CategorySource = 'MERCHANT' | 'SYSTEM';
export type CategoryStatusValue = 'ACTIVE' | 'INACTIVE';

/**
 * Một Category theo CategoryResponse (contract 2c). productCount là số
 * Product ACTIVE của đúng Merchant theo WorkingContext; null khi GROUP
 * xem tab SYSTEM mà chưa chọn Merchant con (FE hiện "—" kèm gợi ý,
 * không tự chọn Merchant đầu tiên). editable/copyable/statusEditable/
 * disabledReason do Backend tính theo ma trận GROUP/MERCHANT/STORE;
 * FE chỉ phản ánh, không tự suy quyền ghi từ scope/merchantId client.
 * movedProductCount chỉ có ở response copy-customize.
 */
export interface MerchantCategoryItem {
  readonly categoryId: string;
  readonly code: string;
  readonly scope: string;
  readonly merchantId: string | null;
  readonly activityCode: string | null;
  readonly name: string;
  readonly description: string | null;
  readonly status: string;
  readonly sortOrder: number;
  readonly version: number;
  readonly productCount: number | null;
  readonly editable: boolean;
  readonly copyable: boolean;
  readonly statusEditable: boolean;
  readonly disabledReason: string | null;
  readonly movedProductCount?: number | null;
}

/** Payload tạo/sửa Category riêng; sửa bắt buộc expectedVersion. */
export interface MerchantCategoryUpsertPayload {
  readonly code: string;
  readonly activityCode: string;
  readonly name: string;
  readonly description: string;
  readonly sortOrder: number;
  readonly expectedVersion?: number;
}

/** Payload kích hoạt/ngưng: reason tùy chọn tối đa 500 sau trim. */
export interface MerchantCategoryStatusPayload {
  readonly status: CategoryStatusValue;
  readonly reason?: string;
  readonly expectedVersion: number;
}

/**
 * Payload Phương án C copy-on-customize: mã bản sao không SYS_, chỉ
 * chuyển productIds được chọn (Backend khử trùng, rỗng được phép).
 */
export interface CategoryCopyCustomizePayload {
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly activityCode: string;
  readonly sortOrder: number;
  readonly productIds: readonly string[];
}

/**
 * Xem trước ngưng + thay thế: tách ACTIVE/INACTIVE trên assignment
 * canonical; điều kiện bắt chọn đích dựa totalCount > 0, không chỉ
 * productCount ACTIVE trên danh sách.
 */
export interface CategoryReplacementPreview {
  readonly categoryId: string;
  readonly affectedProductCount: number;
  readonly activeCount: number;
  readonly inactiveCount: number;
  readonly totalCount: number;
}

/** Sản phẩm đang gắn Category nguồn, ứng viên chuyển khi copy. */
export interface CategoryProductOption {
  readonly productId: string;
  readonly name: string;
  readonly sku: string | null;
  readonly status: string | null;
}

/** Kết quả một trang danh sách kèm tổng số bản ghi. */
export interface MerchantCategoryPage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/** Truy vấn danh sách Category theo tab/lọc hiện tại. */
export interface MerchantCategoryListQuery {
  readonly keyword: string;
  readonly status: string;
  readonly source: CategorySource;
  readonly merchantId?: string;
  readonly page: number;
  readonly size: number;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Bóc envelope Java ApiResponse { success, message, data }. */
function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): MerchantCategoryItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['categoryId'] !== 'string') {
    throw new Error('Backend trả Category không đúng hợp đồng.');
  }
  return data as unknown as MerchantCategoryItem;
}

function toPage<T>(payload: unknown): MerchantCategoryPage<T> {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly T[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

function errorCode(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  if (!isRecord(body)) return '';
  for (const key of ['code', 'errorCode', 'error']) {
    const value = body[key];
    if (typeof value === 'string' && value) return value;
  }
  return '';
}

function errorMessage(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  const message = isRecord(body) ? body['message'] : null;
  return typeof message === 'string' ? message : '';
}

/**
 * Diễn giải lỗi Backend thành thông báo tiếng Việt theo mã lỗi
 * contract 2c, giữ phân biệt 400/403/404/409 để người dùng biết cách
 * xử lý; không lộ tenant khác (404 anti-enumeration giữ nguyên).
 */
export function describeMerchantCategoryError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  const code = errorCode(error);
  const message = errorMessage(error);
  switch (code) {
    case 'CATEGORY_CODE_SYS_PREFIX_FORBIDDEN':
    case 'CATEGORY_CODE_SYS_PREFIX_NOT_ALLOWED':
      return 'Mã danh mục của Chuỗi Kinh Doanh không được bắt đầu bằng SYS_ (400).';
    case 'CATEGORY_CODE_ALREADY_EXISTS':
      return 'Mã danh mục đã tồn tại trong Chuỗi Kinh Doanh (409). Chọn mã khác.';
    case 'CATEGORY_CODE_IMMUTABLE':
      return 'Mã Category bất biến sau khi tạo, không sửa được (400).';
    case 'CATEGORY_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản dữ liệu đã đọc (400). Tải lại rồi thử lại.';
    case 'CATEGORY_VERSION_CONFLICT':
      return 'Dữ liệu đã bị người khác sửa (409). Tải lại để lấy phiên bản mới nhất.';
    case 'CATEGORY_NOT_FOUND':
      return 'Không tìm thấy Category trong phạm vi hiện tại (404). Danh sách có thể đã thay đổi.';
    case 'CATEGORY_ACCESS_DENIED':
    case 'CATEGORY_READ_ONLY_CONTEXT':
      return 'Ngữ cảnh hiện tại chỉ được xem danh mục (403). Chuyển sang Chuỗi Kinh Doanh để thao tác.';
    case 'CATEGORY_REPLACEMENT_REQUIRED':
      return 'Category còn sản phẩm nên bắt buộc chọn danh mục thay thế đang hoạt động (400).';
    case 'CATEGORY_REPLACEMENT_INVALID':
      return 'Danh mục thay thế không hợp lệ: cần danh mục mẫu hệ thống hoặc của Chuỗi Kinh Doanh, đang hoạt động và khác danh mục nguồn (400).';
    case 'CATEGORY_SOURCE_NOT_ACTIVE':
      return 'Chỉ Sao chép từ danh mục mẫu hệ thống đang hoạt động (400).';
    default:
      break;
  }
  if (status === 400) return 'Backend từ chối dữ liệu nhập (400)' + (message ? ': ' + message : '.');
  if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
  if (status === 403) {
    // Luôn kèm hướng dẫn chuyển cấp, kể cả khi Backend đã gửi message.
    return 'Không đủ quyền thao tác Category trong ngữ cảnh hiện tại (403).'
      + (message ? ' ' + message : '')
      + ' Chuyển sang Chuỗi Kinh Doanh nếu đang ở Hệ Thống Kinh Doanh hoặc Điểm Kinh Doanh.';
  }
  if (status === 404) return 'Không tìm thấy Category trong phạm vi hiện tại (404).';
  if (status === 409) return 'Xung đột dữ liệu (409)' + (message ? ': ' + message : '. Tải lại rồi thử lại.');
  if (status === 0) {
    return error instanceof Error && error.message
      ? error.message
      : 'Không kết nối được Backend.';
  }
  return 'Backend trả lỗi (' + status + '). Kiểm tra nhật ký vận hành.';
}

/**
 * Logic gọi API Category Merchant Portal, tách riêng khỏi view.
 * Contract 2c: GET /api/v1/categories (keyword, status, source,
 * merchantId khi GROUP lọc Merchant con, page, size, sort),
 * GET /{id}?merchantId=, POST /, PUT /{id}, PATCH /{id}/status,
 * POST /{id}/copy-customize, GET /{id}/replacement-preview,
 * POST /{id}/replace-and-inactivate. Mọi request đích danh gắn
 * WORKSPACE_CONTEXT_TARGET chụp từ computed contextType+contextId để
 * interceptor gửi X-Context-Type/Id của đúng tab; Backend vẫn là nơi
 * chốt WorkingContext, quyền và tenant scope. Không còn caller
 * /use-initial hay ghi /merchant-assignments (mô hình adopt đã chấm
 * dứt ở Backend commit 4/7).
 */
@Injectable({ providedIn: 'root' })
export class CategoryListApi {
  private readonly api = inject(ApiService);
  private readonly baseUrl = '/api/v1/categories';

  private context(workspace: CategoryWorkspaceRef): { context: HttpContext } {
    return {
      context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
        type: workspace.type,
        id: workspace.id,
      }),
    };
  }

  /** Danh sách phân trang phía Backend theo tab nguồn và lọc hiện tại. */
  list(
    workspace: CategoryWorkspaceRef,
    query: MerchantCategoryListQuery,
  ): Observable<MerchantCategoryPage<MerchantCategoryItem>> {
    const params: Record<string, string | number> = {
      source: query.source,
      page: query.page,
      size: query.size,
      sort: 'sortOrder,asc',
    };
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.status) params['status'] = query.status;
    const merchantId = query.merchantId?.trim();
    if (merchantId) params['merchantId'] = merchantId;
    return this.api
      .get<unknown>(this.baseUrl, params, undefined, this.context(workspace))
      .pipe(map((payload) => toPage<MerchantCategoryItem>(payload)));
  }

  /** Chi tiết mới nhất trước khi sửa/đổi trạng thái để lấy version đúng. */
  detail(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    merchantId?: string,
  ): Observable<MerchantCategoryItem> {
    const params: Record<string, string> = {};
    const child = merchantId?.trim();
    if (child) params['merchantId'] = child;
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId),
        params,
        undefined,
        this.context(workspace),
      )
      .pipe(map(toItem));
  }

  create(
    workspace: CategoryWorkspaceRef,
    payload: MerchantCategoryUpsertPayload,
  ): Observable<MerchantCategoryItem> {
    return this.api
      .post<unknown>(this.baseUrl, payload, undefined, this.context(workspace))
      .pipe(map(toItem));
  }

  update(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    payload: MerchantCategoryUpsertPayload,
  ): Observable<MerchantCategoryItem> {
    return this.api
      .put<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId),
        payload,
        undefined,
        this.context(workspace),
      )
      .pipe(map(toItem));
  }

  changeStatus(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    payload: MerchantCategoryStatusPayload,
  ): Observable<MerchantCategoryItem> {
    return this.api
      .patch<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/status',
        payload,
        undefined,
        this.context(workspace),
      )
      .pipe(map(toItem));
  }

  /** Phương án C: sao chép Category SYSTEM ACTIVE thành bản riêng. */
  copyCustomize(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    payload: CategoryCopyCustomizePayload,
  ): Observable<MerchantCategoryItem> {
    return this.api
      .post<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/copy-customize',
        payload,
        undefined,
        this.context(workspace),
      )
      .pipe(map(toItem));
  }

  replacementPreview(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
  ): Observable<CategoryReplacementPreview> {
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/replacement-preview',
        undefined,
        undefined,
        this.context(workspace),
      )
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        if (!isRecord(data) || typeof data['totalCount'] !== 'number') {
          throw new Error('Backend trả xem trước thay thế không đúng hợp đồng.');
        }
        return data as unknown as CategoryReplacementPreview;
      }));
  }

  /**
   * Ngưng + thay thế nguyên tử. replacementCategoryId trim rồi mới
   * gửi, rỗng thành undefined (không bao giờ chuỗi rỗng ""); Backend
   * chỉ cho bỏ trống khi không còn Product nào gắn nguồn.
   */
  replaceAndInactivate(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    replacementCategoryId: string,
    expectedVersion: number,
    reason: string,
  ): Observable<number> {
    const body: Record<string, unknown> = { expectedVersion };
    const replacement = replacementCategoryId.trim() || undefined;
    if (replacement) body['replacementCategoryId'] = replacement;
    const trimmedReason = reason.trim();
    if (trimmedReason) body['reason'] = trimmedReason;
    return this.api
      .post<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/replace-and-inactivate',
        body,
        undefined,
        this.context(workspace),
      )
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        return typeof data === 'number' ? data : Number(data || 0);
      }));
  }

  /**
   * Một trang sản phẩm đang gắn Category nguồn (GET /api/v1/products
   * lọc categoryId trên assignment canonical, commit 2a). Modal copy
   * nạp đa trang bằng collectAllPages: dừng khi trang rỗng hoặc đã đủ
   * tổng, khử trùng productId, nạp thiếu thì lỗi để khóa nút Lưu.
   */
  productsOfCategory(
    workspace: CategoryWorkspaceRef,
    categoryId: string,
    page: number,
    size: number,
  ): Observable<MerchantCategoryPage<CategoryProductOption>> {
    return this.api
      .get<unknown>(
        '/api/v1/products',
        { categoryId, page, size },
        undefined,
        this.context(workspace),
      )
      .pipe(map((payload) => {
        const result = toPage<Record<string, unknown>>(payload);
        return {
          total: result.total,
          rows: result.rows.map((row) => ({
            productId: String(row['productId'] ?? row['id'] ?? ''),
            name: String(row['name'] ?? row['productName'] ?? ''),
            sku: typeof row['sku'] === 'string' ? row['sku'] : null,
            status: typeof row['status'] === 'string' ? row['status'] : null,
          })).filter((row) => row.productId),
        };
      }));
  }

  /** Merchant con trong nhánh GROUP (workspace-targets hiện có). */
  childMerchants(
    workspace: CategoryWorkspaceRef,
    page: number,
    size: number,
  ): Observable<MerchantCategoryPage<WorkspaceTarget>> {
    return this.api
      .get<{ items?: WorkspaceTarget[]; totalElements?: number }>(
        '/api/v1/authorization/views/workspace-targets',
        { type: 'MERCHANT', keyword: '', page, size },
        undefined,
        this.context(workspace),
      )
      .pipe(map((result) => ({
        rows: result?.items ?? [],
        total: result?.totalElements ?? 0,
      })));
  }
}
