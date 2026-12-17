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
