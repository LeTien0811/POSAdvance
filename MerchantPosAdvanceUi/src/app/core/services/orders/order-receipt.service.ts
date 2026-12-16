import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { map, timeout } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { OrderReceipt } from '../../../shared/interfaces/order-receipt.interface';

const isDecimal = (v: unknown): boolean => typeof v === 'string' && /^\d+(\.\d{1,4})?$/.test(v);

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
  return val;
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
  return val;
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
