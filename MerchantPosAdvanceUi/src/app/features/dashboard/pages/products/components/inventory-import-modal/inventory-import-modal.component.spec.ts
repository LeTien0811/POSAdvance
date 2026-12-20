import { TestBed } from '@angular/core/testing';
import { of, Subject } from 'rxjs';
import { describe, it, expect, vi } from 'vitest';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { StoreProductManagementItem } from '../../../../../../shared/interfaces/product-management.interface';
import { InventoryImportModalComponent } from './inventory-import-modal.component';

const PRODUCT = {
  productId: 'product-1', storeId: 'store-1', name: 'Trà đóng chai', unitCode: 'PIECE',
  trackInventory: true, inventoryTrackingMode: 'LOT_TRACKED', pickingPolicy: 'FEFO',
} as StoreProductManagementItem;

function setup() {
  const api = {
    getReceiptProducts: vi.fn(() => of([PRODUCT])),
    createReceipt: vi.fn(() => of({ id: 'receipt-1', receiptNo: 'PN-test', status: 'DRAFT' })),
    findReceipt: vi.fn(), postReceipt: vi.fn(),
  };
  TestBed.configureTestingModule({ providers: [
    { provide: InventoryManagementService, useValue: api },
    { provide: AuthorizationFacade, useValue: { can: () => true } },
  ] });
  const c = TestBed.runInInjectionContext(() => new InventoryImportModalComponent());
  c.isOpen = true;
  c.storeId = 'store-1';
  c.receiptNo.set('PN-test');
  c.products.set([PRODUCT]);
  c.selectProduct(PRODUCT.productId);
  return { c, api };
}

describe('Stock receipt lot entry', () => {
  it('blocks missing code/FEFO expiry and manufacture-after-expiry', () => {
    const { c } = setup();
    c.addItem();
    expect(c.error()).toContain('mã lô');
    c.lotCode.set('LOT-A');
    c.addItem();
    expect(c.error()).toContain('hạn sử dụng');
    c.manufacturedAt.set('2030-01-05T12:00');
    c.expiryAt.set('2030-01-04T12:00');
    c.addItem();
    expect(c.error()).toContain('sau ngày sản xuất');
    expect(c.items()).toHaveLength(0);
  });

  it('keeps two separate lots in one receipt and sends exact canonical fields', () => {
    const { c, api } = setup();
    for (const lot of ['LOT-A', 'LOT-B']) {
      c.selectProduct(PRODUCT.productId);
      c.lotCode.set(' ' + lot + ' ');
      c.expiryAt.set('2030-03-20T12:00');
      c.addItem();
    }
    c.create();
    expect(api.createReceipt).toHaveBeenCalledWith(expect.objectContaining({
      storeId: 'store-1',
      items: ['LOT-A', 'LOT-B'].map(lotCode => ({
        merchantProductId: 'product-1', unitCode: 'PIECE', quantityReceived: 1, unitCost: 0,
        expiryAt: '2030-03-20T12:00', lotCode,
      })),
    }));
    c.storeId = 'other-store';
    c.post();
    c.inspect();
    expect(api.postReceipt).not.toHaveBeenCalled();
    expect(api.findReceipt).not.toHaveBeenCalled();
  });

  it('FIFO accepts an undated lot without inventing manufacture or expiry', () => {
    const { c, api } = setup();
    c.products.set([{ ...PRODUCT, pickingPolicy: 'FIFO' }]);
    c.lotCode.set('LOT-F');
    c.addItem();
    c.create();
    const item = (api.createReceipt.mock.calls[0] as unknown as [{ items: unknown[] }])[0].items[0];
    expect(item).toMatchObject({ lotCode: 'LOT-F' });
    expect(item).not.toHaveProperty('expiryAt');
    expect(item).not.toHaveProperty('manufacturedAt');
  });

  it('does not show a stale product result after the store changes', () => {
    const { c, api } = setup();
    const pending = new Subject<StoreProductManagementItem[]>();
    api.getReceiptProducts.mockReturnValue(pending);
    c.search('Trà');
    c.storeId = 'store-2';
    pending.next([PRODUCT]); pending.complete();
    expect(c.products()).toEqual([]);
  });
});
