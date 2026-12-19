import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../core/environment';
import { SystemViewAction } from '../../core/system-session.service';

/** Trạng thái đơn vị hệ thống; không hard-delete, chỉ ACTIVE ↔ INACTIVE. */
export type SystemUnitStatus = 'ACTIVE' | 'INACTIVE';

/** Nhóm đo lường hiện hữu (8 nhóm, khớp Backend/DB). */
export const UNIT_GROUPS = [
  'COUNT', 'PACKAGING', 'MASS', 'VOLUME', 'LENGTH', 'AREA', 'TIME', 'SERVICE',
] as const;
export type UnitGroup = (typeof UNIT_GROUPS)[number];

export const UNIT_GROUP_LABELS: Record<string, string> = {
  COUNT: 'Đếm', PACKAGING: 'Đóng gói', MASS: 'Khối lượng', VOLUME: 'Thể tích',
  LENGTH: 'Chiều dài', AREA: 'Diện tích', TIME: 'Thời gian', SERVICE: 'Dịch vụ',
};

/** Một đơn vị hệ thống theo UnitDto (Đợt 3A). fieldsLocked do Backend tính. */
export interface SystemUnitItem {
  readonly code: string;
  readonly displayName: string;
  readonly symbol: string;
  readonly unitGroup: string;
  readonly status: string;
  readonly decimalPrecision: number;
  readonly allowFractional: boolean;
  readonly standardBaseCode: string | null;
  readonly standardFactor: number | null;
  readonly version: number;
  readonly source: string;
  readonly description: string | null;
  readonly fieldsLocked: boolean;
}

/** Payload tạo/sửa đơn vị hệ thống; reason bắt buộc 1..500 sau trim. */
export interface SystemUnitUpsertPayload {
  readonly code?: string;
  readonly displayName: string;
  readonly symbol: string;
  readonly unitGroup: string;
  readonly decimalPrecision: number;
  readonly allowFractional: boolean;
  readonly standardBaseCode: string | null;
  readonly standardFactor: number | null;
  readonly description: string;
  readonly reason: string;
  readonly expectedVersion?: number;
}

export interface SystemUnitStatusPayload {
  readonly status: SystemUnitStatus;
  readonly reason: string;
  readonly expectedVersion: number;
}

export interface SystemUnitPage {
  readonly rows: readonly SystemUnitItem[];
  readonly total: number;
}

/** Breakdown phụ thuộc khi ngưng bị chặn 409 UNIT_HAS_DEPENDENCIES. */
export interface UnitDependencyBreakdown {
  readonly productBaseCount: number;
  readonly conversionCount: number;
  readonly orderItemCount: number;
  readonly totalCount: number;
}

export interface SystemUnitAccess {
  readonly canRead: boolean;
  readonly canManage: boolean;
}

/**
 * Ánh xạ quyền trong ViewActionCatalogue: SYSTEM_UOM_READ →
 * SYSTEM_UOM/READ, SYSTEM_UOM_MANAGE và legacy
 * SYSTEM_UNIT_MANAGEMENT → SYSTEM_UOM/MANAGE. Chỉ là lớp giao diện,
 * Backend vẫn ép quyền từng API.
 */
export function systemUnitAccess(
  views: readonly SystemViewAction[],
): SystemUnitAccess {
  const actions = views.find((view) => view.id === 'SYSTEM_UOM')?.actions ?? [];
  const canManage = actions.includes('MANAGE');
  return { canRead: canManage || actions.includes('READ'), canManage };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): SystemUnitItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['code'] !== 'string') {
    throw new Error('Backend trả đơn vị tính không đúng hợp đồng.');
  }
  return data as unknown as SystemUnitItem;
}

function toPage(payload: unknown): SystemUnitPage {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách đơn vị tính không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly SystemUnitItem[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

export function unitDependencyBreakdown(error: unknown): UnitDependencyBreakdown | null {
  const body = isRecord(error) ? error['error'] : null;
  const candidates: unknown[] = [
    isRecord(body) ? body['details'] : null,
    isRecord(body) && isRecord(body['data']) ? body['data']['details'] : null,
    isRecord(error) ? error['details'] : null,
  ];
  for (const candidate of candidates) {
    if (!isRecord(candidate)) continue;
    const product = candidate['productBaseCount'];
    const conversion = candidate['conversionCount'];
    const order = candidate['orderItemCount'];
    const total = candidate['totalCount'];
    if (typeof product === 'number' && typeof conversion === 'number'
      && typeof order === 'number' && typeof total === 'number') {
      return {
        productBaseCount: product, conversionCount: conversion,
        orderItemCount: order, totalCount: total,
      };
    }
  }
  return null;
}

function errorCode(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  if (!isRecord(body)) return '';
  // Backend đặt mã nghiệp vụ ở message (ví dụ INCOMPATIBLE_UNIT_DIMENSION)
  // còn status chỉ là mã HTTP rút gọn BAD_REQ_001: ưu tiên message dạng mã
  // để diễn giải đúng, không rơi xuống thông báo HTTP 400 chung chung.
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

/** Diễn giải lỗi Backend thành thông báo tiếng Việt theo mã lỗi Đợt 3A. */
export function describeSystemUnitError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  switch (errorCode(error)) {
    case 'UOM_CODE_SYS_PREFIX_REQUIRED':
      return 'Mã đơn vị hệ thống phải bắt đầu bằng SYS_ (400).';
    case 'UOM_CODE_TOO_LONG':
      return 'Mã đơn vị tạo mới tối đa 32 ký tự (400).';
    case 'UOM_CODE_ALREADY_EXISTS':
      return 'Mã đơn vị đã tồn tại (409). Chọn mã SYS_ khác.';
    case 'INCOMPATIBLE_UNIT_DIMENSION':
      return 'Nhóm đo lường không khớp đơn vị chuẩn quy đổi (400). '
        + 'Đơn vị chuẩn phải cùng nhóm đo lường; ví dụ Centimét thuộc nhóm '
        + 'Chiều dài và quy đổi về METER nên không đổi sang nhóm Diện tích '
        + 'khi vẫn giữ METER. Hãy giữ nguyên nhóm, hoặc xóa quy đổi chuẩn '
        + 'rồi chọn đơn vị chuẩn thuộc nhóm mới.';
    case 'INVALID_STANDARD_CONVERSION':
      return 'Quy đổi chuẩn chưa hợp lệ (400). Cần nhập cả mã đơn vị chuẩn '
        + 'khác chính đơn vị này và hệ số quy đổi lớn hơn 0.';
    case 'STANDARD_BASE_UNIT_NOT_FOUND':
      return 'Không tìm thấy mã đơn vị chuẩn quy đổi (400). '
        + 'Hãy nhập mã đơn vị hệ thống đã tồn tại và cùng nhóm đo lường.';
    case 'CIRCULAR_UNIT_CONVERSION':
      return 'Quy đổi chuẩn bị vòng lặp (400): đơn vị chuẩn đang quy đổi '
        + 'ngược về chính đơn vị này. Hãy chọn đơn vị chuẩn khác.';
    case 'UNIT_DIMENSION_LOCKED_IN_USE':
      return 'Đơn vị đã có dữ liệu tham chiếu nên không đổi được nhóm, tính thập phân hoặc quy đổi chuẩn (409).';
    case 'UNIT_PRECISION_LOCKED_IN_USE':
      return 'Đơn vị đã có dữ liệu tham chiếu nên không giảm được số chữ số thập phân (409).';
    case 'UNIT_HAS_DEPENDENCIES':
      return 'Đơn vị còn dữ liệu tham chiếu nên chưa ngưng được (409). Xem số lượng phụ thuộc bên dưới.';
    case 'UNIT_VERSION_CONFLICT':
      return 'Đơn vị vừa được người khác cập nhật (409). Tải lại danh sách rồi thử lại.';
    case 'EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản kỳ vọng (400). Tải lại danh sách rồi thử lại.';
    case 'REASON_REQUIRED':
      return 'Cần nhập lý do từ 1 đến 500 ký tự (400).';
    case 'UNIT_NOT_FOUND':
      return 'Không tìm thấy đơn vị tính (404).';
    case 'SYSTEM_PERMISSION_DENIED':
      return 'Tài khoản không có quyền quản trị đơn vị hệ thống (403).';
    default:
      return status
        ? 'Không xử lý được yêu cầu đơn vị tính (HTTP ' + status + ').'
        : 'Không kết nối được Backend để xử lý đơn vị tính.';
  }
}

/**
 * API client đơn vị hệ thống: GET/POST /api/v1/system/units,
 * PUT /{code}, PATCH /{code}/status, GET /{code}/dependencies.
 * Không gửi header ngữ cảnh tự khai; phiên System do Gateway/Core
 * xác minh, Backend ép SYSTEM_UOM_* song song legacy.
 */
@Injectable({ providedIn: 'root' })
export class SystemUnitsApi {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = environment.backendUrl + '/api/v1/system/units';

  list(keyword: string, unitGroup: string, status: string,
    page: number, size: number): Observable<SystemUnitPage> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (keyword.trim()) params = params.set('keyword', keyword.trim());
    if (unitGroup) params = params.set('unitGroup', unitGroup);
    if (status) params = params.set('status', status);
    return this.http.get<unknown>(this.baseUrl, { params }).pipe(map(toPage));
  }

  dependencies(code: string): Observable<UnitDependencyBreakdown> {
    return this.http.get<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code) + '/dependencies',
    ).pipe(map((payload) => {
      const data = unwrapData(payload);
      if (!isRecord(data) || typeof data['productBaseCount'] !== 'number') {
        throw new Error('Backend trả phụ thuộc đơn vị không đúng hợp đồng.');
      }
      const product = data['productBaseCount'] as number;
      const conversion = typeof data['conversionCount'] === 'number'
        ? data['conversionCount'] : 0;
      const order = typeof data['orderItemCount'] === 'number'
        ? data['orderItemCount'] : 0;
      return {
        productBaseCount: product, conversionCount: conversion,
        orderItemCount: order, totalCount: product + conversion + order,
      };
    }));
  }

  create(payload: SystemUnitUpsertPayload): Observable<SystemUnitItem> {
    return this.http.post<unknown>(this.baseUrl, payload).pipe(map(toItem));
  }

  update(code: string, payload: SystemUnitUpsertPayload): Observable<SystemUnitItem> {
    return this.http.put<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code), payload).pipe(map(toItem));
  }

  changeStatus(code: string, payload: SystemUnitStatusPayload): Observable<SystemUnitItem> {
    return this.http.patch<unknown>(
      this.baseUrl + '/' + encodeURIComponent(code) + '/status', payload).pipe(map(toItem));
  }
}
