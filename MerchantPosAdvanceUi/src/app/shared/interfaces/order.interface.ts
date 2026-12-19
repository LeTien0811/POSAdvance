export interface OrderItemRequest {
  variantId: string;
  quantity: number;
  sellingUnitCode?: string;
}

export interface CreateOrderRequest {
  storeId?: string;
  customerId?: string;
  idempotencyKey?: string;
  items: OrderItemRequest[];
  paymentMethod: string;
}

export interface OrderResponse {
  id: string;
  storeId?: string;
  orderCode: string;
  totalAmount: number;
  totalAmountString?: string;
  currencyCode?: string | null;
  status: string;
  returnStatus?: string;
  inventoryFulfillmentMode?: string;
  inventoryFulfillmentStatus?: string;
  reservationId?: string;
  inventoryFulfillmentError?: string;
  qrCodeUrl?: string;
  qrUrl?: string;
  createdAt: string;
  paymentMethod: string;
  totalItems?: number;
  items?: OrderItemResponse[];
  /** Thông tin người tạo đơn tin cậy từ backend dùng cho Own-Order validation */
  cashierKeycloakUserId?: string;
  createdByUserId?: string;
  createdByMembershipId?: string;
  cashierName?: string;
}

export interface OrderItemResponse {
  id: string;
  merchantProductId: string;
  sku: string;
  productName: string;
  baseUnit: string;
  sellingUnit?: string;
  sellingQuantity?: number;
  conversionFactor?: number;
  baseQuantity?: number;
  unitConversionId?: string | null;
  unitConversionVersion?: number | null;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
  /** Snapshot giá gốc trước khuyến mãi tại checkout; đơn cũ chưa có thì null/không có, không suy diễn 0. */
  baseUnitPrice?: number | null;
  /** Tổng giảm giá của dòng tại checkout; null/không có với đơn cũ. */
  lineDiscountTotal?: number | null;
  /** Bằng chứng khuyến mãi đã áp (JSON) tại checkout. */
  promotionSnapshot?: string | null;
  productKind?: 'GOODS' | 'SERVICE' | null;
  inventoryTrackingMode?: string;
  costEvidenceStatus?: string;
  lineCogs?: number;
  lotId?: string;
  lotNumber?: string;
}

export interface CheckoutAttempt {
  payload: CreateOrderRequest;
  key: string;
  order?: OrderResponse;
  /** Persisted locally until authoritative payment status is reconciled. */
  cashConfirmationPending?: boolean;
  cashConfirmationAccountId?: string;
}

export interface CheckoutAttemptStatus {
  status: string;
  orderId: string | null;
  canDiscard: boolean;
}

export interface OwnOrderPaymentStatusResponse {
  orderId: string;
  storeId: string;
  cashierKeycloakUserId: string;
  orderStatus: string;
  paymentMethod: string;
  totalAmount: string;
  currencyCode: string | null;
  evidenceSource: string;
  observedAt: string;
  inventoryFulfillmentMode?: string | null;
  inventoryFulfillmentStatus?: string | null;
  reservationId?: string | null;
  inventoryFulfillmentError?: string | null;
}

/**
 * Một chương trình trong snapshot khuyến mãi đã chốt của dòng đơn
 * (promotionSnapshot JSON = List<PriceQuoteResponse.PromotionDetails>
 * Backend ghi lúc checkout/frozen, Đợt 5 Commit 2a). Đơn cũ chưa có
 * các trường Multi-UOM thì null/thiếu, FE không suy diễn.
 */
export interface PromotionSnapshotDetail {
  promotionId?: string | null;
  name?: string | null;
  pricingMethod?: string | null;
  value?: number | null;
  unitPriceBefore?: number | null;
  unitPriceAfter?: number | null;
  unitCode?: string | null;
  nominalDiscount?: number | null;
  appliedDiscount?: number | null;
  cappedByLegalLimit?: boolean | null;
  concentratedProgram?: boolean | null;
  applied?: boolean | null;
}

/** Hiển thị khuyến mãi của một dòng đơn POS từ snapshot đã chốt. */
export interface PosPromotionDisplay {
  readonly name: string;
  readonly unitCode: string;
  readonly baseUnitPrice: number | null;
  readonly discountTotal: number | null;
  readonly unitPriceAfter: number | null;
  readonly cappedByLegalLimit: boolean;
  readonly concentratedProgram: boolean;
}

/**
 * Đọc snapshot khuyến mãi của dòng đơn, không đánh giá lại chương
 * trình sống: frozen/snapshot đơn cũ giữ nguyên. Chỉ hiện khi
 * snapshot khớp đúng đơn vị đã quét (sellingUnit của dòng, hoặc
 * unitCode trong snapshot khi dòng cũ thiếu sellingUnit) và có
 * giảm thực tế; JSON hỏng/thiếu thì trả null thay vì bịa số.
 */
export function posPromotionDisplay(
  item: OrderItemResponse | null | undefined,
): PosPromotionDisplay | null {
  if (!item?.promotionSnapshot) return null;
  let parsed: unknown;
  try {
    parsed = JSON.parse(item.promotionSnapshot);
  } catch {
    return null;
  }
  const details = (Array.isArray(parsed) ? parsed : [parsed])
    .filter((entry): entry is PromotionSnapshotDetail =>
      typeof entry === 'object' && entry !== null);
  const scannedUnit = item.sellingUnit || item.baseUnit || '';
  const detail = details.find((entry) =>
    entry.applied !== false
    && (!entry.unitCode || !scannedUnit || entry.unitCode === scannedUnit));
  if (!detail) return null;
  const discountTotal = typeof item.lineDiscountTotal === 'number'
    ? item.lineDiscountTotal : null;
  const appliedPerUnit = typeof detail.appliedDiscount === 'number'
    ? detail.appliedDiscount : null;
  if ((discountTotal === null || discountTotal <= 0)
    && (appliedPerUnit === null || appliedPerUnit <= 0)) {
    return null;
  }
  return {
    name: detail.name?.trim() || 'Chương trình khuyến mãi',
    unitCode: detail.unitCode || scannedUnit || 'đơn vị',
    baseUnitPrice: typeof item.baseUnitPrice === 'number'
      ? item.baseUnitPrice
      : (typeof detail.unitPriceBefore === 'number'
        ? detail.unitPriceBefore : null),
    discountTotal,
    unitPriceAfter: typeof item.unitPrice === 'number'
      ? item.unitPrice
      : (typeof detail.unitPriceAfter === 'number'
        ? detail.unitPriceAfter : null),
    cappedByLegalLimit: detail.cappedByLegalLimit === true,
    concentratedProgram: detail.concentratedProgram === true,
  };
}
