export type ReceiptPaymentMethod = 'CASH' | 'MANUAL_TRANSFER' | 'DEBT';
export interface ReceiptPayment { method: ReceiptPaymentMethod; amount: string; }

export interface OrderReceipt {
  orderId: string; orderCode: string; merchantId: string; storeId: string;
  storeName: string | null; header: string | null; footer: string | null;
  presentationProvenance: 'CURRENT_STORE_SETTINGS'; soldAt: string; status: string;
  paymentMethod: string | null; currencyCode: string | null;
  totalAmount: string; orderDiscount: string | null; vatAmount: string | null;
  taxCalculationMethod?: 'CREDIT_METHOD' | 'DIRECT_METHOD' | null;
  directTurnoverVatAmount?: string | null;
  taxDisclosure: 'RECORDED_SNAPSHOT' | 'DIRECT_TURNOVER_RECORDED' | 'NOT_VERIFIED'; warnings: string[];
  /** The backend checkout proof; optional for legacy receipts. No provider reference is needed to print. */
  payments?: readonly ReceiptPayment[];
  items: {orderItemId: string; name: string; sku: string | null; unit: string | null;
    quantity: string; unitPrice: string; lineTotal: string; allocatedDiscount: string | null; vatAmount: string | null; directTurnoverVatAmount?: string | null;
    // Snapshot giá gốc/giảm giá lúc bán (V5_89); đơn cũ chưa có thì null/thiếu, không suy diễn 0.
    baseUnitPrice?: string | null; lineDiscountTotal?: string | null}[];
}
