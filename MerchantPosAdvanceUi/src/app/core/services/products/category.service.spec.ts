import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { CategoryService } from './category.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { Category, CategoryAdoptionRequest } from '../../../shared/interfaces/category.interface';

describe('CategoryService - Hierarchy, Cycle Prevention & Adoption', () => {
  let service: CategoryService;
  let mockApiService: any;
  let mockLogger: any;

  const sampleCategories: Category[] = [
    { id: '1', name: 'Thực phẩm', scope: 'MERCHANT', parentId: null },
    { id: '2', name: 'Đồ uống', scope: 'MERCHANT', parentId: '1' },
    { id: '3', name: 'Cà phê đóng lon', scope: 'MERCHANT', parentId: '2' },
    { id: '4', name: 'Thời trang', scope: 'MERCHANT', parentId: null },
    { id: '5', name: 'Áo sơ mi', scope: 'STORE', storeId: 'store-1', parentId: '4' },
    { id: '6', name: 'Quần tây', scope: 'STORE', storeId: 'store-2', parentId: '4' },
  ];

  beforeEach(() => {
    mockApiService = {
      get: vi.fn(),
      post: vi.fn(),
      put: vi.fn(),
      delete: vi.fn(),
      patch: vi.fn(),
    };

    mockLogger = {
      debug: vi.fn(),
      info: vi.fn(),
      warn: vi.fn(),
      error: vi.fn(),
    };

    TestBed.configureTestingModule({
      providers: [
        CategoryService,
        { provide: ApiService, useValue: mockApiService },
        { provide: NGXLogger, useValue: mockLogger },
      ],
    });

    service = TestBed.inject(CategoryService);
  });

  describe('buildCategoryTree & flattenCategoryTree', () => {
    it('xây dựng cấu trúc cây 3 cấp và tính đúng level, hierarchyPath', () => {
      const tree = service.buildCategoryTree(sampleCategories);

      // Gốc gồm Thực phẩm (1) và Thời trang (4)
      expect(tree.length).toBe(2);
      const foodNode = tree.find((n) => n.id === '1');
      expect(foodNode).toBeDefined();
      expect(foodNode?.level).toBe(0);
      expect(foodNode?.hierarchyPath).toBe('Thực phẩm');
      expect(foodNode?.children.length).toBe(1);

      // Cấp 1: Đồ uống
      const bevNode = foodNode?.children[0];
      expect(bevNode?.id).toBe('2');
      expect(bevNode?.level).toBe(1);
      expect(bevNode?.hierarchyPath).toBe('Thực phẩm > Đồ uống');
      expect(bevNode?.children.length).toBe(1);

      // Cấp 2: Cà phê đóng lon
      const coffeeNode = bevNode?.children[0];
      expect(coffeeNode?.id).toBe('3');
      expect(coffeeNode?.level).toBe(2);
      expect(coffeeNode?.hierarchyPath).toBe('Thực phẩm > Đồ uống > Cà phê đóng lon');
    });

    it('duỗi phẳng cây phân cấp bảo toàn thứ tự cha con', () => {
      const tree = service.buildCategoryTree(sampleCategories);
      const flat = service.flattenCategoryTree(tree);
      expect(flat.length).toBe(sampleCategories.length);
    });
  });

  describe('isValidParent - Cycle Prevention Validation', () => {
    it('cho phép chọn gốc (null hoặc rỗng)', () => {
      expect(service.isValidParent('2', null, sampleCategories)).toBe(true);
      expect(service.isValidParent('2', '', sampleCategories)).toBe(true);
    });

    it('chặn chọn chính mình làm danh mục cha', () => {
      expect(service.isValidParent('2', '2', sampleCategories)).toBe(false);
      expect(service.isValidParent('1', '1', sampleCategories)).toBe(false);
    });

    it('chặn chọn con cháu trực tiếp hoặc gián tiếp làm danh mục cha (ngăn vòng lặp)', () => {
      // 1 là cha của 2, 2 là cha của 3.
      // Nếu 1 chọn 2 làm cha: vòng lặp 1 -> 2 -> 1
      expect(service.isValidParent('1', '2', sampleCategories)).toBe(false);

      // Nếu 1 chọn 3 làm cha: vòng lặp 1 -> 2 -> 3 -> 1
      expect(service.isValidParent('1', '3', sampleCategories)).toBe(false);
    });

    it('cho phép chọn nhánh độc lập không tạo vòng lặp', () => {
      // 2 chọn 4 (Thời trang) làm cha: hợp lệ vì 4 không phải con cháu của 2
      expect(service.isValidParent('2', '4', sampleCategories)).toBe(true);
    });
  });

  describe('isStoreIsolated - Cross Store Isolation', () => {
    it('chặn gán cha từ cửa hàng khác nhau khi cả hai thuộc STORE', () => {
      const store1Cat: Category = { id: 's1', name: 'Cửa hàng 1', scope: 'STORE', storeId: 'store-1' };
      expect(service.isStoreIsolated(store1Cat, 'store-2')).toBe(false);
      expect(service.isStoreIsolated(store1Cat, 'store-1')).toBe(true);
    });

    it('cho phép danh mục thuộc MERCHANT hoặc SYSTEM liên kết với mọi cửa hàng', () => {
      const merchantCat: Category = { id: 'm1', name: 'Merchant Cat', scope: 'MERCHANT' };
      expect(service.isStoreIsolated(merchantCat, 'store-1')).toBe(true);
      expect(service.isStoreIsolated(merchantCat, 'store-2')).toBe(true);
    });
  });

  describe('Adoption Preview & Execute (Backend SSOT Alignment)', () => {
    it('thực hiện tổng hợp preview tiếp nhận danh mục an toàn trên client', () => {
      const req: CategoryAdoptionRequest = {
        sourceCategoryId: '1',
        targetStoreId: 'store-1',
        mode: 'WITH_ANCESTORS',
        syncStrategy: 'COPY_ONLY',
      };

      service.previewAdoption(req).subscribe((res) => {
        expect(res.sourceCategoryId).toBe('1');
        expect(res.totalCount).toBe(1);
      });
    });

    it('gọi đúng endpoint POST /api/v1/catalog/categories/adopt và map payload theo Backend SSOT', () => {
      const req: CategoryAdoptionRequest = {
        sourceCategoryId: '1',
        targetStoreId: 'store-1',
        mode: 'WITH_ANCESTORS',
        syncStrategy: 'SUBSCRIBE_SYNC',
      };

      mockApiService.post.mockReturnValue(of({ success: true, data: { bindingId: 'bind-1', message: 'Thành công' } }));

      service.adoptCategories(req).subscribe((res) => {
        expect(res.adoptedCount).toBe(1);
        expect(res.message).toBe('Thành công');
      });

      expect(mockApiService.post).toHaveBeenCalledWith(
        '/api/v1/catalog/categories/adopt',
        {
          sourceCategoryId: '1',
          storeId: 'store-1',
          localParentId: null,
          adoptionMode: 'WITH_ANCESTORS',
          syncSubscription: true,
        },
      );
    });

    it('gọi đúng endpoint POST /api/v1/catalog/categories/adopt với mode SINGLE và COPY_ONLY', () => {
      const req: CategoryAdoptionRequest = {
        sourceCategoryId: '2',
        targetStoreId: 'store-1',
        mode: 'SINGLE',
        syncStrategy: 'COPY_ONLY',
      };

      mockApiService.post.mockReturnValue(
        of({
          success: true,
          data: {
            bindingId: 'bind-2',
            sourceCategoryId: '2',
            storeId: 'store-1',
            adoptionMode: 'SINGLE',
            syncSubscription: false,
            sourceVersion: 1,
            localVersion: 1,
            status: 'ACTIVE',
          },
        }),
      );

      service.adoptCategories(req).subscribe((res) => {
        expect(res.adoptedCount).toBe(1);
        expect(res.binding?.adoptionMode).toBe('SINGLE');
        expect(res.binding?.syncSubscription).toBe(false);
      });

      expect(mockApiService.post).toHaveBeenCalledWith(
        '/api/v1/catalog/categories/adopt',
        {
          sourceCategoryId: '2',
          storeId: 'store-1',
          localParentId: null,
          adoptionMode: 'SINGLE',
          syncSubscription: false,
        },
      );
    });

    it('gọi đúng endpoint GET /api/v1/catalog/categories/store/{storeId}/bindings khi lấy bindings', () => {
      mockApiService.get.mockReturnValue(
        of({ success: true, data: [{ bindingId: 'bind-1', storeId: 'store-1' }] }),
      );

      service.listStoreBindings('store-1').subscribe((bindings) => {
        expect(bindings.length).toBe(1);
      });

      expect(mockApiService.get).toHaveBeenCalledWith(
        '/api/v1/catalog/categories/store/store-1/bindings',
      );
    });

    it('gọi đúng endpoint GET /api/v1/catalog/categories/tree khi lấy cây danh mục', () => {
      mockApiService.get.mockReturnValue(of({ success: true, data: [{ id: 'root-1', name: 'Root' }] }));

      service.getCategoryTreeFromBackend('merchant-1').subscribe((tree) => {
        expect(tree.length).toBe(1);
      });

      expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/catalog/categories/tree', {
        merchantId: 'merchant-1',
      });
    });

    it('gọi đúng endpoint POST /api/v1/catalog/categories/{id}/reparent khi đổi danh mục cha', () => {
      mockApiService.post.mockReturnValue(of({ success: true, data: { id: 'cat-1', parentCategoryId: 'cat-2' } }));

      service.reparentCategory('cat-1', 'cat-2', 3).subscribe((res) => {
        expect(res.parentCategoryId).toBe('cat-2');
      });

      expect(mockApiService.post).toHaveBeenCalledWith('/api/v1/catalog/categories/cat-1/reparent', {
        newParentId: 'cat-2',
        expectedVersion: 3,
      });
    });
  });

  // Backend contract alignment (CategoryController /api/v1/categories).
  // NOT RUN in this environment; static regression source only.
  describe('backend contract alignment', () => {
    it('getCategoriesPaged gọi /api/v1/categories, kẹp size 100, sort mặc định sortOrder,asc', () => {
      mockApiService.get.mockReturnValue(of({ success: true, data: { content: [], totalElements: 0 } }));
      service.getCategoriesPaged({ page: 0, size: 200 }).subscribe();
      expect(mockApiService.get).toHaveBeenCalledWith('/api/v1/categories',
        expect.objectContaining({ page: 0, size: 100, sort: 'sortOrder,asc' }));
    });

    it('sort ngoài allowlist không được gửi lên backend (tránh 400 BAD_FIELD)', () => {
      mockApiService.get.mockReturnValue(of({ success: true, data: { content: [], totalElements: 0 } }));
      service.getCategoriesPaged({ page: 0, size: 10, sortField: 'joinedAt', sortOrder: 'asc' }).subscribe();
      expect(mockApiService.get.mock.calls[0][1].sort).toBe('sortOrder,asc');
    });

    it('deleteCategory dùng PATCH inactive vì backend không có DELETE', () => {
      mockApiService.patch.mockReturnValue(of({ success: true, data: null }));
      service.deleteCategory('cat-1').subscribe();
      expect(mockApiService.patch).toHaveBeenCalledWith('/api/v1/categories/cat-1/inactive', {});
      expect(mockApiService.delete).not.toHaveBeenCalled();
    });

    it('tree/adopt bị BLOCKED thay vì gọi endpoint không tồn tại', () => {
      let message = '';
      service.getCategoryTreeFromBackend().subscribe({ error: (e) => (message = e.message) });
      expect(message).toContain('BLOCKED_BACKEND_ENDPOINT');
      expect(mockApiService.get).not.toHaveBeenCalled();
    });
  });
});
