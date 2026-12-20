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
          },
        },
        { provide: Router, useValue: { navigateByUrl } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(PosPage);
    page = fixture.componentInstance;
    fixture.detectChanges();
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
    expect(cartApi.remove).toHaveBeenCalledWith('cart-1', 'line-1', 3);
    page.onCartCancel();
    expect(cartApi.cancel).toHaveBeenCalledWith('cart-1', 4);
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
    expect(page.taxBlocked()?.message).toContain('chưa mở bán tại POS');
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
