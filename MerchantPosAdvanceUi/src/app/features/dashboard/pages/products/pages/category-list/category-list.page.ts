import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { Observable, Subscription, of, throwError } from 'rxjs';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  effect,
  untracked,
  inject,
  signal,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { DialogModule } from 'primeng/dialog';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, switchMap, tap } from 'rxjs/operators';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { ProductDeleteModalComponent } from '../../components/product-delete-modal/product-delete-modal.component';
import { CategoryCreateEditModalComponent } from '../../components/category-create-edit-modal/category-create-edit-modal.component';
import { CategoryAdoptModalComponent } from '../../components/category-adopt-modal/category-adopt-modal.component';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import {
  Category,
  CategoryPurpose,
  CategoryRequest,
  CategoryTreeItem,
  CategoryView,
} from '../../../../../../shared/interfaces/category.interface';
import { PrimeTableAdapter } from '../../../../../../shared/utils/prime-table.adapter';
import { NotificationService } from '../../../../../../core/notifications/notification.service';
import { NGXLogger } from '../../../../../../core/services/systems/logger.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';

@Component({
  selector: 'app-category-list',
  standalone: true,
  imports: [
    HasPermissionDirective,
    CommonModule,
    FormsModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    DialogModule,
    SearchBarComponent,
    ProductDeleteModalComponent,
    CategoryCreateEditModalComponent,
    CategoryAdoptModalComponent,
  ],
  templateUrl: './category-list.page.html',
  styleUrls: ['./category-list.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryListPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() {
    return PERMISSIONS;
  }
  get actions() {
    return ACTION_POLICIES;
  }
  private readonly categoryService = inject(CategoryService);
  private readonly notificationService = inject(NotificationService);
  private readonly logger = inject(NGXLogger);
  private readonly destroyRef = inject(DestroyRef);
  readonly storeContextService = inject(StoreContextService);

  // Data signals
  readonly categories = signal<Category[]>([]);
  readonly totalRecords = signal<number>(0);
  readonly pageSize = signal<number>(10);
  readonly isLoading = signal<boolean>(false);
  readonly errorMessage = signal<string | null>(null);

  // View mode: Flat Table vs Hierarchical Tree
  // DEC-CAT: the supported backend contract is flat; never start on a blocked tree endpoint.
  readonly viewMode = signal<'TABLE' | 'TREE'>('TABLE');
  private readonly tree = signal<CategoryTreeItem[]>([]);
  private treeRequest?: Subscription;
  readonly treeLoading = signal(false);
  readonly treeError = signal<string | null>(null);
  readonly categoryTree = computed(() => {
    const rows: { node: CategoryTreeItem; depth: number }[] = [];
    const append = (nodes: CategoryTreeItem[], depth: number): void => {
      for (const node of nodes) {
        rows.push({ node, depth });
        append(node.children ?? [], depth + 1);
      }
    };
    append(this.tree(), 0);
    return rows;
  });

  // Three-Scope Management Signals
  readonly selectedScope = signal<CategoryView>(
    'MERCHANT',
  );
  readonly selectedPurpose = signal<CategoryPurpose>('MANAGEMENT');
  readonly includeEmpty = signal<boolean>(true);

  // Filters
  readonly searchQuery = signal<string>('');
  readonly selectedFilter = signal<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL');

  // Modal Thêm / Chỉnh sửa danh mục
  readonly showCreateEditModal = signal<boolean>(false);
  readonly selectedCategoryForEdit = signal<Category | null>(null);
  readonly isSubmitting = signal<boolean>(false);

  // Modal Tiếp nhận danh mục (Category Adoption Wizard)
  readonly showAdoptModal = signal<boolean>(false);
  readonly selectedCategoryForAdopt = signal<Category | null>(null);

  // Dialog chuyển sản phẩm sang danh mục thay thế rồi ngừng kích hoạt
  readonly showReplaceModal = signal<boolean>(false);
  readonly categoryToReplace = signal<Category | null>(null);
  readonly replacementOptions = signal<Category[]>([]);
  readonly replacementId = signal<string>('');
  readonly isReplacing = signal<boolean>(false);
  readonly replaceError = signal<string | null>(null);
  // Tìm kiếm + phân trang phía máy chủ cho danh mục thay thế (không giới hạn 100 đầu).
  readonly replaceSearch = signal<string>('');
  readonly replacePage = signal<number>(0);
  readonly replaceTotal = signal<number>(0);
  readonly replaceLoading = signal<boolean>(false);
  readonly selectedReplacement = signal<Category | null>(null);
  // Số sản phẩm bị ảnh hưởng từ máy chủ; null = chưa rõ, không suy diễn 0.
  readonly affectedProductCount = signal<number | null>(null);
  readonly previewLoading = signal<boolean>(false);
  private replaceSearchTimer?: ReturnType<typeof setTimeout>;
  private replaceRequestSeq = 0;
  readonly replacePageSize = 20;
  readonly replaceTotalPages = computed(() =>
    Math.max(1, Math.ceil(this.replaceTotal() / this.replacePageSize)));

  // Modal Xóa an toàn
  readonly isDeleteModalOpen = signal<boolean>(false);
  readonly selectedCategory = signal<Category | null>(null);
  readonly isDeleting = signal<boolean>(false);

  // Cache lazy load event để trigger lại query khi filter/search thay đổi
  private lastLazyEvent: TableLazyLoadEvent | null = null;

  // Inline metrics strip
  readonly activeCount = computed(
    () => this.categories().filter((c) => c.status === 'ACTIVE').length,
  );
  readonly inactiveCount = computed(
    () => this.categories().filter((c) => c.status === 'INACTIVE').length,
  );

  private listRequest?: Subscription;
  constructor() {
    effect(() => {
      this.storeContextService.currentStoreId();
      const ready = this.authorization.ready();
      untracked(() => {
        if (!ready) {
          this.listRequest?.unsubscribe();
          this.treeRequest?.unsubscribe();
          this.tree.set([]);
          this.categories.set([]);
          return;
        }
        this.selectedScope.set(
          'MERCHANT',
        );
        if (this.lastLazyEvent) {
          this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
        }
        this.loadData();
      });
    });
  }

  ngOnInit(): void {
    // Context changes trigger the first load.
  }

  /**
   * Chuyển đổi chế độ xem: Bảng phẳng vs Cây phân cấp
   */
  toggleViewMode(mode: 'TABLE' | 'TREE'): void {
    this.viewMode.set('TABLE');
  }

  /**
   * Xử lý sự kiện Lazy Load phát ra từ PrimeNG p-table
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    this.lastLazyEvent = event;
    this.loadData(event);
  }

  /**
   * Tải dữ liệu phân trang từ backend qua PrimeTableAdapter hỗ trợ 3 Scope
   */
  loadData(event?: TableLazyLoadEvent | null): void {
    this.listRequest?.unsubscribe();
    this.categories.set([]);
    this.totalRecords.set(0);
    const lazyEvent = event || this.lastLazyEvent || { first: 0, rows: this.pageSize() };
    this.lastLazyEvent = lazyEvent;

    const customFilters =
      this.selectedFilter() !== 'ALL' ? { status: this.selectedFilter() } : undefined;

    const query = PrimeTableAdapter.toPageQuery(
      lazyEvent,
      this.searchQuery(),
      customFilters,
    );

    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.listRequest = this.categoryService
      .getCategoriesPaged(query, {
        view: 'MERCHANT',
        storeId: this.storeContextService.currentStoreId() || undefined,
        purpose: this.selectedPurpose(),
        includeEmpty: this.includeEmpty(),
      })
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (pageResult) => {
          this.categories.set(pageResult.items);
          this.totalRecords.set(pageResult.totalElements);
        },
        error: (err: unknown) => {
          this.logger.error('Lỗi khi tải danh sách danh mục từ backend:', err);
          this.errorMessage.set(
            this.categoryErrorMessage(err, 'Không tải được danh mục. Vui lòng thử lại.'),
          );
        },
      });
  }

  loadTree(): void {
    this.treeRequest?.unsubscribe();
    this.tree.set([]);
    this.treeError.set(null);
    if (this.viewMode() !== 'TREE' || !this.authorization.ready()) return;

    const scope = this.selectedScope();
    const storeId = this.storeContextService.currentStoreId();
    if (scope === 'STORE' && !storeId) return;
    const request: Observable<CategoryTreeItem[]> = scope === 'STORE' && storeId
      ? this.categoryService.getStoreCategoryTree(storeId)
      : this.categoryService.getCategoryTreeFromBackend(undefined, scope);
    this.treeLoading.set(true);
    this.treeRequest = request
      .pipe(finalize(() => this.treeLoading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (tree) => this.tree.set(tree),
        error: (err) => this.treeError.set(
          err?.status === 404 && scope === 'STORE'
            ? 'Backend hiện chưa có API cây cửa hàng. Hãy tải bản backend đã cập nhật.'
            : err?.error?.message || 'Không thể tải cây danh mục.',
        ),
      });
  }

  onScopeChange(scope: CategoryView): void {
    if ((scope === 'MERCHANT' || scope === 'SYSTEM') && !this.authorization.isOwner()) return;
    if (scope === 'MERCHANT') this.storeContextService.selectMerchantScope();
    if (scope === 'STORE' && !this.storeContextService.currentStoreId()) return;
    this.selectedScope.set('MERCHANT');
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  onStoreChange(storeId: string): void {
    this.storeContextService.setCurrentStore(storeId);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  getStoreName(storeId?: string): string {
    if (!storeId) return 'Tất cả chi nhánh';
    const found = this.storeContextService.stores().find((s) => (s.storeId || s.id) === storeId);
    return found?.storeName || found?.name || storeId;
  }

  onPurposeChange(purpose: CategoryPurpose): void {
    this.selectedPurpose.set(purpose);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  onIncludeEmptyChange(include: boolean): void {
    this.includeEmpty.set(include);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  onSearch(query: string): void {
    this.searchQuery.set(query);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  onFilterChange(status: 'ALL' | 'ACTIVE' | 'INACTIVE'): void {
    this.selectedFilter.set(status);
    if (this.lastLazyEvent) {
      this.lastLazyEvent = { ...this.lastLazyEvent, first: 0 };
    }
    this.loadData();
  }

  openCreateModal(): void {
    if (!this.authorization.can('CATEGORY_CREATE') && !this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    this.selectedCategoryForEdit.set(null);
    this.showCreateEditModal.set(true);
  }

  openEditModal(category: Category): void {
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    if (category.scope === 'SYSTEM') return;
    if (category.storeId && category.storeId !== this.storeContextService.currentStoreId()) return;
    this.selectedCategoryForEdit.set(category);
    this.showCreateEditModal.set(true);
  }

  closeCreateEditModal(): void {
    this.showCreateEditModal.set(false);
    this.selectedCategoryForEdit.set(null);
  }

  openAdoptModal(category?: Category): void {
    if (!category || category.scope !== 'SYSTEM' || category.status !== 'ACTIVE') return;
    if (!this.authorization.can(this.permissions.CATEGORY.ADOPTION) && !this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    this.selectedCategoryForAdopt.set(category);
    this.showAdoptModal.set(true);
  }

  closeAdoptModal(): void {
    this.showAdoptModal.set(false);
    this.selectedCategoryForAdopt.set(null);
  }

  confirmInitialCategory(): void {
    const category = this.selectedCategoryForAdopt();
    if (!category || category.scope !== 'SYSTEM' || category.status !== 'ACTIVE' || this.isSubmitting()) return;
    if (!this.authorization.can(this.permissions.CATEGORY.ADOPTION) && !this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    this.isSubmitting.set(true);
    this.categoryService.useInitialCategory(String(category.id)).pipe(
      finalize(() => this.isSubmitting.set(false)), takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => { this.closeAdoptModal(); this.notificationService.success('Đã tiếp nhận danh mục hệ thống.'); this.loadData(); },
      error: (err) => this.notificationService.error(this.categoryErrorMessage(err, 'Không thể tiếp nhận danh mục.')),
    });
  }

  onAdoptionComplete(): void {
    this.loadData();
  }

  onSaveCategory(payload: CategoryRequest): void {
    const currentCat = this.selectedCategoryForEdit();
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)
      && (currentCat || !this.authorization.can('CATEGORY_CREATE'))) return;
    this.isSubmitting.set(true);

    if (currentCat) {
      const version = currentCat.version;
      if (version == null) {
        this.isSubmitting.set(false);
        this.notificationService.error('Thiếu phiên bản danh mục. Vui lòng tải lại.');
        return;
      }

      const parentId = payload.parentCategoryId == null ? null : String(payload.parentCategoryId);
      const parentChanged = parentId !== (currentCat.parentCategoryId == null
        ? null : String(currentCat.parentCategoryId));
      // Mọi trường modal cho sửa đều phải được so sánh và gửi đi; trước đây
      // status/code/activityCode bị bỏ qua âm thầm (đổi trạng thái đóng modal
      // như đã lưu nhưng backend không nhận được gì).
      const detailsChanged = payload.name !== currentCat.name
        || (payload.description ?? '') !== (currentCat.description ?? '')
        || (payload.code ?? '') !== (currentCat.code ?? '')
        || (payload.activityCode ?? '') !== (currentCat.activityCode ?? '')
        || (payload.status ?? currentCat.status ?? 'ACTIVE') !== (currentCat.status ?? 'ACTIVE');
      const updateDetails = (expectedVersion: number) => this.categoryService.updateCategory(
        currentCat.id, {
          name: payload.name,
          description: payload.description,
          code: payload.code ?? null,
          activityCode: payload.activityCode,
          status: payload.status,
          expectedVersion,
        },
      );
      let parentSaved = false;
      let save: Observable<Category>;
      if (parentChanged) {
        save = this.categoryService.reparentCategory(String(currentCat.id), parentId, version).pipe(
          tap(() => { parentSaved = true; }),
          switchMap((updated) => {
            if (!detailsChanged) return of(updated);
            if (updated.version == null) {
              return throwError(() => new Error('Thiếu phiên bản sau khi đổi danh mục cha.'));
            }
            return updateDetails(updated.version);
          }),
        );
      } else if (detailsChanged) {
        save = updateDetails(version);
      } else {
        this.isSubmitting.set(false);
        this.closeCreateEditModal();
        return;
      }
      save
        .pipe(
          finalize(() => this.isSubmitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.notificationService.success('Cập nhật danh mục thành công.');
            this.closeCreateEditModal();
            this.loadData();
          },
          error: (err: any) => {
            this.logger.error('Lỗi khi cập nhật danh mục:', err);
            const msg = this.categoryErrorMessage(err, 'Không thể cập nhật danh mục.');
            if (parentSaved) {
              this.closeCreateEditModal();
              this.loadData();
              this.notificationService.error('Đã đổi danh mục cha. Chưa lưu nội dung: ' + msg);
              return;
            }
            this.notificationService.error(msg);
          },
        });
    } else {
      this.categoryService
        .createCategory(payload)
        .pipe(
          finalize(() => this.isSubmitting.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.notificationService.success('Thêm mới danh mục thành công.');
            this.closeCreateEditModal();
            this.loadData();
          },
          error: (err: any) => {
            this.logger.error('Lỗi khi tạo danh mục:', err);
            const msg = err?.message || 'Không thể tạo danh mục. Vui lòng thử lại.';
            this.notificationService.error(msg);
          },
        });
    }
  }

  openReplaceModal(category: Category): void {
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    if (category.scope === 'SYSTEM') return;
    this.categoryToReplace.set(category);
    this.replacementId.set('');
    this.selectedReplacement.set(null);
    this.replaceError.set(null);
    this.replacementOptions.set([]);
    this.replaceSearch.set('');
    this.replacePage.set(0);
    this.replaceTotal.set(0);
    this.affectedProductCount.set(null);
    this.showReplaceModal.set(true);
    this.loadReplacementOptions(0);
    this.loadReplacementPreview(category);
  }

  /** Nạp một trang danh mục thay thế theo từ khóa; máy chủ phân trang/tìm kiếm. */
  loadReplacementOptions(page: number): void {
    const target = this.categoryToReplace();
    if (!target) return;
    const seq = ++this.replaceRequestSeq;
    this.replaceLoading.set(true);
    this.categoryService
      .getCategoriesPaged(
        { page, size: this.replacePageSize, search: this.replaceSearch().trim() || undefined },
        { view: 'MERCHANT' },
      )
      .pipe(finalize(() => { if (seq === this.replaceRequestSeq) this.replaceLoading.set(false); }),
        takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (result) => {
          if (seq !== this.replaceRequestSeq) return;
          this.replacePage.set(page);
          this.replaceTotal.set(result.totalElements);
          this.replacementOptions.set(
            result.items.filter((c) => c.status === 'ACTIVE' && c.scope !== 'SYSTEM'
              && String(c.id) !== String(target.id)),
          );
        },
        error: () => {
          if (seq === this.replaceRequestSeq) {
            this.replaceError.set('Không thể tải danh sách danh mục thay thế.');
          }
        },
      });
  }

  onReplaceSearch(value: string): void {
    this.replaceSearch.set(value);
    clearTimeout(this.replaceSearchTimer);
    this.replaceSearchTimer = setTimeout(() => this.loadReplacementOptions(0), 300);
  }

  onReplacePage(delta: number): void {
    const next = this.replacePage() + delta;
    if (next < 0 || next >= this.replaceTotalPages() || this.replaceLoading()) return;
    this.loadReplacementOptions(next);
  }

  selectReplacement(option: Category): void {
    this.replacementId.set(String(option.id));
    this.selectedReplacement.set(option);
  }

  private loadReplacementPreview(category: Category): void {
    this.previewLoading.set(true);
    this.categoryService
      .getReplacementPreview(category.id)
      .pipe(finalize(() => this.previewLoading.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (preview) => {
          if (String(this.categoryToReplace()?.id) === String(category.id)) {
            this.affectedProductCount.set(preview.affectedProductCount);
          }
        },
        // Lỗi xem trước không chặn thao tác; số lượng hiển thị là chưa rõ.
        error: () => this.affectedProductCount.set(null),
      });
  }

  closeReplaceModal(): void {
    if (this.isReplacing()) return;
    clearTimeout(this.replaceSearchTimer);
    this.replaceRequestSeq++;
    this.showReplaceModal.set(false);
    this.categoryToReplace.set(null);
    this.replacementId.set('');
    this.selectedReplacement.set(null);
    this.affectedProductCount.set(null);
  }

  onConfirmReplace(): void {
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    const category = this.categoryToReplace();
    const replacementId = this.replacementId();
    if (!category || !replacementId || this.isReplacing()) return;
    this.isReplacing.set(true);
    this.replaceError.set(null);
    this.categoryService
      .replaceAndInactivateCategory(category.id, replacementId)
      .pipe(finalize(() => this.isReplacing.set(false)), takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (moved) => {
          this.notificationService.success(
            `Đã chuyển ${moved} sản phẩm và ngừng kích hoạt danh mục "${category.name}".`,
          );
          this.showReplaceModal.set(false);
          this.categoryToReplace.set(null);
          this.loadData();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi thay thế danh mục:', err);
          this.replaceError.set(err?.error?.message || err?.message
            || 'Không thể thay thế danh mục. Vui lòng thử lại.');
        },
      });
  }

  openDeleteModal(category: Category): void {
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    this.selectedCategory.set(category);
    this.isDeleteModalOpen.set(true);
  }

  closeDeleteModal(): void {
    this.isDeleteModalOpen.set(false);
    this.selectedCategory.set(null);
  }

  // Backend trả mã lỗi nghiệp vụ thô; dịch sang hướng dẫn hành động được.
  private categoryErrorMessage(err: any, fallback: string): string {
    const raw = String(err?.error?.message || err?.error?.code || err?.message || '');
    if (raw.includes('CATEGORY_VERSION_CONFLICT')) {
      return 'Danh mục vừa được người khác cập nhật. Vui lòng tải lại danh sách rồi thử lại.';
    }
    if (raw.includes('CATEGORY_HAS_PRODUCTS_USE_REPLACEMENT')) {
      return 'Danh mục đang có sản phẩm nên không thể ngừng kích hoạt trực tiếp. '
        + 'Hãy dùng chức năng thay thế danh mục để chuyển sản phẩm sang danh mục khác trước.';
    }
    if (err?.status === 403) return 'Không đủ quyền truy cập danh mục trong ngữ cảnh hiện tại (403). Kiểm tra quyền và phạm vi làm việc.';
    if (err?.status === 401) return 'Phiên đăng nhập không còn hợp lệ (401).';
    if (err?.status === 0) return 'Không thể kết nối đến máy chủ quản lý danh mục.';
    return raw || fallback;
  }

  onConfirmDelete(): void {
    if (!this.authorization.can(this.permissions.CATEGORY.MANAGEMENT)) return;
    const category = this.selectedCategory();
    if (!category) return;

    this.isDeleting.set(true);
    this.categoryService
      .deleteCategory(category.id)
      .pipe(
        finalize(() => this.isDeleting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (msg) => {
          this.notificationService.success(msg || 'Đã ngừng kích hoạt danh mục.');
          this.closeDeleteModal();
          this.loadData();
        },
        error: (err: any) => {
          this.logger.error('Lỗi khi ngừng kích hoạt danh mục:', err);
          const msg = this.categoryErrorMessage(err, 'Không thể ngừng kích hoạt danh mục. Vui lòng thử lại.');
          this.notificationService.error(msg);
        },
      });
  }
}
