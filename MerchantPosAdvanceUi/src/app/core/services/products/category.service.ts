import { inject, Injectable, signal } from '@angular/core';
import { EMPTY, Observable, Subscription, of, throwError } from 'rxjs';
import { expand, finalize, map, reduce, tap } from 'rxjs/operators';
import {
  Category,
  CategoryPurpose,
  CategoryRequest,
  CategoryView,
  CategoryTreeItem,
  CategoryAdoptionRequest,
  CategoryAdoptionMode,
  CategoryAdoptionPreviewDto,
  AdoptCategoryRequest,
  StoreCategoryBinding,
} from '../../../shared/interfaces/category.interface';
import { ApiService } from '../systems/api.service';
import { PageQuery, PageResult, SpringPageResponse } from '../../models/pagination.model';
import { PrimeTableAdapter } from '../../../shared/utils/prime-table.adapter';
import { NGXLogger } from '../systems/logger.service';

export interface ApiResponse<T> {
  success: boolean;
  message?: string;
  data: T;
}

export interface CategoryScopeQueryOptions {
  view?: CategoryView;
  storeId?: string;
  purpose?: CategoryPurpose;
  includeEmpty?: boolean;
  // Contract 2c: lọc nguồn/trạng thái/Merchant con (GROUP) phía Backend.
  source?: 'SYSTEM' | 'MERCHANT';
  status?: string;
  merchantId?: string;
}

@Injectable({
  providedIn: 'root',
})
export class CategoryService {
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  // Backend contract (CategoryController): flat Category, base /api/v1/categories.
  // There is no /category-management or /catalog/categories controller, and no
  // tree/adopt/reparent/store-binding endpoint in the current backend.
  private readonly baseUrl = '/api/v1/categories';
  private static readonly ALLOWED_SORT_FIELDS = new Set([
    'sortOrder', 'name', 'code', 'status', 'activityCode', 'createdAt', 'updatedAt', 'categoryId',
  ]);

  private readonly _categories = signal<Category[]>([]);
  private readonly _isLoading = signal<boolean>(false);

  public readonly categories = this._categories.asReadonly();
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * Trích xuất dữ liệu từ response envelope { success, message, data } hoặc dữ liệu thô
   */
  private unwrapData<T>(response: ApiResponse<T> | T): T {
    if (response && typeof response === 'object' && 'data' in response) {
      return (response as ApiResponse<T>).data;
    }
    return response as T;
  }

  /**
   * Chuẩn hóa đối tượng Category đảm bảo tính nhất quán trên UI
   */
  public normalizeCategory(cat: Category): Category {
    if (!cat) return cat;
    return {
      ...cat,
      id: String((cat as any).categoryId ?? cat.id),
      code: cat.code || `CAT-${cat.id}`,
      name: cat.name || '',
      status: cat.status || 'ACTIVE',
      // Giữ null (GROUP tab SYSTEM chưa chọn Merchant con), không ép 0.
      productCount: cat.productCount === null || cat.productCount === undefined
        ? null
        : Number(cat.productCount),
      sellableProductCount: typeof cat.sellableProductCount === 'number' ? cat.sellableProductCount : Number(cat.sellableProductCount || 0),
      purpose: cat.purpose || 'MANAGEMENT',
      view: cat.view || 'FULL_VIEW',
      parentCategoryId: cat.parentCategoryId ? String(cat.parentCategoryId) : null,
      parentName: cat.parentName || null,
      level: cat.level ?? 0,
      isPrimary: cat.isPrimary ?? true,
      adoptionType: cat.adoptionType || 'NONE',
      syncStatus: cat.syncStatus || 'IN_SYNC',
    };
  }

  /**
   * Chuyển đổi danh sách phẳng thành cấu trúc cây phân cấp (Category Tree)
   */
  public buildCategoryTree(flatCategories: Category[]): CategoryTreeItem[] {
    if (!flatCategories || flatCategories.length === 0) return [];

    const map = new Map<string, CategoryTreeItem>();
    const roots: CategoryTreeItem[] = [];

    // Tạo các node ban đầu
    flatCategories.forEach((cat) => {
      const normalized = this.normalizeCategory(cat);
      const idStr = String(normalized.id);
      map.set(idStr, {
        ...normalized,
        children: [],
        expanded: true,
      });
    });

    // Kết nối cha - con và tính level
    map.forEach((node) => {
      if (node.parentCategoryId && map.has(String(node.parentCategoryId))) {
        const parent = map.get(String(node.parentCategoryId))!;
        node.parentName = parent.name;
        node.level = (parent.level ?? 0) + 1;
        node.hierarchyPath = parent.hierarchyPath
          ? `${parent.hierarchyPath} > ${node.name}`
          : `${parent.name} > ${node.name}`;
        parent.children.push(node);
      } else {
        node.level = 0;
        node.hierarchyPath = node.name;
        roots.push(node);
      }
    });

    return roots;
  }

  /**
   * Duỗi phẳng cây phân cấp danh mục kèm chỉ mục cấp bậc
   */
  public flattenCategoryTree(tree: CategoryTreeItem[]): Category[] {
    const result: Category[] = [];
    const traverse = (nodes: CategoryTreeItem[]) => {
      for (const node of nodes) {
        result.push(node);
        if (node.children && node.children.length > 0) {
          traverse(node.children);
        }
      }
    };
    traverse(tree);
    return result;
  }

  /**
   * Kiểm tra tính hợp lệ của việc chọn danh mục cha (Cycle Prevention Validation)
   * Không thể chọn chính mình làm cha, và không thể chọn con cháu của mình làm cha.
   */
  public isValidParent(
    categoryId: string | number | null | undefined,
    targetParentId: string | number | null | undefined,
    allCategories: Category[],
  ): boolean {
    if (!targetParentId || String(targetParentId).trim() === '') {
      return true; // Gốc luôn hợp lệ
    }
    if (!categoryId) {
      return true; // Tạo mới hoàn toàn
    }

    const currentIdStr = String(categoryId);
    const targetParentIdStr = String(targetParentId);

    // Không thể tự làm cha của chính mình
    if (currentIdStr === targetParentIdStr) {
      return false;
    }

    // Kiểm tra vòng lặp: lần ngược từ targetParentId lên gốc
    const categoryMap = new Map<string, Category>();
    allCategories.forEach((c) => categoryMap.set(String(c.id), c));

    let cursor: string | null | undefined = targetParentIdStr;
    const visited = new Set<string>();

    while (cursor) {
      if (cursor === currentIdStr) {
        return false; // Vòng lặp phát hiện: targetParent là hậu duệ của current category
      }
      if (visited.has(cursor)) {
        return false; // Phát hiện chu trình sẵn có trong dữ liệu
      }
      visited.add(cursor);
      const parentCat = categoryMap.get(cursor);
      cursor = parentCat?.parentCategoryId ? String(parentCat.parentCategoryId) : null;
    }

    return true;
  }

  /**
   * Kiểm tra cô lập dữ liệu cửa hàng (Cross-Store Isolation)
   */
  public isStoreIsolated(sourceCategory: Category, targetStoreId?: string): boolean {
    if (sourceCategory.scope === 'STORE' && sourceCategory.storeId && targetStoreId) {
      return sourceCategory.storeId === targetStoreId;
    }
    return true;
  }


  /**
   * BLOCKED_BACKEND_ENDPOINT: backend hiện tại không có endpoint tree/adopt/
   * reparent/store-bindings cho Category phẳng (DEC-CAT). Không gọi URL không
   * tồn tại và không giả lập dữ liệu; UI phải hiển thị trạng thái blocked/lỗi.
   */
  private blocked<T>(feature: string): Observable<T> {
    return throwError(() => new Error(
      `BLOCKED_BACKEND_ENDPOINT: ${feature} chưa có endpoint backend tương ứng.`));
  }

  /**
   * Xem trước việc tiếp nhận danh mục (Category Adoption Preview)
   * Lưu ý Backend SSOT: Backend không cung cấp endpoint adopt-preview riêng biệt.
   * Để bảo vệ server và tránh 404, hàm này thực hiện tổng hợp preview trên client an toàn.
   */
  public previewAdoption(request: CategoryAdoptionRequest): Observable<CategoryAdoptionPreviewDto> {
    return this.blocked<CategoryAdoptionPreviewDto>('Category adoption preview');
  }

  /**
   * Thực thi tiếp nhận danh mục vào Store (Category Adoption Execute)
   * BLOCKED: không có endpoint adopt ở backend
   * Body chuẩn: AdoptCategoryRequest { sourceCategoryId, storeId, localParentId, adoptionMode, syncSubscription }
   * Scope cây (Tree Scope): SINGLE, WITH_ANCESTORS, SUBTREE
   * Trạng thái đồng bộ (Sync): syncSubscription boolean
   */
  // Commit 6/7: caller /use-initial đã gỡ dứt điểm; mô hình adopt chấm
  // dứt, thay bằng POST /{id}/copy-customize ở category-list.api.ts.

  public adoptForMerchant(sourceCategoryId: string, adoptionMode: CategoryAdoptionMode) {
    return this.blocked<{ adoptedCount: number; message: string }>('Category adoption for Merchant');
  }

  public adoptCategories(
    request: CategoryAdoptionRequest | AdoptCategoryRequest,
  ): Observable<{ adoptedCount: number; message: string; binding?: StoreCategoryBinding }> {
    return this.blocked('Category adoption');
  }

  /**
   * BLOCKED: Category phẳng, không có endpoint tree
   */
  public getCategoryTreeFromBackend(merchantId?: string, view?: CategoryView): Observable<CategoryTreeItem[]> {
    // Category is flat per Owner Decisions; build tree client-side from flat list if needed.
    return this.blocked<CategoryTreeItem[]>('Category tree');
  }

  /**
   * BLOCKED: Category phẳng, không có reparent
   */
  public getStoreCategoryTree(storeId: string): Observable<CategoryTreeItem[]> {
    return this.blocked<CategoryTreeItem[]>('Store category tree');
  }

  public reparentCategory(id: string, newParentId: string | null, expectedVersion: number): Observable<Category> {
    return this.blocked<Category>('Category reparent (flat Category has no parent)');
  }

  /**
   * BLOCKED: không có endpoint store bindings
   */
  public listStoreBindings(storeId: string): Observable<any[]> {
    return this.blocked<any[]>('Store category bindings');
  }

  /**
   * Lấy danh sách danh mục có phân trang, hỗ trợ cả 3 Scope (SYSTEM, MERCHANT, STORE)
   * và tính năng tìm kiếm, lọc mục đích (MANAGEMENT, POS).
   */
  public getCategoriesPaged(
    query: PageQuery,
    scopeOptions?: CategoryScopeQueryOptions,
  ): Observable<PageResult<Category>> {
    // Backend contract: GET /api/v1/categories?keyword&page&size&sort
    // (SYSTEM list: GET /api/v1/categories/system). Size is clamped 1..100
    // server-side; clamp here too so pagination math matches the response.
    // view/storeId/purpose/includeEmpty are NOT backend params and are not sent;
    // scope is resolved by backend from WorkingContext/authorization.
    const endpoint = scopeOptions?.view === 'SYSTEM' ? `${this.baseUrl}/system` : this.baseUrl;
    const size = Math.min(100, Math.max(1, query.size || 10));
    const page = Math.max(0, query.page || 0);
    const sortField = query.sortField;
    const sortOrder = query.sortOrder;
    const sort = sortField && CategoryService.ALLOWED_SORT_FIELDS.has(sortField)
      ? `${sortField},${sortOrder === 'desc' ? 'desc' : 'asc'}`
      : 'sortOrder,asc';
    const params: Record<string, string | number | boolean> = { page, size, sort };
    if (query.search && query.search.trim().length > 0) {
      params['keyword'] = query.search.trim();
    }
    if (scopeOptions?.source) params['source'] = scopeOptions.source;
    if (scopeOptions?.status) params['status'] = scopeOptions.status;
    if (scopeOptions?.merchantId?.trim()) params['merchantId'] = scopeOptions.merchantId.trim();
    this.logger.debug(`CategoryService.getCategoriesPaged: Gọi ${endpoint}`, params);

    return this.apiService
      .get<ApiResponse<SpringPageResponse<Category>> | SpringPageResponse<Category> | Category[]>(
        endpoint,
        params,
      )
      .pipe(
        map((res) => {
          const pageResult = PrimeTableAdapter.toPageResult<Category>(res, page, size);
          return {
            ...pageResult,
            items: pageResult.items.map((cat) => this.normalizeCategory(cat)),
          };
        }),
      );
  }

  /**
   * Tải toàn bộ danh mục cho dropdowns / tree select (tương thích ngược)
   */
  private categoryRequest?: Subscription;
  clear(): void {
    this.categoryRequest?.unsubscribe();
    this._categories.set([]);
    this._isLoading.set(false);
  }

  public fetchCategories(scopeOptions?: CategoryScopeQueryOptions): void {
    this.clear();
    this._isLoading.set(true);
    const size = 100; // backend clamps size to 100; 200 silently dropped records
    const loadPage = (page: number) => this.getCategoriesPaged({ page, size }, scopeOptions);
    this.categoryRequest = loadPage(0)
      .pipe(
        expand((result, page) => {
          const nextPage = page + 1;
          if (result.items.length === 0 || nextPage * size >= result.totalElements) {
            return EMPTY;
          }
          return loadPage(nextPage);
        }, 1),
        reduce((categories, page) => {
          categories.push(...page.items);
          return categories;
        }, [] as Category[]),
        finalize(() => this._isLoading.set(false)),
      )
      .subscribe({
        next: (categories) => this._categories.set(categories),
        error: (err) =>
          this.logger.error('Không thể tải danh mục theo phạm vi hiện tại', err),
      });
  }

  /**
   * Tạo danh mục mới
   */
  public createCategory(data: CategoryRequest): Observable<Category> {
    // Backend DTO ManagerCategoryMerchantRequest: code, activityCode, name,
    // status, description, sortOrder. No scope/storeId/parentCategoryId (flat).
    const payload = {
      code: data.code?.trim() || null,
      activityCode: data.activityCode ?? null,
      name: data.name.trim(),
      status: (data as any).status ?? null,
      description: data.description || '',
      sortOrder: data.sortOrder ?? null,
      // expectedVersion chỉ có nghĩa khi cập nhật (optimistic locking),
      // không gửi khi tạo mới.
    };

    return this.apiService
      .post<ApiResponse<Category> | Category>(this.baseUrl, payload)
      .pipe(
        map((res) => this.normalizeCategory(this.unwrapData<Category>(res))),
        tap({
          next: (newCategory) => {
            this._categories.update((cats) => [newCategory, ...cats]);
          },
        }),
      );
  }

  /**
   * Cập nhật danh mục
   */
  public updateCategory(id: string | number, data: Partial<CategoryRequest>): Observable<Category> {
    const categoryId = String(id);
    const payload = {
      code: data.code?.trim() ?? null,
      activityCode: data.activityCode ?? null,
      name: data.name?.trim() ?? '',
      status: (data as any).status ?? null,
      description: data.description ?? '',
      sortOrder: data.sortOrder ?? null,
      // Optimistic locking end-to-end: page gửi version đã đọc, service phải
      // chuyển tiếp vào payload PUT để backend so với version hiện tại;
      // thiếu trường này thì kiểm tra CATEGORY_VERSION_CONFLICT không bao
      // giờ kích hoạt. Caller cũ không gửi sẽ là null (backend bỏ qua).
      expectedVersion: data.expectedVersion ?? null,
    };
    return this.apiService
      .put<ApiResponse<Category> | Category>(`${this.baseUrl}/${encodeURIComponent(categoryId)}`, payload)
      .pipe(
        map((res) => this.normalizeCategory(this.unwrapData<Category>(res))),
        tap({
          next: (updatedCategory) => {
            this._categories.update((cats) =>
              cats.map((c) => (String(c.id) === categoryId ? updatedCategory : c)),
            );
          },
        }),
      );
  }

  /**
   * Xóa danh mục
   */
  public deleteCategory(
    id: string | number,
    expectedVersion?: number,
    reason?: string,
  ): Observable<string> {
    const categoryId = String(id);
    // Backend has no DELETE; deactivation is PATCH /{id}/inactive và
    // expectedVersion bắt buộc (thiếu 400, lệch 409, contract 2c).
    const body: Record<string, unknown> = { status: 'INACTIVE' };
    if (expectedVersion !== undefined) body['expectedVersion'] = expectedVersion;
    if (reason?.trim()) body['reason'] = reason.trim();
    return this.apiService
      .patch<ApiResponse<string> | string>(`${this.baseUrl}/${encodeURIComponent(categoryId)}/inactive`, body)
      .pipe(
        map((res) => {
          if (res && typeof res === 'object' && 'data' in res) {
            return (res as ApiResponse<string>).data || 'Đã ngừng kích hoạt danh mục.';
          }
          return typeof res === 'string' ? res : 'Đã ngừng kích hoạt danh mục.';
        }),
        tap({
          next: () => {
            this._categories.update((cats) => cats.filter((c) => String(c.id) !== categoryId));
          },
        }),
      );
  }

  public getReplacementPreview(
    id: string | number,
  ): Observable<{
    categoryId: string;
    affectedProductCount: number;
    activeCount: number;
    inactiveCount: number;
    totalCount: number;
  }> {
    return this.apiService
      .get<ApiResponse<{
        categoryId: string;
        affectedProductCount: number;
        activeCount: number;
        inactiveCount: number;
        totalCount: number;
      }>>(
        `${this.baseUrl}/${encodeURIComponent(String(id))}/replacement-preview`,
      )
      .pipe(map((res) => {
        const data = this.unwrapData(res);
        return {
          categoryId: String(data.categoryId),
          affectedProductCount: Number(data.affectedProductCount || 0),
          activeCount: Number(data.activeCount || 0),
          inactiveCount: Number(data.inactiveCount || 0),
          totalCount: Number(data.totalCount ?? data.affectedProductCount ?? 0),
        };
      }));
  }


  /**
   * Chuyển sản phẩm sang danh mục thay thế rồi ngừng kích hoạt danh mục cũ.
   * Trả số sản phẩm đã chuyển; server là nơi chặn quyền và phạm vi Merchant.
   */
  public replaceAndInactivateCategory(
    id: string | number,
    replacementCategoryId: string | number,
    expectedVersion?: number,
    reason?: string,
  ): Observable<number> {
    const categoryId = String(id);
    // expectedVersion bắt buộc ở Backend; replacementCategoryId trim,
    // rỗng thành undefined, không bao giờ gửi chuỗi rỗng "".
    const body: Record<string, unknown> = {};
    const replacement = String(replacementCategoryId).trim() || undefined;
    if (replacement) body['replacementCategoryId'] = replacement;
    if (expectedVersion !== undefined) body['expectedVersion'] = expectedVersion;
    if (reason?.trim()) body['reason'] = reason.trim();
    return this.apiService
      .post<ApiResponse<number> | number>(
        `${this.baseUrl}/${encodeURIComponent(categoryId)}/replace-and-inactivate`,
        body,
      )
      .pipe(
        map((res) =>
          res && typeof res === 'object' && 'data' in res
            ? Number((res as ApiResponse<number>).data || 0)
            : Number(res || 0),
        ),
        tap({
          next: () => {
            this._categories.update((cats) => cats.filter((c) => String(c.id) !== categoryId));
          },
        }),
      );
  }

  /**
   * Thêm danh mục mới (hàm helper tương thích ngược)
   */
  public addNewCategories(data: { name: string }): void {
    this._isLoading.set(true);
    this.createCategory({ name: data.name, scope: 'MERCHANT' })
      .pipe(finalize(() => this._isLoading.set(false)))
      .subscribe({
        error: (err) => {
          this.logger.error('Lỗi khi thêm danh mục qua addNewCategories:', err);
        },
      });
  }
}
