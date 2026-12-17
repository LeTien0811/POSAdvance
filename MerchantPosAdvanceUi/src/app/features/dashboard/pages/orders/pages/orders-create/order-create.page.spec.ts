import { TestBed, ComponentFixture } from '@angular/core/testing';
import { signal } from '@angular/core';
import { provideRouter } from '@angular/router';
import { HttpErrorResponse } from '@angular/common/http';
import { of, Subject, throwError } from 'rxjs';
import { OrderCreatePage } from './order-create.page';
import { OrderService } from '../../../../../../core/services/orders/order.service';
import { PosProduct, PosService } from '../../../../../../core/services/orders/pos.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { CheckoutAttempt } from '../../../../../../shared/interfaces/order.interface';
import { MoneyService, PosCashAccount } from '../../../../../../core/services/finance/money.service';
import { CustomersService } from '../../../../../../core/services/customers/customers.service';
import { OrderReceiptService } from '../../../../../../core/services/orders/order-receipt.service';
import { ReceiptPrintService } from '../../../../../../core/services/orders/receipt-print.service';

describe('OrderCreatePage', () => {
  let fixture: ComponentFixture<OrderCreatePage>;
  let component: OrderCreatePage;
  let mockPosService: {
    attempt: ReturnType<typeof signal>;
    resolution: ReturnType<typeof signal>;
    getProducts: ReturnType<typeof vi.fn>;
    checkout: ReturnType<typeof vi.fn>;
    inspectCheckout: ReturnType<typeof vi.fn>;
    discardFailed: ReturnType<typeof vi.fn>;
    recordOrder: ReturnType<typeof vi.fn>;
    setCashConfirmationPending: ReturnType<typeof vi.fn>;
    finish: ReturnType<typeof vi.fn>;
    park: ReturnType<typeof vi.fn>;
    resume: ReturnType<typeof vi.fn>;
  };
  let mockStoreContext: {
    currentStoreId: ReturnType<typeof signal<string | null>>;
    currentStoreName: ReturnType<typeof signal<string>>;
    stores: ReturnType<typeof signal<any[]>>;
    setCurrentStore: ReturnType<typeof vi.fn>;
    initStoreContext: ReturnType<typeof vi.fn>;
  };
  let mockOrderService: {
    getOrder: ReturnType<typeof vi.fn>;
    getOwnOrder: ReturnType<typeof vi.fn>;
    getOwnPaymentStatus: ReturnType<typeof vi.fn>;
    confirmDirectPayment: ReturnType<typeof vi.fn>;
  };
  let mockAuth: {
    context: typeof mockStoreContext;
    ready: ReturnType<typeof signal<boolean>>;
    userId: ReturnType<typeof signal<string | null>>;
    subjectId: ReturnType<typeof signal<string | null>>;
    merchantId: ReturnType<typeof signal<string | null>>;
    membershipId: ReturnType<typeof signal<string | null>>;
    membershipDomain: ReturnType<typeof signal<string | null>>;
    personaLabel: ReturnType<typeof signal<string | null>>;
    can: ReturnType<typeof vi.fn>;
    canAccess: ReturnType<typeof vi.fn>;
  };

  const mockProduct1: PosProduct = {
    productKind: 'GOODS', productId: 'prod-1', productName: 'Cà phê đen đá',
    name: 'Cà phê đen đá', sku: 'SKU-001', storeId: 'store-1', unitCode: 'Ly',
    productStatus: 'ACTIVE', categoryId: null, categoryName: null, restrictedStoreId: null,
    effectivePrice: 25000, effectiveDisplayPrice: 25000, currencyCode: 'VND',
    trackInventory: true, vatClassification: 'RATE_8', sellingUnits: [],
  };
  const mockProduct2: PosProduct = {
    ...mockProduct1, productId: 'prod-2', productName: 'Bánh mì pate', name: 'Bánh mì pate',
    sku: 'SKU-002', unitCode: 'Ổ', effectivePrice: 30000, effectiveDisplayPrice: 30000,
  };
  const cashAccount: PosCashAccount = {
    id: 'cash-1', name: 'Quỹ cửa hàng', storeId: 'store-1', accountType: 'CASH', status: 'ACTIVE',
  };
  let listPosCashAccounts: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    sessionStorage.clear();
    listPosCashAccounts = vi.fn().mockReturnValue(of([cashAccount]));
    mockStoreContext = {
      currentStoreId: signal('store-1'),
      currentStoreName: signal('Chi nhánh Quận 1'),
      stores: signal([{ storeId: 'store-1', storeName: 'Chi nhánh Quận 1' }]),
      setCurrentStore: vi.fn(),
      initStoreContext: vi.fn(),
    };

    mockPosService = {
      attempt: signal(null),
      resolution: signal(null),
      getProducts: vi.fn().mockReturnValue(
        of({
          content: [mockProduct1, mockProduct2],
          totalElements: 2,
        }),
      ),
      checkout: vi.fn().mockReturnValue(of({})),
      inspectCheckout: vi.fn().mockReturnValue(of({})),
      discardFailed: vi.fn(),
      recordOrder: vi.fn(),
      setCashConfirmationPending: vi.fn((orderId: string, pending: boolean, accountId?: string) => {
        const attempt = mockPosService.attempt() as CheckoutAttempt | null;
        if (!attempt || attempt.order?.id !== orderId) return false;
        mockPosService.attempt.set({ ...attempt, cashConfirmationPending: pending,
          cashConfirmationAccountId: accountId ?? attempt.cashConfirmationAccountId });
        return true;
      }),
      finish: vi.fn(),
      park: vi.fn(),
      resume: vi.fn(),
    };

    mockOrderService = {
      getOrder: vi.fn().mockReturnValue(of({})),
      getOwnOrder: vi.fn().mockReturnValue(of({})),
      getOwnPaymentStatus: vi.fn().mockReturnValue(of({})),
      confirmDirectPayment: vi.fn().mockReturnValue(of({})),
    };

    mockAuth = {
      context: mockStoreContext,
      ready: signal(true),
      userId: signal('cashier-001'),
      subjectId: signal('cashier-001'),
      merchantId: signal('merchant-1'),
      membershipId: signal('mem-001'),
      membershipDomain: signal('STORE'),
      personaLabel: signal('Thu ngân'),
      can: vi.fn((perm: string) => true),
      canAccess: vi.fn(() => true),
    };

    TestBed.configureTestingModule({
      imports: [OrderCreatePage],
      providers: [
        provideRouter([]),
        { provide: StoreContextService, useValue: mockStoreContext },
        { provide: PosService, useValue: mockPosService },
        { provide: OrderService, useValue: mockOrderService },
        { provide: AuthorizationFacade, useValue: mockAuth },
        { provide: MoneyService, useValue: { listPosCashAccounts } },
        { provide: CustomersService, useValue: { lookup: vi.fn().mockReturnValue(of({ exactMatches: [], samePhoneDifferentName: [] })) } },
        { provide: OrderReceiptService, useValue: { get: vi.fn(), getOwnReceipt: vi.fn() } },
        { provide: ReceiptPrintService, useValue: { print: vi.fn() } },
      ],
    });

    fixture = TestBed.createComponent(OrderCreatePage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('keeps cart lines when a search returns a different page', () => {
    component.addToCart(mockProduct1);
    mockPosService.getProducts.mockReturnValue(of({ content: [mockProduct2], totalElements: 1 }));
    component.search('bánh mì');
    fixture.detectChanges();
    expect(component.cartItems().map(item => item.product.productId)).toEqual(['prod-1']);
  });

  it('clears stale cash accounts and waits for the new Store response', () => {
    const first = new Subject<PosCashAccount[]>();
    const second = new Subject<PosCashAccount[]>();
    listPosCashAccounts.mockReturnValueOnce(first).mockReturnValueOnce(second);
    component.retryCashAccounts();
    fixture.detectChanges();
    expect(component.cashLoading()).toBe(true);
    mockStoreContext.currentStoreId.set('store-2');
    fixture.detectChanges();
    first.next([cashAccount]);
    expect(component.cashAccounts()).toEqual([]);
    second.next([{ ...cashAccount, id: 'cash-2', storeId: 'store-2' }]);
    second.complete();
    expect(component.cashAccountId()).toBe('cash-2');
    expect(component.cashLoading()).toBe(false);
  });

  it('does not load cash accounts or leave loading active without verified context', () => {
    const waiting = new Subject<PosCashAccount[]>();
    listPosCashAccounts.mockReturnValue(waiting);
    component.retryCashAccounts();
    fixture.detectChanges();
    expect(component.cashLoading()).toBe(true);
    mockAuth.ready.set(false);
    fixture.detectChanges();
    waiting.next([cashAccount]);
    expect(component.cashAccounts()).toEqual([]);
    expect(component.cashAccountId()).toBe('');
    expect(component.cashLoading()).toBe(false);
  });

  it('never confirms a different Order returned by the server', () => {
    const order = { id: 'o-expected', storeId: 'store-1', orderCode: 'O-1', totalAmount: 25000,
      status: 'AWAITING_PAYMENT', paymentMethod: 'CASH', cashierKeycloakUserId: 'cashier-001' };
    mockPosService.attempt.set({ key: 'expected', payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] }, order });
    fixture.detectChanges();
    mockOrderService.confirmDirectPayment.mockReturnValue(of({ ...order, id: 'o-other', status: 'PAID' }));
    expect(component.canSubmitCash()).toBe(true);
    component.confirmDirectPayment();
    expect(mockOrderService.confirmDirectPayment).toHaveBeenCalledWith('o-expected', 'CASH', 'cash-1');
    expect(mockPosService.recordOrder).not.toHaveBeenCalled();
    expect(component.cashConfirmationPending()).toBe(true);
  });

  it('does not request accounts when only ORDER_CREATE is available', () => {
    const before = listPosCashAccounts.mock.calls.length;
    mockAuth.can.mockImplementation((code: string) => code === PERMISSIONS.ORDER.CREATE);
    mockAuth.membershipId.set('create-only');
    fixture.detectChanges();
    expect(listPosCashAccounts.mock.calls.length).toBe(before);
    expect(component.cashAccounts()).toEqual([]);
    expect(component.cashLoading()).toBe(false);
  });

  it('requires an eligible explicit account when several cash accounts exist', () => {
    listPosCashAccounts.mockReturnValue(of([cashAccount, { ...cashAccount, id: 'cash-2' }]));
    component.retryCashAccounts();
    fixture.detectChanges();
    mockPosService.attempt.set({ key: 'cash-order', payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
      order: { id: 'o-cash', storeId: 'store-1', orderCode: 'O-CASH', totalAmount: 25000,
        status: 'AWAITING_PAYMENT', paymentMethod: 'CASH', cashierKeycloakUserId: 'cashier-001' } });
    fixture.detectChanges();
    expect(component.cashAccountId()).toBe('');
    component.confirmDirectPayment();
    expect(mockOrderService.confirmDirectPayment).not.toHaveBeenCalled();
    component.cashAccountId.set('foreign');
    component.confirmDirectPayment();
    expect(mockOrderService.confirmDirectPayment).not.toHaveBeenCalled();
    component.cashAccountId.set('cash-2');
    expect(component.canSubmitCash()).toBe(true);
  });

  it('từ chối thêm sản phẩm lịch sử chưa phân loại vào giỏ', () => {
    component.addToCart({ ...mockProduct1, productKind: null });
    expect(component.cartItems()).toEqual([]);
    expect(component.actionError()).toContain('Cần phân loại sản phẩm');
  });

  it('khởi tạo thành công và tải danh sách sản phẩm', () => {
    expect(component).toBeTruthy();
    expect(mockPosService.getProducts).toHaveBeenCalledWith('store-1', '', 0);
    expect(component.products().length).toBe(2);
    expect(component.total()).toBe(2);
    expect(component.activeMobileTab()).toBe('CATALOG');
  });

  it('thêm sản phẩm vào giỏ hàng và cập nhật số lượng', () => {
    component.addToCart(mockProduct1);
    expect(component.cartItems().length).toBe(1);
    expect(component.cartItems()[0].quantity).toBe(1);
    expect(component.cartTotal()).toBe(25000);
    expect(component.totalCartCount()).toBe(1);
    expect(component.getCartQuantity('prod-1')).toBe(1);

    // Thêm tiếp sản phẩm 1 -> tăng số lượng lên 2
    component.addToCart(mockProduct1);
    expect(component.cartItems().length).toBe(1);
    expect(component.cartItems()[0].quantity).toBe(2);
    expect(component.cartTotal()).toBe(50000);
    expect(component.totalCartCount()).toBe(2);

    // Thêm sản phẩm 2
    component.addToCart(mockProduct2);
    expect(component.cartItems().length).toBe(2);
    expect(component.cartTotal()).toBe(80000);
    expect(component.totalCartCount()).toBe(3);
  });

  it('giảm số lượng và xóa món khi số lượng về 0', () => {
    component.addToCart(mockProduct1);
    component.addToCart(mockProduct1);
    expect(component.cartItems()[0].quantity).toBe(2);

    component.changeQty('prod-1', -1);
    expect(component.cartItems()[0].quantity).toBe(1);

    component.changeQty('prod-1', -1);
    expect(component.cartItems().length).toBe(0);
    expect(component.cartTotal()).toBe(0);
    expect(component.totalCartCount()).toBe(0);
  });

  it('xóa trực tiếp món hàng khỏi giỏ bằng remove()', () => {
    component.addToCart(mockProduct1);
    component.addToCart(mockProduct2);
    expect(component.cartItems().length).toBe(2);

    component.remove('prod-1');
    expect(component.cartItems().length).toBe(1);
    expect(component.cartItems()[0].product.productId).toBe('prod-2');
  });

  it('xóa toàn bộ giỏ hàng với clearCart()', () => {
    component.addToCart(mockProduct1);
    component.addToCart(mockProduct2);
    expect(component.cartItems().length).toBe(2);

    component.clearCart();
    expect(component.cartItems().length).toBe(0);
    expect(component.cartTotal()).toBe(0);
  });

  it('chuyển tab trên giao diện Mobile đúng cách', () => {
    expect(component.activeMobileTab()).toBe('CATALOG');
    component.setMobileTab('CART');
    expect(component.activeMobileTab()).toBe('CART');
    component.setMobileTab('CATALOG');
    expect(component.activeMobileTab()).toBe('CATALOG');
  });

  it('tìm kiếm và xóa tìm kiếm với clearSearch()', () => {
    component.search('cà phê');
    expect(component.keyword()).toBe('cà phê');
    expect(component.page()).toBe(0);

    const inputMock = { value: 'cà phê' } as HTMLInputElement;
    component.clearSearch(inputMock);
    expect(inputMock.value).toBe('');
    expect(component.keyword()).toBe('');
  });

  it('không cho phép checkout nếu tổng tiền không hợp lệ hoặc giỏ rỗng', () => {
    // Giỏ rỗng
    component.onCheckout();
    expect(mockPosService.checkout).not.toHaveBeenCalled();

    // Giỏ có hàng hợp lệ
    component.addToCart(mockProduct1);
    component.onCheckout();
    expect(mockPosService.checkout).toHaveBeenCalledWith({
      storeId: 'store-1',
      paymentMethod: 'CASH',
      items: [{ variantId: 'prod-1', quantity: 1 }],
    });
  });

  it('lưu tạm đơn hàng đang chờ thanh toán vào parkedOrders và dọn quầy', () => {
    mockPosService.attempt.set({
      key: 'attempt-key',
      payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
      order: {
        id: 'ord-123',
        orderCode: 'ORD-20261118-001',
        totalAmount: 120000,
        status: 'AWAITING_PAYMENT',
      } as any,
    });

    component.parkCurrentOrderAndContinue();

    expect(component.parkedOrders().length).toBe(1);
    expect(component.parkedOrders()[0].orderCode).toBe('ORD-20261118-001');
    expect(mockPosService.park).toHaveBeenCalled();
  });

  describe('Wave 0.8: Own-Order Cash Confirmation & Storage Scenarios', () => {
    it('cho phép thu ngân xác nhận tiền mặt khi chính mình tạo đơn và có OWN capability (ALLOWED_OWN_ORDER)', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('keycloak-sub-cashier-001');
      mockAuth.membershipId.set('membership-uuid-999');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-101',
          orderCode: 'ORD-20261118-001',
          storeId: 'store-1',
          totalAmount: 120000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          cashierKeycloakUserId: 'keycloak-sub-cashier-001',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(true);
      expect(component.confirmStatus().status).toBe('ALLOWED_OWN_ORDER');
      expect(component.confirmStatus().reason).toContain('Đơn hàng do chính bạn tạo tại quầy');
    });

    it('chặn thu ngân khi chưa được cấp capability ORDER_PAYMENT_CONFIRM_OWN (DENIED_NO_OWN_CAPABILITY)', () => {
      mockAuth.can.mockReturnValue(false); // Không có confirm lẫn confirm_own
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-101',
          orderCode: 'ORD-20261118-001',
          storeId: 'store-1',
          totalAmount: 120000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          cashierKeycloakUserId: 'cashier-001',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_NO_OWN_CAPABILITY');
      expect(component.confirmStatus().reason).toContain('ORDER_PAYMENT_CONFIRM_OWN');
    });

    it('chặn xác nhận tại quầy khi phương thức thanh toán không phải CASH', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'BANK_TRANSFER', items: [] },
        order: {
          id: 'ord-106',
          orderCode: 'ORD-20261118-006',
          storeId: 'store-1',
          totalAmount: 120000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'BANK_TRANSFER',
          cashierKeycloakUserId: 'cashier-001',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_NO_PERMISSION');
      expect(component.confirmStatus().reason).toContain('tiền mặt (CASH)');
    });

    it('chặn xác nhận khi paymentMethod bị thiếu hoặc undefined (không tự suy là CASH)', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', items: [] },
        order: {
          id: 'ord-107',
          orderCode: 'ORD-20261118-007',
          storeId: 'store-1',
          totalAmount: 120000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: undefined,
          cashierKeycloakUserId: 'cashier-001',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_NO_PERMISSION');
      expect(component.confirmStatus().reason).toContain('tiền mặt (CASH)');
    });

    it('chặn thu ngân xác nhận đơn do nhân viên khác tạo (DENIED_OTHER_STAFF)', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-102',
          orderCode: 'ORD-20261118-002',
          storeId: 'store-1',
          totalAmount: 150000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          cashierKeycloakUserId: 'other-cashier-999',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_OTHER_STAFF');
      expect(component.confirmStatus().reason).toContain('nhân viên khác');
    });

    it('chặn xác nhận nếu backend không trả định danh người tạo (DENIED_NO_CREATOR_DATA)', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-103',
          orderCode: 'ORD-20261118-003',
          storeId: 'store-1',
          totalAmount: 200000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_NO_CREATOR_DATA');
      expect(component.confirmStatus().reason).toContain('chưa cung cấp mã người tạo đơn');
    });

    it('cho phép quản lý xác nhận mọi đơn trong cửa hàng (ALLOWED_STORE_WIDE)', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM);
      mockAuth.subjectId.set('manager-001');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-104',
          orderCode: 'ORD-20261118-004',
          storeId: 'store-1',
          totalAmount: 300000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          cashierKeycloakUserId: 'someone-else',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(true);
      expect(component.confirmStatus().status).toBe('ALLOWED_STORE_WIDE');
      expect(component.confirmStatus().reason).toContain('ORDER_PAYMENT_CONFIRM toàn Store');
    });

    it('không đánh dấu PAID và giữ trạng thái khi confirmDirectPayment gặp lỗi 403', () => {
      mockAuth.subjectId.set('cashier-001');
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);

      const pendingOrder = {
        id: 'ord-105',
        orderCode: 'ORD-20261118-005',
        storeId: 'store-1',
        totalAmount: 250000,
        status: 'AWAITING_PAYMENT' as const,
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
      };

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: pendingOrder as any,
      });

      const httpError = new HttpErrorResponse({ status: 403, statusText: 'Forbidden' });
      mockOrderService.confirmDirectPayment.mockReturnValue(throwError(() => httpError));

      component.confirmDirectPayment();

      expect(component.submitting()).toBe(false);
      expect(component.actionError()).toContain('Bạn không có quyền xác nhận đơn hàng này');
      expect(component.order()?.status).toBe('AWAITING_PAYMENT');
      expect(mockPosService.recordOrder).not.toHaveBeenCalled();
    });

    it('phân tách lưu trữ parked orders theo user, store và merchant trong sessionStorage', () => {
      mockAuth.subjectId.set('cashier-001');
      mockAuth.merchantId.set('merchant-001');
      mockAuth.membershipDomain.set('STORE');
      mockAuth.membershipId.set('mem-001');
      mockStoreContext.currentStoreId.set('store-1');

      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-107',
          orderCode: 'ORD-20261118-007',
          storeId: 'store-1',
          totalAmount: 180000,
          status: 'AWAITING_PAYMENT',
        } as any,
      });

      component.parkCurrentOrderAndContinue();

      const key = 'posadvance_parked_orders_merchant-001_STORE_mem-001_store-1_cashier-001';
      const stored = sessionStorage.getItem(key);
      expect(stored).toBeTruthy();
      expect(stored).toContain('ORD-20261118-007');
    });

    it('không nạp lại đơn lên quầy khi backend báo đơn không còn AWAITING_PAYMENT', () => {
      mockOrderService.getOrder.mockReturnValue(
        of({
          id: 'ord-108',
          orderCode: 'ORD-20261118-008',
          storeId: 'store-1',
          status: 'PAID',
          totalAmount: 100000,
        }),
      );

      const parkedOrder = {
        id: 'ord-108',
        orderCode: 'ORD-20261118-008',
        totalAmount: 100000,
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
        status: 'AWAITING_PAYMENT',
      };

      component.parkedOrders.set([parkedOrder]);

      component.resumeParkedOrder(parkedOrder);

      expect(mockPosService.resume).not.toHaveBeenCalled();
      expect(component.actionError()).toContain('không còn chờ thanh toán');
      expect(component.parkedOrders()[0].status).toBe('PAID');
    });
  });

  describe('Wave 1.0B: Own Payment Status, Dual-Path Routing & Receipt Modal', () => {
    it('refreshOrder: gọi getOwnPaymentStatus khi thu ngân chỉ có CONFIRM_OWN và là đơn của mình', () => {
      // Setup thu ngân không có ORDER_READ, chỉ có ORDER_PAYMENT_CONFIRM_OWN
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-001',
        orderCode: 'ORD-OWN-001',
        totalAmount: 50000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        of({
          orderId: 'ord-own-001',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          orderStatus: 'PAID',
          paymentMethod: 'CASH',
          totalAmount: '50000',
          currencyCode: 'VND',
          evidenceSource: 'PERSISTED_ORDER',
          observedAt: new Date().toISOString(),
        }),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(mockOrderService.getOwnPaymentStatus).toHaveBeenCalledWith('ord-own-001');
      expect(mockOrderService.getOrder).not.toHaveBeenCalled();
      expect(mockPosService.recordOrder).toHaveBeenCalledWith(
        expect.objectContaining({
          id: 'ord-own-001',
          status: 'PAID',
          totalAmount: 50000,
        }),
      );
    });

    it('refreshOrder: dual-path: Quản lý có ORDER_READ tiếp tục gọi getOrder', () => {
      // Setup quản lý có ORDER_READ
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.DIRECTORY);
      mockAuth.subjectId.set('manager-001');

      const attemptOrder = {
        id: 'ord-mng-001',
        orderCode: 'ORD-MNG-001',
        totalAmount: 60000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-002',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOrder.mockReturnValue(
        of({
          ...attemptOrder,
          status: 'PAID',
        }),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(mockOrderService.getOrder).toHaveBeenCalledWith('ord-mng-001');
      expect(mockOrderService.getOwnPaymentStatus).not.toHaveBeenCalled();
    });

    it('refreshOrder: giữ nguyên trạng thái khi backend trả AWAITING_PAYMENT, không coi là thất bại hay trừ tiền lại', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-002',
        orderCode: 'ORD-OWN-002',
        totalAmount: 40000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-2',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        of({
          orderId: 'ord-own-002',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          orderStatus: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          totalAmount: '40000',
          currencyCode: 'VND',
          evidenceSource: 'PERSISTED_ORDER',
          observedAt: new Date().toISOString(),
        }),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(mockOrderService.getOwnPaymentStatus).toHaveBeenCalledWith('ord-own-002');
      expect(mockPosService.recordOrder).toHaveBeenCalledWith(
        expect.objectContaining({
          id: 'ord-own-002',
          status: 'AWAITING_PAYMENT',
        }),
      );
      expect(component.actionError()).toBeNull();
    });

    it('refreshOrder: hiển thị lỗi khi getOwnPaymentStatus trả 403 Forbidden', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-003',
        orderCode: 'ORD-OWN-003',
        totalAmount: 40000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-3',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        throwError(() => ({ status: 403, error: { message: 'OWN_ORDER_READ_ACCESS_DENIED' } })),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(component.actionError()).toContain('Từ chối truy cập (403 Forbidden)');
    });

    it('canPrintReceipt và modal in phiếu: bật khi đơn PAID + CASH của thu ngân', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const paidOrder = {
        id: 'ord-own-004',
        orderCode: 'ORD-OWN-004',
        totalAmount: 75000,
        status: 'PAID',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-4',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: paidOrder,
      });

      fixture.detectChanges();
      expect(component.canPrintReceipt()).toBe(true);
      expect(component.isReceiptModalOpen()).toBe(false);

      component.openReceiptModal();
      expect(component.isReceiptModalOpen()).toBe(true);

      component.closeReceiptModal();
      expect(component.isReceiptModalOpen()).toBe(false);
    });

    it('canPrintReceipt: chặn thu ngân mở/in phiếu khi đơn ở trạng thái FULFILLED hoặc COMPLETED và hiển thị receiptNoticeMessage', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const completedOrder = {
        id: 'ord-own-completed',
        orderCode: 'ORD-OWN-COMPLETED',
        totalAmount: 90000,
        status: 'COMPLETED',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-comp',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: completedOrder,
      });

      fixture.detectChanges();
      expect(component.canPrintReceipt()).toBe(false);
      expect(component.receiptNoticeMessage()).toContain('chờ phê duyệt mở rộng từ Chủ sở hữu (Owner)');
    });

    it('refreshOrder: xử lý lỗi 404 khi route own-payment-status chưa sẵn sàng trên backend', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-404',
        orderCode: 'ORD-OWN-404',
        totalAmount: 40000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-404',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        throwError(() => ({ status: 404 })),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(component.actionError()).toContain('chưa sẵn sàng trên máy chủ (chờ triển khai route backend)');
    });

    it('refreshOrder: xử lý lỗi 401 khi token hết hạn', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-401',
        orderCode: 'ORD-OWN-401',
        totalAmount: 40000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-401',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        throwError(() => ({ status: 401 })),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(component.actionError()).toContain('401 Unauthorized');
    });

    it('confirmDirectPayment: timeout giữ trạng thái UNKNOWN và không tự động thanh toán lại', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-timeout',
        orderCode: 'ORD-OWN-TIMEOUT',
        totalAmount: 40000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-timeout',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.confirmDirectPayment.mockReturnValue(
        throwError(() => ({ name: 'TimeoutError', status: 504 })),
      );

      fixture.detectChanges();
      component.confirmDirectPayment();

      expect(component.actionError()).toContain('UNKNOWN');
      expect(component.actionError()).toContain('Không tự động thử lại thanh toán');
      expect(mockOrderService.confirmDirectPayment).toHaveBeenCalledTimes(1);
      expect(component.cashConfirmationPending()).toBe(true);
      component.confirmDirectPayment();
      component.parkCurrentOrderAndContinue();
      expect(mockOrderService.confirmDirectPayment).toHaveBeenCalledTimes(1);
      expect(mockPosService.park).not.toHaveBeenCalled();
    });

    it('decimal amount mapping và currencyCode null: bảo toàn giá trị không suy đoán VND', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const attemptOrder = {
        id: 'ord-own-decimal',
        orderCode: 'ORD-OWN-DECIMAL',
        totalAmount: 16000,
        status: 'AWAITING_PAYMENT',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-decimal',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: attemptOrder,
      });

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        of({
          orderId: 'ord-own-decimal',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          orderStatus: 'PAID',
          paymentMethod: 'CASH',
          totalAmount: '16000.50',
          currencyCode: null, // Null currency
          evidenceSource: 'PERSISTED_ORDER',
          observedAt: new Date().toISOString(),
        }),
      );

      fixture.detectChanges();
      component.refreshOrder();

      expect(mockPosService.recordOrder).toHaveBeenCalledWith(
        expect.objectContaining({
          id: 'ord-own-decimal',
          totalAmountString: '16000.50',
          currencyCode: null,
          status: 'PAID',
        }),
      );
    });

    it('newSale: giải phóng quầy POS khi đơn đã hoàn tất thanh toán PAID', () => {
      const paidOrder = {
        id: 'ord-own-005',
        orderCode: 'ORD-OWN-005',
        totalAmount: 100000,
        status: 'PAID',
        paymentMethod: 'CASH',
        cashierKeycloakUserId: 'cashier-001',
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
      };
      mockPosService.attempt.set({
        key: 'attempt-key-5',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: paidOrder,
      });

      component.cartItems.set([
        { product: mockProduct1, quantity: 2 },
      ]);

      fixture.detectChanges();
      expect(component.canFinish()).toBe(true);

      component.newSale();

      expect(mockPosService.finish).toHaveBeenCalled();
      expect(component.cartItems().length).toBe(0);
    });

    it('resumeParkedOrder: sử dụng getOwnPaymentStatus khi thu ngân không có ORDER_READ nhưng có CONFIRM_OWN', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const parked = {
        id: 'ord-parked-009',
        orderCode: 'ORD-20261118-009',
        totalAmount: 80000,
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
        status: 'AWAITING_PAYMENT',
        createdByUserId: 'cashier-001',
      };
      component.parkedOrders.set([parked]);

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        of({
          orderId: 'ord-parked-009',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          orderStatus: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          totalAmount: '80000',
          currencyCode: 'VND',
          evidenceSource: 'PERSISTED_ORDER',
          observedAt: new Date().toISOString(),
        }),
      );

      fixture.detectChanges();
      component.resumeParkedOrder(parked);

      expect(mockOrderService.getOwnPaymentStatus).toHaveBeenCalledWith('ord-parked-009');
      expect(mockPosService.resume).toHaveBeenCalledWith(
        expect.objectContaining({
          id: 'ord-parked-009',
          orderCode: 'ORD-20261118-009',
          status: 'AWAITING_PAYMENT',
          cashierKeycloakUserId: 'cashier-001',
        }),
        'store-1',
      );
    });

    it('không cho phép xác nhận và hiển thị cảnh báo khi đơn bị CANCELLED trên máy chủ', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-cancelled',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-cancelled-1',
          orderCode: 'ORD-CANCELLED',
          totalAmount: 50000,
          status: 'CANCELLED',
          paymentMethod: 'CASH',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
        },
      });

      fixture.detectChanges();
      expect(component.canConfirm()).toBe(false);
      expect(component.canFinish()).toBe(true);
      expect(fixture.nativeElement.textContent).toContain('Đơn hàng đã bị hủy trên máy chủ');
    });

    it('resumeParkedOrder: từ chối mở lại khi đơn đã bị CANCELLED trên backend', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      const parked = {
        id: 'ord-parked-cancelled',
        orderCode: 'ORD-PARKED-CANC',
        totalAmount: 60000,
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
        status: 'AWAITING_PAYMENT',
        createdByUserId: 'cashier-001',
      };
      component.parkedOrders.set([parked]);

      mockOrderService.getOwnPaymentStatus.mockReturnValue(
        of({
          orderId: 'ord-parked-cancelled',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          orderStatus: 'CANCELLED',
          paymentMethod: 'CASH',
          totalAmount: '60000',
          currencyCode: 'VND',
          evidenceSource: 'PERSISTED_ORDER',
          observedAt: new Date().toISOString(),
        }),
      );

      fixture.detectChanges();
      component.resumeParkedOrder(parked);

      expect(mockOrderService.getOwnPaymentStatus).toHaveBeenCalledWith('ord-parked-cancelled');
      expect(mockPosService.resume).not.toHaveBeenCalled();
      expect(component.actionError()).toContain('không còn chờ thanh toán');
    });

    it('chặn ngay lập tức khi mở lại đơn có status khác AWAITING_PAYMENT (PAID/CANCELLED/FAILED)', () => {
      mockPosService.attempt.set(null);
      const paidParked = {
        id: 'ord-paid',
        orderCode: 'ORD-PAID-01',
        totalAmount: 50000,
        storeId: 'store-1',
        createdAt: new Date().toISOString(),
        status: 'PAID',
        createdByUserId: 'cashier-001',
      };
      component.resumeParkedOrder(paidParked);
      expect(mockPosService.resume).not.toHaveBeenCalled();
      expect(mockOrderService.getOwnPaymentStatus).not.toHaveBeenCalled();
      expect(mockOrderService.getOrder).not.toHaveBeenCalled();
      expect(component.actionError()).toContain('Không thể mở lại đơn hàng ở trạng thái PAID');
    });
  });

  describe('ORDER-UI-01: Mobile 3-step, Store switch safety & Lifecycle Separation', () => {
    it('xóa sạch giỏ hàng ngay khi currentStoreId thay đổi sang cửa hàng khác', () => {
      component.addToCart(mockProduct1);
      expect(component.cartItems().length).toBe(1);
      expect(component.activeMobileTab()).toBe('CATALOG');

      component.activeMobileTab.set('CART');
      mockStoreContext.currentStoreId.set('store-2');
      fixture.detectChanges();

      expect(component.cartItems()).toEqual([]);
      expect(component.activeMobileTab()).toBe('CATALOG');
      expect(mockPosService.getProducts).toHaveBeenCalledWith('store-2', '', 0);
    });

    it('tự động chuyển tab Mobile sang PAYMENT khi pos.attempt() được khởi tạo', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.ORDER.PAYMENT_CONFIRM_OWN);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-payment-tab',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-tab-1',
          orderCode: 'ORD-TAB-01',
          totalAmount: 25000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
        },
      });
      fixture.detectChanges();

      expect(component.activeMobileTab()).toBe('PAYMENT');
    });

    it('hiển thị phân tách trạng thái và cảnh báo khi đơn PAID nhưng tồn kho vẫn PENDING_COMMIT', () => {
      mockPosService.attempt.set({
        key: 'attempt-partial-fulfill',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-partial-1',
          orderCode: 'ORD-PARTIAL-01',
          totalAmount: 55000,
          status: 'PAID',
          paymentMethod: 'CASH',
          storeId: 'store-1',
          cashierKeycloakUserId: 'cashier-001',
          inventoryFulfillmentStatus: 'PENDING_COMMIT',
          inventoryFulfillmentMode: 'RESERVATION',
        },
      });
      fixture.detectChanges();

      expect(component.lifecycle()?.hasIncompleteFulfillmentWarning).toBe(true);
      expect(fixture.nativeElement.textContent).toContain('Chờ xác nhận xuất kho');
      expect(fixture.nativeElement.textContent).toContain('phần xuất kho chưa hoàn tất');
    });

    it('chặn thu ngân xác nhận đơn nếu chỉ có PAYMENT_OPERATION mà không có ORDER_PAYMENT_CONFIRM / ORDER_PAYMENT_CONFIRM_OWN', () => {
      mockAuth.can.mockImplementation((perm: string) => perm === PERMISSIONS.FINANCE.PAYMENT_OPERATION);
      mockAuth.subjectId.set('cashier-001');

      mockPosService.attempt.set({
        key: 'attempt-payment-op-only',
        payload: { storeId: 'store-1', paymentMethod: 'CASH', items: [] },
        order: {
          id: 'ord-pay-op',
          orderCode: 'ORD-PAY-OP',
          storeId: 'store-1',
          totalAmount: 55000,
          status: 'AWAITING_PAYMENT',
          paymentMethod: 'CASH',
          cashierKeycloakUserId: 'cashier-001',
        } as any,
      });

      expect(component.confirmStatus().canConfirm).toBe(false);
      expect(component.confirmStatus().status).toBe('DENIED_NO_OWN_CAPABILITY');
    });

    it('chọn đơn vị bán quy cách trên POS chỉ hiển thị đơn vị đã cấu hình giá và gửi sellingUnitCode lên checkout', () => {
      const packagedProduct: any = {
        ...mockProduct1,
        productId: 'prod-bottle-1',
        unitCode: 'BOTTLE',
        effectiveDisplayPrice: 10000,
        sellingUnits: [
          {
            unitCode: 'BOTTLE',
            displayName: 'Chai',
            symbol: 'chai',
            conversionFactor: 1,
            isBaseUnit: true,
            allowFractional: false,
            decimalPrecision: 0,
            effectivePrice: 10000,
            currencyCode: 'VND',
            priceConfigured: true,
          },
          {
            unitCode: 'CARTON',
            displayName: 'Thùng',
            symbol: 'thùng',
            conversionFactor: 24,
            isBaseUnit: false,
            allowFractional: false,
            decimalPrecision: 0,
            effectivePrice: 220000,
            currencyCode: 'VND',
            priceConfigured: true,
          },
          {
            unitCode: 'PACK',
            displayName: 'Lốc',
            symbol: 'lốc',
            conversionFactor: 6,
            isBaseUnit: false,
            allowFractional: false,
            decimalPrecision: 0,
            effectivePrice: null,
            currencyCode: 'VND',
            priceConfigured: false,
          },
        ],
      };

      expect(component.pricedSellingUnits(packagedProduct).map((u) => u.unitCode)).toEqual(['BOTTLE', 'CARTON']);

      component.cartItems.set([{ product: packagedProduct, quantity: 2 }]);
      expect(component.cartTotal()).toBe(20000);

      component.selectCartUnit('prod-bottle-1', 'CARTON');
      expect(component.cartTotal()).toBe(440000);

      fixture.detectChanges();
      expect(fixture.nativeElement.textContent).toContain('Quy đổi: 48 BOTTLE');

      component.onCheckout();
      expect(mockPosService.checkout).toHaveBeenCalledWith(
        expect.objectContaining({
          storeId: 'store-1',
          items: [
            expect.objectContaining({
              variantId: 'prod-bottle-1',
              quantity: 2,
              sellingUnitCode: 'CARTON',
            }),
          ],
        }),
      );
    });
  });
});
