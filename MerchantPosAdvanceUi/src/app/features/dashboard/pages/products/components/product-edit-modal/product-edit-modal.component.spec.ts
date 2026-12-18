import { of } from 'rxjs';
import { UnitOfMeasureService } from '../../../../../../core/services/products/unit-of-measure.service';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ProductEditModalComponent } from './product-edit-modal.component';
import { Product } from '../../../../../../shared/interfaces/product.interface';

describe('ProductEditModalComponent', () => {
  let component: ProductEditModalComponent;
  let fixture: ComponentFixture<ProductEditModalComponent>;

  const mockProduct: Product = {
    id: 'prod-001',
    name: 'Cà phê Robusta Đắk Lắk',
    categoryId: 'cat-bev',
    categoryName: 'Đồ uống',
    unitCode: 'KG',
    sku: 'SKU-COFFEE-01',
    barcode: '8935001234567',
    trackInventory: true,
    status: 'ACTIVE',
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProductEditModalComponent],
      providers: [{ provide: UnitOfMeasureService, useValue: { listCanonicalUnits: () => of([]) } }],
    }).compileComponents();

    fixture = TestBed.createComponent(ProductEditModalComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('should emit cancel when onCancel is called', () => {
    const emitSpy = vi.spyOn(component.cancel, 'emit');
    component.onCancel();
    expect(emitSpy).toHaveBeenCalled();
  });

  it('should not emit save when form is invalid', () => {
    const emitSpy = vi.spyOn(component.save, 'emit');
    component.form.patchValue({ name: '', categoryId: '' });
    component.onSubmit();
    expect(emitSpy).not.toHaveBeenCalled();
    expect(component.form.invalid).toBe(true);
  });

  it('should emit save with proper payload when form is valid', () => {
    // Set input
    fixture.componentRef.setInput('product', mockProduct);
    fixture.detectChanges();

    const emitSpy = vi.spyOn(component.save, 'emit');

    component.form.patchValue({
      name: 'Cà phê Culi Đắk Lắk',
      categoryId: 'cat-bev',
      unitCode: 'BỊCH',
      sku: 'SKU-COFFEE-CULI',
      barcode: '8935009999999',
      trackInventory: true,
      status: 'ACTIVE',
    });

    component.onSubmit();

    expect(emitSpy).toHaveBeenCalledWith({
      id: 'prod-001',
      data: {
        name: 'Cà phê Culi Đắk Lắk',
        categoryId: 'cat-bev',
        unitCode: 'BỊCH',
        sku: 'SKU-COFFEE-CULI',
        barcode: '8935009999999',
        trackInventory: true,
        status: 'ACTIVE',
        taxProfileCode: undefined,
        imageUrl: undefined,
      },
    });
  });
});

