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

/**
 * Mã quyền đọc GET /api/v1/units/manage, khớp 1–1 @RequirePermission
 * Backend (Đợt 3A): UOM_READ/UOM_MANAGE song song legacy đọc unit
 * hiện hữu. Menu/route guard uom-list dùng đúng danh sách này.
 */
export const UOM_READ_PERMISSIONS = [
  'UOM_READ', 'UOM_MANAGE',
  'PRODUCT_CATALOG', 'PRODUCT_MANAGEMENT', 'POS_OPERATION', 'PRICE_CATALOG',
] as const;

/** Mã quyền ghi đơn vị riêng, khớp Backend POST/PUT/PATCH /api/v1/units. */
export const UOM_WRITE_PERMISSIONS = ['UOM_MANAGE', 'PRODUCT_MANAGEMENT'] as const;

export type UomContextType = 'GROUP' | 'MERCHANT' | 'STORE';
export type UomSource = 'MERCHANT' | 'SYSTEM';
export type UomStatusValue = 'ACTIVE' | 'INACTIVE';

export interface UomWorkspaceRef {
  readonly type: UomContextType;
  readonly id: string;
}

export const UNIT_GROUPS = [
  'COUNT', 'PACKAGING', 'MASS', 'VOLUME', 'LENGTH', 'AREA', 'TIME', 'SERVICE',
] as const;

export const UNIT_GROUP_LABELS: Record<string, string> = {
  COUNT: 'Đếm', PACKAGING: 'Đóng gói', MASS: 'Khối lượng', VOLUME: 'Thể tích',
  LENGTH: 'Chiều dài', AREA: 'Diện tích', TIME: 'Thời gian', SERVICE: 'Dịch vụ',
};

/** Một đơn vị theo UnitDto; fieldsLocked do Backend tính. */
export interface UomItem {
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

export interface UomUpsertPayload {
  readonly code?: string;
  readonly displayName: string;
  readonly symbol: string;
  readonly unitGroup: string;
  readonly decimalPrecision: number;
  readonly allowFractional: boolean;
  readonly description: string;
  readonly reason?: string;
  readonly expectedVersion?: number;
}

export interface UomStatusPayload {
  readonly status: UomStatusValue;
  readonly reason?: string;
  readonly expectedVersion: number;
}

export interface UomPage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

export interface UomListQuery {
  readonly keyword: string;
  readonly status: string;
  readonly source: UomSource;
  readonly merchantId?: string;
  readonly page: number;
  readonly size: number;
}

export interface UomDependencyBreakdown {
  readonly productBaseCount: number;
  readonly conversionCount: number;
  readonly orderItemCount: number;
  readonly totalCount: number;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toItem(payload: unknown): UomItem {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data['code'] !== 'string') {
    throw new Error('Backend trả đơn vị tính không đúng hợp đồng.');
  }
  return data as unknown as UomItem;
}

function toPage<T>(payload: unknown): UomPage<T> {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách đơn vị tính không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly T[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

export function uomDependencyBreakdown(error: unknown): UomDependencyBreakdown | null {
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
  for (const key of ['code', 'errorCode', 'error', 'status']) {
    const value = body[key];
    if (typeof value === 'string' && value) return value;
  }
  const message = body['message'];
  return typeof message === 'string' ? message : '';
}

export function describeUomError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  switch (errorCode(error)) {
    case 'UOM_CODE_SYS_PREFIX_FORBIDDEN':
      return 'Mã đơn vị của Chuỗi Kinh Doanh không được bắt đầu bằng SYS_ (tiền tố dành cho hệ thống) (400).';
    case 'UOM_CODE_TOO_LONG':
      return 'Mã đơn vị tạo mới tối đa 32 ký tự (400).';
    case 'UOM_CODE_ALREADY_EXISTS':
      return 'Mã đơn vị đã tồn tại hoặc trùng mã hệ thống (409). Chọn mã khác.';
    case 'UOM_SYSTEM_READ_ONLY':
      return 'Đơn vị hệ thống chỉ đọc ở Chuỗi Kinh Doanh (403).';
    case 'UOM_CONTEXT_READ_ONLY':
      return 'Ngữ cảnh hiện tại chỉ đọc; chuyển sang Chuỗi Kinh Doanh để thay đổi đơn vị tính (403).';
    case 'UOM_MERCHANT_FILTER_REQUIRED':
      return 'Hãy chọn Chuỗi Kinh Doanh con để xem đơn vị riêng (400).';
    case 'UNIT_DIMENSION_LOCKED_IN_USE':
      return 'Đơn vị đã có dữ liệu tham chiếu nên không đổi được nhóm hoặc tính thập phân (409).';
    case 'UNIT_PRECISION_LOCKED_IN_USE':
      return 'Đơn vị đã có dữ liệu tham chiếu nên không giảm được số chữ số thập phân (409).';
    case 'UNIT_HAS_DEPENDENCIES':
      return 'Đơn vị còn dữ liệu tham chiếu nên chưa ngưng được (409). Xem số lượng phụ thuộc bên dưới.';
    case 'UNIT_VERSION_CONFLICT':
      return 'Đơn vị vừa được người khác cập nhật (409). Tải lại danh sách rồi thử lại.';
    case 'EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản kỳ vọng (400). Tải lại danh sách rồi thử lại.';
    case 'UNIT_NOT_FOUND':
      return 'Không tìm thấy đơn vị tính trong phạm vi của bạn (404).';
    default:
      return status
        ? 'Không xử lý được yêu cầu đơn vị tính (HTTP ' + status + ').'
        : 'Không kết nối được Backend để xử lý đơn vị tính.';
  }
}

/**
 * API client uom-list: GET /api/v1/units/manage (source/status/
 * keyword/merchantId khi Hệ Thống Kinh Doanh lọc Chuỗi con/page/
 * size), POST/PUT/PATCH /api/v1/units cho đơn vị riêng. Mọi request
 * gắn WORKSPACE_CONTEXT_TARGET chụp từ computed contextType+contextId;
 * Backend chốt WorkingContext, quyền và tenant scope.
 */
@Injectable({ providedIn: 'root' })
export class UomListApi {
  private readonly api = inject(ApiService);
  private readonly baseUrl = '/api/v1/units';

  private context(workspace: UomWorkspaceRef): { context: HttpContext } {
    return {
      context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
        type: workspace.type,
        id: workspace.id,
      }),
    };
  }

  list(workspace: UomWorkspaceRef, query: UomListQuery): Observable<UomPage<UomItem>> {
    const params: Record<string, string | number> = {
      source: query.source,
      page: query.page,
      size: query.size,
    };
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.status) params['status'] = query.status;
    const merchantId = query.merchantId?.trim();
    if (merchantId) params['merchantId'] = merchantId;
    return this.api
      .get<unknown>(this.baseUrl + '/manage', params, undefined, this.context(workspace))
      .pipe(map((payload) => toPage<UomItem>(payload)));
  }

  create(workspace: UomWorkspaceRef, payload: UomUpsertPayload): Observable<UomItem> {
    return this.api
      .post<unknown>(this.baseUrl, payload, undefined, this.context(workspace))
      .pipe(map(toItem));
  }

  update(workspace: UomWorkspaceRef, code: string,
    payload: UomUpsertPayload): Observable<UomItem> {
    return this.api
      .put<unknown>(this.baseUrl + '/' + encodeURIComponent(code), payload,
        undefined, this.context(workspace))
      .pipe(map(toItem));
  }

  changeStatus(workspace: UomWorkspaceRef, code: string,
    payload: UomStatusPayload): Observable<UomItem> {
    return this.api
      .patch<unknown>(this.baseUrl + '/' + encodeURIComponent(code) + '/status',
        payload, undefined, this.context(workspace))
      .pipe(map(toItem));
  }

  /** Chuỗi Kinh Doanh con trong nhánh Hệ Thống Kinh Doanh. */
  childMerchants(workspace: UomWorkspaceRef, page: number,
    size: number): Observable<UomPage<WorkspaceTarget>> {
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
