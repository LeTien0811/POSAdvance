/**
 * Kiểu dữ liệu khớp CartContracts.View phía Backend (6B-1b).
 * Frontend không tự tính tiền: giá/khuyến mãi/VAT/tổng lấy nguyên
 * từ calculation/totals Backend trả. sellableQuantity null nghĩa là
 * không giới hạn tồn (SERVICE/không theo dõi tồn), không phải 0.
 */
export interface PosCartAvailableUnit {
  unitCode: string;
  displayName: string | null;
  conversionFactor: number;
}

export interface DirectTurnoverLineEvidence {
  activityCode: string;
  ruleVersionId: string;
  rate: number | string;
  turnoverBase: number | string;
  sellerVatAmount: number | string;
}

export interface PosCartLineCalculation {
  productId: string;
  unitCode: string;
  quantity: number;
  conversionRate: number;
  baseUnitCode: string;
  baseQuantity: number;
  unitPrice: number;
  currencyCode: string | null;
  promotionId: string | null;
  promotionName: string | null;
  appliedUnitDiscount: number | null;
  cappedByLegalLimit: boolean | null;
  unitPriceAfterDiscount: number;
  lineSubtotal: number;
  lineDiscountTotal: number;
  lineNetTotal: number;
  vatRatePercent: number | null;
  vatAmount: number;
  directTurnover?: DirectTurnoverLineEvidence | null;
  linePayable: number;
  sellableQuantity: number | null;
  sufficientStock: boolean;
  trackInventory: boolean | null;
  productKind: string | null;
  productName: string | null;
  sku: string | null;
}

export interface PosCartLine {
  id: string;
  productId: string;
  quantity: number;
  status: string;
  version: number;
  unitCode: string | null;
  conversionRate: number | null;
  baseUnitCode: string | null;
  baseQuantity: number | null;
  calculation: PosCartLineCalculation | null;
  availableUnits: PosCartAvailableUnit[];
}

export interface PosCartTotals {
  subtotal: number;
  promotionDiscountTotal: number;
  netTotal: number;
  taxableBase: number;
  vatTotal: number;
  taxCalculationMethod?: 'CREDIT_METHOD' | 'DIRECT_METHOD' | null;
  directTurnoverVatAmount?: number | null;
  payableTotal: number;
  currencyCode: string | null;
}

export interface PosCartView {
  id: string;
  storeId: string;
  customerId: string | null;
  status: string;
  version: number;
  lines: PosCartLine[];
  totals: PosCartTotals | null;
  frozenExpiresAt: string | null;
  remainingSeconds: number | null;
  preparationId?: string | null;
  frozenOrderId?: string | null;
  orderId?: string | null;
  merchantId?: string;
  membershipId?: string;
  creatorId?: string;
}

export interface PosCurrentCart {
  cart: PosCartView | null;
}

/** Giỏ chốt chỉ đọc ở 6B-1b; chốt/thanh toán thuộc 6B-1c. */
export function isFrozenCart(cart: PosCartView | null): boolean {
  return cart?.status === 'FROZEN';
}

export function isEditableCart(cart: PosCartView | null): boolean {
  return cart === null || cart.status === 'ACTIVE' || cart.status === 'PREPARED';
}

/**
 * Nhân tỉ lệ nguyên để so sánh số thập phân/tiền, tránh so sánh
 * số thực trực tiếp (0.1 + 0.2 !== 0.3). Mặc định 4 chữ số thập
 * phân cho số lượng, tiền truyền scale 100.
 */
export function scaledInt(value: number, scale = 10000): number {
  return Math.round(value * scale);
}

export function compareDecimal(a: number, b: number, scale = 10000): number {
  const left = scaledInt(a, scale);
  const right = scaledInt(b, scale);
  return left === right ? 0 : left < right ? -1 : 1;
}

export function addDecimal(a: number, b: number, scale = 10000): number {
  return (scaledInt(a, scale) + scaledInt(b, scale)) / scale;
}

/**
 * Đọc số lượng thu ngân nhập: dương, tối đa 4 chữ số thập phân,
 * dấu phẩy hoặc chấm đều được. Chuỗi chứa từ 8 chữ số liền nhau
 * trở lên coi là mã vạch bắn nhầm vào ô số lượng, chặn ngay.
 */
export function parseQuantityInput(raw: string): number | null {
  const value = raw.trim();
  if (!value || /\d{8,}/.test(value)) {
    return null;
  }
  if (!/^\d+([.,]\d{1,4})?$/.test(value)) {
    return null;
  }
  const parsed = Number(value.replace(',', '.'));
  return Number.isFinite(parsed) && compareDecimal(parsed, 0) > 0
    ? parsed
    : null;
}

export type PosPaymentMethod = 'CASH' | 'MANUAL_TRANSFER' | 'DEBT';

export interface PosPayment {
  readonly method: PosPaymentMethod;
  readonly amount: number;
  readonly reference?: string;
}

export interface PosCheckoutRequest {
  readonly expectedVersion: number;
  readonly preparationId: string;
  readonly payments: readonly PosPayment[];
}

export interface PosCheckoutResult {
  cart: PosCartView;
  orderId: string;
  orderCode: string;
  payments: PosPayment[];
}

export interface PosFrozenCart {
  preparation: { id: string; cartId: string; cartVersion: number; total: number; currencyCode: string };
  frozenExpiresAt: string;
  frozenOrderId: string;
  reservationId: string | null;
  remainingSeconds: number;
}

export interface PosCustomerDetails { readonly name: string; readonly phone: string }
export interface PosCustomerCandidate extends PosCustomerDetails { id: string; merchantId: string }
export interface PosCustomerLookup {
  state: 'EXACT_MATCH' | 'PHONE_EXISTS_DIFFERENT_NAME' | 'NOT_FOUND' | 'AMBIGUOUS_MATCH';
  customers: PosCustomerCandidate[];
}
export interface PosResolvedCustomer extends PosCustomerDetails { customerId: string; created: boolean }
