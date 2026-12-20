import { TestBed } from '@angular/core/testing';
import { describe, expect, it, vi } from 'vitest';
import { PosCartComponent } from './components/pos-cart.component';
import {
  PosCartLine,
  PosCartView,
  compareDecimal,
  parseQuantityInput,
} from './pos-cart.types';

function line(id: string, unitCode: string): PosCartLine {
  return {
    id,
    productId: 'p1',
    quantity: 1,
    status: 'ACTIVE',
    version: 1,
    unitCode,
    conversionRate: unitCode === 'THUNG' ? 24 : 1,
    baseUnitCode: 'LON',
    baseQuantity: unitCode === 'THUNG' ? 24 : 1,
    calculation: {
      productId: 'p1',
      unitCode,
      quantity: 1,
      conversionRate: unitCode === 'THUNG' ? 24 : 1,
      baseUnitCode: 'LON',
      baseQuantity: unitCode === 'THUNG' ? 24 : 1,
      unitPrice: 10000,
      currencyCode: 'VND',
      promotionId: null,
      promotionName: null,
      appliedUnitDiscount: 0,
      cappedByLegalLimit: false,
      unitPriceAfterDiscount: 10000,
      lineSubtotal: 10000,
      lineDiscountTotal: 0,
      lineNetTotal: 10000,
      vatRatePercent: 10,
      vatAmount: 909,
      linePayable: 10000,
      sellableQuantity: 48,
      sufficientStock: true,
      trackInventory: true,
      productKind: 'GOODS',
      productName: 'Nước ngọt lon',
      sku: 'NN01',
    },
    availableUnits: [
      { unitCode: 'LON', displayName: 'Lon', conversionFactor: 1 },
      { unitCode: 'THUNG', displayName: 'Thùng', conversionFactor: 24 },
    ],
  };
}

function cart(lines: PosCartLine[]): PosCartView {
  return {
    id: 'cart-1',
    storeId: 'store-1',
    customerId: null,
    status: 'ACTIVE',
    version: 5,
    lines,
    totals: {
      subtotal: 20000,
      promotionDiscountTotal: 0,
      netTotal: 20000,
      taxableBase: 18182,
      vatTotal: 1818,
      payableTotal: 20000,
      currencyCode: 'VND',
    },
    frozenExpiresAt: null,
    remainingSeconds: null,
  };
}

describe('Giỏ hàng POS 6B-1b', () => {
  it('đơn vị đã có dòng riêng bị khóa trong dropdown đổi đơn vị', async () => {
    await TestBed.configureTestingModule({
      imports: [PosCartComponent],
    }).compileComponents();
    const fixture = TestBed.createComponent(PosCartComponent);
    const lon = line('line-1', 'LON');
    const thung = line('line-2', 'THUNG');
    fixture.componentRef.setInput('cart', cart([lon, thung]));
    fixture.detectChanges();
    const component = fixture.componentInstance;
    expect(component.unitUsedByOtherLine(lon, 'THUNG')).toBe(true);
    expect(component.unitUsedByOtherLine(lon, 'LON')).toBe(false);
    expect(fixture.nativeElement.textContent).toContain('đã có dòng riêng');
    expect(fixture.nativeElement.textContent).toContain('Tổng thanh toán');
  });

  it('ô số lượng chặn mã vạch bắn nhầm, nhận số thập phân dấu phẩy', async () => {
    await TestBed.configureTestingModule({
      imports: [PosCartComponent],
    }).compileComponents();
    const fixture = TestBed.createComponent(PosCartComponent);
    const lon = line('line-1', 'LON');
    fixture.componentRef.setInput('cart', cart([lon]));
    fixture.detectChanges();
    const component = fixture.componentInstance;
    const emit = vi.spyOn(component.quantityChange, 'emit');

    const barcode = document.createElement('input');
    barcode.value = '8934567890123';
    component.onQuantityCommit(lon, barcode);
    expect(emit).not.toHaveBeenCalled();
    expect(component.quantityErrors()['line-1']).toContain('Số lượng chưa đúng');

    const decimal = document.createElement('input');
    decimal.value = '1,5';
    component.onQuantityCommit(lon, decimal);
    expect(emit).toHaveBeenCalledWith({ line: lon, quantity: 1.5, unitCode: 'LON' });
  });

  it('parseQuantityInput và so sánh thập phân bằng tỉ lệ nguyên', () => {
    expect(parseQuantityInput('2')).toBe(2);
    expect(parseQuantityInput('0')).toBeNull();
    expect(parseQuantityInput('-1')).toBeNull();
    expect(parseQuantityInput('12345678')).toBeNull();
    expect(compareDecimal(0.1 + 0.2, 0.3)).toBe(0);
  });
});
