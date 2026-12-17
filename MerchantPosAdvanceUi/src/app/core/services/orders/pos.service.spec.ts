import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { ApiService } from '../systems/api.service';
import { AuthService } from '../merchants/auth.service';
import { OrderService } from './order.service';
import { ProductManagementQueryService } from '../products/product-management-query.service';
import { PosProduct, PosService } from './pos.service';

const base = {
  productId: 'p1', productName: 'Cà phê', sku: 'CF1', unitCode: 'PCS',
  categoryId: 'c1', categoryName: 'Đồ uống', storeId: 'store-1',
  productStatus: 'ACTIVE', effectivePrice: 25000, currencyCode: 'VND',
  restrictedStoreId: null, productKind: 'GOODS', trackInventory: true,
  vatClassification: 'VAT_8',
  sellingUnits: [{ unitCode: 'PCS', displayName: 'Cái', symbol: 'cái', conversionFactor: 1,
    isBaseUnit: true, allowFractional: false, decimalPrecision: 0, effectivePrice: 25000,
    currencyCode: 'VND', priceConfigured: true, conversionId: null, conversionVersion: null }],
};

function serviceWith(rows: unknown[]) {
  TestBed.configureTestingModule({ providers: [
    { provide: ApiService, useValue: { get: () => of({ content: rows, totalElements: rows.length }) } },
    { provide: AuthService, useValue: { workspaceContextKey: () => 'ctx', sessionIdentity: () => 'cashier@example.com' } },
    { provide: OrderService, useValue: {} },
    { provide: ProductManagementQueryService, useValue: {} },
  ] });
  return TestBed.inject(PosService);
}

describe('PosService.getProducts DTO (DEC-QA-17)', () => {
  it('valid response maps to typed PosProduct usable in cart', () => {
    let cart: { product: PosProduct; quantity: number }[] = [];
    serviceWith([base]).getProducts('store-1', '', 0).subscribe((res) => {
      cart = [{ product: res.content[0], quantity: 2 }];
      expect(res.content[0].name).toBe('Cà phê');
      expect(res.content[0].sellingUnits[0].unitCode).toBe('PCS');
    });
    expect(cart[0].quantity * cart[0].product.effectiveDisplayPrice).toBe(50000);
  });
  it('rejects wrong store and restricted other store', () => {
    expect(() => serviceWith([{ ...base, storeId: 'store-2' }])
      .getProducts('store-1', '', 0).subscribe()).toThrow('INVALID_SELLING_PRICE_OR_STORE');
    TestBed.resetTestingModule();
    expect(() => serviceWith([{ ...base, restrictedStoreId: 'store-2' }])
      .getProducts('store-1', '', 0).subscribe()).toThrow('INVALID_SELLING_PRICE_OR_STORE');
  });
  it('rejects invalid price; inactive/unpriced excluded', () => {
    expect(() => serviceWith([{ ...base, effectivePrice: 0 }])
      .getProducts('store-1', '', 0).subscribe()).toThrow('INVALID_SELLING_PRICE_OR_STORE');
    TestBed.resetTestingModule();
    serviceWith([{ ...base, productStatus: 'INACTIVE' }, { ...base, productId: 'p2', effectivePrice: null }])
      .getProducts('store-1', '', 0).subscribe((res) => expect(res.content).toEqual([]));
  });
});
