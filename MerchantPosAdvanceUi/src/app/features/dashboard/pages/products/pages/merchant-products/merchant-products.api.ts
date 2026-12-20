import { HttpContext, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { ImageUploaderValue } from '@pos-advance/shared';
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
 * API sản phẩm Merchant Portal (Đợt 3B Commit 4), khớp DTO Backend
 * Commit 2c tại HEAD 86472fd. Thuật ngữ giao diện: Hệ Thống Kinh
 * Doanh / Chuỗi Kinh Doanh / Điểm Kinh Doanh; mã ngữ cảnh nội bộ
 * chỉ dùng để gắn WORKSPACE_CONTEXT_TARGET cho đúng tab.
 */
export type MerchantProductContextType = 'GROUP' | 'MERCHANT' | 'STORE';

export interface MerchantProductWorkspaceRef {
  readonly type: MerchantProductContextType;
  readonly id: string;
}

export type MerchantProductMode = 'list' | 'templates' | 'store-selling';
export type MerchantProductStatus = 'ACTIVE' | 'INACTIVE';
export type MerchantProductKind = 'GOODS' | 'SERVICE';

export const PRODUCT_KIND_OPTIONS = [
  { code: 'GOODS', label: 'Hàng hóa' },
  { code: 'SERVICE', label: 'Dịch vụ' },
] as const;

export const PRODUCT_KIND_LABELS: Record<string, string> = {
  GOODS: 'Hàng hóa',
  SERVICE: 'Dịch vụ',
};

/** Mã UOM mới tối đa 32 ký tự (Đợt 3B Commit 2a mở khóa). */
export const MERCHANT_PRODUCT_UOM_CODE_MAX = 32;

/**
 * Quyền đọc khớp @RequirePermission Backend 2c:
 * GET /api/v1/products + /{id}: PRODUCT_READ song song legacy
 * PRODUCT_CATALOG/PRODUCT_MANAGEMENT và PRODUCT_MANAGE.
 * Thư viện mẫu cộng PRODUCT_ADOPTION. Store-selling đọc cộng
 * STORE_PRODUCT_READ/STORE_PRODUCT_OVERRIDE.
 */
export const PRODUCT_READ_PERMISSIONS = [
  'PRODUCT_READ', 'PRODUCT_CATALOG', 'PRODUCT_MANAGEMENT', 'PRODUCT_MANAGE',
] as const;
export const PRODUCT_TEMPLATE_READ_PERMISSIONS = [
  ...PRODUCT_READ_PERMISSIONS, 'PRODUCT_ADOPTION',
] as const;
export const PRODUCT_CREATE_PERMISSIONS = [
  'PRODUCT_CREATE', 'PRODUCT_MANAGEMENT', 'PRODUCT_MANAGE',
] as const;
export const PRODUCT_ADOPT_PERMISSIONS = [
  'PRODUCT_ADOPTION', 'PRODUCT_MANAGEMENT', 'PRODUCT_MANAGE',
] as const;
export const PRODUCT_MANAGE_PERMISSIONS = [
  'PRODUCT_MANAGEMENT', 'PRODUCT_MANAGE',
] as const;
export const STORE_SELLING_READ_PERMISSIONS = [
  ...PRODUCT_READ_PERMISSIONS, 'STORE_PRODUCT_READ', 'STORE_PRODUCT_OVERRIDE',
] as const;
export const STORE_SELLING_WRITE_PERMISSIONS = [
  'PRODUCT_MANAGEMENT', 'PRODUCT_MANAGE', 'STORE_PRODUCT_OVERRIDE',
] as const;

export interface MerchantProductAccess {
  readonly canRead: boolean;
  readonly canCreate: boolean;
  readonly canAdopt: boolean;
  readonly canManage: boolean;
  readonly canStoreSellingRead: boolean;
  readonly canStoreSellingWrite: boolean;
}

/** Ánh xạ mã quyền Backend thành cờ giao diện; Backend vẫn chốt cuối. */
export function merchantProductAccess(
  codes: ReadonlySet<string> | readonly string[],
): MerchantProductAccess {
  const set = codes instanceof Set ? codes : new Set(codes);
  const any = (list: readonly string[]) => list.some((code) => set.has(code));
  return {
    canRead: any(PRODUCT_READ_PERMISSIONS),
    canCreate: any(PRODUCT_CREATE_PERMISSIONS),
    canAdopt: any(PRODUCT_ADOPT_PERMISSIONS),
    canManage: any(PRODUCT_MANAGE_PERMISSIONS),
    canStoreSellingRead: any(STORE_SELLING_READ_PERMISSIONS),
    canStoreSellingWrite: any(STORE_SELLING_WRITE_PERMISSIONS),
  };
}

/** Một sản phẩm theo ProductView Backend 2c. */
export interface MerchantProductItem {
  readonly productId: string;
  readonly merchantId: string;
  readonly name: string;
  readonly description: string | null;
  readonly sku: string | null;
  readonly barcode: string | null;
  readonly categoryId: string | null;
  readonly categoryName: string | null;
  readonly baseUomCode: string | null;
  readonly baseUomName: string | null;
  readonly vatClassificationCode: string | null;
  readonly productKind: string | null;
  readonly trackInventory: boolean;
  readonly inventoryTrackingMode?: 'UNTRACKED' | 'TRACKED' | 'BATCH' | 'LOT_TRACKED' | null;
  readonly pickingPolicy?: 'FEFO' | 'FIFO' | null;
  readonly turnoverActivityCode?: string | null;
  readonly imageUrl: string | null;
  readonly status: string;
  readonly sourceProductId: string | null;
  readonly version: number;
  readonly conversionCount: number;
}

/** Chi tiết kèm đa đơn vị và cờ khóa giao dịch do Backend tính. */
export interface MerchantProductDetail extends MerchantProductItem {
  readonly units: readonly MerchantProductUnit[];
  readonly hasTransaction: boolean;
  readonly baseUomLocked: boolean;
  readonly productKindLocked: boolean;
  readonly stockOnHand: number | null;
}

/** Một dòng đa đơn vị Mức 2 theo ProductUnitConversionDto. */
export interface MerchantProductUnit {
  readonly id: string;
  readonly sellingUnitCode: string;
  readonly sellingUnitName: string | null;
  readonly sellingUnitSymbol: string | null;
  readonly baseUnitCode: string;
  readonly conversionFactor: number;
  readonly status: string;
  readonly version: number;
  readonly referencedByOrders: boolean;
  readonly isBase: boolean;
  readonly barcode: string | null;
  readonly isDefaultSelling: boolean;
  readonly isDefaultPurchasing: boolean;
  readonly allowFractional: boolean;
}

/** Một Sản phẩm mẫu theo TemplateView; trường khai thiếu được null. */
export interface MerchantProductTemplate {
  readonly templateId: string;
  readonly templateCode: string | null;
  readonly name: string;
  readonly description: string | null;
  readonly categoryId: string | null;
  readonly categoryName: string | null;
  readonly baseUomCode: string | null;
  readonly baseUomName: string | null;
  readonly vatClassificationCode: string | null;
  readonly productKind: string | null;
  readonly imageUrl: string | null;
  readonly businessActivityCode: string | null;
  readonly status: string;
  readonly alreadyAdopted: boolean;
}

/** Cài đặt tại Điểm Kinh Doanh: bốn trường vận hành + version. */
export interface MerchantStoreSetting {
  readonly storeId: string;
  readonly productId: string;
  readonly sellingEnabled: boolean;
  readonly posVisible: boolean;
  readonly displayOrder: number | null;
  readonly localNote: string | null;
  readonly version: number;
}

export interface MerchantProductPage<T> {
  readonly rows: readonly T[];
  readonly total: number;
}

export interface MerchantProductCapability {
  readonly mode: string;
  readonly configured: boolean;
  readonly allowedKinds: readonly MerchantProductKind[];
  readonly defaultKind: MerchantProductKind | null;
  readonly activityGroupCodes: readonly string[];
  readonly message: string | null;
}

export interface MerchantProductCategoryOption {
  readonly categoryId: string;
  readonly name: string;
  readonly scope: string;
  readonly status: string;
}

/** Đơn vị chọn được: hệ thống + đơn vị riêng của đúng Chuỗi Kinh Doanh. */
export interface MerchantProductUomOption {
  readonly code: string;
  readonly displayName: string;
  readonly symbol: string | null;
  readonly source: string;
  readonly status: string;
  readonly allowFractional: boolean;
}

export interface MerchantProductVatOption {
  readonly code: string;
  readonly name: string;
  readonly ratePercent: number | null;
  readonly status: string;
}

/** Payload tạo mới khớp ProductCreateRequest (ảnh ba trạng thái). */
export interface MerchantProductCreatePayload {
  readonly name: string;
  readonly description: string | null;
  readonly sku: string | null;
  readonly barcode: string | null;
  readonly categoryId: string;
  readonly baseUomCode: string;
  readonly vatClassificationCode: string;
  readonly productKind: MerchantProductKind;
  readonly trackInventory: boolean;
  readonly inventoryTrackingMode?: 'LOT_TRACKED';
  readonly pickingPolicy?: 'FEFO' | 'FIFO';
  readonly turnoverActivityCode?: 'DISTRIBUTION_GOODS';
  readonly imageAction: 'ATTACH' | 'REMOVE';
  readonly imagePublicId: string | null;
  readonly imageSecureUrl: string | null;
  readonly reason?: string;
}

/** Payload sửa khớp ProductUpdateRequest; expectedVersion bắt buộc. */
export interface MerchantProductUpdatePayload {
  readonly name: string;
  readonly description: string | null;
  readonly sku: string;
  readonly barcode: string | null;
  readonly categoryId: string;
  readonly baseUomCode: string;
  readonly vatClassificationCode: string;
  readonly productKind: MerchantProductKind;
  readonly trackInventory: boolean;
  readonly imageAction: 'ATTACH' | 'KEEP' | 'REMOVE';
  readonly imagePublicId: string | null;
  readonly imageSecureUrl: string | null;
  readonly expectedVersion: number;
  readonly reason?: string;
}

/**
 * Payload nhận mẫu một bước khớp AdoptRequest: pre-fill từ mẫu,
 * trường mẫu còn thiếu bắt buộc khai đủ ở form; ảnh kế thừa gửi
 * KEEP read-only, không attach lại media hệ thống.
 */
export interface MerchantProductAdoptPayload {
  readonly templateId: string;
  readonly name: string;
  readonly description: string | null;
  readonly sku: string | null;
  readonly barcode: string | null;
  readonly categoryId: string;
  readonly baseUomCode: string;
  readonly vatClassificationCode: string;
  readonly productKind: MerchantProductKind;
  readonly trackInventory: boolean;
  readonly imageAction: 'KEEP' | 'REMOVE';
  readonly imagePublicId: null;
  readonly imageSecureUrl: string | null;
  readonly reason?: string;
}

export interface MerchantProductStatusPayload {
  readonly status: MerchantProductStatus;
  readonly expectedVersion: number;
  readonly reason?: string;
}

export interface MerchantProductStatusResult {
  readonly product: MerchantProductItem;
  readonly stockOnHand: number | null;
  readonly stockWarning: string | null;
}

/** Payload đa đơn vị; sửa/ngưng bắt expectedVersion của dòng. */
export interface MerchantProductUnitPayload {
  readonly uomCode: string;
  readonly conversionFactor: number;
  readonly barcode: string | null;
  readonly isDefaultSelling: boolean;
  readonly isDefaultPurchasing: boolean;
  readonly expectedVersion?: number;
  readonly reason?: string;
}

export interface MerchantProductUnitStatusPayload {
  readonly status: MerchantProductStatus;
  readonly expectedVersion: number;
  readonly replacementDefaultSellingUomCode?: string;
  readonly replacementDefaultPurchasingUomCode?: string;
  readonly reason?: string;
}

export interface MerchantStoreSettingPayload {
  readonly storeId: string;
  readonly productId: string;
  readonly sellingEnabled: boolean;
  readonly posVisible: boolean;
  readonly displayOrder: number | null;
  readonly localNote: string | null;
  readonly expectedVersion: number;
  readonly reason?: string;
}

/** Trường mẫu chưa khai, Chuỗi Kinh Doanh phải bổ sung khi nhận mẫu. */
export function missingAdoptFields(
  template: MerchantProductTemplate,
): readonly string[] {
  const missing: string[] = [];
  if (!template.baseUomCode) missing.push('đơn vị cơ sở');
  if (!template.vatClassificationCode) missing.push('phân loại thuế VAT');
  if (!template.productKind) missing.push('loại sản phẩm');
  if (!template.categoryId) missing.push('danh mục');
  return missing;
}

/**
 * Ảnh ba trạng thái từ output uploader: có publicId là ảnh mới
 * ATTACH; publicId null là ảnh cũ/kế thừa KEEP read-only (tạo mới
 * không KEEP được nên thành REMOVE); null là gỡ ảnh REMOVE.
 */
export function imageActionFor(
  value: ImageUploaderValue | null,
  mode: 'create' | 'edit' | 'adopt',
): 'ATTACH' | 'KEEP' | 'REMOVE' {
  if (value === null) return 'REMOVE';
  if (value.publicId) return 'ATTACH';
  return mode === 'create' ? 'REMOVE' : 'KEEP';
}

/** Validate form tạo/sửa/nhận mẫu phía FE; Backend vẫn chốt lại. */
export function validateMerchantProductForm(input: {
  readonly name: string;
  readonly sku: string;
  readonly barcode: string;
  readonly categoryId: string;
  readonly baseUomCode: string;
  readonly vatClassificationCode: string;
  readonly productKind: string;
  readonly reason: string;
}): string {
  if (!input.name.trim()) return 'Cần nhập tên sản phẩm.';
  if (input.name.trim().length > 255) return 'Tên sản phẩm tối đa 255 ký tự.';
  // SKU de trong: Backend tu sinh duy nhat trong Chuoi Kinh Doanh.
  if (input.sku.trim().length > 64) return 'SKU tối đa 64 ký tự.';
  if (input.barcode.trim().length > 64) return 'Barcode tối đa 64 ký tự.';
  if (!input.categoryId.trim()) return 'Cần chọn danh mục.';
  const uom = input.baseUomCode.trim();
  if (!uom) return 'Cần chọn đơn vị cơ sở.';
  if (uom.length > MERCHANT_PRODUCT_UOM_CODE_MAX) {
    return 'Mã đơn vị cơ sở tối đa ' + MERCHANT_PRODUCT_UOM_CODE_MAX + ' ký tự.';
  }
  if (!input.vatClassificationCode.trim()) {
    return 'Cần chọn phân loại thuế VAT.';
  }
  if (input.productKind !== 'GOODS' && input.productKind !== 'SERVICE') {
    return 'Cần chọn loại sản phẩm: Hàng hóa hoặc Dịch vụ.';
  }
  if (input.reason.trim().length > 500) return 'Lý do tối đa 500 ký tự.';
  return '';
}

/** Validate dòng đa đơn vị: hệ số >= 1, nguyên khi base không thập phân. */
export function validateMerchantProductUnit(input: {
  readonly uomCode: string;
  readonly conversionFactor: number | null;
  readonly barcode: string;
  readonly baseAllowFractional: boolean;
  readonly isBase: boolean;
}): string {
  const code = input.uomCode.trim();
  if (!code) return 'Cần chọn đơn vị phụ.';
  if (code.length > MERCHANT_PRODUCT_UOM_CODE_MAX) {
    return 'Mã đơn vị tối đa ' + MERCHANT_PRODUCT_UOM_CODE_MAX + ' ký tự.';
  }
  const factor = input.conversionFactor;
  if (factor === null || !Number.isFinite(factor)) {
    return 'Cần nhập hệ số quy đổi.';
  }
  if (input.isBase && factor !== 1) {
    return 'Đơn vị cơ sở luôn có hệ số quy đổi bằng 1.';
  }
  if (factor < 1) {
    return 'Hệ số quy đổi không được nhỏ hơn 1; muốn bán lẻ hãy chọn đơn vị cơ sở là đơn vị nhỏ nhất.';
  }
  if (!input.baseAllowFractional && !Number.isInteger(factor)) {
    return 'Đơn vị cơ sở không cho phép số thập phân nên hệ số phải là số nguyên dương.';
  }
  if (input.barcode.trim().length > 64) return 'Barcode tối đa 64 ký tự.';
  return '';
}

/** Nhãn nguồn đơn vị cho dropdown, không lộ mã ngữ cảnh nội bộ. */
export function uomSourceLabel(source: string): string {
  return source === 'SYSTEM' ? 'Hệ thống' : 'Chuỗi Kinh Doanh';
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function unwrapData(payload: unknown): unknown {
  return isRecord(payload) && 'data' in payload ? payload['data'] : payload;
}

function toPage<T>(payload: unknown): MerchantProductPage<T> {
  const data = unwrapData(payload);
  if (!isRecord(data) || !Array.isArray(data['content'])) {
    throw new Error('Backend trả danh sách sản phẩm không đúng hợp đồng.');
  }
  const rows = data['content'] as readonly T[];
  const total = data['totalElements'];
  return { rows, total: typeof total === 'number' ? total : rows.length };
}

function toList<T>(payload: unknown): readonly T[] {
  const data = unwrapData(payload);
  if (!Array.isArray(data)) {
    throw new Error('Backend trả danh sách không đúng hợp đồng.');
  }
  return data as readonly T[];
}

function toItem<T>(payload: unknown, key: string): T {
  const data = unwrapData(payload);
  if (!isRecord(data) || typeof data[key] !== 'string') {
    throw new Error('Backend trả sản phẩm không đúng hợp đồng.');
  }
  return data as unknown as T;
}

function errorCode(error: unknown): string {
  const body = isRecord(error) ? error['error'] : null;
  if (!isRecord(body)) return '';
  for (const key of ['code', 'errorCode', 'error', 'status']) {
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

/** Diễn giải lỗi Backend 2c thành tiếng Việt theo mã lỗi. */
export function describeMerchantProductError(error: unknown): string {
  const status = isRecord(error) && typeof error['status'] === 'number'
    ? error['status'] : 0;
  const code = errorCode(error);
  const message = errorMessage(error);
  switch (code) {
    case 'PRODUCT_ALREADY_ADOPTED':
      return 'Chuỗi Kinh Doanh đã nhận Sản phẩm mẫu này rồi (409). Mỗi mẫu chỉ nhận một lần.';
    case 'PRODUCT_SKU_ALREADY_EXISTS':
      return 'SKU đã tồn tại trong Chuỗi Kinh Doanh (409). Chọn SKU khác.';
    case 'PRODUCT_BARCODE_ALREADY_EXISTS':
      return 'Barcode đã tồn tại trong Chuỗi Kinh Doanh (409). Kiểm tra barcode của từng đơn vị.';
    case 'PRODUCT_EXPECTED_VERSION_REQUIRED':
      return 'Thiếu phiên bản dữ liệu đã đọc (400). Tải lại rồi thử lại.';
    case 'PRODUCT_VERSION_CONFLICT':
      return 'Dữ liệu đã bị người khác sửa (409). Tải lại để lấy phiên bản mới nhất.';
    case 'PRODUCT_BASE_UOM_LOCKED_BY_TRANSACTION':
      return 'Sản phẩm đã phát sinh giao dịch nên không đổi được đơn vị cơ sở (409).';
    case 'PRODUCT_KIND_LOCKED_BY_TRANSACTION':
      return 'Sản phẩm đã phát sinh giao dịch nên không đổi được loại sản phẩm (409).';
    case 'PRODUCT_UNIT_FACTOR_LOCKED_BY_TRANSACTION':
      return 'Đơn vị này đã phát sinh giao dịch nên không đổi được hệ số quy đổi (409).';
    case 'PRODUCT_BASE_UNIT_CANNOT_BE_INACTIVATED':
      return 'Không ngưng được đơn vị cơ sở (409). Hãy đổi đơn vị cơ sở trước khi có giao dịch.';
    case 'PRODUCT_UNIT_ALREADY_EXISTS':
      return 'Sản phẩm đã có dòng đơn vị này (409). Sửa dòng hiện có hoặc kích hoạt lại nếu đã ngưng.';
    case 'PRODUCT_UNIT_DEFAULT_REPLACEMENT_INVALID':
      return 'Đơn vị thay thế mặc định bán/nhập chưa hợp lệ (400). Chọn đơn vị đang hoạt động khác dòng sắp ngưng.';
    case 'PRODUCT_UNIT_FACTOR_MUST_BE_AT_LEAST_ONE':
      return 'Hệ số quy đổi không được nhỏ hơn 1 (400).';
    case 'PRODUCT_UNIT_FACTOR_MUST_BE_INTEGER':
      return 'Đơn vị cơ sở không cho phép số thập phân nên hệ số phải là số nguyên dương (400).';
    case 'PRODUCT_SERVICE_MULTI_UNIT_NOT_ALLOWED':
      return 'Dịch vụ không dùng đa đơn vị (400). Khu vực đa đơn vị đã được ẩn với Dịch vụ.';
    case 'PRODUCT_INACTIVE_CANNOT_ENABLE_SELLING':
      return 'Sản phẩm đã ngưng nên không bật bán tại Điểm Kinh Doanh được (409). Kích hoạt sản phẩm trước.';
    case 'PRODUCT_CONTEXT_READ_ONLY':
      return 'Ngữ cảnh hiện tại chỉ được xem (403). Chuyển sang Chuỗi Kinh Doanh để thao tác catalog, hoặc Điểm Kinh Doanh để chỉnh cài đặt của chính điểm đó.';
    case 'STORE_SCOPE_DENIED':
      return 'Điểm Kinh Doanh chỉ chỉnh cài đặt của chính mình (403), không chạm được điểm khác.';
    case 'PRODUCT_NOT_FOUND':
    case 'TEMPLATE_NOT_FOUND':
    case 'STORE_NOT_FOUND':
    case 'PRODUCT_UNIT_NOT_FOUND':
      return 'Không tìm thấy dữ liệu trong phạm vi hiện tại (404). Danh sách có thể đã thay đổi.';
    case 'PRODUCT_BASE_UOM_REQUIRED':
      return 'Cần chọn đơn vị cơ sở (400); mẫu chưa khai thì Chuỗi Kinh Doanh phải bổ sung khi nhận mẫu.';
    case 'PRODUCT_VAT_REQUIRED':
      return 'Cần chọn phân loại thuế VAT (400); mẫu chưa khai thì Chuỗi Kinh Doanh phải bổ sung khi nhận mẫu.';
    case 'PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY':
      return 'Chuỗi Kinh Doanh chưa có hoạt động kinh doanh tương ứng với loại sản phẩm này (400). '
        + 'Bổ sung hoạt động bán Hàng hóa hoặc cung cấp Dịch vụ trong cấu hình Chuỗi Kinh Doanh rồi thử lại.';
    case 'BUSINESS_CAPABILITY_UNCONFIGURED':
      return 'Chuỗi Kinh Doanh chưa cấu hình hoạt động kinh doanh (409). '
        + 'Hoàn thiện cấu hình hoạt động kinh doanh trước khi tạo hoặc nhận sản phẩm.';
    case 'PRODUCT_KIND_REQUIRED':
    case 'PRODUCT_KIND_INVALID':
      return 'Cần chọn loại sản phẩm Hàng hóa hoặc Dịch vụ (400).';
    case 'PRODUCT_CATEGORY_REQUIRED':
      return 'Cần chọn danh mục (400).';
    default:
      break;
  }
  if (status === 400) {
    return 'Backend từ chối dữ liệu nhập (400)' + (message ? ': ' + message : '.');
  }
  if (status === 401) return 'Phiên đăng nhập hết hạn (401).';
  if (status === 403) {
    return 'Không đủ quyền thao tác sản phẩm trong ngữ cảnh hiện tại (403).'
      + (message ? ' ' + message : '');
  }
  if (status === 404) return 'Không tìm thấy dữ liệu trong phạm vi hiện tại (404).';
  if (status === 409) {
    return 'Xung đột dữ liệu (409)' + (message ? ': ' + message : '. Tải lại rồi thử lại.');
  }
  if (status === 0) {
    return error instanceof Error && error.message
      ? error.message : 'Không kết nối được Backend.';
  }
  return 'Backend trả lỗi (' + status + '). Kiểm tra nhật ký vận hành.';
}

/**
 * Client API sản phẩm Merchant Portal. Mọi request gắn
 * WORKSPACE_CONTEXT_TARGET chụp từ computed contextType+contextId
 * của trang; Backend chốt WorkingContext, quyền và tenant scope.
 * Không còn caller endpoint mẫu cũ: thư viện mẫu đọc
 * GET /api/v1/products/templates, nhận mẫu POST /api/v1/products/adopt.
 */
@Injectable({ providedIn: 'root' })
export class MerchantProductsApi {
  private readonly api = inject(ApiService);
  private readonly baseUrl = '/api/v1/products';

  private context(
    workspace: MerchantProductWorkspaceRef,
  ): { context: HttpContext } {
    return {
      context: new HttpContext().set(WORKSPACE_CONTEXT_TARGET, {
        type: workspace.type,
        id: workspace.id,
      }),
    };
  }

  /** Danh sách sản phẩm lọc trước phân trang ở Backend. */
  list(
    workspace: MerchantProductWorkspaceRef,
    query: {
      readonly keyword: string;
      readonly categoryId: string;
      readonly status: string;
      readonly productKind: string;
      readonly merchantId?: string;
      readonly page: number;
      readonly size: number;
    },
  ): Observable<MerchantProductPage<MerchantProductItem>> {
    const params: Record<string, string | number> = {
      page: query.page,
      size: query.size,
    };
    if (query.keyword.trim()) params['keyword'] = query.keyword.trim();
    if (query.categoryId) params['categoryId'] = query.categoryId;
    if (query.status) params['status'] = query.status;
    if (query.productKind) params['productKind'] = query.productKind;
    if (query.merchantId?.trim()) params['merchantId'] = query.merchantId.trim();
    return this.api
      .get<unknown>(this.baseUrl, params, undefined, this.context(workspace))
      .pipe(map((payload) => toPage<MerchantProductItem>(payload)));
  }

  /**
   * Capability Hàng hóa/Dịch vụ của Chuỗi Kinh Doanh trong
   * WorkingContext của tab; Backend chốt scope, FE chỉ dùng để
   * pre-fill/disable lựa chọn loại sản phẩm.
   */
  capabilities(
    workspace: MerchantProductWorkspaceRef,
  ): Observable<MerchantProductCapability> {
    return this.api
      .get<unknown>(
        this.baseUrl + '/capabilities', undefined, undefined,
        this.context(workspace),
      )
      .pipe(map((payload) => {
        const data = unwrapData(payload);
        if (!isRecord(data) || !Array.isArray(data['allowedKinds'])) {
          throw new Error('Backend trả capability sản phẩm không đúng hợp đồng.');
        }
        const allowedKinds = data['allowedKinds'].filter(
          (kind): kind is MerchantProductKind =>
            kind === 'GOODS' || kind === 'SERVICE');
        const defaultKind = data['defaultKind'] === 'GOODS'
          || data['defaultKind'] === 'SERVICE'
          ? data['defaultKind'] : null;
        return {
          mode: typeof data['mode'] === 'string' ? data['mode'] : '',
          configured: data['configured'] === true,
          allowedKinds,
          defaultKind,
          activityGroupCodes: Array.isArray(data['activityGroupCodes'])
            ? data['activityGroupCodes'].filter(
              (code): code is string => typeof code === 'string')
            : [],
          message: typeof data['message'] === 'string'
            ? data['message'] : null,
        };
      }));
  }

  detail(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    merchantId?: string,
  ): Observable<MerchantProductDetail> {
    const params: Record<string, string> = {};
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId),
        params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toItem<MerchantProductDetail>(payload, 'productId')));
  }

  create(
    workspace: MerchantProductWorkspaceRef,
    payload: MerchantProductCreatePayload,
  ): Observable<MerchantProductItem> {
    return this.api
      .post<unknown>(this.baseUrl, payload, undefined, this.context(workspace))
      .pipe(map((result) => toItem<MerchantProductItem>(result, 'productId')));
  }

  /** Nhận Sản phẩm mẫu một bước, pre-fill từ mẫu. */
  adopt(
    workspace: MerchantProductWorkspaceRef,
    payload: MerchantProductAdoptPayload,
  ): Observable<MerchantProductItem> {
    return this.api
      .post<unknown>(
        this.baseUrl + '/adopt', payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantProductItem>(result, 'productId')));
  }

  update(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    payload: MerchantProductUpdatePayload,
  ): Observable<MerchantProductItem> {
    return this.api
      .put<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId),
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantProductItem>(result, 'productId')));
  }

  changeStatus(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    payload: MerchantProductStatusPayload,
  ): Observable<MerchantProductStatusResult> {
    return this.api
      .patch<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId) + '/status',
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => {
        const data = unwrapData(result);
        if (!isRecord(data) || !isRecord(data['product'])) {
          throw new Error('Backend trả trạng thái sản phẩm không đúng hợp đồng.');
        }
        return data as unknown as MerchantProductStatusResult;
      }));
  }

  /** Thư viện Sản phẩm mẫu đang hoạt động của hệ thống. */
  templates(
    workspace: MerchantProductWorkspaceRef,
    keyword: string,
  ): Observable<readonly MerchantProductTemplate[]> {
    const params: Record<string, string> = {};
    if (keyword.trim()) params['keyword'] = keyword.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/templates', params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toList<MerchantProductTemplate>(payload)));
  }

  listUnits(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    merchantId?: string,
  ): Observable<readonly MerchantProductUnit[]> {
    const params: Record<string, string> = {};
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId) + '/units',
        params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toList<MerchantProductUnit>(payload)));
  }

  createUnit(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    payload: MerchantProductUnitPayload,
  ): Observable<MerchantProductUnit> {
    return this.api
      .post<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId) + '/units',
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantProductUnit>(result, 'sellingUnitCode')));
  }

  updateUnit(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    uomCode: string,
    payload: MerchantProductUnitPayload,
  ): Observable<MerchantProductUnit> {
    return this.api
      .put<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId)
          + '/units/' + encodeURIComponent(uomCode),
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantProductUnit>(result, 'sellingUnitCode')));
  }

  changeUnitStatus(
    workspace: MerchantProductWorkspaceRef,
    productId: string,
    uomCode: string,
    payload: MerchantProductUnitStatusPayload,
  ): Observable<MerchantProductUnit> {
    return this.api
      .patch<unknown>(
        this.baseUrl + '/' + encodeURIComponent(productId)
          + '/units/' + encodeURIComponent(uomCode) + '/status',
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantProductUnit>(result, 'sellingUnitCode')));
  }

  /** Cài đặt bốn trường của một Điểm Kinh Doanh. */
  storeSettings(
    workspace: MerchantProductWorkspaceRef,
    storeId: string,
    merchantId?: string,
  ): Observable<readonly MerchantStoreSetting[]> {
    const params: Record<string, string> = { storeId };
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>(
        this.baseUrl + '/store-selling-settings',
        params, undefined, this.context(workspace),
      )
      .pipe(map((payload) => toList<MerchantStoreSetting>(payload)));
  }

  updateStoreSetting(
    workspace: MerchantProductWorkspaceRef,
    payload: MerchantStoreSettingPayload,
  ): Observable<MerchantStoreSetting> {
    return this.api
      .put<unknown>(
        this.baseUrl + '/store-selling-settings',
        payload, undefined, this.context(workspace),
      )
      .pipe(map((result) => toItem<MerchantStoreSetting>(result, 'productId')));
  }

  /** Một trang danh mục chọn; nạp đủ bằng collectAllPages ở trang. */
  categories(
    workspace: MerchantProductWorkspaceRef,
    source: 'MERCHANT' | 'SYSTEM',
    page: number,
    size: number,
    merchantId?: string,
  ): Observable<MerchantProductPage<MerchantProductCategoryOption>> {
    const params: Record<string, string | number> = {
      source, page, size, status: 'ACTIVE', sort: 'sortOrder,asc',
    };
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/categories', params, undefined, this.context(workspace))
      .pipe(map((payload) => toPage<MerchantProductCategoryOption>(payload)));
  }

  /**
   * Dropdown đơn vị: hệ thống đang hoạt động + đơn vị riêng đang
   * hoạt động của đúng Chuỗi Kinh Doanh (GET /api/v1/units, 2a).
   */
  selectableUnits(
    workspace: MerchantProductWorkspaceRef,
    merchantId?: string,
  ): Observable<readonly MerchantProductUomOption[]> {
    const params: Record<string, string> = {};
    if (merchantId?.trim()) params['merchantId'] = merchantId.trim();
    return this.api
      .get<unknown>('/api/v1/units', params, undefined, this.context(workspace))
      .pipe(map((payload) => toList<MerchantProductUomOption>(payload)));
  }

  /** Phân loại thuế VAT đang hiệu lực cho dropdown. */
  vatClassifications(
    workspace: MerchantProductWorkspaceRef,
  ): Observable<readonly MerchantProductVatOption[]> {
    return this.api
      .get<unknown>(
        '/api/v1/vat-classifications', undefined, undefined,
        this.context(workspace),
      )
      .pipe(map((payload) => toList<MerchantProductVatOption>(payload)));
  }

  /** Chuỗi Kinh Doanh con khi đang ở Hệ Thống Kinh Doanh. */
  childMerchants(
    workspace: MerchantProductWorkspaceRef,
    page: number,
    size: number,
  ): Observable<MerchantProductPage<WorkspaceTarget>> {
    return this.api
      .get<{ items?: WorkspaceTarget[]; totalElements?: number }>(
        '/api/v1/authorization/views/workspace-targets',
        { type: 'MERCHANT', keyword: '', page, size },
        undefined, this.context(workspace),
      )
      .pipe(map((result) => ({
        rows: result?.items ?? [],
        total: result?.totalElements ?? 0,
      })));
  }

  /** Điểm Kinh Doanh thuộc các Chuỗi con, lọc theo Chuỗi đã chọn. */
  childStores(
    workspace: MerchantProductWorkspaceRef,
    page: number,
    size: number,
  ): Observable<MerchantProductPage<WorkspaceTarget>> {
    return this.api
      .get<{ items?: WorkspaceTarget[]; totalElements?: number }>(
        '/api/v1/authorization/views/workspace-targets',
        { type: 'STORE', keyword: '', page, size },
        undefined, this.context(workspace),
      )
      .pipe(map((result) => ({
        rows: result?.items ?? [],
        total: result?.totalElements ?? 0,
      })));
  }

  /**
   * Handler upload ảnh miền Chuỗi Kinh Doanh cho app-image-uploader:
   * POST /api/v1/media/product-images, Idempotency-Key do uploader
   * sinh, WorkingContext của tab qua WORKSPACE_CONTEXT_TARGET.
   */
  uploadImage(
    workspace: MerchantProductWorkspaceRef,
    file: File,
    idempotencyKey: string,
  ): Observable<ImageUploaderValue> {
    const form = new FormData();
    form.append('file', file);
    const headers = new HttpHeaders({ 'Idempotency-Key': idempotencyKey });
    return this.api
      .post<unknown>(
        '/api/v1/media/product-images', form, headers, this.context(workspace),
      )
      .pipe(map((payload) => {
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

/** Tự tạo SKU gợi ý từ tên sản phẩm; người dùng sửa được trước khi lưu. */
export function generateMerchantProductSku(name: string): string {
  const slug = name.normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/đ/gi, 'd').toUpperCase().replace(/[^A-Z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '').slice(0, 40) || 'SAN-PHAM';
  const suffix = Math.random().toString(36).slice(2, 8).toUpperCase();
  return (slug + '-' + suffix).slice(0, 64);
}

/** Barcode nội bộ EAN-13 dải 200 (lưu hành hạn chế), có số kiểm tra. */
export function generateInternalBarcode(): string {
  let body = '200';
  while (body.length < 12) body += Math.floor(Math.random() * 10);
  let sum = 0;
  for (let i = 0; i < 12; i++) sum += Number(body[i]) * (i % 2 === 0 ? 1 : 3);
  return body + String((10 - (sum % 10)) % 10);
}
