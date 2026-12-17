import { Injectable, inject, signal } from '@angular/core';
import { HttpHeaders } from '@angular/common/http';
import { CreateOrderRequest, OrderResponse, OwnOrderPaymentStatusResponse } from '../../../shared/interfaces/order.interface';
import { Observable } from 'rxjs';
import { map, tap, timeout } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';

const isDecimalString = (v: unknown): boolean => typeof v === 'string' && /^\d+(\.\d{1,4})?$/.test(v);

/**
 * Strict decoder cho endpoint GET /api/v1/orders/{orderId}/own-payment-status.
 * Tuân thủ tuyệt đối hợp đồng raw DTO theo WAVE_1_0B_OWN_API_CONTRACT.md:
 * - Trả trực tiếp DTO, KHÔNG có wrapper { data: ... }.
 * - Từ chối wrapper và phát hiện Contract Drift.
 * - Kiểm tra nghiêm ngặt orderId, storeId, cashierKeycloakUserId, orderStatus, paymentMethod=CASH, totalAmount decimal, evidenceSource=PERSISTED_ORDER.
 * - currencyCode có thể là string hoặc null (không tự suy đoán VND).
 */
export function decodeOwnPaymentStatusResponse(
  value: unknown,
  expectedOrderId: string,
): OwnOrderPaymentStatusResponse {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new Error('MALFORMED_PAYMENT_STATUS_RESPONSE: Phản hồi không phải đối tượng JSON DTO hợp lệ');
  }
  const raw = value as Record<string, unknown>;
  if ('data' in raw) {
    throw new Error('CONTRACT_DRIFT_DETECTED: Endpoint own-payment-status trả về bọc data không thuộc hợp đồng raw DTO');
  }
  const statusRes = value as OwnOrderPaymentStatusResponse;
  if (
    statusRes.orderId !== expectedOrderId ||
    typeof statusRes.storeId !== 'string' || !statusRes.storeId ||
    typeof statusRes.cashierKeycloakUserId !== 'string' || !statusRes.cashierKeycloakUserId ||
    typeof statusRes.orderStatus !== 'string' || !statusRes.orderStatus ||
    statusRes.paymentMethod !== 'CASH' ||
    !isDecimalString(statusRes.totalAmount) ||
    statusRes.evidenceSource !== 'PERSISTED_ORDER' ||
    (statusRes.currencyCode !== null && typeof statusRes.currencyCode !== 'string') ||
    typeof statusRes.observedAt !== 'string' || !statusRes.observedAt
  ) {
    throw new Error('INVALID_OWN_PAYMENT_STATUS_RESPONSE: Dữ liệu trạng thái thanh toán không đúng schema hợp đồng');
  }
  return statusRes;
}

@Injectable({
  providedIn: 'root',
})
export class OrderService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly _orders = signal<OrderResponse[]>([]);
  private readonly _totalRecords = signal<number>(0);
  private readonly _isLoading = signal<boolean>(false);

  public readonly orders = this._orders.asReadonly();
  public readonly totalRecords = this._totalRecords.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();

  public getOrder(orderId: string): Observable<OrderResponse> {
    return this.apiService.get<OrderResponse>(`/api/v1/orders/${encodeURIComponent(orderId)}`).pipe(timeout(20000));
  }

  // Khôi phục regression: chi tiết đơn của chính thu ngân (không cần ORDER_DIRECTORY).
  public getOwnOrder(orderId: string): Observable<OrderResponse> {
    return this.apiService.get<any>(`/api/v1/orders/${encodeURIComponent(orderId)}/own`).pipe(
      timeout(20000),
      map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res) as OrderResponse),
    );
  }

  // Danh sách đơn của chính thu ngân, cùng cơ chế signal như fetchOrders.
  public fetchOwnOrders(params?: Record<string, any>): Observable<OrderResponse[]> {
    this._orders.set([]); this._totalRecords.set(0); this._isLoading.set(true);
    return this.apiService.get<any>('/api/v1/orders/own', params).pipe(
      timeout(20000),
      map((res) => {
        const total = res?.totalElements ?? res?.data?.totalElements;
        if (total !== undefined) this._totalRecords.set(Number(total) || 0);
        return PrimeTableAdapter.extractArray<OrderResponse>(res);
      }),
      tap({
        next: (items) => { this._orders.set(items); this._isLoading.set(false); },
        error: (err) => { this.logger.error('Lỗi khi fetchOwnOrders:', err?.message || err?.status); this.clear(); },
      }),
    );
  }

  // Xóa trạng thái danh sách khi đổi ngữ cảnh/đăng xuất, tránh hiện đơn của ngữ cảnh cũ.
  public clear(): void {
    this._orders.set([]); this._totalRecords.set(0); this._isLoading.set(false);
  }

  public getOwnPaymentStatus(orderId: string): Observable<OwnOrderPaymentStatusResponse> {
    return this.apiService
      .get<unknown>(`/api/v1/orders/${encodeURIComponent(orderId)}/own-payment-status`)
      .pipe(
        timeout(20000),
        map((res) => decodeOwnPaymentStatusResponse(res, orderId)),
        tap({
          next: (statusRes) => {
            this._orders.update((orders) => {
              const list = Array.isArray(orders) ? orders : [];
              return list.map((o) =>
                o.id === orderId
                  ? {
                      ...o,
                      status: statusRes.orderStatus,
                      totalAmount: Number(statusRes.totalAmount) || o.totalAmount,
                      totalAmountString: statusRes.totalAmount,
                      currencyCode: statusRes.currencyCode,
                      paymentMethod: statusRes.paymentMethod || o.paymentMethod,
                    }
                  : o,
              );
            });
          },
        }),
      );
  }

  public fetchOrders(params?: Record<string, any>): Observable<OrderResponse[]> {
    this._orders.set([]);
    this._totalRecords.set(0);
    this._isLoading.set(true);
    return this.apiService.get<any>('/api/v1/orders/', params).pipe(
      timeout(20000),
      map((res) => {
        if (res && typeof res === 'object' && 'totalElements' in res) {
          this._totalRecords.set(Number(res.totalElements) || 0);
        } else if (res && typeof res === 'object' && 'data' in res && res.data && 'totalElements' in res.data) {
          this._totalRecords.set(Number(res.data.totalElements) || 0);
        }
        return PrimeTableAdapter.extractArray<OrderResponse>(res);
      }),
      tap({
        next: (items) => {
          this._orders.set(items);
          this._isLoading.set(false);
        },
        error: (err) => {
          this.logger.error('Lỗi khi fetchOrders:', err?.message || err?.status || 'Unknown error');
          this._orders.set([]);
          this._totalRecords.set(0);
          this._isLoading.set(false);
        },
      }),
    );
  }

  public createOrder(payload: CreateOrderRequest, idempotencyKey?: string): Observable<OrderResponse> {
    this._isLoading.set(true);
    let httpHeaders: HttpHeaders | undefined = undefined;
    if (idempotencyKey) {
      httpHeaders = new HttpHeaders().set('Idempotency-Key', idempotencyKey);
    }
    return this.apiService.post<any>('/api/v1/orders/', payload, httpHeaders).pipe(
      timeout(30000),
      map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res) as OrderResponse),
      tap({
        next: (newOrder) => {
          if (newOrder) {
            this._orders.update((orders) => {
              const list = Array.isArray(orders) ? orders : [];
              return [newOrder, ...list];
            });
            this._totalRecords.update((c) => c + 1);
          }
          this._isLoading.set(false);
        },
        error: () => {
          this._isLoading.set(false);
        },
      }),
    );
  }

  public confirmDirectPayment(orderId: string, paymentMethod: string, moneyAccountId?: string): Observable<OrderResponse> {
    this._isLoading.set(true);
    return this.apiService
      .post<any>(`/api/v1/orders/${orderId}/confirm-direct-payment`, { paymentMethod, moneyAccountId: moneyAccountId || undefined })
      .pipe(
        timeout(30000),
        map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res) as OrderResponse),
        tap({
          next: (updatedOrder) => {
            if (updatedOrder) {
              this._orders.update((orders) => {
                const list = Array.isArray(orders) ? orders : [];
                return list.map((o) => (o.id === orderId ? updatedOrder : o));
              });
            }
            this._isLoading.set(false);
          },
          error: () => {
            this._isLoading.set(false);
          },
        }),
      );
  }

  public cancelOrder(orderId: string, reason?: string): Observable<OrderResponse> {
    this._isLoading.set(true);
    return this.apiService
      .post<any>(`/api/v1/orders/${orderId}/cancel`, { reason: reason || 'Customer request' })
      .pipe(
        timeout(30000),
        map((res) => (res && typeof res === 'object' && 'data' in res ? res.data : res) as OrderResponse),
        tap({
          next: (updatedOrder) => {
            if (updatedOrder) {
              this._orders.update((orders) => {
                const list = Array.isArray(orders) ? orders : [];
                return list.map((o) => (o.id === orderId ? updatedOrder : o));
              });
            }
            this._isLoading.set(false);
          },
          error: () => {
            this._isLoading.set(false);
          },
        }),
      );
  }
}
