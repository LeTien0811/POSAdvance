import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map, timeout } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { OrderReceipt, ReceiptPayment, ReceiptPaymentMethod } from '../../../shared/interfaces/order-receipt.interface';

const isDecimal = (v: unknown): boolean => typeof v === 'string' && /^\d+(\.\d{1,4})?$/.test(v);

const receiptPaymentMethods = new Set<ReceiptPaymentMethod>(['CASH', 'MANUAL_TRANSFER', 'DEBT']);

function decimalUnits(value: string): bigint {
  const [integer, fraction = ''] = value.split('.');
  return BigInt(integer + fraction.padEnd(4, '0'));
}

/** Preserve legacy absence, but never print a partial or inconsistent new allocation. */
function withVerifiedPayments(receipt: OrderReceipt): OrderReceipt {
  if (receipt.payments === undefined) return receipt;
  const raw: unknown = receipt.payments;
  if (!Array.isArray(raw) || raw.length > 2) throw new Error('INVALID_RECEIPT_PAYMENTS');
  const methods = new Set<ReceiptPaymentMethod>();
  const payments: ReceiptPayment[] = [];
  let total = 0n;
  for (const row of raw) {
    if (!row || typeof row !== 'object' || Array.isArray(row) ||
        !receiptPaymentMethods.has(row.method) || methods.has(row.method) ||
        !isDecimal(row.amount) || decimalUnits(row.amount) <= 0n) {
      throw new Error('INVALID_RECEIPT_PAYMENTS');
    }
    methods.add(row.method);
    total += decimalUnits(row.amount);
    // Explicitly omit reference even if a verified raw DTO carries one.
    payments.push({ method: row.method, amount: row.amount });
  }
  if (payments.length && total !== decimalUnits(receipt.totalAmount)) {
    throw new Error('INVALID_RECEIPT_PAYMENT_TOTAL');
  }
  return { ...receipt, payments };
}

/**
 * Strict decoder cho endpoint GET /api/v1/orders/{orderId}/own-receipt.
 * Tuân thủ tuyệt đối hợp đồng raw DTO theo WAVE_1_0B_OWN_API_CONTRACT.md:
 * - Phản hồi trả trực tiếp DTO, KHÔNG có wrapper { data: ... }.
 * - Nếu nhận { data: ... }, phát hiện Contract Drift và từ chối xử lý.
 * - Chỉ chấp nhận trạng thái PAID và phương thức CASH.
 * - Bảo toàn chuỗi số thập phân (decimal strings) cho tiền tệ, không tự tính lại.
 */
export function decodeOwnReceiptResponse(value: unknown, expectedOrderId: string): OrderReceipt {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new Error('MALFORMED_RECEIPT_RESPONSE: Phản hồi không phải là đối tượng JSON DTO hợp lệ');
  }
  const raw = value as Record<string, unknown>;
  if ('data' in raw) {
    throw new Error('CONTRACT_DRIFT_DETECTED: Endpoint own-receipt trả về bọc data không thuộc hợp đồng raw DTO');
  }
  const val = value as OrderReceipt;
  if (
    val.orderId !== expectedOrderId ||
    typeof val.storeId !== 'string' || !val.storeId ||
    typeof val.merchantId !== 'string' || !val.merchantId ||
    !isDecimal(val.totalAmount) ||
    val.status !== 'PAID' ||
    val.paymentMethod !== 'CASH' ||
    (val.currencyCode !== null && typeof val.currencyCode !== 'string') ||
    typeof val.soldAt !== 'string' || !val.soldAt ||
    !Array.isArray(val.items) ||
    val.items.some(
      (i) =>
        !i.orderItemId ||
        !i.name ||
        !isDecimal(i.unitPrice) ||
        !isDecimal(i.lineTotal) ||
        !isDecimal(i.quantity) ||
        (i.baseUnitPrice != null && !isDecimal(i.baseUnitPrice)) ||
        (i.lineDiscountTotal != null && !isDecimal(i.lineDiscountTotal)),
    ) ||
    !Array.isArray(val.warnings)
  ) {
    throw new Error('INVALID_RECEIPT_SNAPSHOT: Dữ liệu snapshot phiếu thu ngân không đúng schema hợp đồng');
  }
  return withVerifiedPayments(val);
}

/**
 * Strict decoder cho endpoint GET /api/v1/orders/{orderId}/receipt (dành cho Quản lý).
 * Backend OrderReceiptController trả về raw DTO OrderReceiptResponse trực tiếp.
 */
export function decodeManagerReceiptResponse(value: unknown, expectedOrderId: string): OrderReceipt {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new Error('MALFORMED_RECEIPT_RESPONSE: Phản hồi không phải là đối tượng JSON DTO hợp lệ');
  }
  const raw = value as Record<string, unknown>;
  if ('data' in raw) {
    throw new Error('CONTRACT_DRIFT_DETECTED: Endpoint receipt quản lý trả về bọc data không thuộc hợp đồng raw DTO');
  }
  const val = value as OrderReceipt;
  if (
    val.orderId !== expectedOrderId ||
    typeof val.storeId !== 'string' || !val.storeId ||
    !isDecimal(val.totalAmount) ||
    !Array.isArray(val.items) ||
    val.items.some(
      (i) =>
        !i.orderItemId ||
        !i.name ||
        !isDecimal(i.unitPrice) ||
        !isDecimal(i.lineTotal) ||
        !isDecimal(i.quantity) ||
        (i.baseUnitPrice != null && !isDecimal(i.baseUnitPrice)) ||
        (i.lineDiscountTotal != null && !isDecimal(i.lineDiscountTotal)),
    ) ||
    !Array.isArray(val.warnings)
  ) {
    throw new Error('INVALID_RECEIPT_SNAPSHOT: Dữ liệu snapshot phiếu quản lý không đúng schema');
  }
  return withVerifiedPayments(val);
}

@Injectable({ providedIn: 'root' })
export class OrderReceiptService {
  private readonly api = inject(ApiService);

  get(orderId: string): Observable<OrderReceipt> {
    return this.api
      .get<unknown>(`/api/v1/orders/${encodeURIComponent(orderId)}/receipt`)
      .pipe(
        timeout(20000),
        map((value) => decodeManagerReceiptResponse(value, orderId)),
      );
  }

  getOwnReceipt(orderId: string): Observable<OrderReceipt> {
    return this.api
      .get<unknown>(`/api/v1/orders/${encodeURIComponent(orderId)}/own-receipt`)
      .pipe(
        timeout(20000),
        map((value) => decodeOwnReceiptResponse(value, orderId)),
      );
  }
}
