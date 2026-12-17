import { AuthService } from '../merchants/auth.service';
import { Injectable, inject, signal, effect, untracked } from '@angular/core';
import { map, tap, timeout } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { OrderService } from './order.service';
import { CheckoutAttempt, CheckoutAttemptStatus, CreateOrderRequest, OrderResponse } from '../../../shared/interfaces/order.interface';

const ATTEMPT_STORAGE_KEY = 'posadvance_checkout_attempt';
export interface PosSellingUnit { unitCode: string; displayName: string; symbol: string; conversionFactor: number; isBaseUnit: boolean; allowFractional: boolean; decimalPrecision: number; effectivePrice: number | null; currencyCode: string | null; priceConfigured: boolean; conversionId: string | null; conversionVersion: number | null; }
export interface PosProductDto { productId: string; productName: string; sku: string | null; unitCode: string | null; categoryId: string | null; categoryName: string | null; storeId: string; productStatus: string; effectivePrice: number | null; currencyCode: string | null; restrictedStoreId: string | null; productKind: string | null; trackInventory: boolean | null; vatClassification: string | null; sellingUnits: PosSellingUnit[] | null; }
/** Operational POS product: trackInventory remains the product attribute, not Store policy. */
export interface PosProduct extends PosProductDto { name: string; effectivePrice: number; currencyCode: string; effectiveDisplayPrice: number; sellingUnits: PosSellingUnit[]; }
interface PosProductPage { content: PosProductDto[]; totalElements: number; }
interface ApiResponse<T> { success: boolean; message?: string; data: T; errorCode?: string | null; }

@Injectable({ providedIn: 'root' })
export class PosService {
  private readonly auth = inject(AuthService);
  private attemptIdentity = this.resolveIdentity();
  private resolveIdentity(): string {
    return this.auth.workspaceContextKey?.() || this.auth.sessionIdentity();
  }
  private storageKey() { return `${ATTEMPT_STORAGE_KEY}:${this.attemptIdentity}`; }
  private readonly api = inject(ApiService);
  private readonly orders = inject(OrderService);
  readonly attempt = signal<CheckoutAttempt | null>(this.restore());
  readonly resolution = signal<CheckoutAttemptStatus | null>(null);

  constructor() { effect(() => { this.resolveIdentity(); untracked(() => this.synchronizeIdentity()); }); }
  private synchronizeIdentity() {
    const identity = this.resolveIdentity();
    if (identity !== this.attemptIdentity) { this.attemptIdentity = identity; this.attempt.set(this.restore()); this.resolution.set(null); }
  }

  inspectCheckout() {
    this.synchronizeIdentity();
    const identity = this.attemptIdentity;
    const attempt = this.attempt();
    if (!attempt) throw new Error('NO_CHECKOUT_ATTEMPT');
    return this.api.post<CheckoutAttemptStatus>('/api/v1/orders/checkout-status', attempt.payload)
      .pipe(timeout(20000), tap(result => { if (identity === this.resolveIdentity()) this.resolution.set(result); }));
  }

  discardFailed(): void {
    if (this.resolution()?.canDiscard !== true || this.resolution()?.status !== 'FAILED') return;
    sessionStorage.removeItem(this.storageKey());
    this.attempt.set(null);
    this.resolution.set(null);
  }

  /** DEC-QA-17: POS lookup riêng ORDER_CREATE, DTO tối thiểu. */
  getProducts(storeId: string, keyword: string, page: number) {
    return this.api.get<ApiResponse<PosProductPage>>('/api/v1/pricing-management/pos-products',
      { storeId, keyword: keyword || undefined, page, size: 20 })
      .pipe(timeout(20000), map((response) => {
        const data = response?.data;
        if (response?.success !== true || !data || !Array.isArray(data.content)) {
          throw new Error('INVALID_POS_PRODUCTS_RESPONSE');
        }
        const rows = data.content;
        const sellable: PosProduct[] = rows.flatMap((r) =>
          r.productStatus === 'ACTIVE' && r.effectivePrice != null && r.currencyCode != null
            ? [{ ...r, name: r.productName, effectivePrice: r.effectivePrice, currencyCode: r.currencyCode, effectiveDisplayPrice: r.effectivePrice, sellingUnits: r.sellingUnits ?? [] }]
            : []);
        if (sellable.some((p) => p.storeId !== storeId ||
          (p.restrictedStoreId && p.restrictedStoreId !== storeId) ||
          p.currencyCode !== 'VND' ||
          !Number.isSafeInteger(p.effectiveDisplayPrice) || p.effectiveDisplayPrice <= 0)) {
          throw new Error('INVALID_SELLING_PRICE_OR_STORE');
        }
        return { content: sellable, totalElements: data.totalElements ?? sellable.length };
      }));
  }

  checkout(payload: CreateOrderRequest) {
    this.synchronizeIdentity();
    const identity = this.attemptIdentity;
    this.resolution.set(null);
    let attempt = this.attempt();
    if (!attempt) {
      attempt = { key: crypto.randomUUID(), payload: { ...payload, items: payload.items.map(item => ({ ...item })) } };
      attempt.payload.idempotencyKey = attempt.key;
      this.save(attempt); // Persist before HTTP; a lost response must retain the original payload and key.
    }
    const key = attempt.key;
    return this.orders.createOrder(attempt.payload, key).pipe(timeout(30000), tap(order => {
      if (identity === this.resolveIdentity() && this.attempt()?.key === key) {
        if (!Number.isSafeInteger(order?.totalAmount)) throw new Error('INVALID_ORDER_RESPONSE');
        this.recordOrder(order);
      }
    }));
  }

  recordOrder(order: OrderResponse): void {
    if (!order?.id || !Number.isFinite(order.totalAmount) || order.totalAmount < 0 || order.totalAmount > Number.MAX_SAFE_INTEGER) {
      throw new Error('INVALID_ORDER_RESPONSE');
    }
    const attempt = this.attempt();
    if (this.attemptIdentity !== this.resolveIdentity() || !attempt ||
        order.storeId !== attempt.payload.storeId || (attempt.order && attempt.order.id !== order.id)) {
      throw new Error('INVALID_ORDER_CONTEXT');
    }
    this.save({ ...attempt, order });
  }

  /** Persist before sending cash confirmation; a reload must not unlock an uncertain payment. */
  setCashConfirmationPending(orderId: string, pending: boolean, accountId?: string): boolean {
    const attempt = this.attempt();
    if (this.attemptIdentity !== this.resolveIdentity() || !attempt || attempt.order?.id !== orderId) return false;
    if (pending && (!accountId || (attempt.cashConfirmationAccountId && attempt.cashConfirmationAccountId !== accountId))) return false;
    this.save({ ...attempt, cashConfirmationPending: pending,
      cashConfirmationAccountId: pending ? accountId : attempt.order.status === 'AWAITING_PAYMENT' ? attempt.cashConfirmationAccountId : undefined });
    return true;
  }

  finish(): void {
    const status = this.attempt()?.order?.status;
    if (this.attempt()?.cashConfirmationPending || !status || !['PAID', 'FULFILLED', 'COMPLETED', 'CANCELLED', 'EXPIRED', 'FAILED'].includes(status)) return;
    sessionStorage.removeItem(this.storageKey());
    this.attempt.set(null);
  }

  /**
   * Lưu tạm đơn hàng đang AWAITING_PAYMENT để giải phóng quầy POS cho khách tiếp theo.
   * Xóa attempt tích cực khỏi quầy thu ngân mà không làm thay đổi trạng thái Order trên backend.
   */
  park(): void {
    if (this.attempt()?.cashConfirmationPending || this.attempt()?.order?.status !== 'AWAITING_PAYMENT') return;
    sessionStorage.removeItem(this.storageKey());
    this.attempt.set(null);
    this.resolution.set(null);
  }

  /**
   * Khôi phục đơn hàng đã tạm giữ để kiểm tra hoặc xác nhận thanh toán tại quầy.
   */
  resume(order: OrderResponse, storeId: string): void {
    if (this.attempt()) throw new Error('CHECKOUT_ALREADY_ACTIVE');
    if (order.storeId !== storeId || order.status !== 'AWAITING_PAYMENT') throw new Error('INVALID_ORDER_CONTEXT');
    const key = crypto.randomUUID();
    const attempt: CheckoutAttempt = {
      key,
      payload: {
        storeId,
        paymentMethod: order.paymentMethod,
        items: [],
        idempotencyKey: key,
      },
      order,
    };
    this.save(attempt);
  }

  /** Xóa state hiển thị giao dịch khỏi bộ nhớ khi nhân viên ngoài ca hoặc mất quyền. */
  clearTransientState(): void {
    this.attempt.set(null);
    this.resolution.set(null);
  }

  /** Xóa dữ liệu attempt trong sessionStorage khi ca đã đóng hẳn (CLOSED) hoặc đăng xuất. */
  clearClosedStorage(): void {
    try {
      sessionStorage.removeItem(this.storageKey());
    } catch {
      /* Bỏ qua nếu storage bị khóa. */
    }
    this.clearTransientState();
  }

  private save(attempt: CheckoutAttempt): void {
    sessionStorage.setItem(this.storageKey(), JSON.stringify(attempt));
    this.attempt.set(attempt);
    this.resolution.set(null);
  }

  private restore(): CheckoutAttempt | null {
    try {
      const raw = sessionStorage.getItem(this.storageKey());
      if (!raw) return null;
      const attempt = JSON.parse(raw) as CheckoutAttempt;
      return attempt.key && attempt.payload?.storeId && attempt.payload.idempotencyKey === attempt.key &&
        Array.isArray(attempt.payload.items) ? attempt : null;
    } catch {
      return null;
    }
  }
}
