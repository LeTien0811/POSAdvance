import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../../../../core/services/systems/api.service';
import { PosCartView, PosCurrentCart } from './pos-cart.types';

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
    return this.api.post<PosCartView>(`/api/v1/carts/${cartId}/items`, body);
  }

  quantity(
    cartId: string,
    lineId: string,
    body: { expectedVersion: number; quantity: number; unitCode: string },
  ): Observable<PosCartView> {
    return this.api.put<PosCartView>(
      `/api/v1/carts/${cartId}/items/${lineId}`,
      body,
    );
  }

  remove(
    cartId: string,
    lineId: string,
    expectedVersion: number,
  ): Observable<PosCartView> {
    return this.api.delete<PosCartView>(
      `/api/v1/carts/${cartId}/items/${lineId}?expectedVersion=${expectedVersion}`,
    );
  }

  cancel(cartId: string, expectedVersion: number): Observable<PosCartView> {
    return this.api.post<PosCartView>(`/api/v1/carts/${cartId}/cancel`, {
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
