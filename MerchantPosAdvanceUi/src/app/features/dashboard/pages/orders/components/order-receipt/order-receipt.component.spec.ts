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
  const membership = signal('member-a');
  const merchant = signal('merchant');
  const userPerms = signal<string[]>([PERMISSIONS.ORDER.RECEIPT]);
  let get: ReturnType<typeof vi.fn>;
  let getOwnReceipt: ReturnType<typeof vi.fn>;
  let print: ReturnType<typeof vi.fn>;
  let mockAuth: {
    ready: ReturnType<typeof signal<boolean>>;
    can: ReturnType<typeof vi.fn>;
    context: { currentStoreId: typeof store };
    membershipId: typeof membership; merchantId: typeof merchant; subjectId: () => string; membershipDomain: () => string;
  };

  beforeEach(() => {
    store.set('store');
    membership.set('member-a');
    merchant.set('merchant');
    userPerms.set([PERMISSIONS.ORDER.RECEIPT]);
    get = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    getOwnReceipt = vi.fn().mockReturnValue(of(TEST_RECEIPT));
    print = vi.fn();
    mockAuth = {
      ready: signal(true),
      can: vi.fn((perm: string) => userPerms().includes(perm)),
      context: { currentStoreId: store },
      membershipId: membership, merchantId: merchant, subjectId: () => 'cashier', membershipDomain: () => 'STORE',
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

  it('formats exact decimals without guessing currency, and prints only the receipt paper', () => {
    const c = fixture.componentInstance;
    const provenance = 'Tên và đầu/cuối phiếu dùng cấu hình cửa hàng hiện tại; chưa có snapshot pháp nhân lúc bán.';
    const warning = 'Đã ghi nhận thanh toán; xuất kho chưa hoàn thành, cần đối soát.';
    const item = { ...TEST_RECEIPT.items[0], quantity: '1.0000', unit: 'PIECE',
      unitPrice: '110000.0000', lineTotal: '110000.0000' };
    get.mockReturnValueOnce(of({ ...TEST_RECEIPT, currencyCode: 'VND', items: [item], warnings: [provenance, warning] }));
    expect(c.formatQuantity('2.2500', 'PIECE')).toBe('2,25 cái');
    expect(c.formatMoney('110000.1275', null)).toBe('110.000,1275');
    expect(c.formatMoney('110000.1275', 'USD')).toBe('110.000,1275 USD');
    c.preview();
    fixture.detectChanges();
    c.print();
    const paper = print.mock.calls[0][0] as HTMLElement;
    expect(paper.textContent).toContain('1 cái × 110.000 ₫ = 110.000 ₫');
    expect(paper.textContent).toContain(warning);
    expect(paper.textContent).not.toContain(provenance);
    expect(paper.textContent).not.toContain('Khổ giấy in');
    expect(paper.querySelector('button')).toBeNull();
    expect(paper.style.width).toBe('');
    expect(c.receipt()?.warnings).toEqual([provenance, warning]);
    c.closePreview();
    c.print();
    expect(print).toHaveBeenCalledTimes(1);
  });

  it('prints saved seller turnover VAT separately without changing the customer payable', () => {
    get.mockReturnValueOnce(of({ ...TEST_RECEIPT, totalAmount: '110000', currencyCode: 'VND',
      taxCalculationMethod: 'DIRECT_METHOD', taxDisclosure: 'DIRECT_TURNOVER_RECORDED', directTurnoverVatAmount: '1100',
      vatAmount: '0',
    }));
    const c = fixture.componentInstance;
    c.preview();
    fixture.detectChanges();
    c.print();
    const paper = print.mock.calls[0][0] as HTMLElement;
    expect(paper.textContent).toContain('Thuế GTGT của bên bán ghi nhận lúc bán: 1.100 ₫');
    expect(paper.textContent).toContain('Tổng tiền: 110.000 ₫');
    expect(paper.textContent).not.toContain('VAT tại thời điểm bán: 0');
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

  function setupCanonical() {
    userPerms.set([PERMISSIONS.ORDER.READ_OWN]);
    fixture.componentRef.setInput('isOwnOrder', true);
    fixture.componentRef.setInput('orderStatus', 'COMPLETED');
    fixture.componentRef.setInput('canonicalPos', true);
    fixture.detectChanges();
  }
  const mixed: OrderReceipt = { ...TEST_RECEIPT, status: 'COMPLETED', currencyCode: 'VND',
    totalAmount: '110000.0000', payments: [{ method: 'CASH', amount: '60000.0000' },
      { method: 'DEBT', amount: '50000.0000' }] };

  it('takes POS split only from canonical server endpoint, prints 80mm, and uses historical labels', () => {
    setupCanonical();
    get.mockReturnValue(of(mixed));
    fixture.componentInstance.preview();
    fixture.detectChanges();
    expect(get).toHaveBeenCalledWith('order');
    expect(getOwnReceipt).not.toHaveBeenCalled();
    const text = fixture.nativeElement.querySelector('.receipt').textContent as string;
    expect(text).toContain('Đã thu lúc bán · Tiền mặt: 60.000 ₫');
    expect(text).toContain('Ghi nợ lúc bán: 50.000 ₫');
    expect(text).toContain('Tổng tiền: 110.000 ₫');
    expect(text).toContain('không phải số dư nợ hiện tại');
    fixture.componentInstance.print();
    expect(print.mock.calls[0][1]).toBe(80);
  });

  it('ignores an async response if membership changed even within the same Store', () => {
    setupCanonical();
    const delayed = new Subject<OrderReceipt>();
    get.mockReturnValue(delayed);
    const c = fixture.componentInstance;
    c.preview();
    membership.set('member-b');
    delayed.next(mixed);
    expect(c.visibleReceipt()).toBeNull();
    fixture.detectChanges();
    expect(c.receipt()).toBeNull();
    c.print();
    expect(print).not.toHaveBeenCalled();
  });

  it('blocks a merchant mismatch, payment-only privilege, and printing after scope changes', () => {
    setupCanonical();
    const c = fixture.componentInstance;
    get.mockReturnValueOnce(of({ ...mixed, merchantId: 'wrong-merchant' }));
    c.preview();
    expect(c.visibleReceipt()).toBeNull();
    userPerms.set([PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN]);
    fixture.detectChanges();
    c.preview();
    expect(get).toHaveBeenCalledTimes(1);
    expect(c.canViewReceipt()).toBe(false);
  });

  it('does not infer collection for missing legacy lines and shows completed zero explicitly', () => {
    setupCanonical();
    const c = fixture.componentInstance;
    get.mockReturnValueOnce(of({ ...mixed, payments: undefined }))
      .mockReturnValueOnce(of({ ...mixed, payments: [], totalAmount: '0.0000' }));
    c.preview(); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.receipt').textContent).toContain('Chưa có dữ liệu phân bổ');
    expect(fixture.nativeElement.querySelector('.receipt').textContent).not.toContain('Đã thu lúc bán');
    c.preview(); fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.receipt').textContent).toContain('không phát sinh khoản thu hoặc ghi nợ');
  });
});
