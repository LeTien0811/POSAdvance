import { signal } from '@angular/core';
import { AuthService } from '../merchants/auth.service';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { PosService } from './pos.service';
import { OrderService } from './order.service';
import { ApiService } from '../systems/api.service';

describe('POS checkout safety', () => {
  let orders: { createOrder: ReturnType<typeof vi.fn> };
  let api: { get: ReturnType<typeof vi.fn>; post: ReturnType<typeof vi.fn> };
  const identity = signal('owner@test');
  const payload = { storeId: 'store-a', paymentMethod: 'CASH', items: [{ variantId: 'merchant-product', quantity: 1 }] };
  beforeEach(() => {
    sessionStorage.clear(); identity.set('owner@test');
    orders = { createOrder: vi.fn().mockReturnValue(throwError(() => new Error('lost response'))) };
    api = { get: vi.fn(), post: vi.fn() };
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: { sessionIdentity: identity } }, PosService, { provide: OrderService, useValue: orders }, { provide: ApiService, useValue: api }] });
  });
  it('retries a lost response with the same key and immutable original payload', () => {
    const service = TestBed.inject(PosService);
    service.checkout(payload).subscribe({ error: () => undefined });
    service.checkout({ ...payload, storeId: 'store-b' }).subscribe({ error: () => undefined });
    expect(orders.createOrder.mock.calls[1][1]).toBe(orders.createOrder.mock.calls[0][1]);
    expect(orders.createOrder.mock.calls[1][0].storeId).toBe('store-a');
  });
  it('restores the pending request after page reload and cannot clear an unresolved sale', () => {
    const service = TestBed.inject(PosService);
    service.checkout(payload).subscribe({ error: () => undefined });
    const key = service.attempt()!.key;
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [{ provide: AuthService, useValue: { sessionIdentity: identity } }, PosService, { provide: OrderService, useValue: orders }, { provide: ApiService, useValue: api }] });
    const restored = TestBed.inject(PosService);
    expect(restored.attempt()!.key).toBe(key);
    restored.finish();
    expect(restored.attempt()).not.toBeNull();
  });
  it('never turns an invalid price into a zero-priced sellable product', () => {
    api.get.mockReturnValue(of({ data: { content: [{ storeId: 'store-a', isSellable: true, isAvailableAtStore: true, currencyCode: 'VND', effectiveDisplayPrice: null }], totalElements: 1 } }));
    let rejected = false;
    TestBed.inject(PosService).getProducts('store-a', '', 0).subscribe({ error: () => rejected = true });
    expect(rejected).toBe(true);
  });
  it('rejects a product from a different store', () => {
    api.get.mockReturnValue(of({ data: { content: [{ storeId: 'store-b', isSellable: true, isAvailableAtStore: true, currencyCode: 'VND', effectiveDisplayPrice: 10000 }], totalElements: 1 } }));
    let rejected = false;
    TestBed.inject(PosService).getProducts('store-a', '', 0).subscribe({ error: () => rejected = true });
    expect(rejected).toBe(true);
  });
  it('cannot abandon an unknown checkout result', () => {
    const service = TestBed.inject(PosService);
    service.checkout(payload).subscribe({ error: () => undefined });
    api.post.mockReturnValue(of({ status: 'UNKNOWN', orderId: null, canDiscard: false }));
    service.inspectCheckout().subscribe();
    service.discardFailed();
    expect(service.attempt()).not.toBeNull();
  });
  it('allows a new sale only after backend confirms FAILED without an Order', () => {
    const service = TestBed.inject(PosService);
    service.checkout(payload).subscribe({ error: () => undefined });
    api.post.mockReturnValue(of({ status: 'FAILED', orderId: null, canDiscard: true }));
    service.inspectCheckout().subscribe();
    service.discardFailed();
    expect(service.attempt()).toBeNull();
  });
  it('does not reuse another user checkout or accept their delayed response', () => {
    const service = TestBed.inject(PosService);
    service.checkout(payload).subscribe({ error: () => undefined });
    const firstKey = service.attempt()!.key;
    identity.set('staff@test');
    service.checkout({ ...payload, storeId: 'store-b' }).subscribe({ error: () => undefined });
    expect(service.attempt()!.key).not.toBe(firstKey);
    expect(service.attempt()!.payload.storeId).toBe('store-b');
    identity.set('owner@test');
    service.checkout(payload).subscribe({ error: () => undefined });
    expect(service.attempt()!.key).toBe(firstKey);
  });

});
