import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { Subscription } from 'rxjs';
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
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { ToastModule } from 'primeng/toast';
import { MessageService } from 'primeng/api';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { ProductDeleteModalComponent } from '../../components/product-delete-modal/product-delete-modal.component';
import { ProductEditModalComponent } from '../../components/product-edit-modal/product-edit-modal.component';
import { ProductAddModalComponent, type ProductDraft } from '../../components/product-add-modal/product-add-modal.component';
import { ProductOnboardingModalComponent } from '../../components/product-onboarding-modal/product-onboarding-modal.component';
import { TemplateLibraryModalComponent } from '../../components/template-library-modal/template-library-modal.component';
import { LotManagementModalComponent } from '../../components/lot-management-modal/lot-management-modal.component';
import { ProductAdoptModalComponent } from '../../components/product-adopt-modal/product-adopt-modal.component';
import { ProductService } from '../../../../../../core/services/products/products.service';
import {
  CanonicalUnit,
  ProductKindCapability,
  UnitOfMeasureService,
} from '../../../../../../core/services/products/unit-of-measure.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { ProductOnboardingService } from '../../../../../../core/services/products/product-onboarding.service';
import { ProductManagementQueryService } from '../../../../../../core/services/products/product-management-query.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  MerchantProductManagementItem,
  ProductManagementView,
  ProductMatrixItem,
  StoreProductManagementItem,
} from '../../../../../../shared/interfaces/product-management.interface';
import {
  Product,
  ProductRequest,
} from '../../../../../../shared/interfaces/product.interface';

@Component({
  selector: 'app-product-list',
  standalone: true,
  imports: [HasPermissionDirective, 
    CommonModule,
    FormsModule,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    ToastModule,
    SearchBarComponent,
    ProductDeleteModalComponent,
    ProductEditModalComponent,
    ProductAddModalComponent,
    ProductOnboardingModalComponent,
    TemplateLibraryModalComponent,
    LotManagementModalComponent,
    ProductAdoptModalComponent,
  ],
  templateUrl: './product-list.page.html',
  styleUrls: ['./product-list.page.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'block h-full w-full',
  },
})
export class ProductListPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  public readonly queryService = inject(ProductManagementQueryService);
  public readonly storeContextService = inject(StoreContextService);
  public readonly productService = inject(ProductService);
  private readonly uomService = inject(UnitOfMeasureService);
  public readonly categoryService = inject(CategoryService);
  public readonly onboardingService = inject(ProductOnboardingService);
  private readonly messageService = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  // Chế độ xem: Toàn Merchant / Chi nhánh / Ma trận
  readonly activeView = signal<ProductManagementView>(this.storeContextService.currentStoreId() ? 'STORE' : 'MERCHANT');

  // Filters & Search
  readonly searchQuery = signal<string>('');
  readonly selectedScopeFilter = signal<string>('ALL');
  readonly selectedCategoryFilter = signal<string>('ALL');
  readonly selectedStatusFilter = signal<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL');
  readonly selectedKindFilter = signal<'ALL' | 'GOODS' | 'SERVICE' | 'UNCLASSIFIED'>('ALL');
  readonly canonicalUnits = signal<CanonicalUnit[]>([]);
  readonly productCapability = signal<ProductKindCapability | null>(null);
  readonly sellableOnlyFilter = signal<boolean>(false);
  readonly selectedMatrixStoreIds = signal<string[]>([]);
  readonly page = signal<number>(0);
  readonly pageSize = signal<number>(20);

  // Modals state
  readonly selectedProductForEdit = signal<Product | null>(null);
  readonly selectedProductForDelete = signal<Product | null>(null);
  readonly isEditModalOpen = signal<boolean>(false);
  readonly isDeleteModalOpen = signal<boolean>(false);
  readonly isAddModalOpen = signal<boolean>(false);
  readonly isOnboardingModalOpen = signal<boolean>(false);
  readonly isTemplateLibraryModalOpen = signal<boolean>(false);
  readonly isSkippingOnboarding = signal<boolean>(false);
  readonly isSubmittingEdit = signal<boolean>(false);
  readonly isDeleting = signal<boolean>(false);

  // Lot Management & Product Adoption modals
  readonly isLotModalOpen = signal<boolean>(false);
  readonly selectedProductForLot = signal<{ id: string; name: string } | null>(null);
  readonly isAdoptModalOpen = signal<boolean>(false);
  readonly selectedProductIdForAdopt = signal<string | null>(null);

  // KPI Metrics Strip (có lọc Loại sản phẩm: GOODS / SERVICE / UNCLASSIFIED)
  readonly totalCount = computed(() => this.queryService.totalRecords());
  readonly merchantProducts = computed(() => this.filterByKind(this.queryService.merchantProducts()));
  readonly storeProducts = computed(() => this.filterByKind(this.queryService.storeProducts()));
  readonly matrixProducts = computed(() => this.queryService.matrixProducts());
  readonly isLoading = computed(() => this.queryService.isLoading());

  private filterByKind<T extends { productKind?: string | null }>(rows: T[]): T[] {
    const filter = this.selectedKindFilter();
    if (filter === 'ALL') return rows;
    if (filter === 'UNCLASSIFIED') return rows.filter((r) => !r.productKind);
    return rows.filter((r) => r.productKind === filter);
  }

  onKindFilterChange(kind: 'ALL' | 'GOODS' | 'SERVICE' | 'UNCLASSIFIED'): void {
    this.selectedKindFilter.set(kind);
  }

  private listRequest?: Subscription;
  constructor() {
    effect(() => {
      this.storeContextService.currentStoreId();
      const authorized = this.authorization.ready();
      untracked(() => {
        if (!authorized) { this.listRequest?.unsubscribe(); this.queryService.clear(); return; }
        const storeId = this.storeContextService.currentStoreId();
        this.isAddModalOpen.set(false);
        this.activeView.set(storeId ? 'STORE' : 'MERCHANT');
        this.page.set(0);
        if (this.authorization.can(this.permissions.CATEGORY.CATALOG)) {
          this.categoryService.fetchCategories({ view: storeId ? 'STORE' : 'FULL_VIEW', storeId: storeId ?? undefined });
        } else {
          this.categoryService.clear();
        }
        this.loadProductReferenceData();
        this.loadData();
      });
    });
  }

  ngOnInit(): void {
    this.loadProductReferenceData();
    this.loadData();
  }

  private loadProductReferenceData(): void {
    this.uomService
      .listCanonicalUnits({ includeInactive: false })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (units) => this.canonicalUnits.set(units),
        error: () => this.canonicalUnits.set([]),
      });
    this.uomService
      .getProductCapabilities()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (cap) => this.productCapability.set(cap),
        error: () => this.productCapability.set(null),
      });
  }

  loadData(): void {
    this.listRequest?.unsubscribe();
    this.queryService.clear();
    const view = this.activeView();
    const commonParams = {
      categoryId: this.selectedCategoryFilter(),
      status: this.selectedStatusFilter(),
      keyword: this.searchQuery(),
      page: this.page(),
      size: this.pageSize(),
    };

    if (view === 'STORE') {
      const storeId = this.storeContextService.currentStoreId();
      if (!storeId) {
        return;
      }
      this.listRequest = this.queryService
        .getStoreEffectiveProducts(storeId, {
          ...commonParams,
          sellableOnly: this.sellableOnlyFilter(),
        })
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe();
    } else if (view === 'MATRIX') {
      let storeIds = this.selectedMatrixStoreIds();
      if (storeIds.length === 0) {
        storeIds = this.storeContextService
          .stores()
          .slice(0, 5)
          .map((s) => s.storeId || s.id);
        this.selectedMatrixStoreIds.set(storeIds);
      }
      this.listRequest = this.queryService
        .getProductMatrix(storeIds, commonParams)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe();
    } else {
      // view === 'MERCHANT'
      this.listRequest = this.queryService
        .getMerchantProducts({
          ...commonParams,
          scope: this.selectedScopeFilter() !== 'ALL' ? this.selectedScopeFilter() : undefined,
        })
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe();
    }
  }

  onViewChange(view: ProductManagementView): void {
    if ((view === 'MERCHANT' || view === 'MATRIX') && !this.authorization.isOwner()) return;
    if (view === 'STORE' && !this.storeContextService.currentStoreId()) return;
    if (view === 'MERCHANT') { this.storeContextService.selectMerchantScope(); return; }
    this.activeView.set(view);
    this.page.set(0);
    this.loadData();
  }

  onStoreChange(storeId: string): void {
    this.storeContextService.setCurrentStore(storeId);
    this.page.set(0);
    this.loadData();
  }

  onSearch(query: string): void {
    this.searchQuery.set(query);
    this.page.set(0);
    this.loadData();
  }

  onScopeFilterChange(scope: string): void {
    this.selectedScopeFilter.set(scope);
    this.page.set(0);
    this.loadData();
  }

  onCategoryFilterChange(categoryId: string): void {
    this.selectedCategoryFilter.set(categoryId);
    this.page.set(0);
    this.loadData();
  }

  onStatusFilterChange(status: 'ALL' | 'ACTIVE' | 'INACTIVE'): void {
    this.selectedStatusFilter.set(status);
    this.page.set(0);
    this.loadData();
  }

  onSellableOnlyToggle(): void {
    this.sellableOnlyFilter.update((v) => !v);
    this.page.set(0);
    this.loadData();
  }

  onPageChange(event: any): void {
    this.page.set(Math.floor(event.first / event.rows));
    this.pageSize.set(event.rows);
    this.loadData();
  }

  // --- Chỉnh sửa sản phẩm ---
  openEditModal(item: any): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    const product: Product = {
      id: item.productId || item.id,
      name: item.name,
      sku: item.sku,
      barcode: item.barcode,
      categoryId: item.categoryId || '',
      unitCode: item.unitCode || 'PCS',
      baseUnit: item.unitCode || 'PCS',
      status: item.productStatus || item.status || 'ACTIVE',
      trackInventory: item.trackInventory ?? true,
      description: '',
    };
    this.selectedProductForEdit.set(product);
    this.isEditModalOpen.set(true);
  }

  closeEditModal(): void {
    this.isEditModalOpen.set(false);
    this.selectedProductForEdit.set(null);
  }

  onSaveProduct(event: { id: string; data: ProductRequest }): void {
    this.isSubmittingEdit.set(true);
    this.productService
      .updateProduct(event.id, event.data)
      .pipe(
        finalize(() => this.isSubmittingEdit.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: () => {
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: 'Cập nhật sản phẩm thành công.',
            life: 3000,
          });
          this.closeEditModal();
          this.loadData();
        },
        error: (err: any) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: err?.message || 'Không thể cập nhật sản phẩm.',
            life: 3000,
          });
        },
      });
  }

  // --- Xóa sản phẩm ---
  openDeleteModal(item: any): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    const product: Product = {
      id: item.productId || item.id,
      name: item.name,
      sku: item.sku,
      categoryId: item.categoryId || '',
      status: item.productStatus || item.status || 'ACTIVE',
    };
    this.selectedProductForDelete.set(product);
    this.isDeleteModalOpen.set(true);
  }

  closeDeleteModal(): void {
    this.isDeleteModalOpen.set(false);
    this.selectedProductForDelete.set(null);
  }

  onConfirmDelete(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    const product = this.selectedProductForDelete();
    if (!product) return;

    this.isDeleting.set(true);
    this.productService
      .deleteProduct(product.id)
      .pipe(
        finalize(() => this.isDeleting.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (msg) => {
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: msg || 'Đã xóa sản phẩm.',
            life: 3000,
          });
          this.closeDeleteModal();
          this.loadData();
        },
        error: (err: any) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: err?.message || 'Không thể xóa sản phẩm.',
            life: 3000,
          });
        },
      });
  }

  // --- Thêm sản phẩm ---
  openAddModal(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    this.isAddModalOpen.set(true);
  }

  closeAddModal(): void {
    this.isAddModalOpen.set(false);
  }

  onConfirmAdd(newData: ProductDraft): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    const payload: ProductRequest = {
      name: newData.name,
      categoryId: newData.categoryId,
      storeId: this.storeContextService.currentStoreId() ?? undefined,
      unitCode: newData.baseUnit || 'PCS',
      description: newData.description,
      // Chuyển tiếp đủ trường draft để contract tạo nguyên tử nhận VAT/SKU/barcode/trackInventory.
      taxProfileCode: newData.taxProfileCode,
      sku: newData.sku,
      barcode: newData.barcode,
      productKind: newData.productKind,
      trackInventory: newData.trackInventory,
      imageUrl: newData.imageUrl,
      status: newData.status,
      initialPricing: { baseSalePrice: newData.baseSalePrice },
    };

    this.productService.createProduct(payload).subscribe({
      next: () => {
        this.messageService.add({
          severity: 'success',
          summary: 'Thành công',
          detail: 'Đã thêm sản phẩm mới.',
          life: 3000,
        });
        this.closeAddModal();
        this.loadData();
      },
      error: (err: any) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Lỗi',
          detail: err?.error?.message || err?.message || 'Không thể tạo sản phẩm.',
          life: 3000,
        });
      },
    });
  }

  // --- Thư viện mẫu & Onboarding ---
  openTemplateLibrary(): void {
    if (!this.onboardingService.isBackendImplemented()) {
      this.messageService.add({
        severity: 'info',
        summary: 'Chưa hỗ trợ trên Backend',
        detail: 'Thư viện mẫu sản phẩm chưa có API tương ứng. Vui lòng dùng "Thêm sản phẩm" để tạo trực tiếp.',
        life: 3500,
      });
      return;
    }
    if (!this.authorization.canAccess({allOf: [this.permissions.PRODUCT.MANAGEMENT, this.permissions.PRODUCT.CATALOG]})) return;
    this.isTemplateLibraryModalOpen.set(true);
  }

  onUseTemplateFromOnboarding(): void {
    if (!this.onboardingService.isBackendImplemented()) {
      this.isOnboardingModalOpen.set(false);
      this.openAddModal();
      return;
    }
    if (!this.authorization.canAccess({allOf: [this.permissions.PRODUCT.MANAGEMENT, this.permissions.PRODUCT.CATALOG]})) return;
    this.isOnboardingModalOpen.set(false);
    this.isTemplateLibraryModalOpen.set(true);
  }

  onCreateManualFromOnboarding(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    this.isOnboardingModalOpen.set(false);
    this.openAddModal();
  }

  onSkipOnboarding(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    if (!this.onboardingService.isBackendImplemented()) {
      this.isOnboardingModalOpen.set(false);
      return;
    }
    this.isSkippingOnboarding.set(true);
    this.onboardingService.skipOnboarding().subscribe({
      next: () => {
        this.isSkippingOnboarding.set(false);
        this.isOnboardingModalOpen.set(false);
        this.messageService.add({
          severity: 'info',
          summary: 'Đã bỏ qua',
          detail: 'Bạn có thể thiết lập sản phẩm bất kỳ lúc nào từ thư viện mẫu.',
          life: 3000,
        });
      },
      error: () => {
        this.isSkippingOnboarding.set(false);
      },
    });
  }

  onTemplatesAdopted(_count: number): void {
    this.loadData();
    if (this.authorization.can(this.permissions.CATEGORY.CATALOG)) this.categoryService.fetchCategories({ view: this.storeContextService.currentStoreId() ? 'STORE' : 'FULL_VIEW', storeId: this.storeContextService.currentStoreId() ?? undefined }); else this.categoryService.clear();
  }

  // --- Quản lý Lô & FEFO/FIFO ---
  openLotModal(productId: string, productName: string): void {
    this.selectedProductForLot.set({ id: productId, name: productName });
    this.isLotModalOpen.set(true);
  }

  closeLotModal(): void {
    this.isLotModalOpen.set(false);
    this.selectedProductForLot.set(null);
  }

  // --- Tiếp nhận sản phẩm (Product Adoption Wizard) ---
  openAdoptModal(productId?: string): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    this.selectedProductIdForAdopt.set(productId || null);
    this.isAdoptModalOpen.set(true);
  }

  closeAdoptModal(): void {
    this.isAdoptModalOpen.set(false);
    this.selectedProductIdForAdopt.set(null);
  }

  onProductAdopted(): void {
    this.loadData();
  }

  // Đã gỡ lời gọi /api/v1/catalog/product-onboarding/status không tồn tại trên Backend;
  // trang dùng trực tiếp canonical /api/v1/pricing-management/prices (loadData) và /api/v1/products.
}
