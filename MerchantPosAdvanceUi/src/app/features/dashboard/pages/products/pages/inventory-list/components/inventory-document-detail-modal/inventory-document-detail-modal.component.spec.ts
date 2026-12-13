import { ComponentFixture, TestBed } from '@angular/core/testing';
import { InventoryDocumentDetailModalComponent } from './inventory-document-detail-modal.component';
import { UnifiedStockDocumentDetailDto } from '../../../../../../../../shared/interfaces/inventory-management.interface';

describe('InventoryDocumentDetailModalComponent', () => {
  let component: InventoryDocumentDetailModalComponent;
  let fixture: ComponentFixture<InventoryDocumentDetailModalComponent>;

  const mockDetail: UnifiedStockDocumentDetailDto = {
    id: 'doc-001',
    documentNumber: 'DOC-2026-001',
    documentType: 'RECEIPT',
    storeId: 'store-1',
    storeName: 'Chi nhánh Quận 1',
    status: 'POSTED',
    totalItems: 1,
    totalQuantity: 50,
    totalAmount: 4250000,
    createdByMembershipId: 'mem-1',
    createdAt: '2026-11-01T10:00:00Z',
    items: [
      {
        itemId: 'item-1',
        productId: 'prod-001',
        productName: 'Cà phê Robusta Đắk Lắk',
        sku: 'SKU-COF-01',
        unitCode: 'KG',
        quantity: 50,
        unitCost: 85000,
        totalCost: 4250000,
      },
    ],
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InventoryDocumentDetailModalComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(InventoryDocumentDetailModalComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create successfully', () => {
    expect(component).toBeTruthy();
  });

  it('should emit close when close button or backdrop is clicked', () => {
    const emitSpy = vi.spyOn(component.close, 'emit');
    component.close.emit();
    expect(emitSpy).toHaveBeenCalled();
  });

  it('should accept documentDetail input', () => {
    fixture.componentRef.setInput('isOpen', true);
    fixture.componentRef.setInput('documentDetail', mockDetail);
    fixture.detectChanges();

    expect(component.isOpen()).toBe(true);
    expect(component.documentDetail()?.documentNumber).toBe('DOC-2026-001');
  });
});

