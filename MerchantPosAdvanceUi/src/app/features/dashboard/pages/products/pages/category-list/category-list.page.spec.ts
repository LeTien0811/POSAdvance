import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { presentationAuthorization } from '../../../../../../core/authorization/authorization.test-fixture';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { provideAnimationsAsync } from '@angular/platform-browser/animations/async';
import { CategoryListPage } from './category-list.page';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import { BusinessActivitiesService } from '../../../../../../core/services/merchants/bussines-activitites.service';
import { Category } from '../../../../../../shared/interfaces/category.interface';

describe('CategoryListPage', () => {
  let component: CategoryListPage;
  let fixture: ComponentFixture<CategoryListPage>;

  let mockCategoryService: any;
  let mockNotificationService: any;
  let mockLogger: any;
  let mockStoreContextService: any;
  let mockBusinessActivitiesService: any;

  const mockCategories: Category[] = [
    {
      id: 'cat-1',
      code: 'CAT-1',
      name: 'Đồ Uống',
      description: '',
      scope: 'MERCHANT',
      status: 'ACTIVE',
      productCount: 10,
    },
    {
      id: 'cat-2',
      code: 'CAT-2',
      name: 'Bánh Mì',
      description: '',
      scope: 'MERCHANT',
      status: 'ACTIVE',
      productCount: 5,
    },
  ];

  beforeEach(async () => {
    mockCategoryService = {
      getCategoryTreeFromBackend: vi.fn().mockReturnValue(throwError(() => new Error('BLOCKED_BACKEND_ENDPOINT'))),
      getStoreCategoryTree: vi.fn().mockReturnValue(throwError(() => new Error('BLOCKED_BACKEND_ENDPOINT'))),
      getCategoriesPaged: vi.fn().mockReturnValue(
        of({
          items: mockCategories,
          totalElements: 2,
          totalPages: 1,
          page: 0,
          size: 10,
        }),
      ),
      createCategory: vi.fn().mockReturnValue(of(mockCategories[0])),
      updateCategory: vi.fn().mockReturnValue(of(mockCategories[0])),
      deleteCategory: vi.fn().mockReturnValue(of('Đã xóa thành công')),
    };

    mockNotificationService = {
      success: vi.fn(),
      error: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
    };

    mockLogger = {
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
      debug: vi.fn(),
    };

    mockStoreContextService = {
      stores: signal([
        { storeId: 'store-01', id: 'store-01', storeName: 'Chi nhánh Quận 1', name: 'Chi nhánh Quận 1' },
      ]),
      canSwitchStore: signal(true),
      isMember: signal(false),
      currentStoreId: signal<string | null>('store-01'),
      isMerchantScope: signal(false),
      isStoreSelected: signal(true),
      currentStoreName: signal('Chi nhánh Quận 1'),
      setCurrentStore: vi.fn().mockReturnValue(true),
      selectMerchantScope: vi.fn().mockReturnValue(true),
    };

    mockBusinessActivitiesService = {
      getActivities: vi.fn().mockReturnValue(of({ content: [] })),
    };

    await TestBed.configureTestingModule({
      imports: [CategoryListPage],
      providers: [
        { provide: AuthorizationFacade, useValue: presentationAuthorization },
        provideAnimationsAsync(),
        { provide: CategoryService, useValue: mockCategoryService },
        { provide: NotificationService, useValue: mockNotificationService },
        { provide: NGXLogger, useValue: mockLogger },
        { provide: StoreContextService, useValue: mockStoreContextService },
        { provide: BusinessActivitiesService, useValue: mockBusinessActivitiesService },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(CategoryListPage);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('khởi tạo bảng phẳng theo DEC-CAT, không gọi endpoint cây đã loại bỏ', () => {
    expect(component).toBeTruthy();
    expect(component.viewMode()).toBe('TABLE');
    expect(component.categories()).toEqual(mockCategories);
    expect(mockCategoryService.getCategoryTreeFromBackend).not.toHaveBeenCalled();
    expect(mockCategoryService.getStoreCategoryTree).not.toHaveBeenCalled();
  });

  it('openCreateModal nên mở modal thêm mới và đặt selectedCategoryForEdit là null', () => {
    expect(component.showCreateEditModal()).toBe(false);

    component.openCreateModal();

    expect(component.showCreateEditModal()).toBe(true);
    expect(component.selectedCategoryForEdit()).toBeNull();
  });

  it('openEditModal nên mở modal chỉnh sửa với danh mục tương ứng', () => {
    const target = mockCategories[0];
    component.openEditModal(target);

    expect(component.showCreateEditModal()).toBe(true);
    expect(component.selectedCategoryForEdit()).toEqual(target);
  });

  it('closeCreateEditModal nên đóng modal và dọn dẹp state', () => {
    component.openEditModal(mockCategories[0]);
    expect(component.showCreateEditModal()).toBe(true);

    component.closeCreateEditModal();
    expect(component.showCreateEditModal()).toBe(false);
    expect(component.selectedCategoryForEdit()).toBeNull();
  });

  it('openDeleteModal nên mở modal xóa với danh mục được chọn', () => {
    expect(component.isDeleteModalOpen()).toBe(false);

    const target = mockCategories[0];
    component.openDeleteModal(target);

    expect(component.isDeleteModalOpen()).toBe(true);
    expect(component.selectedCategory()).toEqual(target);
  });

  it('closeDeleteModal nên đóng modal xóa và đặt selectedCategory là null', () => {
    component.openDeleteModal(mockCategories[0]);
    expect(component.isDeleteModalOpen()).toBe(true);

    component.closeDeleteModal();
    expect(component.isDeleteModalOpen()).toBe(false);
    expect(component.selectedCategory()).toBeNull();
  });

  it('onConfirmDelete nên gọi service xóa và tải lại dữ liệu khi thành công', () => {
    component.openDeleteModal(mockCategories[0]);
    component.onConfirmDelete();

    expect(mockCategoryService.deleteCategory).toHaveBeenCalledWith('cat-1');
    expect(mockNotificationService.success).toHaveBeenCalled();
    expect(component.isDeleteModalOpen()).toBe(false);
  });
  it('read-only users see categories without create/edit/delete controls or write calls', () => {
    fixture.destroy();
    const denied = vi.spyOn(presentationAuthorization, 'can').mockImplementation(code => code === PERMISSIONS.CATEGORY.CATALOG);
    const policy = vi.spyOn(presentationAuthorization, 'canAccess').mockImplementation(p => {
      if (!p || p.unsupported || p.ownerOnly || p.managementOnly) return false;
      const can = (code: string) => presentationAuthorization.can(code);
      return (!p.anyOf?.length || p.anyOf.some(can))
        && (!p.allOf?.length || p.allOf.every(can));
    });
    try {
      fixture = TestBed.createComponent(CategoryListPage); component = fixture.componentInstance; fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('[aria-label="Thêm mới danh mục"]')).toBeNull();
      component.openCreateModal(); component.openEditModal(mockCategories[0]); component.openDeleteModal(mockCategories[0]);
      expect(component.showCreateEditModal()).toBe(false); expect(component.isDeleteModalOpen()).toBe(false);
      component.selectedCategory.set(mockCategories[0]); component.onConfirmDelete();
      expect(mockCategoryService.deleteCategory).not.toHaveBeenCalled();
      component.selectedCategoryForEdit.set(null);
      component.onSaveCategory({ name: 'Denied', scope: 'MERCHANT' });
      expect(mockCategoryService.createCategory).not.toHaveBeenCalled();
      component.selectedCategoryForEdit.set(mockCategories[0]);
      component.onSaveCategory({ name: 'Denied edit', scope: 'MERCHANT' });
      expect(mockCategoryService.updateCategory).not.toHaveBeenCalled();
    } finally { policy.mockRestore(); denied.mockRestore(); }
  });

});

