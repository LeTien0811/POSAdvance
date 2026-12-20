import { Injectable, inject } from '@angular/core';
import { Observable, timeout } from 'rxjs';
import { ApiService } from '../../../../core/services/systems/api.service';
import {
  PosCartView, PosCheckoutRequest, PosCheckoutResult, PosCurrentCart,
  PosCustomerDetails, PosCustomerLookup, PosFrozenCart, PosResolvedCustomer,
} from './pos-cart.types';

/**
 * Lời gọi giỏ hàng server cho màn bán hàng mới (6B-1b), dùng lại
 * hợp đồng CartController hiện hữu. Mọi lệnh sửa gửi expectedVersion
 * mới nhất do trang đọc ngay trước khi gửi; Backend tính lại tiền.
 */
@Injectable({ providedIn: 'root' })
export class PosCartApi {
  private readonly api = inject(ApiService);

  current(storeId: string): Observable<PosCurrentCart> {
    return this.api.get<PosCurrentCart>('/api/v1/carts/current', { storeId });
  }

  get(cartId: string): Observable<PosCartView> {
    return this.api.get<PosCartView>(`/api/v1/carts/${encodeURIComponent(cartId)}`).pipe(timeout(20000));
  }

  lookupCustomer(storeId: string, customer: PosCustomerDetails): Observable<PosCustomerLookup> {
    return this.api.post<PosCustomerLookup>('/api/v1/pos/customers/lookup', { storeId, ...customer })
      .pipe(timeout(20000));
  }

  resolveCustomerForDebt(storeId: string, customer: PosCustomerDetails): Observable<PosResolvedCustomer> {
    return this.api.post<PosResolvedCustomer>('/api/v1/pos/customers/resolve-for-debt', { storeId, ...customer })
      .pipe(timeout(20000));
  }

  customer(cartId: string, expectedVersion: number, customerId: string | null): Observable<PosCartView> {
    return this.api.put<PosCartView>(`/api/v1/carts/${encodeURIComponent(cartId)}/customer`, { expectedVersion, customerId })
      .pipe(timeout(20000));
  }

  freeze(cartId: string, expectedVersion: number): Observable<PosFrozenCart> {
    return this.api.post<PosFrozenCart>(`/api/v1/carts/${encodeURIComponent(cartId)}/freeze`, { expectedVersion })
      .pipe(timeout(20000));
  }

  unfreeze(cartId: string, expectedVersion: number): Observable<PosCartView> {
    return this.api.post<PosCartView>(`/api/v1/carts/${encodeURIComponent(cartId)}/unfreeze`, { expectedVersion })
      .pipe(timeout(20000));
  }

  confirmedOrderSummary(orderId: string): Observable<{
    orderId: string; orderCode: string; storeId: string; merchantId: string;
    status: string; totalAmount: string; payments?: { method: string; amount: string }[];
  }> {
    // Chỉ đọc số liệu đã xác nhận khi khôi phục sau F5, không in biên nhận.
    return this.api.get<{
      orderId: string; orderCode: string; storeId: string; merchantId: string;
      status: string; totalAmount: string; payments?: { method: string; amount: string }[];
    }>(`/api/v1/orders/${encodeURIComponent(orderId)}/receipt`).pipe(timeout(20000));
  }

  checkout(cartId: string, body: PosCheckoutRequest): Observable<PosCheckoutResult> {
    return this.api.post<PosCheckoutResult>(`/api/v1/carts/${encodeURIComponent(cartId)}/checkout`, body).pipe(timeout(25000));
  }

  create(storeId: string, requestKey: string): Observable<PosCartView> {
    return this.api.post<PosCartView>('/api/v1/carts', { storeId, requestKey });
  }

  add(
    cartId: string,
    body: {
      expectedVersion: number;
      requestKey: string;
      productId: string;
      quantity: number;
      unitCode: string;
    },
  ): Observable<PosCartView> {
    return this.api.post<PosCartView>(`/api/v1/carts/${encodeURIComponent(cartId)}/items`, body);
  }

  quantity(
    cartId: string,
    lineId: string,
    body: { expectedVersion: number; quantity: number; unitCode: string },
  ): Observable<PosCartView> {
    return this.api.put<PosCartView>(
      `/api/v1/carts/${encodeURIComponent(cartId)}/items/${lineId}`,
      body,
    );
  }

  remove(
    cartId: string,
    lineId: string,
    expectedVersion: number,
  ): Observable<PosCartView> {
    return this.api.delete<PosCartView>(
      `/api/v1/carts/${encodeURIComponent(cartId)}/items/${lineId}?expectedVersion=${expectedVersion}`,
    );
  }

  cancel(cartId: string, expectedVersion: number): Observable<PosCartView> {
    return this.api.post<PosCartView>(`/api/v1/carts/${encodeURIComponent(cartId)}/cancel`, {
      expectedVersion,
    });
  }
}

/** Khóa chống trùng cho tạo giỏ/thêm món; giữ nguyên khi lệnh xếp hàng. */
export function newRequestKey(): string {
  const cryptoRef = globalThis.crypto;
  if (cryptoRef && typeof cryptoRef.randomUUID === 'function') {
    return cryptoRef.randomUUID();
  }
  return `pos-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}
