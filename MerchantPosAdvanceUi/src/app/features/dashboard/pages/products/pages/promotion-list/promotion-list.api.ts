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
import {
  MerchantProductDetail,
  MerchantProductItem,
  MerchantProductsApi,
} from '../merchant-products/merchant-products.api';

export { INCOMPLETE_PAGE_LOAD, collectAllPages };

/** Cấp tổ chức theo WorkingContext đã xác thực của tab. */
export type PromotionContextType = 'GROUP' | 'MERCHANT' | 'STORE';

/** Không gian làm việc hiện tại: một computed contextType + contextId. */
export interface PromotionWorkspaceRef {
  readonly type: PromotionContextType;
  readonly id: string;
}

export type PromotionStatus = 'DRAFT' | 'PUBLISHED' | 'CANCELLED';
export type PromotionScopeType = 'MERCHANT' | 'STORE';
export type PromotionConflictPolicy = 'BEST_PRICE' | 'PRIORITY';
export type PromotionMethod = 'FIXED_PRICE' | 'PERCENT_OFF' | 'AMOUNT_OFF';

/**
 * Quyền đọc khớp @RequirePermission Backend 2b (ANY):
 * PROMOTION_MANAGE/PROMOTION_READ/PROMOTION_CATALOG.
 */
export const PROMOTION_READ_PERMISSIONS = [
  'PROMOTION_MANAGE', 'PROMOTION_READ', 'PROMOTION_CATALOG',
] as const;
/** Quyền tạo DRAFT: PROMOTION_MANAGE/PROMOTION_CREATE/PROMOTION_MANAGEMENT. */
export const PROMOTION_CREATE_PERMISSIONS = [
  'PROMOTION_MANAGE', 'PROMOTION_CREATE', 'PROMOTION_MANAGEMENT',
] as const;
/** Quyền sửa/publish/cancel/clone: MANAGE/UPDATE/MANAGEMENT. */
export const PROMOTION_UPDATE_PERMISSIONS = [
  'PROMOTION_MANAGE', 'PROMOTION_UPDATE', 'PROMOTION_MANAGEMENT',
] as const;
/** Quyền xóa nháp: PROMOTION_MANAGE/PROMOTION_DELETE/PROMOTION_MANAGEMENT. */
export const PROMOTION_DELETE_PERMISSIONS = [
  'PROMOTION_MANAGE', 'PROMOTION_DELETE', 'PROMOTION_MANAGEMENT',
] as const;

/** Một dòng sản phẩm/đơn vị của chương trình (PromotionItemResponse). */
export interface PromotionItem {
  readonly id: string;
  readonly promotionId: string;
  readonly merchantProductId: string;
  readonly productId: string;
  readonly unitCode: string;
  readonly pricingMethod: PromotionMethod | string;
  readonly value: number;
  readonly minQuantity: number;
  readonly createdAt: string | null;
}

/** Một Điểm Kinh Doanh trong phạm vi chương trình. */
export interface PromotionStoreScope {
  readonly storeId: string;
  readonly storeName: string | null;
}

/**
 * Chương trình khuyến mãi theo PromotionResponse Backend 2b.
 * Cờ editable/publishable/cancellable/cloneable/deletable và
 * disabledReason(s) do Backend tính theo WorkingContext + quyền +
 * trạng thái; FE không tự suy. budgetAmount null = không giới hạn.
 * Hiệu lực nửa mở [startsAt, endsAt) giờ tường Asia/Ho_Chi_Minh.
 */
export interface Promotion {
  readonly id: string;
  readonly merchantId: string;
  readonly name: string;
  readonly description: string | null;
  readonly scopeType: PromotionScopeType;
  readonly startsAt: string;
  readonly endsAt: string;
  readonly startsAtInstant: string | null;
  readonly endsAtInstant: string | null;
  readonly status: PromotionStatus | string;
  readonly storeIds: readonly string[];
  readonly stores: readonly PromotionStoreScope[];
  readonly items: readonly PromotionItem[];
  readonly version: number | null;
  readonly conflictPolicy: PromotionConflictPolicy | string;
  readonly priority: number;
  readonly concentratedProgram: boolean;
  readonly legalReference: string | null;
  readonly budgetAmount: number | null;
  readonly budgetClaimedAmount: number | null;
  readonly editable: boolean;
  readonly publishable: boolean;
  readonly cancellable: boolean;
  readonly cloneable: boolean;
  readonly deletable: boolean;
  readonly disabledReason: string | null;
  readonly disabledReasons: Readonly<Record<string, string>> | null;
  readonly createdAt: string | null;
  readonly updatedAt: string | null;
}

/** Một dòng lịch sử audit (PromotionHistoryResponse). */
export interface PromotionHistoryItem {
  readonly auditId: string;
  readonly merchantId: string | null;
  readonly promotionId: string;
  readonly action: string;
  readonly actorMembershipId: string | null;
  readonly contextType: string | null;
  readonly contextId: string | null;
  readonly reason: string | null;
  readonly correlationId: string | null;
  readonly createdAt: string;
}

/** Kết quả một trang kèm tổng số bản ghi phía Backend. */
export interface PromotionPage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

/** Truy vấn danh sách theo context/lọc hiện tại. */
export interface PromotionListQuery {
  readonly keyword: string;
  readonly status: string;
  readonly scopeType: string;
  readonly storeId: string;
  readonly from: string;
  readonly to: string;
  readonly merchantId?: string;
  readonly page: number;
  readonly size: number;
}

/** Một dòng item gửi lên (PromotionItemRequest): unitCode tường minh. */
export interface PromotionItemPayload {
  readonly merchantProductId: string;
  readonly unitCode: string;
  readonly pricingMethod: PromotionMethod;
  readonly value: number;
  readonly minQuantity: number;
}

/**
 * Payload tạo/sửa DRAFT khớp PromotionRequest. Sửa bắt buộc
 * expectedVersion; budgetAmount null khi sửa = giữ nguyên nên FE
 * chỉ gửi khi người dùng nhập số. Không STACKING/BUY_X_GET_Y.
 */
export interface PromotionPayload {
  readonly name: string;
  readonly description?: string;
  readonly scopeType: PromotionScopeType;
  readonly startsAt: string;
  readonly endsAt: string;
  readonly storeIds: readonly string[];
  readonly items: readonly PromotionItemPayload[];
  readonly conflictPolicy: PromotionConflictPolicy;
  readonly priority: number;
  readonly concentratedProgram: boolean;
  readonly legalReference?: string;
  readonly expectedVersion?: number;
  readonly reason?: string;
  readonly budgetAmount?: number;
}

/** Thân publish/cancel/clone (PromotionActionRequest). */
export interface PromotionActionPayload {
  readonly expectedVersion: number;
  readonly reason?: string;
  readonly name?: string;
}

/** Sản phẩm chọn cho item, kèm đơn vị đang gắn ACTIVE. */
export interface PromotionProductOption {
  readonly productId: string;
  readonly name: string;
  readonly sku: string | null;
  readonly baseUomCode: string | null;
  readonly status: string;
}

export interface PromotionUnitOption {
  readonly unitCode: string;
  readonly label: string;
  readonly status: string;
  readonly isBase: boolean;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

/** Bóc envelope Java ApiResponse { success, message, data }. */
function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toPage<T>(payload: unknown): PromotionPage<T> {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách khuyến mãi không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly T[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

function toItem<T>(payload: unknown): T {
  return unwrapData(payload) as T;
}

function errorBody(error: unknown): Record<string, unknown> | null {
  if (!isRecord(error)) return null;
  const body = error['error'];
  return isRecord(body) ? body : null;
}

function errorCode(error: unknown): string {
  const body = errorBody(error);
  if (!body) return '';
  for (const key of ['code', 'errorCode', 'error', 'status']) {
    const value = body[key];
    if (typeof value === 'string' && value && !/^\d+$/.test(value)) return value;
  }
  return '';
}

function errorMessage(error: unknown): string {
  const message = errorBody(error)?.['message'];
  return typeof message === 'string' ? message : '';
}

/** Định dạng mốc thời gian Backend dễ đọc, không lệch múi giờ tường. */
export function formatPromotionDateTime(
  value: string | null | undefined,
): string {
  if (!value) return '—';
  const parsed = new Date(value);
  if (!Number.isNaN(parsed.getTime()) && /[TZ]/.test(value)) {
    return parsed.toLocaleString('vi-VN', {
      day: '2-digit', month: '2-digit', year: 'numeric',
      hour: '2-digit', minute: '2-digit',
    });
  }
  const match = /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})/.exec(value);
  return match
    ? match[3] + '/' + match[2] + '/' + match[1] + ' ' + match[4] + ':' + match[5]
    : value;
}

/**
 * Diễn giải lỗi Backend 2b thành tiếng Việt theo mã máy đọc.
 * Publish vượt trần/thiếu giá hiệu lực nói rõ cách sửa; form/modal
 * giữ nguyên dữ liệu đang nhập (trang không xóa khi lỗi).
 */
export function describePromotionError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  const code = errorCode(error);
  const message = errorMessage(error);
  switch (code) {
    case 'PROMOTION_EFFECTIVE_PRICE_REQUIRED':
      return 'Chưa xuất bản được (400): có sản phẩm/đơn vị trong phạm vi'
        + ' chưa cấu hình giá hiệu lực tại thời điểm bắt đầu chương trình'
        + ' nên Backend không kiểm chứng được trần giảm 50%. Hãy cấu hình'
        + ' giá cho đúng sản phẩm và đơn vị đó trước, hoặc bỏ dòng đó khỏi'
        + ' chương trình. Dữ liệu đang nhập được giữ nguyên.';
    case 'PROMOTION_EXCEEDS_LEGAL_CAP':
      return 'Chưa xuất bản được (400): mức giảm vượt trần pháp lý 50% so'
        + ' với giá hiệu lực trong phạm vi áp dụng. Giảm giá trị khuyến mãi'
        + ' xuống tối đa 50%, hoặc bật chương trình khuyến mãi tập trung'
        + ' kèm căn cứ pháp lý nếu thuộc trường hợp ngoại lệ. Dữ liệu đang'
        + ' nhập được giữ nguyên.';
    case 'PROMOTION_REASON_REQUIRED':
      return 'Cần nhập lý do hủy từ 1 đến 500 ký tự (400).';
    case 'PROMOTION_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản dữ liệu đã đọc (400). Tải lại danh sách rồi thử lại.';
    case 'PROMOTION_VERSION_CONFLICT':
      return 'Chương trình đã bị người khác sửa (409). Tải lại danh sách'
        + ' để lấy phiên bản mới nhất; dữ liệu đang nhập được giữ nguyên.';
    case 'PROMOTION_NOT_DRAFT':
      return 'Chỉ bản nháp mới sửa được (409). Chương trình đã xuất bản'
        + ' hoặc đã hủy là bất biến; hãy nhân bản thành bản nháp mới để chỉnh.';
    case 'PROMOTION_DELETE_NOT_ALLOWED':
      return 'Không xóa cứng được chương trình đã xuất bản hoặc đã hủy (409).'
        + ' Chỉ bản nháp mới xóa được.';
    case 'PROMOTION_UNIT_REQUIRED':
      return 'Mỗi dòng sản phẩm cần chọn đơn vị bán tường minh (400),'
        + ' khuyến mãi theo Lon không tự áp cho Thùng.';
    case 'PROMOTION_MERCHANT_NOT_SELECTED':
      return 'Hãy chọn Chuỗi Kinh Doanh con trước khi xem chi tiết (404).';
    case 'PROMOTION_CONTEXT_READ_ONLY':
      return 'Ngữ cảnh hiện tại chỉ đọc (403). Chỉ Chuỗi Kinh Doanh mới'
        + ' tạo/sửa/xuất bản/hủy/nhân bản/xóa chương trình khuyến mãi.';
    case 'PROMOTION_QUOTA_EXCEEDED':
      return 'Chương trình đã hết ngân sách/suất khuyến mãi (409).';
    default:
      break;
  }
  if (status === 400) {
    return 'Backend từ chối dữ liệu nhập (400)'
      + (message ? ': ' + message : '.')
      + ' Dữ liệu đang nhập được giữ nguyên.';
  }
  if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
  if (status === 403) {
    return 'Không đủ quyền thao tác khuyến mãi trong ngữ cảnh hiện tại (403).'
      + (message ? ' ' + message : '')
      + ' Chỉ Chuỗi Kinh Doanh mới quản trị; Hệ Thống Kinh Doanh và'
      + ' Điểm Kinh Doanh chỉ xem.';
  }
  if (status === 404) {
    return 'Không tìm thấy chương trình khuyến mãi trong phạm vi hiện tại (404).'
      + (message ? ' ' + message : '');
  }
  if (status === 409) {
    return 'Xung đột dữ liệu khuyến mãi (409)'
      + (message ? ': ' + message : '. Tải lại danh sách rồi thử lại.')
      + ' Dữ liệu đang nhập được giữ nguyên.';
  }
  if (status === 0) {
    return error instanceof Error && error.message
      ? error.message
      : 'Không kết nối được Backend.';
  }
  return 'Backend trả lỗi (' + status + '). Kiểm tra nhật ký vận hành.';
}

/** Nhãn trạng thái chương trình, chữ xanh/đỏ ở template. */
export function promotionStatusLabel(status: string | null | undefined): string {
  switch (status) {
    case 'DRAFT': return 'Bản nháp';
    case 'PUBLISHED': return 'Đang xuất bản';
    case 'CANCELLED': return 'Đã hủy';
    default: return status ?? '—';
  }
}

export function promotionScopeLabel(scope: string | null | undefined): string {
  switch (scope) {
    case 'MERCHANT': return 'Toàn Chuỗi Kinh Doanh';
    case 'STORE': return 'Điểm Kinh Doanh đã chọn';
    default: return scope ?? '—';
  }
}

export function promotionMethodLabel(method: string | null | undefined): string {
  switch (method) {
    case 'FIXED_PRICE': return 'Giá cố định sau giảm';
    case 'PERCENT_OFF': return 'Giảm theo phần trăm';
    case 'AMOUNT_OFF': return 'Giảm theo số tiền';
    case 'BUY_X_GET_Y': return 'Mua X tặng Y (chương trình cũ, chỉ đọc)';
    default: return method ?? '—';
  }
}

export function promotionPolicyLabel(policy: string | null | undefined): string {
  switch (policy) {
    case 'BEST_PRICE': return 'Giá tốt nhất cho khách (không cộng dồn)';
    case 'PRIORITY': return 'Ưu tiên chương trình có độ ưu tiên cao (không cộng dồn)';
    case 'STACKING': return 'Cộng dồn (chương trình cũ, chỉ đọc)';
    default: return policy ?? '—';
  }
}

export function promotionHistoryActionLabel(
  action: string | null | undefined,
): string {
  switch (action) {
    case 'CREATE': return 'Tạo bản nháp';
    case 'UPDATE': return 'Sửa bản nháp';
    case 'PUBLISH': return 'Xuất bản';
    case 'CANCEL': return 'Hủy chương trình';
    case 'CLONE': return 'Nhân bản thành bản nháp';
    case 'DELETE_DRAFT': return 'Xóa bản nháp';
    default: return action ?? '—';
  }
}

/** Tóm tắt phương thức của chương trình từ items (một chương trình có thể nhiều dòng). */
export function promotionMethodsSummary(promotion: Promotion): string {
  const methods = [...new Set(
    (promotion.items ?? []).map((item) => promotionMethodLabel(item.pricingMethod)),
  )];
  return methods.length ? methods.join(', ') : 'Chưa có dòng sản phẩm';
}

/**
 * Validate form tạo/sửa DRAFT phía FE (Backend vẫn chốt 400):
 * tên, endsAt > startsAt, phạm vi Điểm cần chọn Điểm, ít nhất một
 * item sản phẩm + đơn vị tường minh + giá trị hợp lệ, trùng cặp
 * sản phẩm/đơn vị, PERCENT_OFF > 50 khi không tập trung bị chặn
 * kèm giải thích trần 50%, tập trung bắt buộc legalReference,
 * ngân sách không âm. Không STACKING/BUY_X_GET_Y ở form.
 */
export function validatePromotionForm(input: {
  readonly name: string;
  readonly scopeType: PromotionScopeType;
  readonly storeIds: readonly string[];
  readonly startsAt: string;
  readonly endsAt: string;
  readonly conflictPolicy: string;
  readonly items: readonly {
    readonly merchantProductId: string;
    readonly unitCode: string;
    readonly pricingMethod: string;
    readonly value: number | null;
    readonly minQuantity: number | null;
  }[];
  readonly concentratedProgram: boolean;
  readonly legalReference: string;
  readonly budgetAmount: number | null;
}): string {
  if (!input.name.trim()) return 'Cần nhập tên chương trình khuyến mãi.';
  if (!input.startsAt || !input.endsAt) {
    return 'Cần nhập đủ thời điểm bắt đầu và kết thúc chương trình.';
  }
  if (!(input.endsAt > input.startsAt)) {
    return 'Thời điểm kết thúc phải sau thời điểm bắt đầu.';
  }
  if (input.scopeType === 'STORE' && input.storeIds.length === 0) {
    return 'Phạm vi Điểm Kinh Doanh cần chọn ít nhất một Điểm Kinh Doanh.';
  }
  if (input.conflictPolicy !== 'BEST_PRICE'
    && input.conflictPolicy !== 'PRIORITY') {
    return 'Chính sách xung đột chỉ gồm Giá tốt nhất hoặc Ưu tiên;'
      + ' không cộng dồn khuyến mãi.';
  }
  if (input.items.length === 0) {
    return 'Cần thêm ít nhất một dòng sản phẩm và đơn vị áp dụng.';
  }
  const seen = new Set<string>();
  for (const item of input.items) {
    if (!item.merchantProductId.trim()) {
      return 'Mỗi dòng cần chọn sản phẩm áp dụng.';
    }
    if (!item.unitCode.trim()) {
      return 'Mỗi dòng cần chọn đơn vị bán tường minh; khuyến mãi theo'
        + ' một đơn vị không tự áp cho đơn vị khác.';
    }
    const key = item.merchantProductId.trim() + '|' + item.unitCode.trim();
    if (seen.has(key)) {
      return 'Trùng cặp sản phẩm/đơn vị trong cùng chương trình. '
        + 'Bỏ dòng trùng rồi thử lại.';
    }
    seen.add(key);
    if (item.pricingMethod !== 'FIXED_PRICE'
      && item.pricingMethod !== 'PERCENT_OFF'
      && item.pricingMethod !== 'AMOUNT_OFF') {
      return 'Phương thức chỉ gồm giá cố định, giảm phần trăm hoặc giảm'
        + ' số tiền; mua X tặng Y chưa mở ghi.';
    }
    if (item.value === null || !Number.isFinite(item.value) || item.value < 0) {
      return 'Giá trị khuyến mãi của mỗi dòng cần là số không âm.';
    }
    if (item.pricingMethod === 'PERCENT_OFF' && item.value > 100) {
      return 'Giảm theo phần trăm không vượt quá 100%.';
    }
    if (item.pricingMethod === 'PERCENT_OFF' && item.value > 50
      && !input.concentratedProgram) {
      return 'Giảm trên 50% vượt trần pháp lý của chương trình khuyến mãi'
        + ' thông thường. Hãy giảm xuống tối đa 50%, hoặc bật chương trình'
        + ' khuyến mãi tập trung kèm căn cứ pháp lý nếu thuộc ngoại lệ.';
    }
    if (item.minQuantity === null || !Number.isFinite(item.minQuantity)
      || item.minQuantity <= 0) {
      return 'Số lượng tối thiểu của mỗi dòng phải lớn hơn 0.';
    }
  }
  if (input.concentratedProgram && !input.legalReference.trim()) {
    return 'Chương trình khuyến mãi tập trung bắt buộc nhập căn cứ pháp lý.';
  }
  if (input.legalReference.trim().length > 500) {
    return 'Căn cứ pháp lý tối đa 500 ký tự.';
  }
  if (input.budgetAmount !== null
    && (!Number.isFinite(input.budgetAmount) || input.budgetAmount < 0)) {
    return 'Ngân sách khuyến mãi không được âm; để trống nếu không giới hạn.';
  }
  return '';
}

/** Validate lý do hủy: bắt buộc 1..500 ký tự sau trim. */
export function validateCancelReason(reason: string): string {
  const trimmed = reason.trim();
  if (!trimmed) return 'Cần nhập lý do hủy chương trình.';
  if (trimmed.length > 500) return 'Lý do hủy tối đa 500 ký tự.';
  return '';
}

/**
 * Logic gọi API promotion-list Merchant Portal, tách riêng khỏi view.
 * Contract Backend 2b: base /api/v1/catalog/prices/promotions,
 * list lọc status/scopeType/keyword/storeId/from-to/merchantId
 * trước phân trang, detail/history (Hệ Thống bắt buộc merchantId
 * Chuỗi con), tạo/sửa DRAFT expectedVersion, publish/cancel/clone,
 * xóa nháp. Mọi request gắn WORKSPACE_CONTEXT_TARGET chụp từ
 * computed contextType+contextId; Backend chốt WorkingContext,
 * quyền và tenant scope.
 */
@Injectable({ providedIn: 'root' })
export class PromotionListApi {
  private readonly api = inject(ApiService);
  private readonly products = inject(MerchantProductsApi);
  private readonly baseUrl = '/api/v1/catalog/prices/promotions';

  private context(workspace: PromotionWorkspaceRef): { context: HttpContext } {
    return {
      context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
        type: workspace.type,
        id: workspace.id,
      }),
    };
  }

  /** Danh sách chương trình, lọc trước phân trang phía Backend. */
  list(
    workspace: PromotionWorkspaceRef,
    query: PromotionListQuery,
  ): Observable<PromotionPage<Promotion>> {
    const params: Record<string, string | number> = {
      page: query.page,
      size: query.size,
    };
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.status.trim()) params['status'] = query.status.trim();
    if (query.scopeType.trim()) params['scopeType'] = query.scopeType.trim();
    if (query.storeId.trim()) params['storeId'] = query.storeId.trim();
    if (query.from.trim()) params['from'] = query.from.trim();
    if (query.to.trim()) params['to'] = query.to.trim();
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>(this.baseUrl, params, undefined, this.context(workspace))
      .pipe(map((payload) => toPage<Promotion>(payload)));
  }

  /** Chi tiết một chương trình; Hệ Thống kèm merchantId Chuỗi con. */
  detail(
    workspace: PromotionWorkspaceRef,
    id: string,
    merchantId?: string,
  ): Observable<Promotion> {
    const params: Record<string, string> = {};
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(id),
        params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toItem<Promotion>(payload)));
  }

  /** Lịch sử audit của chương trình, mới nhất trước. */
  history(
    workspace: PromotionWorkspaceRef,
    id: string,
    merchantId: string | undefined,
    page: number,
    size: number,
  ): Observable<PromotionPage<PromotionHistoryItem>> {
    const params: Record<string, string | number> = { page, size };
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(id) + '/history',
        params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toPage<PromotionHistoryItem>(payload)));
  }

  /** Tạo bản nháp DRAFT (chỉ cấp Chuỗi Kinh Doanh). */
  create(
    workspace: PromotionWorkspaceRef,
    payload: PromotionPayload,
  ): Observable<Promotion> {
    return this.api
      .post<unknown>(this.baseUrl, payload, undefined, this.context(workspace))
      .pipe(map((result) => toItem<Promotion>(result)));
  }

  /** Sửa bản nháp DRAFT, expectedVersion bắt buộc trong payload. */
  update(
    workspace: PromotionWorkspaceRef,
    id: string,
    payload: PromotionPayload,
  ): Observable<Promotion> {
    return this.api
      .put<unknown>(
        this.baseUrl + '/' + encodeURIComponent(id),
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<Promotion>(result)));
  }

  /** Xuất bản/hủy/nhân bản; clone trả DRAFT mới (201). */
  action(
    workspace: PromotionWorkspaceRef,
    id: string,
    action: 'publish' | 'cancel' | 'clone',
    payload: PromotionActionPayload,
  ): Observable<Promotion> {
    return this.api
      .post<unknown>(
        this.baseUrl + '/' + encodeURIComponent(id) + '/' + action,
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<Promotion>(result)));
  }

  /** Xóa cứng bản nháp DRAFT; expectedVersion bắt buộc trên query. */
  deleteDraft(
    workspace: PromotionWorkspaceRef,
    id: string,
    expectedVersion: number,
    reason: string,
  ): Observable<Promotion> {
    const query = new URLSearchParams({
      expectedVersion: String(expectedVersion),
    });
    if (reason.trim()) query.set('reason', reason.trim());
    return this.api
      .delete<unknown>(
        this.baseUrl + '/' + encodeURIComponent(id) + '?' + query.toString(),
        undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<Promotion>(result)));
  }

  /** Một trang sản phẩm ACTIVE để chọn item; nạp đủ bằng collectAllPages. */
  productOptions(
    workspace: PromotionWorkspaceRef,
    page: number,
    size: number,
  ): Observable<PromotionPage<PromotionProductOption>> {
    return this.products
      .list(workspace, {
        keyword: '', categoryId: '', status: 'ACTIVE', productKind: '',
        page, size,
      })
      .pipe(map((result) => ({
        rows: result.rows.map((row: MerchantProductItem) => ({
          productId: row.productId,
          name: row.name,
          sku: row.sku,
          baseUomCode: row.baseUomCode,
          status: row.status,
        })),
        total: result.total,
      })));
  }

  /** Đơn vị đang gắn trên một sản phẩm, dropdown theo sản phẩm đã chọn. */
  productUnits(
    workspace: PromotionWorkspaceRef,
    productId: string,
  ): Observable<readonly PromotionUnitOption[]> {
    return this.products
      .detail(workspace, productId)
      .pipe(map((detail: MerchantProductDetail) => {
        const units = (detail.units ?? [])
          .filter((unit) => unit.status === 'ACTIVE')
          .map((unit) => ({
            unitCode: unit.sellingUnitCode,
            label: unit.sellingUnitName
              ? unit.sellingUnitName + ' (' + unit.sellingUnitCode + ')'
              : unit.sellingUnitCode,
            status: unit.status,
            isBase: unit.isBase,
          }));
        if (detail.baseUomCode
          && !units.some((unit) => unit.unitCode === detail.baseUomCode)) {
          units.unshift({
            unitCode: detail.baseUomCode,
            label: detail.baseUomName
              ? detail.baseUomName + ' (' + detail.baseUomCode + ')'
              : detail.baseUomCode,
            status: 'ACTIVE',
            isBase: true,
          });
        }
        return units;
      }));
  }

  /** Chuỗi Kinh Doanh con khi đang ở Hệ Thống Kinh Doanh. */
  childMerchants(
    workspace: PromotionWorkspaceRef,
    page: number,
    size: number,
  ): Observable<PromotionPage<WorkspaceTarget>> {
    return this.targets(workspace, 'MERCHANT', page, size);
  }

  /** Điểm Kinh Doanh thuộc các Chuỗi con, lọc theo Chuỗi đã chọn. */
  childStores(
    workspace: PromotionWorkspaceRef,
    page: number,
    size: number,
  ): Observable<PromotionPage<WorkspaceTarget>> {
    return this.targets(workspace, 'STORE', page, size);
  }

  private targets(
    workspace: PromotionWorkspaceRef,
    type: 'MERCHANT' | 'STORE',
    page: number,
    size: number,
  ): Observable<PromotionPage<WorkspaceTarget>> {
    return this.api
      .get<{ items?: WorkspaceTarget[]; totalElements?: number }>(
        '/api/v1/authorization/views/workspace-targets',
        { type, keyword: '', page, size },
        undefined, this.context(workspace),
      )
      .pipe(map((result) => ({
        rows: result?.items ?? [],
        total: result?.totalElements ?? 0,
      })));
  }
}
