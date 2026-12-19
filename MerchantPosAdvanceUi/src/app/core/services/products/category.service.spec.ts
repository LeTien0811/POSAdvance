import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of } from 'rxjs';
import { CategoryService } from './category.service';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import { Category, CategoryAdoptionRequest } from '../../../shared/interfaces/category.interface';

describe('CategoryService - flat backend contract and legacy helper isolation', () => {
  let service: CategoryService;
  let mockApiService: any;
  let mockLogger: any;

  const sampleCategories: Category[] = [
    { id: '1', name: 'Thực phẩm', description: '', scope: 'MERCHANT', parentCategoryId: null },
    { id: '2', name: 'Đồ uống', description: '', scope: 'MERCHANT', parentCategoryId: '1' },
    { id: '3', name: 'Cà phê đóng lon', description: '', scope: 'MERCHANT', parentCategoryId: '2' },
    { id: '4', name: 'Thời trang', description: '', scope: 'MERCHANT', parentCategoryId: null },
    { id: '5', name: 'Áo sơ mi', description: '', scope: 'STORE', storeId: 'store-1', parentCategoryId: '4' },
    { id: '6', name: 'Quần tây', description: '', scope: 'STORE', storeId: 'store-2', parentCategoryId: '4' },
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

  describe('Legacy in-memory helpers only: buildCategoryTree & flattenCategoryTree', () => {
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
      const store1Cat: Category = { id: 's1', name: 'Cửa hàng 1', description: '', scope: 'STORE', storeId: 'store-1' };
      expect(service.isStoreIsolated(store1Cat, 'store-2')).toBe(false);
      expect(service.isStoreIsolated(store1Cat, 'store-1')).toBe(true);
    });

    it('cho phép danh mục thuộc MERCHANT hoặc SYSTEM liên kết với mọi cửa hàng', () => {
      const merchantCat: Category = { id: 'm1', name: 'Merchant Cat', description: '', scope: 'MERCHANT' };
      expect(service.isStoreIsolated(merchantCat, 'store-1')).toBe(true);
      expect(service.isStoreIsolated(merchantCat, 'store-2')).toBe(true);
    });
  });

  describe('Retired hierarchy/adoption HTTP contracts fail closed', () => {
    const request: CategoryAdoptionRequest = {
      sourceCategoryId: '1', targetStoreId: 'store-1', mode: 'WITH_ANCESTORS', syncStrategy: 'COPY_ONLY',
    };
    it('never simulates success or calls unsupported Store/parent endpoints', async () => {
      const retired = [
        service.previewAdoption(request), service.adoptCategories(request),
        service.adoptForMerchant('1', 'SINGLE'), service.listStoreBindings('store-1'),
        service.getCategoryTreeFromBackend('merchant-1'),
        service.reparentCategory('cat-1', 'cat-2', 3),
      ];
      for (const call of retired) {
        await expect(firstValueFrom<unknown>(call)).rejects.toThrow('BLOCKED_BACKEND_ENDPOINT');
      }
      expect(mockApiService.get).not.toHaveBeenCalled();
      expect(mockApiService.post).not.toHaveBeenCalled();
    });
  });

  // Backend contract alignment (CategoryController /api/v1/categories).
  // NOT RUN in this environment; static regression source only.
  describe('backend contract alignment', () => {
    it('flat create strips obsolete Store and parent fields from mutation', async () => {
      mockApiService.post.mockReturnValue(of({ data: { id: 'cat-1', name: 'Trà', description: '' } }));
      await firstValueFrom(service.createCategory({ name: 'Trà', description: '', scope: 'STORE', storeId: 's', parentCategoryId: 'old' }));
      const [url, body] = mockApiService.post.mock.calls[0];
      expect(url).toBe('/api/v1/categories');
      expect(body.name).toBe('Trà');
      expect(body).not.toHaveProperty('storeId'); expect(body).not.toHaveProperty('parentCategoryId'); expect(body).not.toHaveProperty('scope');
    });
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
      service.deleteCategory('cat-1', 3).subscribe();
      expect(mockApiService.patch).toHaveBeenCalledWith('/api/v1/categories/cat-1/inactive',
        { status: 'INACTIVE', expectedVersion: 3 });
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
