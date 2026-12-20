import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthorizationFacade } from '../../../../core/authorization/authorization.facade';
import { StoreContextService } from '../../../../core/services/merchants/store-context.service';
import { PosPage } from './pos.page';
import { PosCatalogApi } from './pos-catalog.api';
import { PosCatalogItem } from './pos-catalog.types';
import { mapPosError, taxBlockedCode } from './pos-error-mapper';
import { PosProductCardComponent } from './components/pos-product-card.component';
import { PosCartApi } from './pos-cart.api';
import { PosCartView } from './pos-cart.types';
import { savePosAttempt } from './pos-checkout-attempt';
import { validatePosPayments } from './pos-payment';

const ITEM: PosCatalogItem = {
  productId: 'p1',
  name: 'Nước ngọt lon',
  sku: 'NN01',
  imageUrl: null,
  categoryId: 'c1',
  categoryName: 'Đồ uống',
  productKind: 'GOODS',
  trackInventory: true,
  defaultUnitCode: 'LON',
  units: [
    {
      unitCode: 'LON', displayName: 'Lon', symbol: 'lon', barcode: '111',
      baseUnit: true, defaultSelling: true, conversionFactor: 1,
      priceConfigured: true, priceStatus: null, effectivePrice: 10000,
      currencyCode: 'VND', priceTier: 'MERCHANT_BASE',
      availableBaseQuantity: 48, sellableQuantity: 48, stockStatus: 'IN_STOCK',
    },
    {
      unitCode: 'THUNG', displayName: 'Thùng', symbol: 'thùng', barcode: '222',
      baseUnit: false, defaultSelling: false, conversionFactor: 24,
      priceConfigured: true, priceStatus: null, effectivePrice: 230000,
      currencyCode: 'VND', priceTier: 'MERCHANT_BASE',
      availableBaseQuantity: 48, sellableQuantity: 2, stockStatus: 'IN_STOCK',
    },
  ],
};

function frozenCheckoutCart(): PosCartView {
  return { ...cartView(4, 'FROZEN'), preparationId: 'prep-1', frozenOrderId: 'order-1',
    totals: { subtotal: 110000, promotionDiscountTotal: 0, netTotal: 110000, taxableBase: 100000,
      vatTotal: 10000, payableTotal: 110000, currencyCode: 'VND' }, customerId: 'customer-1' };
}

function cartView(version: number, status = 'ACTIVE'): PosCartView {
  return {
    id: 'cart-1', storeId: 'store-1', customerId: null, status, version,
    lines: [], totals: null, frozenExpiresAt: null,
    remainingSeconds: status === 'FROZEN' ? 600 : null,
  };
}

describe('Màn bán hàng mới 6B-1b (nối giỏ)', () => {
  const contextType = signal<string>('STORE');
  const currentStoreId = signal<string | null>('store-1');
  const ready = signal(true);
  const canAtStore = vi.fn(() => true);
  const permissionCodes = signal<ReadonlySet<string>>(new Set());
  const merchantId = signal<string | null>('merchant-1');
  const activateWorkspace = vi.fn(() => of({ merchantId: 'merchant-1' }));
  const navigateByUrl = vi.fn(() => Promise.resolve(true));
  const api = {
    catalog: vi.fn(() =>
      of({ content: [ITEM], totalElements: 1, page: 0, size: 24 }),
    ),
    categories: vi.fn(() =>
      of([{ categoryId: 'c1', code: 'DU', name: 'Đồ uống', sortOrder: 1, productCount: 1 }]),
    ),
    scan: vi.fn(() =>
      of({
        item: ITEM,
        scannedUnitCode: 'THUNG',
        sellingEnabled: true,
        posVisible: true,
        effectiveSellable: true,
        sellableReason: null,
      }),
    ),
  };
  const cartApi = {
    current: vi.fn(() => of({ cart: null as PosCartView | null })),
    get: vi.fn(),
    freeze: vi.fn(),
    unfreeze: vi.fn(),
    checkout: vi.fn(),
    lookupCustomer: vi.fn(),
    resolveCustomerForDebt: vi.fn(),
    customer: vi.fn(),
    confirmedOrderSummary: vi.fn(),
    create: vi.fn(() => of(cartView(1))),
    add: vi.fn(() => of(cartView(2))),
    quantity: vi.fn(() => of(cartView(3))),
    remove: vi.fn(() => of(cartView(4))),
    cancel: vi.fn(() => of(cartView(5, 'CANCELLED'))),
  };
  let fixture: ComponentFixture<PosPage>;
  let page: PosPage;

  beforeEach(async () => {
    contextType.set('STORE');
    currentStoreId.set('store-1');
    ready.set(true);
    sessionStorage.clear();
    for (const fn of [cartApi.get, cartApi.freeze, cartApi.unfreeze, cartApi.checkout, cartApi.lookupCustomer,
      cartApi.resolveCustomerForDebt, cartApi.customer, cartApi.confirmedOrderSummary]) fn.mockReset();
    canAtStore.mockReset().mockReturnValue(true);
    permissionCodes.set(new Set());
    merchantId.set('merchant-1');
    activateWorkspace.mockReset().mockReturnValue(of({ merchantId: 'merchant-1' }));
    navigateByUrl.mockReset().mockReturnValue(Promise.resolve(true));
    api.catalog.mockClear();
    api.categories.mockClear();
    api.scan.mockClear();
    cartApi.current.mockReset().mockReturnValue(of({ cart: null }));
    cartApi.create.mockReset().mockReturnValue(of(cartView(1)));
    cartApi.add.mockReset().mockReturnValue(of(cartView(2)));
    cartApi.quantity.mockReset().mockReturnValue(of(cartView(3)));
    cartApi.remove.mockReset().mockReturnValue(of(cartView(4)));
    cartApi.cancel.mockReset().mockReturnValue(of(cartView(5, 'CANCELLED')));
    await TestBed.configureTestingModule({
      imports: [PosPage],
      providers: [
        { provide: PosCatalogApi, useValue: api },
        { provide: PosCartApi, useValue: cartApi },
        {
          provide: StoreContextService,
          useValue: { contextType, currentStoreId, merchantId },
        },
        {
          provide: AuthorizationFacade,
          useValue: {
            ready,
            canAtStore,
            permissionCodes,
            activateWorkspace,
            merchantId: signal('merchant-1'),
            subjectId: signal(''),
            membershipId: signal(''),
            context: { stores: signal([]), currentStoreId },
            can: () => false,
            workspaceTargets: vi.fn(() => of({ items: [], totalElements: 0 })),

          },
        },
        { provide: Router, useValue: { navigateByUrl } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(PosPage);
    page = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('keeps confirmed Direct seller turnover VAT separate from the customer payable at POS', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set({ ...cartView(2), lines: [{
      id: 'line-direct', productId: 'goods-direct', status: 'ACTIVE', version: 1,
      quantity: 1, unitCode: 'PIECE', baseUnitCode: 'PIECE', baseQuantity: 1, conversionRate: 1,
      availableUnits: [], calculation: null,
    }], totals: {
      subtotal: 110000, promotionDiscountTotal: 0, netTotal: 110000, taxableBase: 0, vatTotal: 0,
      currencyCode: 'VND', payableTotal: 110000, taxCalculationMethod: 'DIRECT_METHOD', directTurnoverVatAmount: 1100,
    } });
    fixture.detectChanges();
    const label = fixture.nativeElement.querySelector('.pos-cart__totals');
    expect(label.textContent).toContain('Thuế GTGT trực tiếp của bên bán');
    expect(label.textContent).toContain('1.100');
    expect(label.textContent).toContain('110.000');
    expect([...label.querySelectorAll('dt')].map(entry => (entry as HTMLElement).textContent)).not.toContain('VAT');
  });

  it('tra cứu chỉ đọc và chỉ tạo khách khi bấm hành động rõ ràng', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set(cartView(2));
    const customer = { name: 'Khách QA', phone: '0900000100' };
    cartApi.lookupCustomer.mockReturnValue(of({ state: 'NOT_FOUND', customers: [] }));
    cartApi.resolveCustomerForDebt.mockReturnValue(of({ customerId: 'customer-qa', name: 'Khách QA', created: true }));
    cartApi.customer.mockReturnValue(of({ ...cartView(3), customerId: 'customer-qa' }));
    page.findCustomer(customer);
    expect(cartApi.lookupCustomer).toHaveBeenCalledExactlyOnceWith('store-1', customer);
    expect(cartApi.resolveCustomerForDebt).not.toHaveBeenCalled();
    expect(cartApi.customer).not.toHaveBeenCalled();
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    [...root.querySelectorAll('button')].find(b => b.textContent.includes('Tạo & gắn khách để ghi nợ'))?.click();
    expect(cartApi.resolveCustomerForDebt).toHaveBeenCalledExactlyOnceWith('store-1', customer);
    expect(cartApi.customer).toHaveBeenCalledExactlyOnceWith('cart-1', 2, 'customer-qa');
    expect(page.cart()?.customerId).toBe('customer-qa');
    expect(JSON.stringify(sessionStorage)).not.toContain(customer.phone);
  });

  it('gắn đúng hồ sơ khớp mà không gọi tạo khách; bỏ khách gửi null', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set(cartView(2));
    const customer = { name: 'Khách QA', phone: '0900000100' };
    cartApi.lookupCustomer.mockReturnValue(of({ state: 'EXACT_MATCH', customers: [
      { ...customer, id: 'customer-1', merchantId: 'merchant-1' },
    ] }));
    cartApi.customer.mockReturnValueOnce(of({ ...cartView(3), customerId: 'customer-1' }));
    page.findCustomer(customer);
    page.attachCustomer(false);
    expect(cartApi.customer).toHaveBeenCalledWith('cart-1', 2, 'customer-1');
    expect(cartApi.resolveCustomerForDebt).not.toHaveBeenCalled();
    cartApi.customer.mockReturnValueOnce(of(cartView(4)));
    page.removeCustomerFromCart();
    expect(cartApi.customer).toHaveBeenCalledWith('cart-1', 3, null);
    expect(page.cart()?.customerId).toBeNull();
  });

  it.each(['PHONE_EXISTS_DIFFERENT_NAME', 'AMBIGUOUS_MATCH'] as const)(
    '%s không tạo hoặc gắn khách',
    async state => {
      await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
      page.cart.set(cartView(2));
      cartApi.lookupCustomer.mockReturnValue(of({ state, customers: [
        { id: 'c1', name: 'Tên đã lưu', merchantId: 'merchant-1' },
      ] }));
      page.findCustomer({ name: 'Tên mới', phone: '0900000100' });
      page.attachCustomer(false);
      page.attachCustomer(true);
      expect(cartApi.resolveCustomerForDebt).not.toHaveBeenCalled();
      expect(cartApi.customer).not.toHaveBeenCalled();
    },
  );

  it('hủy chốt dùng version đã khóa, không tạo đơn', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set(frozenCheckoutCart());
    cartApi.unfreeze.mockReturnValue(of(cartView(5)));
    page.unfreezeCart();
    expect(cartApi.unfreeze).toHaveBeenCalledExactlyOnceWith('cart-1', 4);
    expect(page.cart()?.status).toBe('ACTIVE');
  });

  it('chốt với version hiện tại rồi đối chiếu đúng chứng cứ giỏ đã khóa', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    const cart = { ...cartView(3), lines: [{}] } as PosCartView;
    page.cart.set(cart);
    cartApi.freeze.mockReturnValue(of({
      preparation: { cartId: 'cart-1', id: 'prep-1', cartVersion: 4, total: 110000 },
      frozenOrderId: 'order-1',
    }));
    cartApi.get.mockReturnValue(of(frozenCheckoutCart()));
    page.freezeCart();
    expect(cartApi.freeze).toHaveBeenCalledExactlyOnceWith('cart-1', 3);
    expect(cartApi.get).toHaveBeenCalledExactlyOnceWith('cart-1');
    expect(page.cart()?.preparationId).toBe('prep-1');
    expect(page.frozenRemaining()).toBe(600);
  });

  it('không nhận thêm hàng hoặc hủy giỏ khi lệnh chốt đang chạy', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set({ ...cartView(3), lines: [{}] } as PosCartView);
    const response = new Subject<unknown>();
    cartApi.freeze.mockReturnValue(response);
    page.freezeCart();
    expect(page.checkoutWorking()).toBe(true);
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    page.onCartCancel();
    const scan = document.createElement('input');
    scan.value = '222';
    page.onScanEnter(scan);
    expect(cartApi.create).not.toHaveBeenCalled();
    expect(cartApi.add).not.toHaveBeenCalled();
    expect(cartApi.cancel).not.toHaveBeenCalled();
    expect(api.scan).not.toHaveBeenCalled();
    response.complete();
    expect(page.checkoutWorking()).toBe(false);
  });

  it('kết hợp thu/nợ, khóa giỏ và gửi lại cùng payload sau mất phản hồi', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set(frozenCheckoutCart());
    page.frozenRemaining.set(30);
    const payments = [{ method: 'CASH', amount: 60000 }, { method: 'DEBT', amount: 50000 }] as const;
    const response = new Subject<never>();
    cartApi.checkout.mockReturnValueOnce(response);
    cartApi.get.mockReturnValue(of(frozenCheckoutCart()));
    page.submitCheckout(payments);
    page.submitCheckout(payments);
    expect(cartApi.checkout).toHaveBeenCalledTimes(1);
    expect(JSON.stringify(sessionStorage)).not.toMatch(/60000|50000|customer-1/);
    response.error({ status: 0 });
    expect(cartApi.get).toHaveBeenCalledExactlyOnceWith('cart-1');
    expect(page.pendingSale()).not.toBeNull();
    expect(page.saleDone()).toBeNull();
    const firstBody = cartApi.checkout.mock.calls[0][1];
    cartApi.checkout.mockReturnValueOnce(of({
      orderId: 'order-1', orderCode: 'ORD-1', payments,
      cart: { ...frozenCheckoutCart(), status: 'CONSUMED', orderId: 'order-1', version: 5 },
    }));
    page.replayCheckout();
    expect(cartApi.checkout.mock.calls[1][1]).toBe(firstBody);
    expect(page.saleDone()?.orderCode).toBe('ORD-1');
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('Đã thu · Tiền mặt');
    expect(root.textContent).toContain('Ghi nợ');
    expect([...root.querySelectorAll('button')].find(b => b.textContent.includes('Bán đơn mới'))).toBeDefined();
    expect(root.textContent).not.toContain('In biên nhận');
    page.startNewSale();
    expect(page.saleDone()).toBeNull();
  });

  it('không checkout khi giỏ hết hạn; với giỏ hợp lệ tổng 0 thì gửi payments rỗng', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    const base = frozenCheckoutCart();
    page.cart.set({ ...base, totals: { ...base.totals!, payableTotal: 0 } });
    page.frozenRemaining.set(0);
    page.submitCheckout([]);
    expect(cartApi.checkout).not.toHaveBeenCalled();
    page.frozenRemaining.set(90);
    cartApi.checkout.mockReturnValueOnce(of({
      orderId: 'order-1', orderCode: 'ZERO', payments: [],
      cart: { ...base, status: 'CONSUMED', orderId: 'order-1', version: 5 },
    }));
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    const finish = [...root.querySelectorAll('button')].find(b => b.textContent.trim() === 'Hoàn tất đơn');
    expect(finish?.disabled).toBe(false);
    finish!.click();
    expect(cartApi.checkout).toHaveBeenCalledExactlyOnceWith('cart-1', {
      preparationId: 'prep-1', expectedVersion: 4, payments: [],
    });
    expect(page.saleDone()).toEqual({ orderId: 'order-1', orderCode: 'ZERO', payments: [] });
  });

  it('đọc phân bổ có căn cứ sau xác minh CONSUMED mà không gửi lại checkout', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.pendingSale.set({ cartId: 'cart-1', orderId: 'order-1', preparationId: 'prep-1', version: 4 });
    cartApi.get.mockReturnValue(of({ ...frozenCheckoutCart(), status: 'CONSUMED', orderId: 'order-1' }));
    cartApi.confirmedOrderSummary.mockReturnValue(of({
      orderId: 'order-1', storeId: 'store-1', merchantId: 'merchant-1', orderCode: 'ORD-Z',
      status: 'COMPLETED', totalAmount: '110000.00', payments: [
        { method: 'CASH', amount: '60000.00' }, { method: 'DEBT', amount: '50000.00' },
      ],
    }));
    page.verifyCheckout();
    expect(page.saleDone()).toEqual({ orderId: 'order-1', orderCode: 'ORD-Z', payments: [
      { method: 'CASH', amount: 60000 }, { method: 'DEBT', amount: 50000 },
    ] });
    expect(cartApi.checkout).not.toHaveBeenCalled();
  });

  it('sau F5, current rỗng vẫn kiểm giỏ cũ theo ID; 403 chi tiết không cho thu lại', async () => {
    fixture.destroy();
    const scope = JSON.stringify(['merchant-1', 'store-1', '', '', '']);
    expect(savePosAttempt(scope, { cartId: 'cart-1', orderId: 'order-1', preparationId: 'prep-1', version: 4 })).toBe(true);
    cartApi.get.mockReturnValue(of({
      ...frozenCheckoutCart(), status: 'CONSUMED', orderId: 'order-1', version: 5,
    }));
    cartApi.confirmedOrderSummary.mockReturnValue(throwError(() => ({ status: 403 })));
    fixture = TestBed.createComponent(PosPage);
    page = fixture.componentInstance;
    fixture.detectChanges();
    await vi.waitFor(() => expect(page.pendingSale()?.cartId).toBe('cart-1'));
    expect(page.cart()).toBeNull();
    page.verifyCheckout();
    expect(cartApi.get).toHaveBeenCalledExactlyOnceWith('cart-1');
    expect(cartApi.confirmedOrderSummary).toHaveBeenCalledExactlyOnceWith('order-1');
    expect(page.saleDone()).toEqual({ orderId: 'order-1' });
    page.replayCheckout();
    expect(cartApi.checkout).not.toHaveBeenCalled();
  });

  it('không hiện kết quả thanh toán cũ khi chuyển Điểm lúc đang chờ', async () => {
    await vi.waitFor(() => expect(page.cartLoading()).toBe(false));
    page.cart.set(frozenCheckoutCart());
    page.frozenRemaining.set(80);
    const response = new Subject<unknown>();
    cartApi.checkout.mockReturnValueOnce(response);
    page.submitCheckout([{ method: 'CASH', amount: 110000 }]);
    currentStoreId.set('store-2');
    fixture.detectChanges();
    response.next({ orderId: 'order-1', orderCode: 'ORD-1', payments: [],
      cart: { ...frozenCheckoutCart(), status: 'CONSUMED', orderId: 'order-1' } });
    response.complete();
    expect(page.saleDone()).toBeNull();
    expect(page.pendingSale()).toBeNull();
    expect(JSON.stringify(sessionStorage)).toContain('cart-1');
  });

  it('kiểm tiền bằng đơn vị nhỏ nhất, không dùng so sánh số thực', () => {
    const cash = (amount: string) => ({ method: 'CASH' as const, amount, reference: '' });
    expect(validatePosPayments(0, [], null)).toEqual({ payments: [] });
    expect(validatePosPayments(0.3, [cash('0,10'), { method: 'MANUAL_TRANSFER', amount: '0.20', reference: '' }], null))
      .toEqual({ payments: [{ method: 'CASH', amount: 0.1 }, { method: 'MANUAL_TRANSFER', amount: 0.2 }] });
    expect(validatePosPayments(1, [cash('1.000')], null)).toHaveProperty('error');
    expect(validatePosPayments(1, [cash('0.5'), cash('0.5')], null)).toHaveProperty('error');
    expect(validatePosPayments(1, [{ method: 'DEBT', amount: '1', reference: '' }], null)).toHaveProperty('error');
  });

  it('tải danh mục và lưới đúng Điểm khi có POS_OPERATION', async () => {
    await vi.waitFor(() => expect(page.items().length).toBe(1));
    expect(api.categories).toHaveBeenCalledWith('store-1');
    expect(api.catalog).toHaveBeenCalledWith(
      expect.objectContaining({ storeId: 'store-1', page: 0 }),
    );
    expect(page.categories().length).toBe(1);
  });

  it('chưa chọn Điểm thì không gọi API catalog', async () => {
    contextType.set('MERCHANT');
    fixture.detectChanges();
    await Promise.resolve();
    expect(page.storeId()).toBeNull();
    expect(api.catalog).not.toHaveBeenCalledWith(
      expect.objectContaining({ storeId: null }),
    );
  });

  it('Điểm mới thiếu POS_OPERATION thì không gọi API và báo thiếu quyền', async () => {
    canAtStore.mockReturnValue(false);
    currentStoreId.set('store-2');
    fixture.detectChanges();
    await vi.waitFor(() => expect(page.canOperate()).toBe(false));
    expect(api.catalog).not.toHaveBeenCalledWith(
      expect.objectContaining({ storeId: 'store-2' }),
    );
    expect(api.categories).not.toHaveBeenCalledWith('store-2');
  });

  it('đổi Điểm reset lọc/từ khóa/trang/kết quả quét', async () => {
    await vi.waitFor(() => expect(page.items().length).toBe(1));
    page.categoryId.set('c1');
    page.keyword.set('nuoc');
    page.page.set(2);
    page.scanResult.set({
      item: ITEM, scannedUnitCode: 'LON', sellingEnabled: true,
      posVisible: true, effectiveSellable: true, sellableReason: null,
    });
    currentStoreId.set('store-2');
    fixture.detectChanges();
    await vi.waitFor(() => expect(page.categoryId()).toBeNull());
    expect(page.keyword()).toBe('');
    expect(page.page()).toBe(0);
    expect(page.scanResult()).toBeNull();
  });

  it('quét mã xóa trắng ô ngay và spotlight đúng đơn vị Thùng', async () => {
    await vi.waitFor(() => expect(page.items().length).toBe(1));
    const input = document.createElement('input');
    input.value = '222';
    page.onScanEnter(input);
    expect(input.value).toBe('');
    await vi.waitFor(() => expect(page.scanResult()).not.toBeNull());
    expect(page.scanUnitLabel()).toBe('Thùng');
    expect(page.scanStockLabel()).toContain('2');
  });

  it('quét không thấy không hiện lỗi inline, chỉ xóa spotlight (toast báo)', async () => {
    page.scanResult.set({
      item: ITEM, scannedUnitCode: 'LON', sellingEnabled: true,
      posVisible: true, effectiveSellable: true, sellableReason: null,
    });
    api.scan.mockReturnValueOnce(
      throwError(() => ({ status: 404, error: { status: 'POS_SCAN_NOT_FOUND' } })),
    );
    const input = document.createElement('input');
    input.value = '999';
    page.onScanEnter(input);
    await vi.waitFor(() => expect(page.scanResult()).toBeNull());
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).not.toContain('POS_SCAN_NOT_FOUND');
    expect(text).not.toContain('Không tìm thấy sản phẩm với mã này.');
  });

  it('spotlight tự ẩn sau 6 giây, đóng tay ẩn ngay, gợi ý bấm đơn vị thay nút Thêm', async () => {
    vi.useFakeTimers();
    try {
      const input = document.createElement('input');
      input.value = '222';
      page.onScanEnter(input);
      expect(page.scanResult()).not.toBeNull();
      fixture.detectChanges();
      expect(
        fixture.nativeElement.querySelector('.pos-spotlight__close'),
      ).not.toBeNull();
      expect(fixture.nativeElement.textContent).not.toContain('Thêm vào giỏ');
      vi.advanceTimersByTime(5999);
      expect(page.scanResult()).not.toBeNull();
      vi.advanceTimersByTime(1);
      expect(page.scanResult()).toBeNull();

      page.onScanEnter(Object.assign(document.createElement('input'), { value: '222' }));
      expect(page.scanResult()).not.toBeNull();
      page.closeScanResult();
      expect(page.scanResult()).toBeNull();
    } finally {
      vi.useRealTimers();
    }
  });

  it('F2 đưa con trỏ về ô quét, không cướp focus khi có dialog', () => {
    const input = fixture.nativeElement.querySelector(
      '#pos-scan-input',
    ) as HTMLInputElement;
    const event = { key: 'F2', preventDefault: vi.fn() } as unknown as KeyboardEvent;
    page.onDocumentKeydown(event);
    expect(event.preventDefault).toHaveBeenCalled();
    expect(document.activeElement).toBe(input);

    input.blur();
    const dialog = document.createElement('div');
    dialog.className = 'p-dialog';
    document.body.appendChild(dialog);
    page.onDocumentKeydown(event);
    expect(document.activeElement).not.toBe(input);
    dialog.remove();
  });

  it('bấm đơn vị Thùng tạo giỏ rồi thêm đúng đơn vị đó', async () => {
    await vi.waitFor(() => expect(page.items().length).toBe(1));
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[1] });
    expect(cartApi.create).toHaveBeenCalledWith('store-1', expect.any(String));
    expect(cartApi.add).toHaveBeenCalledWith(
      'cart-1',
      expect.objectContaining({
        expectedVersion: 1, productId: 'p1', quantity: 1, unitCode: 'THUNG',
      }),
    );
    expect(page.cart()?.version).toBe(2);
  });

  it('quét trúng bán được tự thêm đúng đơn vị đã quét', async () => {
    const input = document.createElement('input');
    input.value = '222';
    page.onScanEnter(input);
    await vi.waitFor(() => expect(cartApi.add).toHaveBeenCalled());
    expect(cartApi.add).toHaveBeenCalledWith(
      'cart-1',
      expect.objectContaining({ productId: 'p1', unitCode: 'THUNG' }),
    );
    expect(page.scanResult()).not.toBeNull();
  });

  it('giỏ FROZEN quét chỉ hiện spotlight + thông báo, không thêm', async () => {
    page.cart.set(cartView(7, 'FROZEN'));
    const input = document.createElement('input');
    input.value = '222';
    page.onScanEnter(input);
    await vi.waitFor(() => expect(page.scanResult()).not.toBeNull());
    expect(cartApi.add).not.toHaveBeenCalled();
    expect(page.cartNotice()).toContain('Giỏ đang chốt');
  });

  it('sửa số lượng/xóa dòng/hủy giỏ gửi expectedVersion mới nhất', () => {
    page.cart.set(cartView(5));
    cartApi.quantity.mockReturnValueOnce(of(cartView(6)));
    cartApi.remove.mockReturnValueOnce(of(cartView(7)));
    const line = {
      id: 'line-1', productId: 'p1', quantity: 1, status: 'ACTIVE',
      version: 1, unitCode: 'LON', conversionRate: 1, baseUnitCode: 'LON',
      baseQuantity: 1, calculation: null, availableUnits: [],
    };
    page.onCartQuantityChange({ line, quantity: 3, unitCode: 'THUNG' });
    expect(cartApi.quantity).toHaveBeenCalledWith('cart-1', 'line-1', {
      expectedVersion: 5, quantity: 3, unitCode: 'THUNG',
    });
    page.onCartRemoveLine(line);
    expect(cartApi.remove).toHaveBeenCalledWith('cart-1', 'line-1', 6);
    page.onCartCancel();
    expect(cartApi.cancel).toHaveBeenCalledWith('cart-1', 7);
    expect(page.cart()).toBeNull();
  });

  it('lệnh giỏ gặp 409 thì xả lệnh xếp sau và nạp lại giỏ', async () => {
    page.cart.set(cartView(5));
    // Lệnh đầu tiên phải đang chờ thật (HTTP bất đồng bộ) thì lệnh thứ hai
    // mới nằm trong hàng đợi concatMap với epoch cũ và bị xả khi lỗi về.
    const pendingAdd = new Subject<PosCartView>();
    cartApi.add.mockReturnValueOnce(pendingAdd.asObservable());
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[1] });
    pendingAdd.error({
      status: 409, error: { status: 'CART_LINE_UNIT_CONFLICT' },
    });
    await vi.waitFor(() => expect(cartApi.current).toHaveBeenCalled());
    // Lệnh thứ hai xếp sau điểm lỗi bị queueEpoch xả, không gọi add nữa.
    expect(cartApi.add).toHaveBeenCalledTimes(1);
  });

  it('thêm giỏ bị chặn PROFILE_MISSING: banner + liên hệ quản lý khi không có quyền thuế, xả lệnh xếp sau, không nạp lại giỏ', async () => {
    await vi.waitFor(() => expect(page.items().length).toBe(1));
    const currentCallsBefore = cartApi.current.mock.calls.length;
    // Giữ lệnh đầu tiên đang chờ để lệnh thứ hai thật sự xếp hàng; lỗi
    // đồng bộ sẽ làm lệnh thứ hai thành lệnh mới và xóa banner thuế.
    const pendingAdd = new Subject<PosCartView>();
    cartApi.add.mockReturnValueOnce(pendingAdd.asObservable());
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[1] });
    pendingAdd.error({ status: 409, error: { status: 'PROFILE_MISSING' } });
    await vi.waitFor(() => expect(page.taxBlocked()).not.toBeNull());
    expect(page.taxBlocked()?.code).toBe('PROFILE_MISSING');
    expect(page.taxBlocked()?.message).toContain('chưa cấu hình thuế');
    expect(cartApi.add).toHaveBeenCalledTimes(1);
    expect(cartApi.current.mock.calls.length).toBe(currentCallsBefore);
    fixture.detectChanges();
    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('Liên hệ quản lý/chủ Chuỗi Kinh Doanh để cấu hình thuế.');
    expect(text).not.toContain('PROFILE_MISSING');
    expect(
      fixture.nativeElement.querySelector('.pos-tax-banner__action'),
    ).toBeNull();
  });

  it('có TAX_PROFILE_VIEW + TAX_PROFILE_MANAGEMENT thì nút Cấu hình thuế kích hoạt workspace Chuỗi rồi mới navigate', async () => {
    permissionCodes.set(
      new Set(['TAX_PROFILE_VIEW', 'TAX_PROFILE_MANAGEMENT']),
    );
    cartApi.add.mockReturnValueOnce(
      throwError(() => ({
        status: 409,
        error: { status: 'DIRECT_METHOD_NOT_YET_ENABLED' },
      })),
    );
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    await vi.waitFor(() => expect(page.taxBlocked()).not.toBeNull());
    expect(page.taxBlocked()?.message).toContain('chưa đáp ứng điều kiện bán tại POS');
    fixture.detectChanges();
    const button = fixture.nativeElement.querySelector(
      '.pos-tax-banner__action',
    ) as HTMLButtonElement;
    expect(button).not.toBeNull();
    expect(button.textContent).toContain('Cấu hình thuế');
    button.click();
    expect(activateWorkspace).toHaveBeenCalledWith('merchant-1');
    await vi.waitFor(() =>
      expect(navigateByUrl).toHaveBeenCalledWith('/dashboard/tax-profiles'),
    );
  });

  it('thêm giỏ thành công sau khi bị chặn thuế thì banner tự ẩn', async () => {
    cartApi.add.mockReturnValueOnce(
      throwError(() => ({ status: 409, error: { status: 'PROFILE_MISSING' } })),
    );
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    await vi.waitFor(() => expect(page.taxBlocked()).not.toBeNull());
    page.onUnitSelect({ item: ITEM, unit: ITEM.units[0] });
    await vi.waitFor(() => expect(page.taxBlocked()).toBeNull());
  });

  it('taxBlockedCode chỉ nhận hai mã thuế chặn bán', () => {
    expect(
      taxBlockedCode({ status: 409, error: { status: 'PROFILE_MISSING' } }),
    ).toBe('PROFILE_MISSING');
    expect(
      taxBlockedCode({
        status: 409,
        error: { status: 'DIRECT_METHOD_NOT_YET_ENABLED' },
      }),
    ).toBe('DIRECT_METHOD_NOT_YET_ENABLED');
    expect(
      taxBlockedCode({ status: 409, error: { status: 'CART_EMPTY' } }),
    ).toBeNull();
    expect(mapPosError({ status: 409, error: { status: 'PROFILE_MISSING' } }, 'fallback')).toContain('chưa cấu hình thuế');
  });

  it('error mapper đọc mã từ err.error.status', () => {
    expect(
      mapPosError(
        { status: 409, error: { status: 'PRODUCT_SCAN_CODE_AMBIGUOUS' } },
        'fallback',
      ),
    ).toContain('trùng nhiều sản phẩm');
    expect(mapPosError({ status: 403, error: {} }, 'fallback')).toContain(
      'chưa có quyền bán hàng',
    );
  });
});

describe('Thẻ sản phẩm POS', () => {
  async function card(item: PosCatalogItem) {
    await TestBed.configureTestingModule({
      imports: [PosProductCardComponent],
    }).compileComponents();
    const fixture = TestBed.createComponent(PosProductCardComponent);
    fixture.componentRef.setInput('item', item);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  it('giá 0 hiện 0, chưa cấu hình giá hiện đúng chữ', async () => {
    const zero = structuredClone(ITEM);
    zero.units[0].effectivePrice = 0;
    const zeroCard = await card(zero);
    expect(zeroCard.priceLabel(zeroCard.unit())).toBe('0 ₫');

    TestBed.resetTestingModule();
    const missing = structuredClone(ITEM);
    missing.units[0].priceConfigured = false;
    missing.units[0].effectivePrice = null;
    missing.units[0].priceStatus = 'PRICE_NOT_CONFIGURED';
    const missingCard = await card(missing);
    expect(missingCard.priceLabel(missingCard.unit())).toBe('Chưa cấu hình giá');
  });

  it('hàng dịch vụ không hiện tồn 0 giả', async () => {
    const service = structuredClone(ITEM);
    service.productKind = 'SERVICE';
    service.trackInventory = false;
    service.units[0].sellableQuantity = null;
    service.units[0].availableBaseQuantity = null;
    service.units[0].stockStatus = 'UNTRACKED';
    const serviceCard = await card(service);
    expect(serviceCard.stockLabel(serviceCard.unit())).toBe('Dịch vụ');
  });
});
