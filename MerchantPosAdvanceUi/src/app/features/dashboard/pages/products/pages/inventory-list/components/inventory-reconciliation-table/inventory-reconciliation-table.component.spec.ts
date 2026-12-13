import { ComponentFixture, TestBed } from '@angular/core/testing';
import { InventoryReconciliationTableComponent } from './inventory-reconciliation-table.component';
import {
  InventoryReconciliationDto,
  LotReconciliationResponse,
} from '../../../../../../../../shared/interfaces/inventory-management.interface';

describe('InventoryReconciliationTableComponent - Audit & Mismatch Detection', () => {
  let component: InventoryReconciliationTableComponent;
  let fixture: ComponentFixture<InventoryReconciliationTableComponent>;

  const matchedRow: InventoryReconciliationDto = {
    storeId: 'store-1',
    storeName: 'Chi nhánh 1',
    productId: 'prod-1',
    productName: 'Cà phê Robusta',
    sku: 'CF-ROB-001',
    unitCode: 'GÓI',
    currentOnHandQty: 10,
    calculatedOnHandQty: 10,
    difference: 0,
    movementCount: 5,
    hasOpeningBalance: true,
    status: 'MATCHED',
    reconciledAt: '2026-11-19T10:00:00',
    details: 'Khớp hoàn toàn với 5 biến động',
  };

  const mismatchedRow: InventoryReconciliationDto = {
    storeId: 'store-1',
    storeName: 'Chi nhánh 1',
    productId: 'prod-2',
    productName: 'Sữa đặc Ngôi Sao',
    sku: 'MILK-002',
    unitCode: 'HỘP',
    currentOnHandQty: 15,
    calculatedOnHandQty: 10,
    difference: 5,
    movementCount: 3,
    hasOpeningBalance: true,
    status: 'MISMATCHED',
    reconciledAt: '2026-11-19T10:00:00',
    details: 'Sai lệch tồn kho: Thực tế = 15, Tính toán = 10, Chênh lệch = 5',
  };

  const lotAuditMatched: LotReconciliationResponse = {
    storeId: 'store-1',
    allMatched: true,
    totalCheckedProducts: 2,
    items: [
      { merchantProductId: 'prod-1', inventoryBalanceOnHand: 10, sumLotBalanceOnHand: 10, status: 'MATCHED' },
      { merchantProductId: 'prod-2', inventoryBalanceOnHand: 15, sumLotBalanceOnHand: 15, status: 'MATCHED' },
    ],
  };

  const lotAuditMismatched: LotReconciliationResponse = {
    storeId: 'store-1',
    allMatched: false,
    totalCheckedProducts: 2,
    items: [
      { merchantProductId: 'prod-1', inventoryBalanceOnHand: 10, sumLotBalanceOnHand: 10, status: 'MATCHED' },
      { merchantProductId: 'prod-2', inventoryBalanceOnHand: 15, sumLotBalanceOnHand: 10, status: 'MISMATCHED' },
    ],
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InventoryReconciliationTableComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(InventoryReconciliationTableComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo thành công với bộ lọc ALL mặc định', () => {
    expect(component).toBeTruthy();
    expect(component.activeStatusFilter()).toBe('ALL');
  });

  it('phát hiện đúng số lượng bản ghi sai lệch (mismatchedCount)', () => {
    fixture.componentRef.setInput('rows', [matchedRow, mismatchedRow]);
    fixture.detectChanges();

    expect(component.mismatchedCount()).toBe(1);
    expect(component.matchedCount()).toBe(1);
    expect(component.hasMismatches()).toBe(true);
  });

  it('chỉ coi là đối soát thành công (isAllVerifiedMatched=true) khi tất cả dòng đều MATCHED và lot audit khớp', () => {
    fixture.componentRef.setInput('rows', [matchedRow]);
    fixture.componentRef.setInput('lotReconciliation', lotAuditMatched);
    fixture.detectChanges();

    expect(component.isAllVerifiedMatched()).toBe(true);
  });

  it('KHÔNG coi là thành công khi có dòng lệch, ngay cả khi HTTP request thành công 200', () => {
    fixture.componentRef.setInput('rows', [matchedRow, mismatchedRow]);
    fixture.componentRef.setInput('lotReconciliation', lotAuditMatched);
    fixture.detectChanges();

    expect(component.isAllVerifiedMatched()).toBe(false);
  });

  it('KHÔNG coi là thành công khi lotReconciliation có allMatched=false', () => {
    fixture.componentRef.setInput('rows', [matchedRow]);
    fixture.componentRef.setInput('lotReconciliation', lotAuditMismatched);
    fixture.detectChanges();

    expect(component.isAllVerifiedMatched()).toBe(false);
  });

  it('bộ lọc trạng thái hoạt động chính xác khi lọc MATCHED và MISMATCHED', () => {
    fixture.componentRef.setInput('rows', [matchedRow, mismatchedRow]);
    fixture.detectChanges();

    component.activeStatusFilter.set('MISMATCHED');
    expect(component.filteredRows().length).toBe(1);
    expect(component.filteredRows()[0].productId).toBe('prod-2');

    component.activeStatusFilter.set('MATCHED');
    expect(component.filteredRows().length).toBe(1);
    expect(component.filteredRows()[0].productId).toBe('prod-1');

    component.activeStatusFilter.set('ALL');
    expect(component.filteredRows().length).toBe(2);
  });

  it('lấy đúng số lượng tổng tồn lô getLotTotalForProduct từ lotReconciliation', () => {
    fixture.componentRef.setInput('lotReconciliation', lotAuditMatched);
    fixture.detectChanges();

    expect(component.getLotTotalForProduct('prod-1')).toBe(10);
    expect(component.getLotTotalForProduct('non-existent')).toBeNull();
  });
});
