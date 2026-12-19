import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemViewAction } from '../../core/system-session.service';

/** Trạng thái mã VAT; không hard-delete, chỉ ACTIVE ↔ INACTIVE. */
export type SystemVatStatus = 'ACTIVE' | 'INACTIVE';
export type VatTaxTreatment = 'TAXABLE' | 'EXEMPT' | 'NOT_DECLARED';

export const VAT_TREATMENT_LABELS: Record<string, string> = {
  TAXABLE: 'Chịu thuế',
  EXEMPT: 'Không chịu thuế',
  NOT_DECLARED: 'Không kê khai, không nộp',
};

/** Chú thích bất biến hiển thị rõ trong modal sửa VAT (Owner chốt). */
export const VAT_IMMUTABLE_NOTE =
  'Mã, loại thuế và thuế suất bất biến sau khi tạo; nếu chính sách đổi thuế suất hãy tạo mã mới';

/**
 * Một mã VAT theo VatSummaryView (Đợt 3A). effectiveFromEditable và
 * hasDependencies do Backend tính để khóa/mở ô effectiveFrom.
 */
export interface SystemVatItem {
  readonly code: string;
  readonly legacyEnumCode: string | null;
  readonly name: string;
  readonly description: string | null;
  readonly taxTreatment: string;
  readonly ratePercent: number | null;
  readonly rateFraction: number | null;
  readonly einvoiceTaxCode: string | null;
  readonly effectiveFrom: string | null;
  readonly effectiveTo: string | null;
  readonly status: string;
  readonly version: number;
  readonly hasDependencies: boolean;
  readonly effectiveFromEditable: boolean;
}

export interface SystemVatCreatePayload {
  readonly code: string;
  readonly name: string;
  readonly description: string;
  readonly taxTreatment: string;
  readonly ratePercent: number | null;
  readonly einvoiceTaxCode: string;
  readonly effectiveFrom: string | null;
  readonly effectiveTo: string | null;
  readonly reason: string;
}

/** Sửa metadata: không gửi code/treatment/rate (bất biến). */
export interface SystemVatUpdatePayload {
  readonly name: string;
  readonly description: string;
  readonly einvoiceTaxCode: string;
  readonly effectiveFrom: string | null;
  readonly effectiveTo: string | null;
  readonly clearEffectiveFrom: boolean;
  readonly clearEffectiveTo: boolean;
  readonly reason: string;
  readonly expectedVersion: number;
}

export interface SystemVatStatusPayload {
  readonly status: SystemVatStatus;
  readonly reason: string;
  readonly expectedVersion: number;
}

export interface SystemVatPage {
  readonly rows: readonly SystemVatItem[];
  readonly total: number;
}

export interface SystemVatAccess {
  readonly canRead: boolean;
  readonly canManage: boolean;
}

/**
 * Ánh xạ quyền ViewActionCatalogue: SYSTEM_VAT_READ → SYSTEM_VAT/READ,
 * SYSTEM_VAT_MANAGE → SYSTEM_VAT/MANAGE. Chỉ là lớp giao diện.
 */
export function systemVatAccess(
  views: readonly SystemViewAction[],
): SystemVatAccess {
  const actions = views.find((view) => view.id === 'SYSTEM_VAT')?.actions ?? [];
  const canManage = actions.includes('MANAGE');
  return { canRead: canManage || actions.includes('READ'), canManage };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): SystemVatItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['code'] !== 'string') {
    throw new Error('Backend trả phân loại thuế không đúng hợp đồng.');
  }
  return data as unknown as SystemVatItem;
}

function toPage(payload: unknown): SystemVatPage {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách phân loại thuế không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly SystemVatItem[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

/** Số sản phẩm đang dùng mã VAT từ details lỗi 409. */
export function vatDependencyCount(error: unknown): number | null {
  const body = isRecord(error) ? error['error'] : null;
  const candidates: unknown[] = [
    isRecord(body) ? body['details'] : null,
    isRecord(body) && isRecord(body['data']) ? body['data']['details'] : null,
    isRecord(error) ? error['details'] : null,
  ];
  for (const candidate of candidates) {
    if (!isRecord(candidate)) continue;
    const count = candidate['dependencyCount'];
    if (typeof count === 'number') return count;
  }
  return null;
}

function errorCode(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  if (!isRecord(body)) return '';
  for (const key of ['code', 'errorCode', 'error', 'status']) {
    const value = body[key];
    if (typeof value === 'string' && value) return value;
  }
  const message = body['message'];
  return typeof message === 'string' ? message : '';
}

export function describeSystemVatError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  switch (errorCode(error)) {
    case 'VAT_CODE_ALREADY_EXISTS':
      return 'Mã phân loại thuế đã tồn tại (409). Chọn mã khác.';
    case 'VAT_IMMUTABLE_FIELD':
      return VAT_IMMUTABLE_NOTE + ' (400).';
    case 'VAT_RATE_INVALID':
      return 'Thuế suất không hợp lệ: mã chịu thuế cần 0–100%, mã không chịu thuế/không kê khai không có thuế suất (400).';
    case 'VAT_EFFECTIVE_WINDOW_INVALID':
      return 'Ngày hết hiệu lực phải từ ngày bắt đầu hiệu lực trở đi (400).';
    case 'VAT_EFFECTIVE_FROM_LOCKED':
      return 'Mã đã có sản phẩm sử dụng nên không đổi được ngày bắt đầu hiệu lực (409).';
    case 'VAT_HAS_DEPENDENCIES':
      return 'Mã còn sản phẩm đang sử dụng nên chưa ngưng được (409).';
    case 'VAT_VERSION_CONFLICT':
      return 'Mã vừa được người khác cập nhật (409). Tải lại danh sách rồi thử lại.';
    case 'EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản kỳ vọng (400). Tải lại danh sách rồi thử lại.';
    case 'REASON_REQUIRED':
      return 'Cần nhập lý do từ 1 đến 500 ký tự (400).';
    case 'VAT_NOT_FOUND':
      return 'Không tìm thấy mã phân loại thuế (404).';
    case 'SYSTEM_PERMISSION_DENIED':
      return 'Tài khoản không có quyền quản trị phân loại thuế hệ thống (403).';
    default:
      return status
        ? 'Không xử lý được yêu cầu phân loại thuế (HTTP ' + status + ').'
        : 'Không kết nối được Backend để xử lý phân loại thuế.';
  }
}

/**
 * API client VAT hệ thống: GET/POST /api/v1/system/vat-classifications,
 * PUT /{code}, PATCH /{code}/status, GET /{code}/dependencies.
 */
@Injectable({ providedIn: 'root' })
export class SystemVatClassificationsApi {
  private readonly http = inject(HttpClient);
  private readonly baseUrl =
    environment.backendUrl + '/api/v1/system/vat-classifications';

  list(keyword: string, status: string, taxTreatment: string,
    page: number, size: number): Observable<SystemVatPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    if (status) params = params.set('status', status);
    if (taxTreatment) params = params.set('taxTreatment', taxTreatment);
    return this.http.get<unknown>(this.baseUrl, { params }).pipe(map(toPage));
  }

  dependencies(code: string): Observable<number> {
    return this.http.get<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code) + '/dependencies',
    ).pipe(map((payload) => {
      const data = unwrapData(payload);
      if (!isRecord(data) || typeof data['dependencyCount'] !== 'number') {
        throw new Error('Backend trả phụ thuộc phân loại thuế không đúng hợp đồng.');
      }
      return data['dependencyCount'] as number;
    }));
  }

  create(payload: SystemVatCreatePayload): Observable<SystemVatItem> {
    return this.http.post<unknown>(this.baseUrl, payload).pipe(map(toItem));
  }

  update(code: string, payload: SystemVatUpdatePayload): Observable<SystemVatItem> {
    return this.http.put<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code), payload).pipe(map(toItem));
  }

  changeStatus(code: string, payload: SystemVatStatusPayload): Observable<SystemVatItem> {
    return this.http.patch<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code) + '/status', payload).pipe(map(toItem));
  }
}
