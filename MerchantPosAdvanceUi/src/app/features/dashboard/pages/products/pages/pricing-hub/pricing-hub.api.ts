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
export type PricingContextType = 'GROUP' | 'MERCHANT' | 'STORE';

/** Không gian làm việc hiện tại: một computed contextType + contextId. */
export interface PricingWorkspaceRef {
  readonly type: PricingContextType;
  readonly id: string;
}

/** Bộ lọc trạng thái giá phía Backend (Đợt 4 Commit 2b). */
export type PriceStatusFilter = 'ALL' | 'CONFIGURED' | 'NOT_CONFIGURED' | 'SCHEDULED';

/** Bốn tầng giá tenant thắng theo thứ tự ưu tiên giảm dần. */
export type EffectiveTier =
  | 'STORE_SCHEDULED' | 'STORE_BASE' | 'MERCHANT_SCHEDULED' | 'MERCHANT_BASE';

/**
 * Quyền đọc bảng giá khớp @RequirePermission Backend 2b:
 * PRICE_CATALOG (legacy) + PRICING_READ/PRICING_MANAGE.
 */
export const PRICING_READ_PERMISSIONS = [
  'PRICING_READ', 'PRICING_MANAGE', 'PRICE_CATALOG',
] as const;

/**
 * Quyền ghi giá base khớp @RequirePermission Backend: chỉ
 * PRICING_MANAGE song song legacy PRICE_MANAGEMENT (không gồm
 * PRICE_SCHEDULING). Backend vẫn ép WorkingContext cấp Chuỗi
 * Kinh Doanh, Hệ Thống/Điểm ghi trả 403.
 */
export const PRICING_BASE_PERMISSIONS = [
  'PRICING_MANAGE', 'PRICE_MANAGEMENT',
] as const;

/** Quyền ghi lịch giá Backend: base + legacy PRICE_SCHEDULING. */
export const PRICING_SCHEDULE_PERMISSIONS = [
  'PRICING_MANAGE', 'PRICE_MANAGEMENT', 'PRICE_SCHEDULING',
] as const;

/** Quyền bulk: PRICING_MANAGE song song legacy BULK/PRICE_MANAGEMENT. */
export const PRICING_BULK_PERMISSIONS = [
  'PRICING_MANAGE', 'BULK_PRICE_MANAGEMENT', 'PRICE_MANAGEMENT',
] as const;

/** Lịch giá sắp tới gần nhất của một cặp sản phẩm/đơn vị. */
export interface PricingNextSchedule {
  readonly scheduleId: string;
  readonly storeId: string | null;
  readonly price: number | null;
  readonly startsAt: string;
  readonly endsAt: string | null;
  readonly status: string;
  readonly displayStatus: string;
  readonly version: number | null;
}

/**
 * Một dòng bảng giá theo cặp (sản phẩm, đơn vị bán) — PricingRowDto
 * Backend 2b. Giá 0 đã cấu hình: configured=true, effectivePrice=0;
 * chưa cấu hình: configured=false, effectivePrice=null, FE hiện nhãn
 * "Chưa cấu hình giá", không bịa 0. editable/schedulable/
 * disabledReason do Backend tính theo WorkingContext.
 */
export interface PricingRow {
  readonly productId: string;
  readonly productName: string;
  readonly sku: string | null;
  readonly unitCode: string;
  readonly categoryId: string | null;
  readonly categoryName: string | null;
  readonly storeId: string | null;
  readonly productStatus: string | null;
  readonly merchantBasePrice: number | null;
  readonly storeBasePrice: number | null;
  readonly effectivePrice: number | null;
  readonly currencyCode: string | null;
  readonly priceSource: string | null;
  readonly hasOverride: boolean;
  readonly priceStatus: string | null;
  readonly merchantId: string | null;
  readonly configured: boolean;
  readonly effectiveTier: EffectiveTier | string | null;
  readonly displayStatus: string | null;
  readonly editable: boolean;
  readonly schedulable: boolean;
  readonly disabledReason: string | null;
  readonly nextSchedule: PricingNextSchedule | null;
  readonly merchantBaseVersion: number | null;
  readonly storeBaseVersion: number | null;
}

/** Một dòng lịch sử audit theo cặp sản phẩm/đơn vị (2b). */
export interface PricingAuditItem {
  readonly auditId: string;
  readonly merchantId: string | null;
  readonly storeId: string | null;
  readonly productId: string;
  readonly unitCode: string;
  readonly priceTier: string | null;
  readonly action: string;
  readonly actorMembershipId: string | null;
  readonly contextType: string | null;
  readonly contextId: string | null;
  readonly oldPrice: number | null;
  readonly newPrice: number | null;
  readonly currencyCode: string | null;
  readonly startsAt: string | null;
  readonly endsAt: string | null;
  readonly reason: string | null;
  readonly correlationId: string | null;
  readonly createdAt: string;
}

/** Một lịch giá theo ScheduledPricingResponse (2b). */
export interface ScheduledPriceItem {
  readonly id: string;
  readonly merchantId: string | null;
  readonly storeId: string | null;
  readonly merchantProductId: string | null;
  readonly productId: string | null;
  readonly unitCode: string | null;
  readonly pricingMode: string | null;
  readonly baseSalePrice: number | null;
  readonly startsAt: string;
  readonly endsAt: string | null;
  readonly status: string;
  readonly version: number | null;
  readonly displayStatus: string | null;
  readonly editable: boolean | null;
  readonly disabledReason: string | null;
}

/** Một dòng ma trận giá nhiều Điểm Kinh Doanh (hiện hữu). */
export interface PricingMatrixRow {
  readonly productId: string;
  readonly productName: string;
  readonly sku: string | null;
  readonly unitCode: string | null;
  readonly categoryName: string | null;
  readonly merchantBasePrice: number | null;
  readonly storePrices: Record<string, {
    readonly storeId: string;
    readonly storeName: string;
    readonly price: number | null;
    readonly isOverride: boolean;
    readonly priceSource: 'STORE_OVERRIDE' | 'MERCHANT_BASE'
      | 'NOT_CONFIGURED' | 'NOT_APPLICABLE' | null;
    readonly status: string | null;
  }> | null;
}

/** Danh mục chọn cho bộ lọc Category. */
export interface PricingCategoryOption {
  readonly categoryId: string;
  readonly name: string;
  readonly code?: string | null;
}

/** Kết quả một trang kèm tổng số bản ghi phía Backend. */
export interface PricingPage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/** Truy vấn bảng giá theo context/lọc hiện tại. */
export interface PricingListQuery {
  readonly keyword: string;
  readonly categoryId: string;
  readonly storeId: string;
  readonly merchantId?: string;
  readonly priceStatus: PriceStatusFilter;
  readonly page: number;
  readonly size: number;
}

/** Payload giá base Chuỗi Kinh Doanh; sửa bắt buộc expectedVersion. */
export interface MerchantBasePricePayload {
  readonly productId: string;
  readonly merchantProductId: string;
  readonly unitCode: string;
  readonly baseSalePrice: number;
  readonly currencyCode: string;
  readonly pricingMode: 'MANUAL';
  readonly expectedVersion?: number;
  readonly reason?: string;
}

/** Payload giá base riêng một Điểm Kinh Doanh. */
export interface StoreBasePricePayload {
  readonly storeId: string;
  readonly productId: string;
  readonly merchantProductId: string;
  readonly unitCode: string;
  readonly baseSalePrice: number;
  readonly currencyCode: string;
  readonly expectedVersion?: number;
  readonly reason?: string;
}

/** Payload tạo/sửa lịch giá DRAFT/ACTIVE; sửa kèm expectedVersion. */
export interface ScheduledPricePayload {
  readonly storeId?: string;
  readonly productId: string;
  readonly merchantProductId: string;
  readonly unitCode: string;
  readonly pricingMode: 'MANUAL';
  readonly baseSalePrice: number;
  readonly startsAt: string;
  readonly endsAt: string;
  readonly status: 'DRAFT' | 'ACTIVE';
  readonly expectedVersion?: number;
  readonly reason?: string;
}

export type BulkAdjustmentType =
  | 'PERCENTAGE_INCREASE' | 'PERCENTAGE_DECREASE'
  | 'FIXED_AMOUNT_INCREASE' | 'FIXED_AMOUNT_DECREASE' | 'SET_FIXED_PRICE';
export type BulkRoundingMode = 'NONE' | 'ROUND_TO_100' | 'ROUND_TO_500' | 'ROUND_TO_1000';

/** Một dòng bulk theo cặp (storeId null = Chuỗi Kinh Doanh). */
export interface BulkPriceItem {
  readonly storeId: string | null;
  readonly productId: string;
  readonly unitCode: string;
  readonly newPrice: number;
  readonly expectedVersion?: number;
}

/** Payload bulk items tối đa 100, nguyên tử toàn lô (2b). */
export interface BulkPriceItemsPayload {
  readonly items: readonly BulkPriceItem[];
  readonly reason?: string;
}

export interface BulkPreviewItem {
  readonly productId: string;
  readonly productName: string | null;
  readonly sku: string | null;
  readonly currentPrice: number | null;
  readonly newPrice: number | null;
  readonly diffAmount: number | null;
  readonly diffPercent: number | null;
  readonly valid: boolean;
  readonly validationError: string | null;
  readonly storeId: string | null;
  readonly unitCode: string | null;
}

export interface BulkPreview {
  readonly totalCount: number;
  readonly validCount: number;
  readonly invalidCount: number;
  readonly items: readonly BulkPreviewItem[];
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Bóc envelope Java ApiResponse { success, message, data }. */
function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toPage<T>(payload: unknown): PricingPage<T> {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách giá không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly T[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

function toItem<T>(payload: unknown): T {
  return unwrapData(payload) as T;
}

function contractError(what: string): Error {
  return new Error('Backend trả ' + what + ' không đúng hợp đồng.');
}

/** Validate tối thiểu lịch giá trả về, không cast mù. */
function toScheduleItem(payload: unknown): ScheduledPriceItem {
  const data = unwrapData(payload);
  if (!isRecord(data)
    || typeof data['id'] !== 'string' || !data['id']
    || typeof data['startsAt'] !== 'string' || !data['startsAt']
    || typeof data['status'] !== 'string' || !data['status']) {
    throw contractError('lịch giá');
  }
  return data as unknown as ScheduledPriceItem;
}

/** Validate tối thiểu kết quả xem trước bulk. */
function toBulkPreview(payload: unknown): BulkPreview {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['items'])
    || typeof data['totalCount'] !== 'number'
    || typeof data['validCount'] !== 'number'
    || typeof data['invalidCount'] !== 'number') {
    throw contractError('kết quả xem trước điều chỉnh hàng loạt');
  }
  return data as unknown as BulkPreview;
}

/** Validate tối thiểu kết quả áp dụng bulk. */
function toBulkCommit(
  payload: unknown,
): { committedCount: number; message: string } {
  const data = unwrapData(payload);
  if (!isRecord(data)
    || typeof data['committedCount'] !== 'number'
    || typeof data['message'] !== 'string') {
    throw contractError('kết quả điều chỉnh hàng loạt');
  }
  return {
    committedCount: data['committedCount'],
    message: data['message'],
  };
}

function errorBody(error: unknown): Record<string, unknown> | null {
  if (!isRecord(error)) return null;
  const body = error['error'];
  return isRecord(body) ? body : null;
}

function errorCode(error: unknown): string {
  const body = errorBody(error);
  if (!body) return '';
  // GlobalExceptionHandler đặt mã máy đọc vào status/code/errorCode.
  for (const key of ['code', 'errorCode', 'error', 'status']) {
    const value = body[key];
    if (typeof value === 'string' && value && !/^\d+$/.test(value)) return value;
  }
  return '';
}

function errorMessage(error: unknown): string {
  const body = errorBody(error);
  const message = body?.['message'];
  return typeof message === 'string' ? message : '';
}

function errorDetails(error: unknown): Record<string, unknown> {
  const details = errorBody(error)?.['details'];
  return isRecord(details) ? details : {};
}

/** Định dạng mốc thời gian Backend (LocalDateTime/Instant) dễ đọc. */
export function formatPricingDateTime(value: string | null | undefined): string {
  if (!value) return '—';
  const parsed = new Date(value);
  if (!Number.isNaN(parsed.getTime()) && /[TZ]/.test(value)) {
    return parsed.toLocaleString('vi-VN', {
      day: '2-digit', month: '2-digit', year: 'numeric',
      hour: '2-digit', minute: '2-digit',
    });
  }
  // LocalDateTime không múi giờ: hiện nguyên ngày giờ, không lệch múi.
  const match = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/.exec(value);
  return match
    ? match[3] + '/' + match[2] + '/' + match[1] + ' ' + match[4] + ':' + match[5]
    : value;
}

/**
 * Diễn giải lỗi Backend thành thông báo tiếng Việt theo mã lỗi 2b,
 * giữ phân biệt 400/403/404/409; overlap 409 hiện khoảng xung đột
 * từ details, duplicate bulk hiện rõ cặp trùng. Form không bị xóa
 * khi lỗi (trang giữ nguyên dữ liệu đang nhập).
 */
export function describePricingError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  const code = errorCode(error);
  const message = errorMessage(error);
  const details = errorDetails(error);
  switch (code) {
    case 'PRICE_SCHEDULE_OVERLAP': {
      const from = formatPricingDateTime(
        typeof details['conflictingStartsAt'] === 'string'
          ? details['conflictingStartsAt'] : null);
      const to = formatPricingDateTime(
        typeof details['conflictingEndsAt'] === 'string'
          ? details['conflictingEndsAt'] : null);
      const range = from !== '—'
        ? ' Khoảng đang bị đụng: ' + from + ' – ' + to + '.'
        : '';
      return 'Lịch giá chồng với lịch đang hiệu lực (409).' + range
        + ' Chọn khoảng thời gian khác hoặc dừng lịch đang hiệu lực trước;'
        + ' dữ liệu đang nhập được giữ nguyên.';
    }
    case 'DUPLICATE_BULK_KEY':
      return 'Trùng cặp trong cùng lô điều chỉnh (400): sản phẩm '
        + String(details['productId'] ?? '') + ', đơn vị '
        + String(details['unitCode'] ?? '')
        + (details['storeId']
          ? ', Điểm Kinh Doanh ' + String(details['storeId'])
          : ', cấp Chuỗi Kinh Doanh')
        + '. Bỏ chọn dòng trùng rồi thử lại, chưa có giá nào được ghi.';
    case 'PRICE_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản dữ liệu đã đọc (400). Tải lại bảng giá rồi thử lại.';
    case 'PRICE_VERSION_CONFLICT':
      return 'Giá đã bị người khác sửa (409). Tải lại bảng giá để lấy phiên bản mới nhất.';
    case 'PRICE_DUPLICATE_KEY':
      return 'Giá cho cặp sản phẩm/đơn vị này vừa được tạo bởi thao tác khác (409). Tải lại bảng giá rồi thử lại.';
    case 'PRICE_STATUS_FILTER_INVALID':
      return 'Trạng thái giá lọc không hợp lệ (400).';
    case 'PRICE_STORE_NOT_FOUND':
      return 'Không tìm thấy Điểm Kinh Doanh trong phạm vi hiện tại (404).';
    case 'BULK_ITEM_KEY_REQUIRED':
      return 'Mỗi dòng điều chỉnh hàng loạt cần đủ sản phẩm và đơn vị (400).';
    default:
      break;
  }
  if (status === 400) {
    return 'Backend từ chối dữ liệu nhập (400)' + (message ? ': ' + message : '.');
  }
  if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
  if (status === 403) {
    return 'Không đủ quyền thao tác giá trong ngữ cảnh hiện tại (403).'
      + (message ? ' ' + message : '')
      + ' Chỉ Chuỗi Kinh Doanh mới ghi giá; Hệ Thống Kinh Doanh và'
      + ' Điểm Kinh Doanh chỉ xem.';
  }
  if (status === 404) {
    return 'Không tìm thấy dữ liệu giá trong phạm vi hiện tại (404).'
      + (message ? ' ' + message : '');
  }
  if (status === 409) {
    return 'Xung đột dữ liệu giá (409)'
      + (message ? ': ' + message : '. Tải lại bảng giá rồi thử lại.');
  }
  if (status === 0) {
    return error instanceof Error && error.message
      ? error.message
      : 'Không kết nối được Backend.';
  }
  return 'Backend trả lỗi (' + status + '). Kiểm tra nhật ký vận hành.';
}

/** Nhãn tiếng Việt của bốn tầng giá thắng, không lộ mã kỹ thuật. */
export function pricingTierLabel(tier: string | null | undefined): string {
  switch (tier) {
    case 'STORE_SCHEDULED': return 'Lịch giá Điểm Kinh Doanh';
    case 'STORE_BASE': return 'Giá riêng Điểm Kinh Doanh';
    case 'MERCHANT_SCHEDULED': return 'Lịch giá Chuỗi Kinh Doanh';
    case 'MERCHANT_BASE': return 'Giá Chuỗi Kinh Doanh';
    default: return 'Chưa cấu hình giá';
  }
}

/** Nhãn trạng thái lịch, EXPIRED tính động phía Backend. */
export function scheduleStatusLabel(status: string | null | undefined): string {
  switch (status) {
    case 'DRAFT': return 'Bản nháp';
    case 'ACTIVE': return 'Đang hiệu lực';
    case 'EXPIRED': return 'Đã hết hạn';
    case 'CANCELLED': return 'Đã hủy';
    case 'SUPERSEDED': return 'Đã thay thế';
    default: return status ?? '—';
  }
}

/** Nhãn hành động audit giá. */
export function pricingAuditActionLabel(action: string | null | undefined): string {
  switch (action) {
    case 'CREATE': return 'Tạo giá';
    case 'UPDATE': return 'Sửa giá';
    case 'ACTIVATE': return 'Kích hoạt lịch';
    case 'CANCEL': return 'Hủy lịch';
    case 'EARLY_STOP': return 'Dừng sớm lịch';
    case 'BULK': return 'Điều chỉnh hàng loạt';
    case 'DELETE': return 'Xóa giá riêng';
    default: return action ?? '—';
  }
}

/** Lịch đang chạy [startsAt, endsAt) tại now: chỉ dừng sớm/kế tiếp. */
export function isScheduleRunning(
  schedule: { readonly status: string; readonly startsAt: string; readonly endsAt: string | null },
  now: Date = new Date(),
): boolean {
  if (schedule.status !== 'ACTIVE') return false;
  const start = new Date(schedule.startsAt).getTime();
  const end = schedule.endsAt ? new Date(schedule.endsAt).getTime() : Number.POSITIVE_INFINITY;
  const at = now.getTime();
  return Number.isFinite(start) && start <= at && at < end;
}

/**
 * Validate form giá/lịch phía FE (Backend vẫn chốt 400): giá bắt
 * buộc, không âm, giá 0 hợp lệ; lịch cần endsAt > startsAt.
 */
export function validatePricingForm(input: {
  readonly price: number | null;
  readonly scheduled: boolean;
  readonly startsAt: string;
  readonly endsAt: string;
  readonly scopeStoreId: string;
  readonly scope: 'MERCHANT' | 'STORE';
}): string {
  if (input.price === null || !Number.isFinite(input.price)) {
    return 'Cần nhập giá bán (giá 0 hợp lệ cho hàng tặng/dịch vụ miễn phí).';
  }
  if (input.price < 0) return 'Giá bán không được âm.';
  if (input.scope === 'STORE' && !input.scopeStoreId.trim()) {
    return 'Cần chọn Điểm Kinh Doanh áp dụng giá riêng.';
  }
  if (input.scheduled) {
    if (!input.startsAt || !input.endsAt) {
      return 'Cần nhập đủ thời điểm bắt đầu và kết thúc lịch giá.';
    }
    if (!(input.endsAt > input.startsAt)) {
      return 'Thời điểm kết thúc phải sau thời điểm bắt đầu.';
    }
  }
  return '';
}

/** Làm tròn giá bulk theo chế độ hiện hữu, không xuống dưới 0. */
export function applyBulkRounding(price: number, mode: BulkRoundingMode): number {
  const step = mode === 'ROUND_TO_100' ? 100
    : mode === 'ROUND_TO_500' ? 500
      : mode === 'ROUND_TO_1000' ? 1000 : 1;
  return Math.max(0, Math.round(price / step) * step);
}

/**
 * Dựng items bulk từ dòng đã chọn + kiểu điều chỉnh hiện hữu: giá
 * mới tính trên giá base đúng phạm vi (Chuỗi/Điểm), expectedVersion
 * lấy từ dòng đã đọc, trùng cặp (storeId, productId, unitCode) báo
 * lỗi rõ trước khi gửi (Backend cũng chặn 400 DUPLICATE_BULK_KEY).
 */
export function buildBulkItems(input: {
  readonly rows: readonly PricingRow[];
  readonly scope: 'MERCHANT' | 'STORE';
  readonly storeId: string;
  readonly adjustmentType: BulkAdjustmentType;
  readonly adjustmentValue: number | null;
  readonly roundingMode: BulkRoundingMode;
}): { items: BulkPriceItem[]; error: string } {
  const value = input.adjustmentValue;
  if (value === null || !Number.isFinite(value)) {
    return { items: [], error: 'Cần nhập giá trị điều chỉnh.' };
  }
  if (input.scope === 'STORE' && !input.storeId.trim()) {
    return { items: [], error: 'Cần chọn Điểm Kinh Doanh cho lô điều chỉnh.' };
  }
  if (input.rows.length === 0) {
    return { items: [], error: 'Cần tích chọn ít nhất một dòng sản phẩm/đơn vị.' };
  }
  if (input.rows.length > 100) {
    return { items: [], error: 'Một lô điều chỉnh tối đa 100 cặp sản phẩm/đơn vị.' };
  }
  const seen = new Set<string>();
  const items: BulkPriceItem[] = [];
  for (const row of input.rows) {
    const storeId = input.scope === 'STORE' ? input.storeId.trim() : null;
    const key = (storeId ?? '') + '|' + row.productId + '|' + row.unitCode;
    if (seen.has(key)) {
      return {
        items: [],
        error: 'Trùng cặp trong cùng lô: ' + row.productName
          + ' (' + row.unitCode + '). Bỏ chọn dòng trùng rồi thử lại.',
      };
    }
    seen.add(key);
    const current = input.scope === 'STORE'
      ? row.storeBasePrice : row.merchantBasePrice;
    let next: number;
    switch (input.adjustmentType) {
      case 'PERCENTAGE_INCREASE':
        if (current === null) return missingBase(row);
        next = current * (1 + value / 100);
        break;
      case 'PERCENTAGE_DECREASE':
        if (current === null) return missingBase(row);
        next = current * (1 - value / 100);
        break;
      case 'FIXED_AMOUNT_INCREASE':
        if (current === null) return missingBase(row);
        next = current + value;
        break;
      case 'FIXED_AMOUNT_DECREASE':
        if (current === null) return missingBase(row);
        next = current - value;
        break;
      case 'SET_FIXED_PRICE':
        next = value;
        break;
    }
    if (!Number.isFinite(next) || next < 0) {
      return {
        items: [],
        error: 'Giá mới của ' + row.productName + ' (' + row.unitCode
          + ') không được âm. Kiểm tra giá trị điều chỉnh.',
      };
    }
    const expectedVersion = input.scope === 'STORE'
      ? row.storeBaseVersion : row.merchantBaseVersion;
    items.push({
      storeId,
      productId: row.productId,
      unitCode: row.unitCode,
      newPrice: applyBulkRounding(next, input.roundingMode),
      ...(expectedVersion !== null && expectedVersion !== undefined
        ? { expectedVersion } : {}),
    });
  }
  return { items, error: '' };
}

function missingBase(row: PricingRow): { items: BulkPriceItem[]; error: string } {
  return {
    items: [],
    error: row.productName + ' (' + row.unitCode
      + ') chưa có giá base ở phạm vi đã chọn nên không điều chỉnh theo'
      + ' tỷ lệ/số tiền được; hãy dùng đặt giá cố định hoặc cấu hình giá trước.',
  };
}

/**
 * Logic gọi API pricing-hub Merchant Portal, tách riêng khỏi view.
 * Contract Backend 2b: GET /api/v1/pricing-management/prices
 * (keyword literal, categoryId, storeId, merchantId khi Hệ Thống
 * lọc Chuỗi con, priceStatus ALL/CONFIGURED/NOT_CONFIGURED/
 * SCHEDULED, page, size), GET audit-history theo cặp, ghi base
 * Chuỗi/Điểm, lịch DRAFT/ACTIVE + activate/cancel/early-stop/sửa,
 * bulk items <=100 nguyên tử. Mọi request gắn
 * WORKSPACE_CONTEXT_TARGET chụp từ computed contextType+contextId
 * để interceptor gửi X-Context-Type/Id của đúng tab; Backend chốt
 * WorkingContext, quyền và tenant scope.
 */
@Injectable({ providedIn: 'root' })
export class PricingHubApi {
  private readonly api = inject(ApiService);

  private context(workspace: PricingWorkspaceRef): { context: HttpContext } {
    return {
      context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
        type: workspace.type,
        id: workspace.id,
      }),
    };
  }

  /** Bảng giá theo cặp sản phẩm/đơn vị, lọc trước phân trang. */
  listPrices(
    workspace: PricingWorkspaceRef,
    query: PricingListQuery,
  ): Observable<PricingPage<PricingRow>> {
    const params: Record<string, string | number> = {
      priceStatus: query.priceStatus,
      page: query.page,
      size: query.size,
    };
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.categoryId.trim()) params['categoryId'] = query.categoryId.trim();
    if (query.storeId.trim()) params['storeId'] = query.storeId.trim();
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/pricing-management/prices', params, undefined,
        this.context(workspace))
      .pipe(map((payload) => toPage<PricingRow>(payload)));
  }

  /** Lịch sử audit theo cặp sản phẩm/đơn vị. */
  auditHistory(
    workspace: PricingWorkspaceRef,
    query: {
      readonly productId: string;
      readonly unitCode: string;
      readonly storeId: string;
      readonly merchantId?: string;
      readonly page: number;
      readonly size: number;
    },
  ): Observable<PricingPage<PricingAuditItem>> {
    const params: Record<string, string | number> = {
      productId: query.productId,
      unitCode: query.unitCode,
      page: query.page,
      size: query.size,
    };
    if (query.storeId.trim()) params['storeId'] = query.storeId.trim();
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/pricing-management/audit-history', params,
        undefined, this.context(workspace))
      .pipe(map((payload) => toPage<PricingAuditItem>(payload)));
  }

  /** Danh sách lịch giá (tab Lịch giá), lọc Điểm/trạng thái. */
  scheduled(
    workspace: PricingWorkspaceRef,
    query: {
      readonly storeId: string;
      readonly merchantProductId: string;
      readonly merchantId?: string;
      readonly page: number;
      readonly size: number;
    },
  ): Observable<PricingPage<ScheduledPriceItem>> {
    const params: Record<string, string | number> = {
      page: query.page,
      size: query.size,
    };
    if (query.storeId.trim()) params['storeId'] = query.storeId.trim();
    if (query.merchantProductId.trim()) {
      params['merchantProductId'] = query.merchantProductId.trim();
    }
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/pricing-management/scheduled', params,
        undefined, this.context(workspace))
      .pipe(map((payload) => toPage<ScheduledPriceItem>(payload)));
  }

  /** Ma trận giá nhiều Điểm Kinh Doanh hiện hữu. */
  matrix(
    workspace: PricingWorkspaceRef,
    query: {
      readonly storeIds: readonly string[];
      readonly categoryId: string;
      readonly keyword: string;
      readonly merchantId?: string;
      readonly page: number;
      readonly size: number;
    },
  ): Observable<PricingPage<PricingMatrixRow>> {
    const params: Record<string, string | number> = {
      storeIds: query.storeIds.join(','),
      page: query.page,
      size: query.size,
    };
    if (query.categoryId.trim()) params['categoryId'] = query.categoryId.trim();
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/pricing-management/matrix', params, undefined,
        this.context(workspace))
      .pipe(map((payload) => toPage<PricingMatrixRow>(payload)));
  }

  /** Ghi giá base Chuỗi Kinh Doanh (expectedVersion khi sửa). */
  setMerchantBase(
    workspace: PricingWorkspaceRef,
    payload: MerchantBasePricePayload,
  ): Observable<unknown> {
    return this.api.post<unknown>('/api/v1/catalog/prices/base/merchant',
      payload, undefined, this.context(workspace)).pipe(map(toItem));
  }

  /** Ghi giá base riêng một Điểm Kinh Doanh. */
  setStoreBase(
    workspace: PricingWorkspaceRef,
    payload: StoreBasePricePayload,
  ): Observable<unknown> {
    return this.api.post<unknown>('/api/v1/catalog/prices/base/store',
      payload, undefined, this.context(workspace)).pipe(map(toItem));
  }

  /** Xóa giá riêng Điểm, quay về giá Chuỗi; kèm expectedVersion. */
  deleteStoreBase(
    workspace: PricingWorkspaceRef,
    storeId: string,
    productId: string,
    unitCode: string,
    expectedVersion: number | null,
  ): Observable<unknown> {
    const query = new URLSearchParams({ unitCode });
    if (expectedVersion !== null) {
      query.set('expectedVersion', String(expectedVersion));
    }
    return this.api.delete<unknown>(
      '/api/v1/catalog/prices/base/store/'
        + encodeURIComponent(storeId) + '/' + encodeURIComponent(productId)
        + '?' + query.toString(),
      undefined, this.context(workspace)).pipe(map(toItem));
  }

  /** Tạo lịch giá DRAFT/ACTIVE. */
  createSchedule(
    workspace: PricingWorkspaceRef,
    payload: ScheduledPricePayload,
  ): Observable<ScheduledPriceItem> {
    return this.api.post<unknown>('/api/v1/catalog/prices/schedules',
      payload, undefined, this.context(workspace))
      .pipe(map(toScheduleItem));
  }

  /** Sửa lịch chưa chạy, expectedVersion bắt buộc trong payload. */
  updateSchedule(
    workspace: PricingWorkspaceRef,
    scheduleId: string,
    payload: ScheduledPricePayload,
  ): Observable<ScheduledPriceItem> {
    return this.api.put<unknown>(
      '/api/v1/catalog/prices/schedules/' + encodeURIComponent(scheduleId),
      payload, undefined, this.context(workspace))
      .pipe(map(toScheduleItem));
  }

  /** Kích hoạt/hủy/dừng sớm lịch, expectedVersion bắt buộc. */
  scheduleAction(
    workspace: PricingWorkspaceRef,
    scheduleId: string,
    action: 'activate' | 'cancel' | 'early-stop',
    expectedVersion: number,
    reason: string,
  ): Observable<ScheduledPriceItem> {
    const query = new URLSearchParams({
      expectedVersion: String(expectedVersion),
    });
    if (reason.trim()) query.set('reason', reason.trim());
    return this.api.post<unknown>(
      '/api/v1/catalog/prices/schedules/' + encodeURIComponent(scheduleId)
        + '/' + action + '?' + query.toString(),
      {}, undefined, this.context(workspace))
      .pipe(map(toScheduleItem));
  }

  /** Xem trước bulk items (dry run), không ghi dữ liệu. */
  bulkPreview(
    workspace: PricingWorkspaceRef,
    payload: BulkPriceItemsPayload,
  ): Observable<BulkPreview> {
    return this.api.post<unknown>('/api/v1/pricing-management/bulk/preview',
      payload, undefined, this.context(workspace))
      .pipe(map(toBulkPreview));
  }

  /** Áp dụng bulk items nguyên tử toàn lô. */
  bulkCommit(
    workspace: PricingWorkspaceRef,
    payload: BulkPriceItemsPayload,
  ): Observable<{ committedCount: number; message: string }> {
    return this.api.post<unknown>('/api/v1/pricing-management/bulk/commit',
      payload, undefined, this.context(workspace))
      .pipe(map(toBulkCommit));
  }

  /** Một trang danh mục chọn; nạp đủ bằng collectAllPages ở trang. */
  categories(
    workspace: PricingWorkspaceRef,
    source: 'MERCHANT' | 'SYSTEM',
    page: number,
    size: number,
    merchantId?: string,
  ): Observable<PricingPage<PricingCategoryOption>> {
    const params: Record<string, string | number> = {
      source, page, size, status: 'ACTIVE', sort: 'sortOrder,asc',
    };
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/categories', params, undefined,
        this.context(workspace))
      .pipe(map((payload) => {
        const page = toPage<PricingCategoryOption>(payload);
        // DTO Backend CategoryResponse dùng categoryId (không phải id).
        for (const row of page.rows) {
          if (!row || typeof row.categoryId !== 'string' || !row.categoryId
            || typeof row.name !== 'string') {
            throw new Error(INCOMPLETE_PAGE_LOAD);
          }
        }
        return page;
      }));
  }

  /** Chuỗi Kinh Doanh con khi đang ở Hệ Thống Kinh Doanh. */
  childMerchants(
    workspace: PricingWorkspaceRef,
    page: number,
    size: number,
  ): Observable<PricingPage<WorkspaceTarget>> {
    return this.targets(workspace, 'MERCHANT', page, size);
  }

  /** Điểm Kinh Doanh thuộc các Chuỗi con, lọc theo Chuỗi đã chọn. */
  childStores(
    workspace: PricingWorkspaceRef,
    page: number,
    size: number,
  ): Observable<PricingPage<WorkspaceTarget>> {
    return this.targets(workspace, 'STORE', page, size);
  }

  private targets(
    workspace: PricingWorkspaceRef,
    type: 'MERCHANT' | 'STORE',
    page: number,
    size: number,
  ): Observable<PricingPage<WorkspaceTarget>> {
    return this.api
      .get<unknown>(
        '/api/v1/authorization/views/workspace-targets',
        { type, keyword: '', page, size },
        undefined, this.context(workspace))
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        if (!isRecord(data) || !Array.isArray(data['items'])
          || typeof data['totalElements'] !== 'number') {
          throw new Error(INCOMPLETE_PAGE_LOAD);
        }
        return {
          rows: data['items'] as readonly WorkspaceTarget[],
          total: data['totalElements'],
        };
      }));
  }
}
