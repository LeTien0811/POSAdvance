import type { PosCheckoutRequest } from './pos-cart.types';

export interface PosAttempt {
  readonly cartId: string;
  readonly orderId: string;
  readonly preparationId: string;
  readonly version: number;
}

export interface PosPendingAttempt extends PosAttempt {
  readonly body?: PosCheckoutRequest;
}

function attemptKey(context: string): string {
  return `pos-checkout-pending:${context}`;
}

/** Chỉ lưu tham chiếu opaque trong tab; không lưu khách, số tiền hay mã giao dịch. */
export function savePosAttempt(context: string, attempt: PosAttempt): boolean {
  try {
    const { cartId, orderId, preparationId, version } = attempt;
    sessionStorage.setItem(attemptKey(context), JSON.stringify({ cartId, orderId, preparationId, version }));
    return true;
  } catch {
    return false;
  }
}

export function readPosAttempt(context: string): PosAttempt | null {
  try {
    const data = JSON.parse(sessionStorage.getItem(attemptKey(context)) ?? 'null');
    if (data && typeof data.cartId === 'string' && typeof data.orderId === 'string'
        && typeof data.preparationId === 'string' && Number.isSafeInteger(data.version) && data.version > 0) {
      return { cartId: data.cartId, orderId: data.orderId, preparationId: data.preparationId, version: data.version };
    }
  } catch {
    // Không tin lưu trữ trên trình duyệt.
  }
  return null;
}

export function clearPosAttempt(context: string): void {
  try {
    sessionStorage.removeItem(attemptKey(context));
  } catch {
    // Lần mở sau nếu vẫn còn tham chiếu thì chỉ đọc lại trạng thái từ máy chủ.
  }
}
