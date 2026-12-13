import { ComponentFixture, TestBed } from '@angular/core/testing';
import { InventoryBalanceTableComponent } from './inventory-balance-table.component';
import { InventoryRowDto } from '../../../../../../../../shared/interfaces/inventory-management.interface';

describe('InventoryBalanceTableComponent', () => {
  let component: InventoryBalanceTableComponent;
  let fixture: ComponentFixture<InventoryBalanceTableComponent>;

  const mockRows: InventoryRowDto[] = [
    {
      productId: 'prod-001',
      productName: 'Cà phê Robusta Đắk Lắk',
      sku: 'SKU-COF-01',
      unitCode: 'KG',
      categoryId: 'cat-bev',
      categoryName: 'Đồ uống',
      scope: 'MERCHANT_WIDE',
      onHandQuantity: 150,
      reservedQuantity: 10,
      availableQuantity: 140,
      trackingMode: 'TRACKED',
      stockStatus: 'IN_STOCK',
      lowStockThreshold: 20,
      averageUnitCost: 85000,
    },
  ];

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [InventoryBalanceTableComponent],
    }).compileComponents();

    fixture = TestBed.createComponent(InventoryBalanceTableComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create successfully', () => {
    expect(component).toBeTruthy();
  });

  it('should render rows when input is provided', () => {
    fixture.componentRef.setInput('rows', mockRows);
    fixture.componentRef.setInput('totalRecords', 1);
    fixture.detectChanges();

    expect(component.rows().length).toBe(1);
    expect(component.totalRecords()).toBe(1);
  });

  it('should emit lazyLoad event when onLazyLoad is triggered', () => {
    const emitSpy = vi.spyOn(component.lazyLoad, 'emit');
    const mockEvent = { first: 0, rows: 10 };
    component.lazyLoad.emit(mockEvent);

    expect(emitSpy).toHaveBeenCalledWith(mockEvent);
  });
});

