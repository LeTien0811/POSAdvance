import { TestBed, ComponentFixture } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { OrderReceiptComponent } from './order-receipt.component';
import { OrderReceiptService } from '../../../../../../core/services/orders/order-receipt.service';
import { ReceiptPrintService } from '../../../../../../core/services/orders/receipt-print.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { TEST_RECEIPT } from '../../../../../../shared/interfaces/order-receipt.fixture';
import { OrderReceipt } from '../../../../../../shared/interfaces/order-receipt.interface';

describe('Order receipt preview and printing', () => {
  let fixture: ComponentFixture<OrderReceiptComponent>;
  const store = signal('store');
  const userPerms = signal<string[]>([PERMISSIONS.ORDER.RECEIPT]);
  let get: ReturnType<typeof vi.fn>;
  let getOwnReceipt: ReturnType<typeof vi.fn>;
  let print: ReturnType<typeof vi.fn>;
  let mockAuth: {
    ready: ReturnType<typeof signal<boolean>>;
    can: ReturnType<typeof vi.fn>;
    context: { currentStoreId: typeof store };
  };

  beforeEach(() => {
    store.set('store');
    userPerms.set([PERMISSIONS.ORDER.RECEIPT]);
    get = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    getOwnReceipt = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    print = vi.fn();
    mockAuth = {
      ready: signal(true),
      can: vi.fn((perm: string) => userPerms().includes(perm)),
      context: { currentStoreId: store },
    };

    TestBed.configureTestingModule({
      imports: [OrderReceiptComponent],
      providers: [
        { provide: OrderReceiptService, useValue: { get, getOwnReceipt } },
        { provide: ReceiptPrintService, useValue: { print } },
        { provide: AuthorizationFacade, useValue: mockAuth },
      ],
    });
    fixture = TestBed.createComponent(OrderReceiptComponent);
    fixture.componentRef.setInput('orderId', 'order');
    fixture.componentRef.setInput('storeId', 'store');
    fixture.detectChanges();
  });

  it('shows server snapshot and prints either size without claiming completion', () => {
    const c = fixture.componentInstance;
    c.preview();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Giá lúc bán');
    expect(fixture.nativeElement.textContent).toContain('Không phải hóa đơn điện tử');
    c.width.set(58);
    c.print();
    expect(print.mock.calls[0][1]).toBe(58);
    c.width.set(80);
    c.print();
    expect(print.mock.calls[1][1]).toBe(80);
    expect(c.notice()).toContain('không xác nhận');
  });

  it('reports HTTP failure and permits retry without a fake success', () => {
    get.mockReturnValueOnce(throwError(() => new Error('403')));
    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).not.toBeNull();
    expect(c.receipt()).toBeNull();
    expect(c.loading()).toBe(false);
    c.preview();
    expect(c.receipt()?.totalAmount).toBe('32000');
  });

  it('displays explicit 403 message when backend denies receipt access', () => {
    get.mockReturnValueOnce(throwError(() => ({ status: 403 })));
    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('Từ chối truy cập (403)');
  });

  it('cannot request or print after permission is revoked', () => {
    const c = fixture.componentInstance;
    c.preview();
    fixture.detectChanges();
    userPerms.set([]);
    fixture.detectChanges();
    c.preview();
    c.print();
    expect(c.receipt()).toBeNull();
    expect(get).toHaveBeenCalledTimes(1);
    expect(print).not.toHaveBeenCalled();
  });

  it('discards delayed data on Store change', () => {
    const delayed = new Subject<OrderReceipt>();
    get.mockReturnValue(delayed);
    const c = fixture.componentInstance;
    c.preview();
    expect(c.loading()).toBe(true);
    store.set('foreign');
    fixture.detectChanges();
    delayed.next(TEST_RECEIPT);
    expect(c.receipt()).toBeNull();
    expect(c.loading()).toBe(false);
  });

  it('rejects a foreign Store response', () => {
    get.mockReturnValue(of({ ...TEST_RECEIPT, storeId: 'foreign' }));
    const c = fixture.componentInstance;
    c.preview();
    expect(c.receipt()).toBeNull();
    expect(c.error()).toContain('không thuộc');
  });

  it('handles browser print errors without claiming printed', () => {
    const c = fixture.componentInstance;
    c.preview();
    fixture.detectChanges();
    print.mockImplementation(() => {
      throw new Error('blocked');
    });
    c.print();
    expect(c.error()).toContain('không mở');
    expect(c.notice()).toBeNull();
  });

  // Wave 1.0B & Wave 1.1 Tests for Cashier Own Receipt Lifecycle & Error Handling
  it('cho phép thu ngân có ORDER_READ_OWN xem và in phiếu đơn của chính mình qua getOwnReceipt khi PAID + CASH', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    fixture.detectChanges();

    const c = fixture.componentInstance;
    expect(c.canViewReceipt()).toBe(true);

    c.preview();
    expect(getOwnReceipt).toHaveBeenCalledWith('order');
    expect(get).not.toHaveBeenCalled();
    expect(c.receipt()).toEqual(TEST_RECEIPT);

    // Render receipt template in DOM để populate content viewChild
    fixture.detectChanges();
    c.print();
    expect(print).toHaveBeenCalled();
  });

  it('routes own CASH receipt to own endpoint even when legacy receipt alias is also projected', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN, PERMISSIONS.ORDER.RECEIPT]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    fixture.detectChanges();
    fixture.componentInstance.preview();
    expect(getOwnReceipt).toHaveBeenCalledWith('order');
    expect(get).not.toHaveBeenCalled();
  });

  it('chặn thu ngân in phiếu khi trạng thái là FULFILLED hoặc COMPLETED và giải thích rõ chờ duyệt Owner', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'COMPLETED');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    fixture.detectChanges();

    const c = fixture.componentInstance;
    expect(c.canViewReceipt()).toBe(false);

    c.preview();
    expect(getOwnReceipt).not.toHaveBeenCalled();
    expect(c.error()).toContain('chờ phê duyệt mở rộng từ Chủ sở hữu (Owner)');
  });

  it('does not infer receipt access from payment confirmation alone', () => {
    userPerms.set([PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    fixture.detectChanges();
    expect(fixture.componentInstance.canViewReceipt()).toBe(false);
    fixture.componentInstance.preview();
    expect(getOwnReceipt).not.toHaveBeenCalled();
    expect(get).not.toHaveBeenCalled();
  });

  it('chặn thu ngân xem phiếu khi không phải đơn của chính mình (isOwnOrder false)', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', false);
    fixture.detectChanges();

    const c = fixture.componentInstance;
    expect(c.canViewReceipt()).toBe(false);

    c.preview();
    expect(getOwnReceipt).not.toHaveBeenCalled();
    expect(get).not.toHaveBeenCalled();
    expect(c.error()).toContain('Từ chối truy cập');
  });

  it('xử lý lỗi 409 khi đơn hàng chưa ở trạng thái PAID để in phiếu theo own-receipt contract', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    getOwnReceipt.mockReturnValueOnce(
      throwError(() => ({
        status: 409,
        error: { message: 'OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER' },
      })),
    );
    fixture.detectChanges();

    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('Đã thanh toán tiền mặt (PAID + CASH)');
    expect(c.receipt()).toBeNull();
  });

  it('xử lý lỗi 409 khi dữ liệu snapshot chưa hoàn chỉnh (RECEIPT_SNAPSHOT_INCOMPLETE)', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    getOwnReceipt.mockReturnValueOnce(
      throwError(() => ({
        status: 409,
        error: { message: 'RECEIPT_SNAPSHOT_INCOMPLETE' },
      })),
    );
    fixture.detectChanges();

    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('Dữ liệu snapshot của phiếu bán hàng chưa hoàn chỉnh');
    expect(c.receipt()).toBeNull();
  });

  it('xử lý lỗi 404 khi route candidate own-receipt chưa được triển khai trên backend', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    getOwnReceipt.mockReturnValueOnce(
      throwError(() => ({
        status: 404,
      })),
    );
    fixture.detectChanges();

    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('chưa sẵn sàng trên máy chủ (chờ triển khai route backend)');
    expect(c.receipt()).toBeNull();
  });

  it('xử lý lỗi 401 khi phiên làm việc hết hạn (kể cả khi body rỗng)', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    getOwnReceipt.mockReturnValueOnce(
      throwError(() => ({
        status: 401,
        error: null,
      })),
    );
    fixture.detectChanges();

    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('401 Unauthorized');
    expect(c.receipt()).toBeNull();
  });

  it('xử lý lỗi 403 khi backend từ chối truy cập own-receipt (OWN_ORDER_READ_ACCESS_DENIED)', () => {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'PAID');
    fixture.componentRef.setInput('paymentMethod', 'CASH');
    getOwnReceipt.mockReturnValueOnce(
      throwError(() => ({
        status: 403,
        error: { message: 'OWN_ORDER_READ_ACCESS_DENIED' },
      })),
    );
    fixture.detectChanges();

    const c = fixture.componentInstance;
    c.preview();
    expect(c.error()).toContain('Từ chối truy cập (403)');
    expect(c.receipt()).toBeNull();
  });

  it('định dạng chính xác LocalDateTime không offset mà không diễn giải sai thành UTC', () => {
    const c = fixture.componentInstance;
    // LocalDateTime không timezone offset từ backend
    expect(c.formatSoldAt('2026-11-18T09:00:00')).toBe('18/11/2026 09:00');
    expect(c.formatSoldAt('2026-05-04T14:30:15')).toBe('04/05/2026 14:30');
    // Chuỗi rỗng hoặc null
    expect(c.formatSoldAt(null)).toBe('');
    expect(c.formatSoldAt(undefined)).toBe('');
  });
});
