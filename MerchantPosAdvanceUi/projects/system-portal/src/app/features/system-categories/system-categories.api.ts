import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemViewAction } from '../../core/system-session.service';

/** Trạng thái Category SYSTEM; không hard-delete, chỉ ACTIVE ↔ INACTIVE. */
export type SystemCategoryStatus = 'ACTIVE' | 'INACTIVE';

/** Một Category SYSTEM theo SystemCategoryResponse (contract 2b). */
export interface SystemCategoryItem {
  readonly categoryId: string;
  readonly code: string;
  readonly activityCode: string | null;
  readonly name: string;
  readonly description: string | null;
  readonly status: string;
  readonly sortOrder: number;
  readonly initialCategory: boolean;
  readonly version: number;
}

/**
 * Payload tạo/sửa Category SYSTEM. Tạo: code bắt buộc tiền tố SYS_,
 * không gửi expectedVersion. Sửa: code bất biến (gửi lại mã hiện tại),
 * expectedVersion bắt buộc (thiếu 400, lệch 409 ở Backend).
 */
export interface SystemCategoryUpsertPayload {
  readonly code: string;
  readonly activityCode: string;
  readonly name: string;
  readonly description: string;
  readonly sortOrder: number;
  readonly expectedVersion?: number;
}

/** Payload kích hoạt/ngưng: reason bắt buộc 1..500 sau trim. */
export interface SystemCategoryStatusPayload {
  readonly status: SystemCategoryStatus;
  readonly reason: string;
  readonly expectedVersion: number;
}

/** Kết quả một trang danh sách kèm tổng số bản ghi. */
export interface SystemCategoryPage {
  readonly rows: readonly SystemCategoryItem[];
  readonly total: number;
}

/**
 * Breakdown phụ thuộc khi ngưng bị chặn 409
 * CATEGORY_HAS_ACTIVE_DEPENDENCIES: chỉ số tổng hợp theo loại,
 * Backend không lộ tên Merchant/Product.
 */
export interface CategoryDependencyBreakdown {
  readonly activeProductCount: number;
  readonly inactiveProductCount?: number;
  readonly publishedTemplateCount: number;
  readonly otherTemplateCount?: number;
  readonly totalCount: number;
}

/** Preview thay thế Phase 1: breakdown toàn hệ thống, chỉ số tổng hợp. */
export interface SystemCategoryReplacementPreview {
  readonly categoryId: string;
  readonly activeProductCount: number;
  readonly inactiveProductCount: number;
  readonly publishedTemplateCount: number;
  readonly otherTemplateCount: number;
  readonly totalCount: number;
  readonly replacementRequired: boolean;
}

/** Payload ngưng kèm thay thế: đích ACTIVE, reason + version bắt buộc. */
export interface SystemCategoryReplacementPayload {
  readonly replacementCategoryId?: string;
  readonly expectedVersion: number;
  readonly reason: string;
}

/** Kết quả ngưng kèm thay thế kèm số phụ thuộc đã chuyển. */
export interface SystemCategoryReplacementResult {
  readonly category: SystemCategoryItem;
  readonly movedProductCount: number;
  readonly movedTemplateCount: number;
}

/** Quyền giao diện suy từ catalogue View/Action Backend công bố. */
export interface SystemCategoryAccess {
  readonly canRead: boolean;
  readonly canManage: boolean;
}

/**
 * Ánh xạ quyền Category hệ thống trong ViewActionCatalogue:
 * SYSTEM_CATEGORY_READ → SYSTEM_CATALOG/READ,
 * SYSTEM_CATEGORY_MANAGE và legacy SYSTEM_CATEGORY_MANAGEMENT
 * → SYSTEM_CATALOG/MANAGE (song song qua UAT). Không có View
 * SYSTEM_CATALOG nghĩa là không có quyền: menu ẩn hẳn, guard chặn.
 * Đây chỉ là lớp giao diện, Backend vẫn ép quyền từng API.
 */
export function systemCategoryAccess(
  views: readonly SystemViewAction[],
): SystemCategoryAccess {
  const actions = views.find((view) => view.id === 'SYSTEM_CATALOG')?.actions ?? [];
  const canManage = actions.includes('MANAGE');
  return { canRead: canManage || actions.includes('READ'), canManage };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Bóc envelope Java ApiResponse { success, message, data }. */
function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): SystemCategoryItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['categoryId'] !== 'string') {
    throw new Error('Backend trả Category không đúng hợp đồng.');
  }
  return data as unknown as SystemCategoryItem;
}

function toPage(payload: unknown): SystemCategoryPage {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách Category không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly SystemCategoryItem[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

/**
 * Đọc breakdown phụ thuộc từ details của lỗi 409. Chấp nhận các vị trí
 * details mà ErrorResponse có thể đặt (error.details, error.data.details)
 * nhưng chỉ nhận đủ 3 số tổng hợp, không hiển thị dữ liệu lạ.
 */
export function dependencyBreakdown(error: unknown): CategoryDependencyBreakdown | null {
  const body = isRecord(error) ? error['error'] : null;
  const candidates: unknown[] = [
    isRecord(body) ? body['details'] : null,
    isRecord(body) && isRecord(body['data']) ? body['data']['details'] : null,
    isRecord(error) ? error['details'] : null,
  ];
  for (const candidate of candidates) {
    if (!isRecord(candidate)) continue;
    const active = candidate['activeProductCount'];
    const templates = candidate['publishedTemplateCount'];
    const total = candidate['totalCount'];
    if (typeof active === 'number' && typeof templates === 'number'
      && typeof total === 'number') {
      const inactive = candidate['inactiveProductCount'];
      const other = candidate['otherTemplateCount'];
      return {
        activeProductCount: active,
        ...(typeof inactive === 'number' ? { inactiveProductCount: inactive } : {}),
        publishedTemplateCount: templates,
        ...(typeof other === 'number' ? { otherTemplateCount: other } : {}),
        totalCount: total,
      };
    }
  }
  return null;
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
 * Diễn giải lỗi Backend thành thông báo tiếng Việt theo mã lỗi contract
 * 2b, giữ nguyên phân biệt 400/403/404/409 để admin biết cách xử lý.
 */
export function describeSystemCategoryError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  const code = errorCode(error);
  const message = errorMessage(error);
  switch (code) {
    case 'CATEGORY_CODE_SYS_PREFIX_REQUIRED':
      return 'Mã Category hệ thống phải bắt đầu bằng SYS_ (400).';
    case 'CATEGORY_CODE_ALREADY_EXISTS':
      return 'Mã Category đã tồn tại (409). Chọn mã SYS_ khác.';
    case 'CATEGORY_CODE_IMMUTABLE':
      return 'Mã Category bất biến sau khi tạo, không sửa được (400).';
    case 'CATEGORY_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản dữ liệu đã đọc (400). Tải lại rồi thử lại.';
    case 'CATEGORY_VERSION_CONFLICT':
      return 'Dữ liệu đã bị người khác sửa (409). Tải lại để lấy phiên bản mới nhất.';
    case 'CATEGORY_REASON_REQUIRED':
      return 'Cần nhập lý do 1..500 ký tự khi kích hoạt/ngưng (400).';
    case 'CATEGORY_HAS_ACTIVE_DEPENDENCIES':
      return 'Không ngưng được vì còn sản phẩm/mẫu sản phẩm phụ thuộc (409). Chọn danh mục thay thế để chuyển toàn bộ phụ thuộc.';
    case 'CATEGORY_REPLACEMENT_REQUIRED':
      return 'Cần chọn danh mục hệ thống thay thế đang hoạt động trước khi ngưng (400).';
    case 'CATEGORY_REPLACEMENT_INCOMPLETE':
      return 'Chuyển phụ thuộc chưa trọn nên chưa ngưng được (409). Tải lại rồi thử lại.';
    case 'CATEGORY_ALREADY_INACTIVE':
      return 'Danh mục đã ngưng trước đó (409). Tải lại danh sách.';
    case 'CATEGORY_INACTIVE':
      return 'Danh mục thay thế không còn đang hoạt động (400). Chọn danh mục khác.';
    case 'CATEGORY_NOT_FOUND':
      return 'Không tìm thấy Category hệ thống (404). Danh sách có thể đã thay đổi.';
    case 'CATEGORY_ACCESS_DENIED':
      return 'Tài khoản hệ thống hiện tại không được phép thao tác Category (403).';
    default:
      break;
  }
  if (status === 400) return 'Backend từ chối dữ liệu nhập (400)' + (message ? ': ' + message : '.');
  if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
  if (status === 403) return 'Không đủ quyền quản trị Category hệ thống (403).';
  if (status === 404) return 'Không tìm thấy Category hệ thống (404).';
  if (status === 409) return 'Xung đột dữ liệu (409)' + (message ? ': ' + message : '. Tải lại rồi thử lại.');
  if (status === 0) {
    return error instanceof Error && error.message
      ? error.message
      : 'Không kết nối được Backend.';
  }
  return 'Backend trả lỗi (' + status + '). Kiểm tra nhật ký vận hành.';
}

/**
 * Logic gọi API quản trị Category SYSTEM cho System Portal, tách riêng
 * khỏi view. Contract 2b: GET /api/v1/categories/system (keyword,
 * status, page, size, sort), GET /system/{id}, POST /system,
 * PUT /system/{id}, PATCH /system/{id}/status. Quyền do Backend ép
 * (SYSTEM_CATEGORY_READ/MANAGE song song SYSTEM_CATEGORY_MANAGEMENT);
 * header miền SYSTEM do systemHttpInterceptor gắn.
 */
@Injectable({ providedIn: 'root' })
export class SystemCategoriesApi {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.backendUrl + '/api/v1/categories/system';

  /** Danh sách phân trang phía Backend, tìm literal và lọc trạng thái. */
  list(keyword: string, status: string, page: number, size: number): Observable<SystemCategoryPage> {
    let params = new HttpParams()
      .set('page', String(page))
      .set('size', String(size))
      .set('sort', 'sortOrder,asc');
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    if (status) params = params.set('status', status);
    return this.http.get<unknown>(this.baseUrl, { params }).pipe(map(toPage));
  }

  /** Chi tiết mới nhất trước khi sửa/đổi trạng thái để lấy version đúng. */
  detail(categoryId: string): Observable<SystemCategoryItem> {
    return this.http
      .get<unknown>(this.baseUrl + '/' + encodeURIComponent(categoryId))
      .pipe(map(toItem));
  }

  create(payload: SystemCategoryUpsertPayload): Observable<SystemCategoryItem> {
    return this.http.post<unknown>(this.baseUrl, payload).pipe(map(toItem));
  }

  update(categoryId: string, payload: SystemCategoryUpsertPayload): Observable<SystemCategoryItem> {
    return this.http
      .put<unknown>(this.baseUrl + '/' + encodeURIComponent(categoryId), payload)
      .pipe(map(toItem));
  }

  changeStatus(categoryId: string, payload: SystemCategoryStatusPayload): Observable<SystemCategoryItem> {
    return this.http
      .patch<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/status', payload)
      .pipe(map(toItem));
  }

  /** Breakdown phụ thuộc trước khi ngưng kèm thay thế (Phase 1). */
  replacementPreview(categoryId: string): Observable<SystemCategoryReplacementPreview> {
    return this.http
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/replacement-preview')
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        if (!isRecord(data) || typeof data['totalCount'] !== 'number') {
          throw new Error('Backend trả preview thay thế không đúng hợp đồng.');
        }
        return data as unknown as SystemCategoryReplacementPreview;
      }));
  }

  /** Ngưng kèm thay thế: chuyển toàn bộ phụ thuộc sang đích ACTIVE. */
  replaceAndInactivate(
    categoryId: string,
    payload: SystemCategoryReplacementPayload,
  ): Observable<SystemCategoryReplacementResult> {
    return this.http
      .post<unknown>(
        this.baseUrl + '/' + encodeURIComponent(categoryId) + '/replace-and-inactivate',
        payload)
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        if (!isRecord(data) || !isRecord(data['category'])) {
          throw new Error('Backend trả kết quả thay thế không đúng hợp đồng.');
        }
        return data as unknown as SystemCategoryReplacementResult;
      }));
  }
}
