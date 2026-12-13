import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { Component, signal, computed, inject, OnInit, DestroyRef, effect, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { PricingService } from '../../../../../../core/services/products/pricing.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  PricingRowDto,
  PriceMatrixRowDto,
  PriceHistoryDetailDto,
  ScheduledPricingItem,
  BulkAdjustmentType,
  BulkRoundingMode,
  BulkPriceAdjustmentRequest,
  BulkPricePreviewResponse,
} from '../../../../../../shared/interfaces/pricing.interface';
import { PriceSyncDiffDto } from '../../../../../../shared/interfaces/product-adoption.interface';
import { ProductAdoptionService } from '../../../../../../core/services/products/product-adoption.service';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { ToastModule } from 'primeng/toast';
import { MessageService } from 'primeng/api';

type PricingTab = 'MERCHANT' | 'STORE' | 'MATRIX' | 'BULK' | 'HISTORY' | 'SCHEDULED' | 'SYNC_DIFF';

@Component({
  selector: 'app-pricing-hub',
  standalone: true,
  imports: [HasPermissionDirective, 
    CommonModule,
    FormsModule,
    SearchBarComponent,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    ToastModule,
  ],
  templateUrl: './pricing-hub.page.html',
  styleUrls: ['./pricing-hub.page.scss'],
})
export class PricingHubPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  private readonly pricingService = inject(PricingService);
  private readonly categoryService = inject(CategoryService);
  private readonly adoptionService = inject(ProductAdoptionService);
  public readonly storeContextService = inject(StoreContextService);
  private readonly messageService = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  // --- Active Tab ---
  activeTab = signal<PricingTab>(this.storeContextService.currentStoreId() ? 'STORE' : 'MERCHANT');

  // --- Common Filters & Pagination ---
  searchQuery = signal<string>('');
  selectedCategoryId = signal<string>('');
  page = signal<number>(0);
  pageSize = signal<number>(10);
  totalRecords = signal<number>(0);
  isLoading = signal<boolean>(false);

  // --- Store Selection for Store View & Bulk ---
  selectedStoreId = signal<string>('');

  // --- Multi-Store Matrix Selection (Max 10) ---
  selectedMatrixStoreIds = signal<string[]>([]);

  // --- Request Token Guard to prevent Race Conditions (B5) ---
  private activeRequestId = 0;

  // --- Data Signals ---
  pricingRows = signal<PricingRowDto[]>([]);
  matrixRows = signal<PriceMatrixRowDto[]>([]);
  historyRows = signal<PriceHistoryDetailDto[]>([]);
  scheduledRows = signal<ScheduledPricingItem[]>([]);
  priceSyncDiffs = signal<PriceSyncDiffDto[]>([]);
  isResolvingSync = signal<boolean>(false);

  // --- Categories from CategoryService ---
  categories = this.categoryService.categories;
  stores = this.storeContextService.stores;

  // --- Single Price Edit Modal State ---
  isEditModalOpen = signal<boolean>(false);
  editingItem = signal<PricingRowDto | null>(null);
  newPriceValue = signal<number>(0);
  isSavingPrice = signal<boolean>(false);

  // --- Bulk Adjustment State (Tab 4) ---
  bulkScope = signal<'MERCHANT' | 'STORE'>('MERCHANT');
  bulkStoreId = signal<string>('');
  bulkAdjustmentType = signal<BulkAdjustmentType>('PERCENTAGE_INCREASE');
  bulkAdjustmentValue = signal<number>(10);
  bulkRoundingMode = signal<BulkRoundingMode>('NONE');
  bulkReason = signal<string>('');
  bulkSelectedProductIds = signal<string[]>([]);
  bulkPreviewResult = signal<BulkPricePreviewResponse | null>(null);
  isPreviewLoading = signal<boolean>(false);
  isCommitLoading = signal<boolean>(false);

  constructor() {
    effect(() => {
      const storeId = this.storeContextService.currentStoreId();
      const authorized = this.authorization.ready();
      untracked(() => {
        ++this.activeRequestId;
        this.selectedStoreId.set(storeId ?? ''); this.bulkStoreId.set(storeId ?? '');
        this.bulkScope.set(storeId ? 'STORE' : 'MERCHANT');
        this.activeTab.set(storeId ? 'STORE' : 'MERCHANT'); this.page.set(0);
        this.pricingRows.set([]); this.matrixRows.set([]); this.historyRows.set([]); this.scheduledRows.set([]);
        this.bulkSelectedProductIds.set([]); this.bulkPreviewResult.set(null); this.isEditModalOpen.set(false);
        if (!authorized) return;
        if (this.authorization.can(this.permissions.CATEGORY.CATALOG)) this.categoryService.fetchCategories({ view: storeId ? 'STORE' : 'FULL_VIEW', storeId: storeId ?? undefined }); else this.categoryService.clear();
        this.loadActiveTabData();
      });
    });
  }

  ngOnInit() {
    this.activeTab.set(this.storeContextService.currentStoreId() ? 'STORE' : 'MERCHANT');
    if (this.authorization.can(this.permissions.CATEGORY.CATALOG)) this.categoryService.fetchCategories({ view: this.storeContextService.currentStoreId() ? 'STORE' : 'FULL_VIEW', storeId: this.storeContextService.currentStoreId() ?? undefined }); else this.categoryService.clear();
    this.storeContextService.loadStores();

    // Init store selections if available
    const curStore = this.storeContextService.currentStoreId();
    if (curStore) {
      this.selectedStoreId.set(curStore);
      this.bulkStoreId.set(curStore);
    }

    // Default matrix stores (first 3 stores)
    const storeList = this.stores();
    if (storeList && storeList.length > 0) {
      const initialStoreIds = storeList.slice(0, 3).map((s) => s.storeId || s.id);
      this.selectedMatrixStoreIds.set(initialStoreIds);
    }

  }

  // =========================================================================
  // TAB NAVIGATION & DATA LOADING
  // =========================================================================

  switchTab(tab: PricingTab) {
    if ((tab === 'MERCHANT' || tab === 'MATRIX') && !this.authorization.isOwner()) return;
    if (this.activeTab() === tab) return;
    if (tab === 'MERCHANT') { this.storeContextService.selectMerchantScope(); return; }
    if (tab === 'STORE' && !this.storeContextService.currentStoreId()) return;
    this.activeTab.set(tab);
    this.page.set(0);
    this.loadActiveTabData();
  }

  loadActiveTabData() {
    switch (this.activeTab()) {
      case 'MERCHANT':
        this.fetchMerchantPrices();
        break;
      case 'STORE':
        this.fetchStorePrices();
        break;
      case 'MATRIX':
        this.fetchPriceMatrix();
        break;
      case 'BULK':
        // For bulk edit, fetch merchant product list for selection
        this.fetchProductsForBulk();
        break;
      case 'HISTORY':
        this.fetchPriceHistory();
        break;
      case 'SCHEDULED':
        this.fetchScheduledPrices();
        break;
      case 'SYNC_DIFF':
        this.fetchPriceSyncDiffs();
        break;
    }
  }

  // --- Tab 7: Price Sync Diffs (WP-03 ADV-PRICE) ---
  fetchPriceSyncDiffs() {
    this.isLoading.set(true);
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    this.adoptionService
      .getPriceSyncDiffs(storeId || undefined)
      .pipe(
        finalize(() => this.isLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (diffs) => this.priceSyncDiffs.set(diffs || []),
        error: () => this.priceSyncDiffs.set([]),
      });
  }

  resolveSync(diff: PriceSyncDiffDto, action: 'APPROVE' | 'REJECT') {
    this.isResolvingSync.set(true);
    this.adoptionService
      .resolvePriceSync({
        productId: diff.productId,
        storeId: diff.storeId,
        action,
        overridePrice: action === 'APPROVE' ? diff.sourceMerchantPrice : undefined,
      })
      .pipe(
        finalize(() => this.isResolvingSync.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.messageService.add({
            severity: 'success',
            summary: 'Thành công',
            detail: res.message || 'Đã xử lý đồng bộ giá.',
          });
          this.fetchPriceSyncDiffs();
        },
        error: (err: any) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: err?.message || 'Không thể cập nhật đồng bộ giá.',
          });
        },
      });
  }

  // --- Tab 1: Merchant Prices ---
  fetchMerchantPrices() {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.pricingService
      .getPrices({
        view: 'MERCHANT',
        categoryId: this.selectedCategoryId() || undefined,
        keyword: this.searchQuery() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.pricingRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.pricingRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 2: Store Prices ---
  fetchStorePrices() {
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    if (!storeId) {
      this.pricingRows.set([]);
      this.totalRecords.set(0);
      return;
    }

    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.pricingService
      .getPrices({
        view: 'STORE',
        storeId: storeId,
        categoryId: this.selectedCategoryId() || undefined,
        keyword: this.searchQuery() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.pricingRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.pricingRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 3: Price Matrix ---
  fetchPriceMatrix() {
    let storeIds = this.selectedMatrixStoreIds();
    if (!storeIds || storeIds.length === 0) {
      const allStores = this.stores();
      if (allStores && allStores.length > 0) {
        storeIds = allStores.slice(0, 3).map((s) => s.storeId || s.id);
        this.selectedMatrixStoreIds.set(storeIds);
      }
    }

    if (!storeIds || storeIds.length === 0) {
      this.matrixRows.set([]);
      this.totalRecords.set(0);
      return;
    }

    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.pricingService
      .getPriceMatrix({
        storeIds: storeIds.slice(0, 10),
        categoryId: this.selectedCategoryId() || undefined,
        keyword: this.searchQuery() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.matrixRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.matrixRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 4: Products for Bulk Selection ---
  fetchProductsForBulk() {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    const scope = this.bulkScope();
    const storeId = scope === 'STORE' ? this.bulkStoreId() || this.selectedStoreId() : undefined;

    this.pricingService
      .getPrices({
        view: scope,
        storeId: storeId,
        categoryId: this.selectedCategoryId() || undefined,
        keyword: this.searchQuery() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.pricingRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.pricingRows.set([]);
        },
      });
  }

  // --- Tab 5: Price History ---
  fetchPriceHistory() {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.pricingService
      .getPriceHistory({
        storeId: this.selectedStoreId() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.historyRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.historyRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 6: Scheduled Pricing (B6) ---
  fetchScheduledPrices() {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.pricingService
      .getScheduledPricings({
        storeId: this.selectedStoreId() || undefined,
        page: this.page(),
        size: this.pageSize(),
      })
      .pipe(
        finalize(() => {
          if (reqId === this.activeRequestId) this.isLoading.set(false);
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const pageData = res?.data || res;
          this.scheduledRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.scheduledRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  cancelScheduledPrice(id: string) {
    if (!this.authorization.can(this.permissions.PRICING.MANAGEMENT)) return;
    if (!confirm('Bạn có chắc chắn muốn hủy lịch giá này?')) return;
    this.pricingService.cancelScheduledPricing(id).subscribe({
      next: () => {
        this.messageService.add({
          severity: 'success',
          summary: 'Thành công',
          detail: 'Đã hủy lịch giá thành công',
        });
        this.fetchScheduledPrices();
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Lỗi',
          detail: err?.error?.message || 'Không thể hủy lịch giá',
        });
      },
    });
  }

  // =========================================================================
  // ACTIONS: SINGLE PRICE EDIT & REVERT
  // =========================================================================

  openEditPriceModal(item: PricingRowDto) {
    if (!this.authorization.can(this.activeTab() === 'STORE' ? this.permissions.PRICING.MANAGEMENT : this.permissions.PRICING.MANAGEMENT)) return;
    this.editingItem.set(item);
    const currentPrice =
      this.activeTab() === 'STORE'
        ? item.storeBasePrice ?? item.merchantBasePrice ?? 0
        : item.merchantBasePrice ?? 0;
    this.newPriceValue.set(currentPrice);
    this.isEditModalOpen.set(true);
  }

  closeEditPriceModal() {
    this.isEditModalOpen.set(false);
    this.editingItem.set(null);
  }

  savePrice() {
    if (!this.authorization.can(this.activeTab() === 'STORE' ? this.permissions.PRICING.MANAGEMENT : this.permissions.PRICING.MANAGEMENT)) return;
    if (!this.authorization.canAccess({anyOf: [this.permissions.PRICING.MANAGEMENT, this.permissions.PRICING.MANAGEMENT]})) return;
    const item = this.editingItem();
    const price = this.newPriceValue();
    if (!item || price <= 0) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Giá không hợp lệ',
        detail: 'Giá bán phải lớn hơn 0 VND.',
      });
      return;
    }

    this.isSavingPrice.set(true);

    if (this.activeTab() === 'STORE') {
      const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
      this.pricingService
        .setStoreBasePrice({
          storeId: storeId!,
          merchantProductId: item.productId,
          baseSalePrice: price,
        })
        .pipe(
          finalize(() => this.isSavingPrice.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.messageService.add({
              severity: 'success',
              summary: 'Thành công',
              detail: `Đã cấu hình giá riêng cho "${item.productName}" tại cửa hàng.`,
            });
            this.closeEditPriceModal();
            this.fetchStorePrices();
          },
          error: (err) => {
            this.messageService.add({
              severity: 'error',
              summary: 'Thất bại',
              detail: err?.error?.message || 'Không thể lưu giá cửa hàng.',
            });
          },
        });
    } else {
      this.pricingService
        .setMerchantBasePrice({
          merchantProductId: item.productId,
          baseSalePrice: price,
        })
        .pipe(
          finalize(() => this.isSavingPrice.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.messageService.add({
              severity: 'success',
              summary: 'Thành công',
              detail: `Đã cập nhật giá gốc Merchant cho "${item.productName}".`,
            });
            this.closeEditPriceModal();
            this.fetchMerchantPrices();
          },
          error: (err) => {
            this.messageService.add({
              severity: 'error',
              summary: 'Thất bại',
              detail: err?.error?.message || 'Không thể lưu giá Merchant.',
            });
          },
        });
    }
  }

  revertStorePrice(item: PricingRowDto) {
    if (!this.authorization.can(this.permissions.PRICING.MANAGEMENT)) return;
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    if (!storeId) return;

    this.pricingService
      .deleteStoreBasePrice(storeId, item.productId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.messageService.add({
            severity: 'success',
            summary: 'Đã hoàn tác',
            detail: `Đã xóa giá ghi đè, "${item.productName}" sẽ kế thừa giá chuẩn Merchant.`,
          });
          this.fetchStorePrices();
        },
        error: (err) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi',
            detail: err?.error?.message || 'Không thể xóa giá ghi đè.',
          });
        },
      });
  }

  // =========================================================================
  // ACTIONS: BULK ADJUSTMENT (Tab 4)
  // =========================================================================

  toggleProductSelection(productId: string) {
    const selected = new Set(this.bulkSelectedProductIds());
    if (selected.has(productId)) {
      selected.delete(productId);
    } else {
      selected.add(productId);
    }
    this.bulkSelectedProductIds.set(Array.from(selected));
    this.bulkPreviewResult.set(null); // Invalidate previous preview
  }

  toggleSelectAll(checked: boolean) {
    if (checked) {
      const allIds = this.pricingRows().map((p) => p.productId);
      this.bulkSelectedProductIds.set(allIds);
    } else {
      this.bulkSelectedProductIds.set([]);
    }
    this.bulkPreviewResult.set(null);
  }

  isProductSelected(productId: string): boolean {
    return this.bulkSelectedProductIds().includes(productId);
  }

  previewBulk() {
    if (!this.authorization.can(this.permissions.PRICING.MANAGEMENT)) return;
    const ids = this.bulkSelectedProductIds();
    if (ids.length === 0) {
      this.messageService.add({
        severity: 'warn',
        summary: 'Chưa chọn sản phẩm',
        detail: 'Vui lòng tích chọn ít nhất 1 sản phẩm để điều chỉnh giá.',
      });
      return;
    }

    const req: BulkPriceAdjustmentRequest = {
      scope: this.bulkScope(),
      storeId: this.bulkScope() === 'STORE' ? this.bulkStoreId() : undefined,
      adjustmentType: this.bulkAdjustmentType(),
      adjustmentValue: this.bulkAdjustmentValue(),
      roundingMode: this.bulkRoundingMode(),
      productIds: ids,
      reason: this.bulkReason() || 'Điều chỉnh giá hàng loạt trên Dashboard',
    };

    this.isPreviewLoading.set(true);
    this.pricingService
      .previewBulkAdjustment(req)
      .pipe(
        finalize(() => this.isPreviewLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res: any) => {
          const preview: BulkPricePreviewResponse = res?.data || res;
          this.bulkPreviewResult.set(preview);
          if (preview.invalidCount > 0) {
            this.messageService.add({
              severity: 'warn',
              summary: 'Cảnh báo tính hợp lệ',
              detail: `Có ${preview.invalidCount} sản phẩm không hợp lệ cần kiểm tra.`,
            });
          }
        },
        error: (err) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Lỗi tính toán',
            detail: err?.error?.message || 'Không thể xem trước kết quả điều chỉnh giá.',
          });
        },
      });
  }

  commitBulk() {
    if (!this.authorization.can(this.permissions.PRICING.MANAGEMENT)) return;
    const preview = this.bulkPreviewResult();
    if (!preview || preview.invalidCount > 0) {
      this.messageService.add({
        severity: 'error',
        summary: 'Không thể áp dụng',
        detail: 'Vui lòng kiểm tra lại kết quả tính toán trước khi áp dụng.',
      });
      return;
    }

    const req: BulkPriceAdjustmentRequest = {
      scope: this.bulkScope(),
      storeId: this.bulkScope() === 'STORE' ? this.bulkStoreId() : undefined,
      adjustmentType: this.bulkAdjustmentType(),
      adjustmentValue: this.bulkAdjustmentValue(),
      roundingMode: this.bulkRoundingMode(),
      productIds: this.bulkSelectedProductIds(),
      reason: this.bulkReason() || 'Cập nhật giá hàng loạt',
    };

    this.isCommitLoading.set(true);
    this.pricingService
      .commitBulkAdjustment(req)
      .pipe(
        finalize(() => this.isCommitLoading.set(false)),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (res) => {
          this.messageService.add({
            severity: 'success',
            summary: 'Cập nhật thành công',
            detail: res?.data?.message || `Đã cập nhật ${preview.totalCount} giá sản phẩm thành công.`,
          });
          this.bulkPreviewResult.set(null);
          this.bulkSelectedProductIds.set([]);
          this.fetchProductsForBulk();
        },
        error: (err) => {
          this.messageService.add({
            severity: 'error',
            summary: 'Giao dịch thất bại',
            detail: err?.error?.message || 'Không thể áp dụng cập nhật giá hàng loạt.',
          });
        },
      });
  }

  // =========================================================================
  // MATRIX STORE TOGGLE
  // =========================================================================

  toggleMatrixStore(storeId: string) {
    const current = [...this.selectedMatrixStoreIds()];
    const index = current.indexOf(storeId);
    if (index >= 0) {
      if (current.length === 1) {
        this.messageService.add({
          severity: 'warn',
          summary: 'Tối thiểu 1 cửa hàng',
          detail: 'Ma trận giá cần ít nhất 1 cửa hàng để so sánh.',
        });
        return;
      }
      current.splice(index, 1);
    } else {
      if (current.length >= 10) {
        this.messageService.add({
          severity: 'warn',
          summary: 'Giới hạn tối đa',
          detail: 'Chỉ được phép so sánh tối đa 10 cửa hàng trong ma trận giá.',
        });
        return;
      }
      current.push(storeId);
    }
    this.selectedMatrixStoreIds.set(current);
    this.fetchPriceMatrix();
  }

  isMatrixStoreSelected(storeId: string): boolean {
    return this.selectedMatrixStoreIds().includes(storeId);
  }

  // =========================================================================
  // SEARCH & PAGINATION HANDLERS
  // =========================================================================

  onSearch(query: string) {
    this.searchQuery.set(query);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onCategoryChange(catId: string) {
    this.selectedCategoryId.set(catId);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onStoreChange(storeId: string) {
    if (!this.storeContextService.setCurrentStore(storeId)) return;
    this.selectedStoreId.set(storeId);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onPageChange(event: any) {
    this.page.set(event.first / event.rows);
    this.pageSize.set(event.rows);
    this.loadActiveTabData();
  }

  onLazyLoad(event: any) {
    const pageIndex = Math.floor((event.first || 0) / (event.rows || this.pageSize()));
    this.page.set(pageIndex);
    this.pageSize.set(event.rows || 10);
    this.loadActiveTabData();
  }
}
