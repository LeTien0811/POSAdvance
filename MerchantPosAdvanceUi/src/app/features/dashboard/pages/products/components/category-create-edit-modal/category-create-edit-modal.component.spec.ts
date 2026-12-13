import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of } from 'rxjs';
import { CategoryCreateEditModalComponent } from './category-create-edit-modal.component';
import { BusinessActivitiesService } from '../../../../../../core/services/merchants/bussines-activitites.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { CategoryRequest } from '../../../../../../shared/interfaces/category.interface';

describe('CategoryCreateEditModalComponent', () => {
  let component: CategoryCreateEditModalComponent;
  let fixture: ComponentFixture<CategoryCreateEditModalComponent>;

  let mockBusinessActivitiesService: any;
  let mockLogger: any;
  let mockStoreContextService: any;

  const mockStores = [
    { storeId: 'store-01', id: 'store-01', storeName: 'Chi nhánh Quận 1', name: 'Chi nhánh Quận 1' },
    { storeId: 'store-02', id: 'store-02', storeName: 'Chi nhánh Thủ Đức', name: 'Chi nhánh Thủ Đức' },
  ];

  beforeEach(async () => {
    mockBusinessActivitiesService = {
      getActivities: vi.fn().mockReturnValue(of({ content: [] })),
    };

    mockLogger = {
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
      debug: vi.fn(),
    };

    mockStoreContextService = {
      stores: signal(mockStores),
      canSwitchStore: signal(true),
      isMember: signal(false),
      currentStoreId: signal<string | null>('store-01'),
      isMerchantScope: signal(false),
      isStoreSelected: signal(true),
      currentStoreName: signal('Chi nhánh Quận 1'),
    };

    await TestBed.configureTestingModule({
      imports: [CategoryCreateEditModalComponent],
      providers: [
        { provide: BusinessActivitiesService, useValue: mockBusinessActivitiesService },
        { provide: NGXLogger, useValue: mockLogger },
        { provide: StoreContextService, useValue: mockStoreContextService },
      ],
    }).compileComponents();
  });

  function createComponent(): void {
    fixture = TestBed.createComponent(CategoryCreateEditModalComponent);
    component = fixture.componentInstance;
  }

  it('khởi tạo thành công', () => {
    createComponent();
    expect(component).toBeTruthy();
  });

  it('mặc định chọn STORE khi storeContextService đang chọn cửa hàng cụ thể', () => {
    mockStoreContextService.isMerchantScope.set(false);
    mockStoreContextService.currentStoreId.set('store-01');

    createComponent();
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();

    expect(component.form.get('scopeType')?.value).toBe('STORE');
    expect(component.form.get('storeId')?.value).toBe('store-01');
    expect(component.form.get('storeId')?.hasValidator).toBeDefined();
  });

  it('mặc định chọn MERCHANT khi storeContextService đang ở phạm vi toàn bộ Merchant', () => {
    mockStoreContextService.isMerchantScope.set(true);
    mockStoreContextService.currentStoreId.set(null);

    createComponent();
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();

    expect(component.form.get('scopeType')?.value).toBe('MERCHANT');
    expect(component.form.get('storeId')?.value).toBe('');
  });

  it('thay đổi scopeType sang STORE yêu cầu chọn storeId bắt buộc', () => {
    mockStoreContextService.isMerchantScope.set(true);
    mockStoreContextService.currentStoreId.set(null);

    createComponent();
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();

    // Chuyển sang STORE
    component.form.get('scopeType')?.setValue('STORE');
    fixture.detectChanges();

    expect(component.form.get('scopeType')?.value).toBe('STORE');
    // Phải có storeId mặc định từ danh sách stores
    expect(component.form.get('storeId')?.value).toBe('store-01');

    // Nếu xóa storeId thì form phải invalid
    component.form.get('storeId')?.setValue('');
    expect(component.form.get('storeId')?.valid).toBe(false);
  });

  it('phát sự kiện confirm với payload hợp lệ cho STORE', () => {
    mockStoreContextService.isMerchantScope.set(false);
    mockStoreContextService.currentStoreId.set('store-02');

    createComponent();
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();

    component.form.patchValue({
      name: 'Trà Sữa Đặc Biệt',
      code: 'CAT-MILKTEA',
      scopeType: 'STORE',
      storeId: 'store-02',
    });

    let emittedPayload: CategoryRequest | undefined;
    component.confirm.subscribe((val) => {
      emittedPayload = val;
    });

    component.onSubmit();

    expect(emittedPayload).toBeDefined();
    expect(emittedPayload?.name).toBe('Trà Sữa Đặc Biệt');
    expect(emittedPayload?.scope).toBe('STORE');
    expect(emittedPayload?.storeId).toBe('store-02');
  });

  it('phát sự kiện confirm với payload hợp lệ cho MERCHANT', () => {
    mockStoreContextService.isMerchantScope.set(true);
    mockStoreContextService.currentStoreId.set(null);

    createComponent();
    fixture.componentRef.setInput('isOpen', true);
    fixture.detectChanges();

    component.form.patchValue({
      name: 'Thực Phẩm & Bánh Ngọt',
      code: 'CAT-FOOD',
      scopeType: 'MERCHANT',
      storeId: '',
    });

    let emittedPayload: CategoryRequest | undefined;
    component.confirm.subscribe((val) => {
      emittedPayload = val;
    });

    component.onSubmit();

    expect(emittedPayload).toBeDefined();
    expect(emittedPayload?.name).toBe('Thực Phẩm & Bánh Ngọt');
    expect(emittedPayload?.scope).toBe('MERCHANT');
    expect(emittedPayload?.storeId).toBeUndefined();
  });
});

