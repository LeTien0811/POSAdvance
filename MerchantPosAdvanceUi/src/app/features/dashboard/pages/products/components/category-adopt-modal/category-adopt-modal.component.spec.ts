import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { CategoryAdoptModalComponent } from './category-adopt-modal.component';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { Category, StoreCategoryBinding } from '../../../../../../shared/interfaces/category.interface';
import { signal } from '@angular/core';

describe('CategoryAdoptModalComponent - Contract & Workflow', () => {
  let component: CategoryAdoptModalComponent;
  let fixture: ComponentFixture<CategoryAdoptModalComponent>;
  let mockCategoryService: any;
  let mockStoreContextService: any;
  let mockNotificationService: any;
  let mockLogger: any;

  const mockCategory: Category = {
    id: 'source-cat-1',
    name: 'Cà phê đặc sản',
    description: '',
    code: 'CAT-COFFEE',
    scope: 'MERCHANT_WIDE',
    status: 'ACTIVE',
    productCount: 12,
    isPrimary: true,
  };

  const mockBinding: StoreCategoryBinding = {
    bindingId: 'bind-uuid-1234',
    sourceCategoryId: 'source-cat-1',
    merchantId: 'merchant-uuid-5678',
    storeId: 'store-uuid-9999',
    localName: 'Cà phê đặc sản',
    status: 'ACTIVE',
    sourceVersion: 1,
    localVersion: 1,
    lastSyncedVersion: 1,
    adoptionMode: 'WITH_ANCESTORS',
    syncSubscription: true,
    adoptedAt: '2026-11-19T10:00:00',
  };

  beforeEach(async () => {
    mockCategoryService = {
      getCategoriesPaged: vi.fn().mockReturnValue(of({ items: [mockCategory], totalElements: 1 })),
      previewAdoption: vi.fn().mockReturnValue(throwError(() => new Error('BLOCKED_BACKEND_ENDPOINT'))),
      adoptCategories: vi.fn().mockReturnValue(
        of({
          adoptedCount: 1,
          message: 'Tiếp nhận danh mục thành công.',
          binding: mockBinding,
        }),
      ),
    };

    mockStoreContextService = {
      currentStoreId: signal('store-uuid-9999'),
      stores: signal([
        { storeId: 'store-uuid-9999', storeName: 'Chi nhánh Quận 1', id: 'store-uuid-9999', name: 'Chi nhánh Quận 1' },
      ]),
    };

    mockNotificationService = {
      success: vi.fn(),
      error: vi.fn(),
      warn: vi.fn(),
      info: vi.fn(),
    };

    mockLogger = {
      debug: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    await TestBed.configureTestingModule({
      imports: [CategoryAdoptModalComponent],
      providers: [
        { provide: CategoryService, useValue: mockCategoryService },
        { provide: StoreContextService, useValue: mockStoreContextService },
        { provide: NotificationService, useValue: mockNotificationService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(CategoryAdoptModalComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo thành công với cấu hình wizard mặc định', () => {
    expect(component).toBeTruthy();
    expect(component.currentStep()).toBe(1);
    expect(component.selectedMode()).toBe('WITH_ANCESTORS');
    expect(component.selectedSyncStrategy()).toBe('COPY_ONLY');
  });

  it('cho phép chuyển đổi giữa các adoptionMode (SINGLE, WITH_ANCESTORS, SUBTREE)', () => {
    component.selectedMode.set('SINGLE');
    expect(component.selectedMode()).toBe('SINGLE');

    component.selectedMode.set('SUBTREE');
    expect(component.selectedMode()).toBe('SUBTREE');

    component.selectedMode.set('WITH_ANCESTORS');
    expect(component.selectedMode()).toBe('WITH_ANCESTORS');
  });

  it('cho phép chọn trạng thái đồng bộ syncSubscription (COPY_ONLY vs SUBSCRIBE_SYNC)', () => {
    component.selectedSyncStrategy.set('SUBSCRIBE_SYNC');
    expect(component.selectedSyncStrategy()).toBe('SUBSCRIBE_SYNC');

    component.selectedSyncStrategy.set('COPY_ONLY');
    expect(component.selectedSyncStrategy()).toBe('COPY_ONLY');
  });

  it('legacy adapter forwards the payload and only displays success after an explicit service response', () => {
    component.selectedSourceCategory.set(mockCategory);
    component.selectedTargetStoreId.set('store-uuid-9999');
    component.selectedMode.set('SUBTREE');
    component.selectedSyncStrategy.set('SUBSCRIBE_SYNC');
    component.customCodePrefix.set('CN1');
    component.autoResolveConflict.set(true);

    component.executeAdoption();

    expect(mockCategoryService.adoptCategories).toHaveBeenCalledWith({
      sourceCategoryId: 'source-cat-1',
      targetStoreId: 'store-uuid-9999',
      mode: 'SUBTREE',
      syncStrategy: 'SUBSCRIBE_SYNC',
      customCodePrefix: 'CN1',
      autoResolveConflict: true,
    });

    expect(component.currentStep()).toBe(8);
    expect(component.resultSummary()?.binding?.bindingId).toBe('bind-uuid-1234');
    expect(mockNotificationService.success).toHaveBeenCalledWith(component.resultSummary()?.message);
    expect(mockNotificationService.success).toHaveBeenCalledWith('Tiếp nhận danh mục thành công.');
  });

  it('không tạo preview giả khi backend từ chối endpoint đã loại bỏ', () => {
    component.selectedSourceCategory.set(mockCategory);
    component.selectedTargetStoreId.set('store-uuid-9999');
    component.currentStep.set(6);
    component.fetchPreviewAndAdvance();
    expect(component.previewData()).toBeNull();
    expect(component.currentStep()).toBe(6);
    expect(component.errorMessage()).toContain('BLOCKED_BACKEND_ENDPOINT');
    expect(mockCategoryService.adoptCategories).not.toHaveBeenCalled();
  });

  it('xử lý khi Backend trả lỗi và hiển thị thông báo lỗi', () => {
    mockCategoryService.adoptCategories.mockReturnValue(
      throwError(() => ({ message: 'Binding đã tồn tại hoặc danh mục cha chưa được liên kết' })),
    );

    component.selectedSourceCategory.set(mockCategory);
    component.selectedTargetStoreId.set('store-uuid-9999');

    component.executeAdoption();

    expect(component.errorMessage()).toBe('Binding đã tồn tại hoặc danh mục cha chưa được liên kết');
    expect(component.currentStep()).toBe(1); // Giữ nguyên bước hiện tại khi lỗi
    expect(component.resultSummary()).toBeNull();
    expect(mockNotificationService.success).not.toHaveBeenCalled();
  });
});
