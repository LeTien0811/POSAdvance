import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS, ACTION_POLICIES } from '../../../../../../core/authorization/permissions';
import { HasPermissionDirective } from '../../../../../../core/authorization/has-permission.directive';
import { Component, signal, computed, inject, OnInit, DestroyRef, effect, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { SearchBarComponent } from '../../../../../../shared/components/search-bar/search-bar.component';
import { InventoryImportModalComponent } from '../../components/inventory-import-modal/inventory-import-modal.component';
import { InventoryManagementService } from '../../../../../../core/services/products/inventory-management.service';
import { CategoryService } from '../../../../../../core/services/products/category.service';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  InventoryRowDto,
  StockReceiptResult,
  InventoryMatrixRowDto,
  UnifiedStockDocumentDto,
  UnifiedStockDocumentDetailDto,
  StockDocumentType,
  InventoryStockStatus,
  InventoryReconciliationDto,
  ReconciliationStatus,
  LotReconciliationResponse,
} from '../../../../../../shared/interfaces/inventory-management.interface';
import { TableModule } from 'primeng/table';
import { ButtonModule } from 'primeng/button';
import { TagModule } from 'primeng/tag';
import { SkeletonModule } from 'primeng/skeleton';
import { ToastModule } from 'primeng/toast';
import { MessageService } from 'primeng/api';
import { InventoryBalanceTableComponent } from './components/inventory-balance-table/inventory-balance-table.component';
import { InventoryMatrixTableComponent } from './components/inventory-matrix-table/inventory-matrix-table.component';
import { InventoryDocumentsTableComponent } from './components/inventory-documents-table/inventory-documents-table.component';
import { InventoryReconciliationTableComponent } from './components/inventory-reconciliation-table/inventory-reconciliation-table.component';
import { InventoryDocumentDetailModalComponent } from './components/inventory-document-detail-modal/inventory-document-detail-modal.component';
import { LotManagementModalComponent } from '../../components/lot-management-modal/lot-management-modal.component';

type InventoryTab = 'MERCHANT' | 'STORE' | 'MATRIX' | 'DOCUMENTS' | 'RECONCILIATION';

@Component({
  selector: 'app-inventory-list',
  standalone: true,
  imports: [HasPermissionDirective, 
    CommonModule,
    FormsModule,
    SearchBarComponent,
    InventoryImportModalComponent,
    TableModule,
    ButtonModule,
    TagModule,
    SkeletonModule,
    ToastModule,
    InventoryBalanceTableComponent,
    InventoryMatrixTableComponent,
    InventoryDocumentsTableComponent,
    InventoryReconciliationTableComponent,
    InventoryDocumentDetailModalComponent,
    LotManagementModalComponent,
  ],
  templateUrl: './inventory-list.page.html',
  styleUrls: ['./inventory-list.page.scss'],
})
export class InventoryListPage implements OnInit {
  readonly authorization = inject(AuthorizationFacade);
  get permissions() { return PERMISSIONS; }
  get actions() { return ACTION_POLICIES; }
  private readonly inventoryService = inject(InventoryManagementService);
  private readonly categoryService = inject(CategoryService);
  public readonly storeContextService = inject(StoreContextService);
  private readonly messageService = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  // --- Active Tab ---
  activeTab = signal<InventoryTab>(this.storeContextService.currentStoreId() ? 'STORE' : 'MERCHANT');

  // --- Filters & Pagination ---
  searchQuery = signal<string>('');
  selectedCategoryId = signal<string>('');
  selectedStoreId = signal<string>('');
  selectedMatrixStoreIds = signal<string[]>([]);
  selectedDocumentType = signal<StockDocumentType>('ALL');

  page = signal<number>(0);
  pageSize = signal<number>(10);
  totalRecords = signal<number>(0);
  isLoading = signal<boolean>(false);

  // --- Request Token Guard to prevent Race Conditions ---
  private activeRequestId = 0;

  // --- Data Signals ---
  inventoryRows = signal<InventoryRowDto[]>([]);
  matrixRows = signal<InventoryMatrixRowDto[]>([]);
  documentRows = signal<UnifiedStockDocumentDto[]>([]);
  reconciliationRows = signal<InventoryReconciliationDto[]>([]);
  lotReconciliationResult = signal<LotReconciliationResponse | null>(null);

  // --- Document Detail Modal ---
  selectedDocumentDetail = signal<UnifiedStockDocumentDetailDto | null>(null);
  isDetailModalOpen = signal<boolean>(false);
  isDetailLoading = signal<boolean>(false);

  // --- Legacy Modal compatibility ---
  isImportModalOpen = signal<boolean>(false);

  // --- Lot Management Modal (WP-06 ADV-LOT) ---
  isLotModalOpen = signal<boolean>(false);
  selectedProductForLot = signal<{ id: string; name: string } | null>(null);

  openLotModal(productId: string, productName: string): void {
    this.selectedProductForLot.set({ id: productId, name: productName });
    this.isLotModalOpen.set(true);
  }

  closeLotModal(): void {
    this.isLotModalOpen.set(false);
    this.selectedProductForLot.set(null);
  }

  // --- External Signals ---
  categories = this.categoryService.categories;
  stores = this.storeContextService.stores;
  currentStoreName = computed(() => {
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    const st = this.stores().find((s: any) => (s.storeId || s.id) === storeId);
    return st ? st.storeName || st.name : storeId || '';
  });

  readonly errorMessage = signal<string | null>(null);
  constructor() {
    effect(() => {
      const storeId = this.storeContextService.currentStoreId();
      const authorized = this.authorization.ready();
      untracked(() => {
        ++this.activeRequestId;
        this.inventoryRows.set([]); this.matrixRows.set([]); this.documentRows.set([]); this.reconciliationRows.set([]); this.isDetailModalOpen.set(false);
        if (!authorized) return;
        this.selectedStoreId.set(storeId ?? ''); this.activeTab.set(storeId ? 'STORE' : 'MERCHANT'); this.page.set(0);
        this.inventoryRows.set([]); this.documentRows.set([]); this.reconciliationRows.set([]);
        this.loadActiveTabData();
      });
    });
  }

  ngOnInit(): void {
    if (this.authorization.can(this.permissions.CATEGORY.CATALOG)) this.categoryService.fetchCategories({ view: this.storeContextService.currentStoreId() ? 'STORE' : 'FULL_VIEW', storeId: this.storeContextService.currentStoreId() ?? undefined }); else this.categoryService.clear();


    // Khởi tạo store hiện tại nếu có
    const curStore = this.storeContextService.currentStoreId();
    if (curStore) {
      this.selectedStoreId.set(curStore);
    }

    // Default matrix stores (first 3 stores)
    const storeList = this.stores();
    if (storeList && storeList.length > 0) {
      const initialStoreIds = storeList.slice(0, 3).map((s) => s.storeId || s.id);
      this.selectedMatrixStoreIds.set(initialStoreIds);
    }

    this.loadActiveTabData();
  }

  // =========================================================================
  // TAB NAVIGATION & DATA LOADING
  // =========================================================================

  switchTab(tab: InventoryTab): void {
    if ((tab === 'MERCHANT' || tab === 'MATRIX') && !this.authorization.isOwner()) return;
    if (this.activeTab() === tab) return;
    if (tab === 'MERCHANT') { this.storeContextService.selectMerchantScope(); return; }
    if (tab === 'STORE' && !this.storeContextService.currentStoreId()) return;
    this.activeTab.set(tab);
    this.page.set(0);
    this.loadActiveTabData();
  }

  loadActiveTabData(): void {
    switch (this.activeTab()) {
      case 'MERCHANT':
        this.fetchMerchantBalances();
        break;
      case 'STORE':
        this.fetchStoreBalances();
        break;
      case 'MATRIX':
        this.fetchInventoryMatrix();
        break;
      case 'DOCUMENTS':
        this.fetchStockDocuments();
        break;
      case 'RECONCILIATION':
        this.fetchReconciliation();
        break;
    }
  }

  // --- Tab 1: Merchant Overview (Toàn chuỗi) ---
  fetchMerchantBalances(): void {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.inventoryService
      .getBalances({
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
          this.inventoryRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.errorMessage.set('Không thể tải dữ liệu kho. Vui lòng thử lại.');
          this.inventoryRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 2: Store Overview (Từng cửa hàng) ---
  fetchStoreBalances(): void {
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    if (!storeId) {
      this.inventoryRows.set([]);
      this.totalRecords.set(0);
      return;
    }

    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.errorMessage.set(null);

    this.inventoryService
      .getBalances({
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
          this.inventoryRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.errorMessage.set('Không thể tải dữ liệu kho. Vui lòng thử lại.');
          this.inventoryRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 3: Multi-Store Matrix ---
  fetchInventoryMatrix(): void {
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
    this.errorMessage.set(null);

    this.inventoryService
      .getMatrix({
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
          this.errorMessage.set('Không thể tải dữ liệu kho. Vui lòng thử lại.');
          this.matrixRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 4: Stock Documents & Transfers ---
  fetchStockDocuments(): void {
    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.errorMessage.set(null);

    const docType = this.selectedDocumentType();
    const storeId = this.selectedStoreId() || undefined;

    this.inventoryService
      .getUnifiedDocuments({
        storeId: storeId,
        type: docType,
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
          this.documentRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.errorMessage.set('Không thể tải dữ liệu kho. Vui lòng thử lại.');
          this.documentRows.set([]);
          this.totalRecords.set(0);
        },
      });
  }

  // --- Tab 5: Inventory Reconciliation (Đối soát sổ cái & số dư) ---
  fetchReconciliation(): void {
    const storeId = this.selectedStoreId() || this.storeContextService.currentStoreId();
    if (!storeId) {
      this.reconciliationRows.set([]);
      this.lotReconciliationResult.set(null);
      this.totalRecords.set(0);
      return;
    }

    const reqId = ++this.activeRequestId;
    this.isLoading.set(true);
    this.errorMessage.set(null);

    // 1. Tải đối soát sổ cái biến động (GET /api/v1/inventory/reconciliation)
    this.inventoryService
      .getReconciliation({
        storeId: storeId,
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
          this.reconciliationRows.set(pageData?.content || []);
          this.totalRecords.set(pageData?.totalElements || 0);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.errorMessage.set('Không thể tải dữ liệu kho. Vui lòng thử lại.');
          this.reconciliationRows.set([]);
          this.totalRecords.set(0);
        },
      });

    // 2. Đồng thời tải đối soát Lô - Kho (GET /api/v1/inventory/lots/reconciliation)
    this.inventoryService
      .getLotReconciliation(storeId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => {
          if (reqId !== this.activeRequestId) return;
          const data = res?.data || res;
          this.lotReconciliationResult.set(data || null);
        },
        error: () => {
          if (reqId !== this.activeRequestId) return;
          this.lotReconciliationResult.set(null);
        },
      });
  }

  // =========================================================================
  // STATUS HELPER METHODS (GATE 05.5 & PHASE 06)
  // =========================================================================

  getStockStatusLabel(status: InventoryStockStatus): string {
    switch (status) {
      case 'IN_STOCK':
        return 'Còn hàng';
      case 'LOW_STOCK':
        return 'Sắp hết';
      case 'OUT_OF_STOCK':
        return 'Hết hàng';
      case 'NEGATIVE_STOCK':
        return 'Âm kho';
      case 'TRACKED_NO_BALANCE':
        return 'Chưa có số dư';
      case 'UNTRACKED':
        return 'Không quản lý tồn';
      case 'OUT_OF_STORE_SCOPE':
        return 'Ngoài phạm vi CH';
      default:
        return status;
    }
  }

  getStockStatusSeverity(status: InventoryStockStatus): 'success' | 'warn' | 'danger' | 'info' | 'secondary' {
    switch (status) {
      case 'IN_STOCK':
        return 'success';
      case 'LOW_STOCK':
        return 'warn';
      case 'OUT_OF_STOCK':
      case 'NEGATIVE_STOCK':
        return 'danger';
      case 'TRACKED_NO_BALANCE':
        return 'info';
      case 'UNTRACKED':
      case 'OUT_OF_STORE_SCOPE':
      default:
        return 'secondary';
    }
  }

  getReconciliationStatusLabel(status: ReconciliationStatus): string {
    switch (status) {
      case 'MATCHED':
        return 'Khớp (Matched)';
      case 'MISMATCHED':
        return 'Sai lệch (Mismatched)';
      case 'INSUFFICIENT_HISTORY':
        return 'Thiếu đầu kỳ (No History)';
      case 'UNSUPPORTED_POLICY':
        return 'Không theo dõi tồn';
      default:
        return status;
    }
  }

  getReconciliationStatusSeverity(status: ReconciliationStatus): 'success' | 'warn' | 'danger' | 'secondary' {
    switch (status) {
      case 'MATCHED':
        return 'success';
      case 'MISMATCHED':
        return 'danger';
      case 'INSUFFICIENT_HISTORY':
        return 'warn';
      case 'UNSUPPORTED_POLICY':
      default:
        return 'secondary';
    }
  }

  // =========================================================================
  // ACTIONS: DOCUMENT DETAILS & FILTERS
  // =========================================================================

  viewDocumentDetail(doc: UnifiedStockDocumentDto): void {
    this.isDetailLoading.set(true);
    this.isDetailModalOpen.set(true);

    this.inventoryService.getDocumentDetails(doc.documentType, doc.id).subscribe({
      next: (res) => {
        const detail = res?.data || res;
        this.selectedDocumentDetail.set(detail);
        this.isDetailLoading.set(false);
      },
      error: (err) => {
        this.messageService.add({
          severity: 'error',
          summary: 'Lỗi',
          detail: err?.error?.message || 'Không thể tải chi tiết chứng từ',
        });
        this.isDetailLoading.set(false);
        this.isDetailModalOpen.set(false);
      },
    });
  }

  closeDetailModal(): void {
    this.isDetailModalOpen.set(false);
    this.selectedDocumentDetail.set(null);
  }

  onSearch(query: string): void {
    this.searchQuery.set(query);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onCategoryChange(catId: string): void {
    this.selectedCategoryId.set(catId);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onStoreChange(storeId: string): void {
    if (!this.storeContextService.setCurrentStore(storeId)) return;
    this.selectedStoreId.set(storeId);
    this.page.set(0);
    this.loadActiveTabData();
  }

  onDocumentTypeChange(type: StockDocumentType): void {
    this.selectedDocumentType.set(type);
    this.page.set(0);
    this.fetchStockDocuments();
  }

  toggleMatrixStore(storeId: string): void {
    const current = [...this.selectedMatrixStoreIds()];
    const index = current.indexOf(storeId);
    if (index >= 0) {
      if (current.length === 1) {
        this.messageService.add({
          severity: 'warn',
          summary: 'Cảnh báo',
          detail: 'Cần chọn ít nhất 1 cửa hàng để hiển thị ma trận',
        });
        return;
      }
      current.splice(index, 1);
    } else {
      if (current.length >= 10) {
        this.messageService.add({
          severity: 'warn',
          summary: 'Giới hạn',
          detail: 'Chỉ có thể chọn tối đa 10 cửa hàng trong ma trận',
        });
        return;
      }
      current.push(storeId);
    }
    this.selectedMatrixStoreIds.set(current);
    this.fetchInventoryMatrix();
  }

  onPageChange(event: any): void {
    const pageIndex =
      event.first !== undefined && event.rows
        ? Math.floor(event.first / event.rows)
        : 0;
    this.page.set(pageIndex);
    this.pageSize.set(event.rows || 10);
    this.loadActiveTabData();
  }

  onLazyLoad(event: any): void {
    this.onPageChange(event);
  }

  openImportModal(): void {
    if (!this.authorization.can(this.permissions.STOCK.RECEIPT_MANAGEMENT)) return;
    if (!this.storeContextService.currentStoreId() && !this.selectedStoreId()) {
      this.errorMessage.set('Chọn cửa hàng cụ thể trước khi nhập kho.'); return;
    }
    this.isImportModalOpen.set(true);
  }

  closeImportModal(): void {
    this.isImportModalOpen.set(false);
  }

  onConfirmImport(data: StockReceiptResult): void {
    if (data.status !== 'POSTED') return;
    this.messageService.add({
      severity: 'success',
      summary: 'Thành công',
      detail: 'Đã hoàn tất quy trình nhập kho.',
    });
    this.closeImportModal();
    this.loadActiveTabData();
  }
}
