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

  // KPI Metrics Strip
  readonly totalCount = computed(() => this.queryService.totalRecords());
  readonly merchantProducts = computed(() => this.queryService.merchantProducts());
  readonly storeProducts = computed(() => this.queryService.storeProducts());
  readonly matrixProducts = computed(() => this.queryService.matrixProducts());
  readonly isLoading = computed(() => this.queryService.isLoading());

  readonly selectedKindFilter = signal<
    'ALL' | 'GOODS' | 'SERVICE' | 'UNCLASSIFIED'
  >('ALL');

  onKindFilterChange(
    kind: 'ALL' | 'GOODS' | 'SERVICE' | 'UNCLASSIFIED'
  ): void {
    this.selectedKindFilter.set(kind);
    this.page.set(0);
    this.loadData();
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
        this.loadData();
      });
    });
  }

  ngOnInit(): void {
    if (this.onboardingService.isBackendImplemented() && this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) this.checkOnboardingStatus();
    this.loadData();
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
            detail: msg || 'Đã ngừng hoạt động sản phẩm.',
            life: 3000,
          });
          this.closeDeleteModal();
          this.loadData();
        },
        error: (err: any) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: err?.message || 'Không thể ngừng hoạt động sản phẩm.',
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
      initialPricing: { baseSalePrice: newData.baseSalePrice },
      sku: newData.sku,
      barcode: newData.barcode,
      taxProfileCode: newData.taxProfileCode,
      imageUrl: newData.imageUrl,
      trackInventory: newData.trackInventory,
      status: newData.status,
      productType: newData.productType,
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
    if (!this.authorization.canAccess({ allOf: [this.permissions.PRODUCT.MANAGEMENT, this.permissions.PRODUCT.CATALOG] })) return;
    if (!this.onboardingService.isBackendImplemented()) {
      this.messageService.add({severity: 'warn', summary: 'Chưa khả dụng', detail: 'Thư viện onboarding chưa kết nối API được hỗ trợ. Có thể tạo sản phẩm thủ công.'});
      return;
    }
    this.isTemplateLibraryModalOpen.set(true);
  }

  onUseTemplateFromOnboarding(): void {
    if (!this.authorization.canAccess({ allOf: [this.permissions.PRODUCT.MANAGEMENT, this.permissions.PRODUCT.CATALOG] })) return;
    this.isOnboardingModalOpen.set(false);
    if (!this.onboardingService.isBackendImplemented()) {
      this.openAddModal();
      return;
    }
    this.isTemplateLibraryModalOpen.set(true);
  }

  onCreateManualFromOnboarding(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT)) return;
    this.isOnboardingModalOpen.set(false);
    this.openAddModal();
  }

  onSkipOnboarding(): void {
    if (!this.authorization.can(this.permissions.PRODUCT.MANAGEMENT) || !this.onboardingService.isBackendImplemented()) return;
    this.isSkippingOnboarding.set(true);
    this.onboardingService.skipOnboarding().subscribe({
      next: (status) => {
        this.isSkippingOnboarding.set(false);
        if (!status || status.onboardingStatus !== 'SKIPPED') {
          this.messageService.add({severity: 'warn', summary: 'Chưa xác nhận', detail: 'Máy chủ chưa xác nhận bỏ qua thiết lập.'});
          return;
        }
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

  private checkOnboardingStatus(): void {
    this.onboardingService.getStatus().subscribe({
      next: (status) => {
        if (
          status &&
          (status.onboardingStatus === 'NOT_STARTED' ||
            status.onboardingStatus === 'IN_PROGRESS')
        ) {
          this.isOnboardingModalOpen.set(true);
        }
      },
      error: () => { },
    });
  }
}
