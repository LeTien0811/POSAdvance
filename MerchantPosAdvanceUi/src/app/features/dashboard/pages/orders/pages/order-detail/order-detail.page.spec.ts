import { TestBed, ComponentFixture } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of, Subject } from 'rxjs';
import { OrderDetailPage } from './order-detail.page';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { PosService } from '../../../../../../core/services/orders/pos.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS as P } from '../../../../../../core/authorization/permissions';
import { OrderResponse } from '../../../../../../shared/interfaces/order.interface';
import { OrderReceiptService } from '../../../../../../core/services/orders/order-receipt.service';

describe('Order detail permission and Store scope', () => {
  let fixture: ComponentFixture<OrderDetailPage>;
  let orders: {getOrder: ReturnType<typeof vi.fn>; getOwnOrder: ReturnType<typeof vi.fn>; confirmDirectPayment: ReturnType<typeof vi.fn>; cancelOrder: ReturnType<typeof vi.fn>};
  const storeId = signal('a');
  const subjectId = signal('user-cashier-1');
  const codes = signal<string[]>([P.ORDER.DIRECTORY]);
  const ready = signal(true);
  const order = (storeId = 'a', creator = 'user-cashier-1'): OrderResponse => ({
    id: 'order',
    storeId,
    orderCode: 'ORD-TEST',
    totalAmount: 6000,
    status: 'AWAITING_PAYMENT',
    paymentMethod: 'CASH',
    cashierKeycloakUserId: creator,
    createdAt: '2026-11-04T10:00:00Z',
    items: [],
  });
  beforeEach(() => {
    storeId.set('a');
    subjectId.set('user-cashier-1');
    codes.set([P.ORDER.DIRECTORY]);
    ready.set(true);
    orders = {
      getOrder: vi.fn().mockReturnValue(of(order())),
      getOwnOrder: vi.fn().mockReturnValue(of(order())),
      confirmDirectPayment: vi.fn().mockReturnValue(of({...order(), status: 'PAID'})),
      cancelOrder: vi.fn(),
    };
    TestBed.configureTestingModule({imports: [OrderDetailPage], providers: [provideRouter([]),
      {provide: ActivatedRoute, useValue: {paramMap: of(convertToParamMap({id: 'order'})), snapshot: {paramMap: convertToParamMap({id: 'order'})}}},
      {provide: OrderService, useValue: orders}, {provide: PosService, useValue: {attempt: signal(null), recordOrder: vi.fn()}},
      {provide: OrderReceiptService, useValue: {get: vi.fn(), getOwnReceipt: vi.fn()}},
      {provide: AuthorizationFacade, useValue: {ready, subjectId, membershipId: signal('mem-diff-999'), context: {currentStoreId: storeId}, can: (code: string) => ready() && codes().includes(code), canAccess: (p: { anyOf?: string[] }) => ready() && !!p.anyOf?.some((c) => codes().includes(c))}},
    ]});
    fixture = TestBed.createComponent(OrderDetailPage);
  });
  it('shows a readable current-Store order but refuses independent confirm/cancel actions', () => {
    fixture.detectChanges();
    expect(fixture.componentInstance.order()?.id).toBe('order');
    expect(fixture.nativeElement.textContent).toContain('ORD-TEST');
    expect(fixture.nativeElement.textContent).not.toContain('Xác nhận đã nhận tiền');
    fixture.componentInstance.confirm(); fixture.componentInstance.cancel();
    expect(orders.confirmDirectPayment).not.toHaveBeenCalled(); expect(orders.cancelOrder).not.toHaveBeenCalled();
  });
  it('permits confirmation with the actual independent Store-wide confirmation permission', () => {
    codes.set([P.ORDER.DIRECTORY, P.ORDER.PAYMENT_CONFIRM]); fixture.detectChanges();
    fixture.componentInstance.confirm();
    expect(orders.confirmDirectPayment).toHaveBeenCalledWith('order', 'CASH');
    expect(fixture.componentInstance.order()?.status).toBe('PAID');
  });
  it('permits Own-Order CASH confirmation when subjectId matches cashierKeycloakUserId even if membershipId differs', () => {
    codes.set([P.ORDER.DIRECTORY, P.ORDER.PAYMENT_CONFIRM_OWN]);
    fixture.detectChanges();
    expect(fixture.componentInstance.canConfirm()).toBe(true);
    fixture.componentInstance.confirm();
    expect(orders.confirmDirectPayment).toHaveBeenCalledWith('order', 'CASH');
  });
  it('denies Own-Order confirmation for an order created by another staff', () => {
    codes.set([P.ORDER.DIRECTORY, P.ORDER.PAYMENT_CONFIRM_OWN]);
    orders.getOrder.mockReturnValue(of(order('a', 'other-staff-sub')));
    fixture.detectChanges();
    expect(fixture.componentInstance.canConfirm()).toBe(false);
    fixture.componentInstance.confirm();
    expect(orders.confirmDirectPayment).not.toHaveBeenCalled();
  });
  it('never renders another Store order returned to an Owner deep link', () => {
    orders.getOrder.mockReturnValue(of(order('b'))); fixture.detectChanges();
    expect(fixture.componentInstance.order()).toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('ORD-TEST');
    expect(fixture.componentInstance.error()).toContain('cửa hàng khác');
  });
  it('clears data while permissions reload and drops the previous Store response', () => {
    const delayed = new Subject<OrderResponse>(); orders.getOrder.mockReturnValue(delayed); fixture.detectChanges();
    ready.set(false); storeId.set('b'); fixture.detectChanges();
    delayed.next(order()); delayed.complete();
    expect(fixture.componentInstance.order()).toBeNull();
    expect(orders.getOrder).toHaveBeenCalledTimes(1);
  });
  it('loads own order detail via /own when Store staff lacks ORDER_DIRECTORY', () => {
    codes.set([P.ORDER.POS_OPERATION, P.ORDER.PAYMENT_CONFIRM_OWN]);
    fixture.detectChanges();
    expect(orders.getOwnOrder).toHaveBeenCalledWith('order');
    expect(orders.getOrder).not.toHaveBeenCalled();
    expect(fixture.componentInstance.order()?.id).toBe('order');
    expect(fixture.componentInstance.canConfirm()).toBe(true);
  });
});
