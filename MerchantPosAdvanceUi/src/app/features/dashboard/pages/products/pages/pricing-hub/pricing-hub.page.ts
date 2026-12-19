import {
  Component, DestroyRef, computed, effect, inject, signal, untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  EMPTY, Observable, Subject, catchError, forkJoin, map, of, switchMap,
  takeUntil, tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  BulkAdjustmentType, BulkPreview, BulkPriceItem, BulkRoundingMode,
  PRICING_BASE_PERMISSIONS, PRICING_BULK_PERMISSIONS,
  PRICING_READ_PERMISSIONS, PRICING_SCHEDULE_PERMISSIONS,
  PriceStatusFilter,
  PricingAuditItem, PricingCategoryOption, PricingHubApi, PricingMatrixRow,
  PricingPage, PricingRow, PricingWorkspaceRef,
  ScheduledPriceItem, buildBulkItems, collectAllPages, describePricingError,
  formatPricingDateTime, isScheduleRunning, pricingAuditActionLabel,
  pricingTierLabel, scheduleStatusLabel, validatePricingForm,
} from './pricing-hub.api';

export {
  buildBulkItems, describePricingError, isScheduleRunning, pricingTierLabel,
  validatePricingForm,
};

/** Tab pricing-hub: bảng giá, lịch, ma trận. */
export type PricingHubTab = 'PRICES' | 'SCHEDULED' | 'MATRIX';
/** Chế độ modal cấu hình giá/hẹn lịch/sửa lịch. */
export type PricingEditorMode = 'BASE' | 'SCHEDULE' | 'EDIT_SCHEDULE';

/** Định dạng tiền tệ rõ ràng; giá 0 hiện "0", null hiện "—". */
export function formatPricingMoney(
  value: number | null | undefined,
  currencyCode: string | null | undefined,
): string {
  if (value === null || value === undefined) return '—';
  return new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 })
    .format(value) + ' ' + (currencyCode?.trim() || 'VND');
}

/** Khóa một dòng bảng giá theo cặp sản phẩm/đơn vị. */
export function pricingRowKey(row: PricingRow): string {
  return row.productId + '|' + row.unitCode;
}

interface AuditRequest {
  readonly workspace: PricingWorkspaceRef;
  readonly row: PricingRow;
}

/**
 * Logic view pricing-hub đa đơn vị (Đợt 4 Commit 3, Mục 6): bảng
 * giá theo cặp sản phẩm/đơn vị, giá hiệu lực hoặc nhãn nổi bật
 * "Chưa cấu hình giá" (giá 0 hiện 0 đã cấu hình), badge bốn tầng,
 * lịch sắp tới, cờ editable/schedulable/disabledReason Backend;
 * lọc literal/Category/Điểm/Chuỗi con/trạng thái giá; Hệ Thống chỉ
 * đọc kèm banner chuyển Chuỗi Kinh Doanh, Điểm chỉ đọc giá chính
 * mình ẩn nút ghi; modal cấu hình/hẹn lịch phạm vi Chuỗi/Điểm,
 * DRAFT/ACTIVE, overlap 409 giữ dữ liệu nhập; lịch đang chạy chỉ
 * dừng sớm/tạo kế tiếp; lịch sử audit theo cặp; bulk items
 * expectedVersion nguyên tử. Tab ma trận hiện hữu giữ lại.
 * Guard FE: một computed contextType+contextId, Subject+switchMap
 * hủy request cũ, đổi workspace đóng modal/hủy đa trang/reset
 * filter-page-form-error/saving, p-table lazy chống bắn đúp +
 * size<=0 + [first], keepNotice sau lưu, collectAllPages khóa lưu
 * khi nạp thiếu. HTML/CSS/API/route/spec tách file trong feature.
 */
@Component({
  selector: 'app-pricing-hub',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './pricing-hub.page.html',
  styleUrls: ['./pricing-hub.page.css'],
})
export class PricingHubPage {
  private readonly api = inject(PricingHubApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly tierLabel = pricingTierLabel;
  readonly scheduleLabel = scheduleStatusLabel;
  readonly auditActionLabel = pricingAuditActionLabel;
  readonly formatDateTime = formatPricingDateTime;
  readonly formatMoney = formatPricingMoney;
  readonly rowKey = pricingRowKey;

  readonly tab = signal<PricingHubTab>('PRICES');
  readonly rows = signal<readonly PricingRow[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  searchText = '';
  readonly categoryId = signal('');
  readonly storeFilterId = signal('');
  readonly priceStatus = signal<PriceStatusFilter>('ALL');

  readonly childMerchantId = signal('');
  readonly childMerchants = signal<readonly WorkspaceTarget[]>([]);
  readonly childStores = signal<readonly WorkspaceTarget[]>([]);
  readonly childLoading = signal(false);
  readonly childError = signal('');

  readonly categoryOptions = signal<readonly PricingCategoryOption[]>([]);
  readonly optionsLoading = signal(false);
  readonly optionsError = signal('');

  readonly scheduledRows = signal<readonly ScheduledPriceItem[]>([]);
  readonly scheduledTotal = signal(0);
  readonly scheduledPage = signal(0);
  readonly matrixRows = signal<readonly PricingMatrixRow[]>([]);
  readonly matrixTotal = signal(0);
  readonly matrixPage = signal(0);
  readonly matrixStoreIds = signal<readonly string[]>([]);

  readonly editorOpen = signal(false);
  readonly editorMode = signal<PricingEditorMode>('BASE');
  readonly editingRow = signal<PricingRow | null>(null);
  readonly editingSchedule = signal<ScheduledPriceItem | null>(null);
  readonly saving = signal(false);
  readonly formError = signal('');
  formPrice: number | null = null;
  formScope: 'MERCHANT' | 'STORE' = 'MERCHANT';
  formStoreId = '';
  formStartsAt = '';
  formEndsAt = '';
  formScheduleStatus: 'DRAFT' | 'ACTIVE' = 'ACTIVE';
  formReason = '';

  readonly auditOpen = signal(false);
  readonly auditRow = signal<PricingRow | null>(null);
  readonly auditRows = signal<readonly PricingAuditItem[]>([]);
  readonly auditTotal = signal(0);
  readonly auditLoading = signal(false);
  readonly auditError = signal('');

  readonly selectedKeys = signal<ReadonlySet<string>>(new Set());
  /** Snapshot dòng đã chọn theo khóa, giữ qua các trang bảng giá. */
  readonly selectedRowMap =
    signal<ReadonlyMap<string, PricingRow>>(new Map());
  readonly bulkOpen = signal(false);
  readonly bulkError = signal('');
  readonly bulkPreview = signal<BulkPreview | null>(null);
  readonly bulkBusy = signal(false);
  bulkScope: 'MERCHANT' | 'STORE' = 'MERCHANT';
  bulkStoreId = '';
  bulkAdjustmentType: BulkAdjustmentType = 'PERCENTAGE_INCREASE';
  bulkAdjustmentValue: number | null = 10;
  bulkRoundingMode: BulkRoundingMode = 'NONE';
  bulkReason = '';
  private bulkItems: readonly BulkPriceItem[] = [];

  /**
   * Workspace từ một computed contextType + contextId
   * (WorkingContext Backend là nguồn sự thật). Mọi request chụp ref
   * này và gắn WORKSPACE_CONTEXT_TARGET ở tầng API.
   */
  readonly workspace = computed<PricingWorkspaceRef | null>(() => {
    const type = this.storeContext.contextType();
    const wc = this.storeContext.workingContext();
    if (type === 'GROUP') {
      const id = wc?.groupId ?? this.storeContext.groupId();
      return id ? { type, id } : null;
    }
    if (type === 'MERCHANT') {
      const id = wc?.merchantId ?? this.storeContext.merchantId();
      return id ? { type, id } : null;
    }
    if (type === 'STORE') {
      const id = wc?.storeId ?? this.storeContext.currentStoreId();
      return id ? { type, id } : null;
    }
    return null;
  });
  readonly isGroup = computed(() => this.workspace()?.type === 'GROUP');
  readonly isStore = computed(() => this.workspace()?.type === 'STORE');
  readonly isMerchant = computed(() => this.workspace()?.type === 'MERCHANT');
  /** Chỉ cấp Chuỗi Kinh Doanh ghi giá; Hệ Thống/Điểm chỉ đọc. */
  readonly canWriteContext = computed(() => this.isMerchant());
  /** Đọc được bảng giá (khớp read endpoints Backend). */
  readonly canRead = computed(() =>
    this.authorization.canAny([...PRICING_READ_PERMISSIONS]));
  /** Ghi giá base: cần đọc + quyền base + ngữ cảnh Chuỗi. */
  readonly canManageBase = computed(() =>
    this.canRead() && this.canWriteContext()
    && this.authorization.canAny([...PRICING_BASE_PERMISSIONS]));
  /** Ghi lịch giá: cần đọc + quyền lịch + ngữ cảnh Chuỗi. */
  readonly canManageSchedule = computed(() =>
    this.canRead() && this.canWriteContext()
    && this.authorization.canAny([...PRICING_SCHEDULE_PERMISSIONS]));
  readonly canBulk = computed(() =>
    this.canRead() && this.canWriteContext()
    && this.authorization.canAny([...PRICING_BULK_PERMISSIONS]));
  /** Hệ Thống chưa chọn Chuỗi con: không gọi bảng giá, hiện gợi ý. */
  readonly needsChildMerchant = computed(() =>
    this.isGroup() && !this.childMerchantId());
  readonly selectedRows = computed(() =>
    [...this.selectedRowMap().values()]);
  readonly selectedCount = computed(() => this.selectedKeys().size);
  /**
   * Khóa lưu chỉ khi đang lưu. Lỗi nạp danh mục lọc không khóa
   * lưu giá (danh mục chỉ phục vụ bộ lọc, không phải payload giá).
   */
  readonly formLocked = computed(() => this.saving());
  readonly storeOptions = computed<readonly { id: string; name: string }[]>(() => {
    const workspace = this.workspace();
    if (!workspace) return [];
    if (workspace.type === 'STORE') {
      return [{
        id: workspace.id,
        name: this.storeContext.currentStoreName() || 'Điểm Kinh Doanh hiện tại',
      }];
    }
    if (workspace.type === 'MERCHANT') {
      return this.storeContext.stores().map((store) => ({
        id: store.storeId, name: store.storeName,
      }));
    }
    return this.childStores()
      .filter((store) => store.merchantId === this.childMerchantId())
      .map((store) => ({ id: store.id, name: store.name }));
  });

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly childRequests = new Subject<PricingWorkspaceRef | null>();
  private readonly optionsRequests = new Subject<PricingWorkspaceRef | null>();
  private readonly auditRequests = new Subject<AuditRequest | null>();
  /** Hủy mutation đang chờ khi đổi context/lọc: không kẹt saving. */
  private readonly cancelMutations = new Subject<void>();
  private lastWorkspaceKey = '';

  constructor() {
    this.watchLoadRequests();
    this.watchChildRequests();
    this.watchOptionsRequests();
    this.watchAuditRequests();
    // Đổi WorkingContext: đóng modal, hủy đa trang/mutation, reset
    // filter/page/form/error/saving rồi nạp lại theo context mới.
    effect(() => {
      const workspace = this.workspace();
      const ready = this.authorization.ready();
      const key = ready && workspace ? workspace.type + ':' + workspace.id : '';
      untracked(() => {
        if (key === this.lastWorkspaceKey) return;
        this.lastWorkspaceKey = key;
        this.resetForContextChange();
        if (!key || !workspace) return;
        if (workspace.type === 'GROUP') this.childRequests.next(workspace);
        this.optionsRequests.next(workspace);
        this.load();
      });
    });
  }

  /** Tải tab hiện tại; keepNotice giữ banner thành công sau lưu. */
  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  selectTab(tab: PricingHubTab): void {
    if (this.tab() === tab) return;
    // Đóng modal + hủy mutation đang chờ trước khi chuyển tab.
    this.closeAllModals();
    this.tab.set(tab);
    this.page.set(0);
    this.scheduledPage.set(0);
    this.matrixPage.set(0);
    this.error.set('');
    this.load();
  }

  submitSearch(): void { this.applyFilters(); }

  selectPriceStatus(status: PriceStatusFilter): void {
    if (this.priceStatus() === status) return;
    this.priceStatus.set(status);
    this.applyFilters();
  }

  selectCategory(categoryId: string): void {
    this.categoryId.set(categoryId);
    this.applyFilters();
  }

  selectStoreFilter(storeId: string): void {
    this.storeFilterId.set(storeId);
    this.applyFilters();
  }

  /** Hệ Thống chọn Chuỗi con để lọc; rỗng = chưa chọn. */
  selectChildMerchant(merchantId: string): void {
    if (this.childMerchantId() === merchantId) return;
    this.childMerchantId.set(merchantId);
    this.storeFilterId.set('');
    this.categoryId.set('');
    const workspace = this.workspace();
    if (workspace) this.optionsRequests.next(workspace);
    this.applyFilters();
  }

  retryChildMerchants(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'GROUP') this.childRequests.next(workspace);
  }

  retryOptions(): void {
    const workspace = this.workspace();
    if (workspace) this.optionsRequests.next(workspace);
  }

  /**
   * Đổi lọc: đóng modal, hủy audit/mutation phía FE, reset
   * page/error/selection, không kẹt saving.
   */
  private applyFilters(): void {
    this.closeAllModals();
    this.page.set(0);
    this.scheduledPage.set(0);
    this.matrixPage.set(0);
    this.selectedKeys.set(new Set());
    this.selectedRowMap.set(new Map());
    this.error.set('');
    this.load();
  }

  private resetForContextChange(): void {
    this.closeAllModals();
    this.childRequests.next(null);
    this.optionsRequests.next(null);
    this.childMerchantId.set('');
    this.childMerchants.set([]);
    this.childStores.set([]);
    this.childLoading.set(false);
    this.childError.set('');
    this.categoryOptions.set([]);
    this.optionsLoading.set(false);
    this.optionsError.set('');
    this.searchText = '';
    this.categoryId.set('');
    this.storeFilterId.set('');
    this.priceStatus.set('ALL');
    this.tab.set('PRICES');
    this.page.set(0);
    this.scheduledPage.set(0);
    this.matrixPage.set(0);
    this.matrixStoreIds.set([]);
    this.rows.set([]);
    this.total.set(0);
    this.scheduledRows.set([]);
    this.scheduledTotal.set(0);
    this.matrixRows.set([]);
    this.matrixTotal.set(0);
    this.selectedKeys.set(new Set());
    this.selectedRowMap.set(new Map());
    this.loaded.set(false);
    this.error.set('');
    this.notice.set('');
  }

  private closeAllModals(): void {
    this.cancelMutations.next();
    this.auditRequests.next(null);
    this.editorOpen.set(false);
    this.auditOpen.set(false);
    this.bulkOpen.set(false);
    this.editingRow.set(null);
    this.editingSchedule.set(null);
    this.auditRow.set(null);
    this.auditRows.set([]);
    this.auditTotal.set(0);
    this.auditLoading.set(false);
    this.auditError.set('');
    this.saving.set(false);
    this.bulkBusy.set(false);
    this.formError.set('');
    this.bulkError.set('');
    this.bulkPreview.set(null);
    this.bulkItems = [];
    this.formPrice = null;
    this.formScope = 'MERCHANT';
    this.formStoreId = '';
    this.formStartsAt = '';
    this.formEndsAt = '';
    this.formScheduleStatus = 'ACTIVE';
    this.formReason = '';
  }

  /**
   * Luồng tải: switchMap hủy request cũ, catchError trong switchMap,
   * chụp tab/lọc/workspace tại thời điểm phát request; keepNotice
   * không bị tap() xóa banner sau lưu.
   */
  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(({ keepNotice }) => {
        this.loading.set(true);
        this.error.set('');
        if (!keepNotice) this.notice.set('');
      }),
      switchMap(() => {
        const workspace = this.workspace();
        const tab = this.tab();
        const merchantId = this.isGroup()
          ? this.childMerchantId() || undefined : undefined;
        if (!workspace || !this.authorization.ready()
          || this.needsChildMerchant()) {
          return of({ skipped: true, error: null as unknown });
        }
        return this.tabRequest(workspace, tab, merchantId).pipe(
          map(() => ({ skipped: false, error: null as unknown })),
          catchError((error) => of({ skipped: false, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ skipped, error }) => {
      this.loading.set(false);
      if (skipped) {
        this.rows.set([]);
        this.total.set(0);
        this.loaded.set(false);
        return;
      }
      if (error !== null) this.error.set(describePricingError(error));
    });
  }

  private tabRequest(
    workspace: PricingWorkspaceRef,
    tab: PricingHubTab,
    merchantId: string | undefined,
  ): Observable<unknown> {
    if (tab === 'SCHEDULED') {
      return this.api.scheduled(workspace, {
        storeId: this.isStore() ? workspace.id : this.storeFilterId(),
        merchantProductId: '',
        merchantId,
        page: this.scheduledPage(),
        size: this.size(),
      }).pipe(tap((result: PricingPage<ScheduledPriceItem>) => {
        this.scheduledRows.set(result.rows);
        this.scheduledTotal.set(result.total);
        this.loaded.set(true);
      }));
    }
    if (tab === 'MATRIX') {
      const storeIds = this.matrixStoreIds().length
        ? this.matrixStoreIds()
        : this.storeOptions().slice(0, 3).map((store) => store.id);
      if (!storeIds.length) {
        this.matrixRows.set([]);
        this.matrixTotal.set(0);
        this.loaded.set(true);
        return of(null);
      }
      if (!this.matrixStoreIds().length) this.matrixStoreIds.set(storeIds);
      return this.api.matrix(workspace, {
        storeIds: storeIds.slice(0, 10),
        categoryId: this.categoryId(),
        keyword: this.searchText,
        merchantId,
        page: this.matrixPage(),
        size: this.size(),
      }).pipe(tap((result: PricingPage<PricingMatrixRow>) => {
        this.matrixRows.set(result.rows);
        this.matrixTotal.set(result.total);
        this.loaded.set(true);
      }));
    }
    return this.api.listPrices(workspace, {
      keyword: this.searchText,
      categoryId: this.categoryId(),
      storeId: this.isStore() ? '' : this.storeFilterId(),
      merchantId,
      priceStatus: this.priceStatus(),
      page: this.page(),
      size: this.size(),
    }).pipe(tap((result: PricingPage<PricingRow>) => {
      this.rows.set(result.rows);
      this.total.set(result.total);
      this.loaded.set(true);
    }));
  }

  /** Nạp Chuỗi/Điểm con đa trang; lỗi hiện kèm nút thử lại. */
  private watchChildRequests(): void {
    this.childRequests.pipe(
      tap((workspace) => {
        this.childLoading.set(workspace !== null);
        if (workspace !== null) this.childError.set('');
      }),
      switchMap((workspace) => {
        if (workspace === null) return EMPTY;
        return forkJoin({
          merchants: collectAllPages(
            (page) => this.api.childMerchants(workspace, page, 100)
              .pipe(map((result) => ({
                rows: [...result.rows], total: result.total,
              }))),
            (target) => target.id,
          ),
          stores: collectAllPages(
            (page) => this.api.childStores(workspace, page, 100)
              .pipe(map((result) => ({
                rows: [...result.rows], total: result.total,
              }))),
            (target) => target.id,
          ),
        }).pipe(
          map((result) => ({ result, error: null as unknown })),
          catchError((error) => of({ result: null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ result, error }) => {
      this.childLoading.set(false);
      if (error !== null || result === null) {
        this.childError.set(
          'Không tải đủ Chuỗi Kinh Doanh con. ' + describePricingError(error));
        return;
      }
      this.childMerchants.set(result.merchants);
      this.childStores.set(result.stores);
    });
  }

  /**
   * Danh mục chọn nạp đa trang đầy đủ (hệ thống + riêng của Chuỗi);
   * thiếu thì báo lỗi lọc kèm thử lại, không khóa lưu giá.
   */
  private watchOptionsRequests(): void {
    this.optionsRequests.pipe(
      tap((workspace) => {
        this.optionsLoading.set(workspace !== null);
        if (workspace !== null) this.optionsError.set('');
      }),
      switchMap((workspace) => {
        if (workspace === null) return EMPTY;
        const merchantId = workspace.type === 'GROUP'
          ? this.childMerchantId() || undefined : undefined;
        if (workspace.type === 'GROUP' && !merchantId) {
          return of({
            rows: null as readonly PricingCategoryOption[] | null,
            error: null as unknown, skipped: true,
          });
        }
        const categories = (source: 'MERCHANT' | 'SYSTEM') => collectAllPages(
          (page) => this.api.categories(workspace, source, page, 100, merchantId)
            .pipe(map((result) => ({
              rows: [...result.rows], total: result.total,
            }))),
          (row) => row.categoryId,
        );
        return forkJoin({
          system: categories('SYSTEM'),
          merchant: categories('MERCHANT'),
        }).pipe(
          map((result) => {
            const byId = new Map<string, PricingCategoryOption>();
            for (const category of [...result.system, ...result.merchant]) {
              if (!byId.has(category.categoryId)) {
                byId.set(category.categoryId, category);
              }
            }
            return {
              rows: [...byId.values()] as readonly PricingCategoryOption[] | null,
              error: null as unknown, skipped: false,
            };
          }),
          catchError((error) => of({
            rows: null as readonly PricingCategoryOption[] | null,
            error, skipped: false,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ rows, error, skipped }) => {
      this.optionsLoading.set(false);
      if (skipped) return;
      if (error !== null || rows === null) {
        this.optionsError.set(
          'Chưa tải đủ danh mục để lọc. '
          + describePricingError(error));
        return;
      }
      this.categoryOptions.set(rows);
    });
  }

  /** Audit theo cặp: switchMap hủy lần mở trước/đổi context. */
  private watchAuditRequests(): void {
    this.auditRequests.pipe(
      tap((request) => {
        this.auditLoading.set(request !== null);
        if (request !== null) this.auditError.set('');
      }),
      switchMap((request) => {
        if (request === null) return EMPTY;
        const merchantId = request.workspace.type === 'GROUP'
          ? this.childMerchantId() || undefined : undefined;
        return this.api.auditHistory(request.workspace, {
          productId: request.row.productId,
          unitCode: request.row.unitCode,
          storeId: request.workspace.type === 'STORE'
            ? request.workspace.id : this.storeFilterId(),
          merchantId,
          page: 0,
          size: 50,
        }).pipe(
          map((result) => ({
            result: result as PricingPage<PricingAuditItem> | null,
            error: null as unknown,
          })),
          catchError((error) => of({
            result: null as PricingPage<PricingAuditItem> | null, error,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ result, error }) => {
      this.auditLoading.set(false);
      if (error !== null || result === null) {
        this.auditError.set(describePricingError(error));
        return;
      }
      this.auditRows.set(result.rows);
      this.auditTotal.set(result.total);
    });
  }

  /**
   * p-table lazy: chặn size <= 0 và bắn đúp khi page/size chưa đổi;
   * [first]="page() * size()" đồng bộ phân trang từng tab.
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (!Number.isFinite(size) || size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    const current = this.tab() === 'SCHEDULED' ? this.scheduledPage()
      : this.tab() === 'MATRIX' ? this.matrixPage() : this.page();
    if (page === current && size === this.size()) return;
    this.size.set(size);
    if (this.tab() === 'SCHEDULED') this.scheduledPage.set(page);
    else if (this.tab() === 'MATRIX') this.matrixPage.set(page);
    else this.page.set(page);
    this.load();
  }

  rowWritable(row: PricingRow): boolean {
    return this.canManageBase() && row.editable;
  }

  rowSchedulable(row: PricingRow): boolean {
    return this.canManageSchedule() && row.schedulable;
  }

  /** Tên Điểm cho cột ma trận, tra từ lựa chọn Điểm hiện tại. */
  matrixStoreName(storeId: string): string {
    return this.storeOptions().find((store) => store.id === storeId)?.name
      ?? this.matrixRows()
        .map((row) => row.storePrices?.[storeId]?.storeName)
        .find((name) => !!name)
      ?? 'Điểm Kinh Doanh';
  }

  nextScheduleRunning(row: PricingRow): boolean {
    return !!row.nextSchedule && isScheduleRunning(row.nextSchedule);
  }

  openBaseEditor(row: PricingRow): void {
    if (!this.rowWritable(row) || this.saving()) return;
    this.editorMode.set('BASE');
    this.editingRow.set(row);
    this.editingSchedule.set(null);
    this.formScope = this.storeFilterId() ? 'STORE' : 'MERCHANT';
    this.formStoreId = this.storeFilterId();
    this.formPrice = this.formScope === 'STORE'
      ? row.storeBasePrice ?? row.merchantBasePrice
      : row.merchantBasePrice;
    this.formStartsAt = '';
    this.formEndsAt = '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openScheduleEditor(row: PricingRow, nextOnly = false): void {
    if (!this.rowSchedulable(row) || this.saving()) return;
    this.editorMode.set('SCHEDULE');
    this.editingRow.set(row);
    this.editingSchedule.set(null);
    const next = row.nextSchedule;
    this.formScope = next?.storeId || this.storeFilterId() ? 'STORE' : 'MERCHANT';
    this.formStoreId = next?.storeId ?? this.storeFilterId();
    this.formPrice = row.effectivePrice;
    this.formStartsAt = nextOnly && next?.endsAt
      ? toDateTimeLocal(next.endsAt) : '';
    this.formEndsAt = '';
    this.formScheduleStatus = 'ACTIVE';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openEditSchedule(schedule: ScheduledPriceItem): void {
    if (!this.scheduleEditable(schedule) || this.saving()) return;
    this.editorMode.set('EDIT_SCHEDULE');
    this.editingSchedule.set(schedule);
    this.editingRow.set(null);
    this.formScope = schedule.storeId ? 'STORE' : 'MERCHANT';
    this.formStoreId = schedule.storeId ?? '';
    this.formPrice = schedule.baseSalePrice;
    this.formStartsAt = toDateTimeLocal(schedule.startsAt);
    this.formEndsAt = schedule.endsAt ? toDateTimeLocal(schedule.endsAt) : '';
    this.formScheduleStatus = schedule.status === 'DRAFT' ? 'DRAFT' : 'ACTIVE';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  closeEditor(): void {
    if (!this.editorOpen() || this.saving()) return;
    this.editorOpen.set(false);
    this.editingRow.set(null);
    this.editingSchedule.set(null);
    this.formError.set('');
  }

  onFormScopeChange(scope: 'MERCHANT' | 'STORE'): void {
    this.formScope = scope;
    const row = this.editingRow();
    if (row && this.editorMode() === 'BASE') {
      this.formPrice = scope === 'STORE'
        ? row.storeBasePrice ?? row.merchantBasePrice
        : row.merchantBasePrice;
    }
    if (scope === 'MERCHANT') this.formStoreId = '';
    else if (!this.formStoreId) this.formStoreId = this.storeFilterId();
  }

  /**
   * Lưu giá base/lịch: expectedVersion từ dòng/lịch đã đọc khi sửa,
   * lỗi (kể cả overlap 409) giữ nguyên form và dữ liệu đang nhập.
   */
  saveEditor(): void {
    const workspace = this.workspace();
    const scheduled = this.editorMode() !== 'BASE';
    const allowed = scheduled
      ? this.canManageSchedule() : this.canManageBase();
    if (!workspace || !allowed || this.formLocked()) return;
    const validation = validatePricingForm({
      price: this.formPrice, scheduled,
      startsAt: this.formStartsAt, endsAt: this.formEndsAt,
      scope: this.formScope, scopeStoreId: this.formStoreId,
    });
    if (validation) {
      this.formError.set(validation);
      return;
    }
    const price = this.formPrice as number;
    const reason = this.formReason.trim() || undefined;
    let request: Observable<unknown>;
    let success: string;
    if (this.editorMode() === 'EDIT_SCHEDULE') {
      const schedule = this.editingSchedule();
      if (!schedule || schedule.version === null) {
        this.formError.set(
          'Thiếu phiên bản lịch đã đọc. Tải lại danh sách lịch rồi thử lại.');
        return;
      }
      request = this.api.updateSchedule(workspace, schedule.id, {
        ...(this.formScope === 'STORE'
          ? { storeId: this.formStoreId.trim() } : {}),
        productId: schedule.productId ?? schedule.merchantProductId ?? '',
        merchantProductId: schedule.merchantProductId ?? schedule.productId ?? '',
        unitCode: schedule.unitCode ?? '',
        pricingMode: 'MANUAL',
        baseSalePrice: price,
        startsAt: withSeconds(this.formStartsAt),
        endsAt: withSeconds(this.formEndsAt),
        status: this.formScheduleStatus,
        expectedVersion: schedule.version,
        ...(reason ? { reason } : {}),
      });
      success = 'Đã cập nhật lịch giá.';
    } else {
      const row = this.editingRow();
      if (!row) return;
      if (scheduled) {
        request = this.api.createSchedule(workspace, {
          ...(this.formScope === 'STORE'
            ? { storeId: this.formStoreId.trim() } : {}),
          productId: row.productId,
          merchantProductId: row.productId,
          unitCode: row.unitCode,
          pricingMode: 'MANUAL',
          baseSalePrice: price,
          startsAt: withSeconds(this.formStartsAt),
          endsAt: withSeconds(this.formEndsAt),
          status: this.formScheduleStatus,
          ...(reason ? { reason } : {}),
        });
        success = this.formScheduleStatus === 'DRAFT'
          ? 'Đã lưu lịch giá bản nháp cho ' + row.productName
            + ' (' + row.unitCode + ').'
          : 'Đã kích hoạt lịch giá cho ' + row.productName
            + ' (' + row.unitCode + ').';
      } else if (this.formScope === 'STORE') {
        request = this.api.setStoreBase(workspace, {
          storeId: this.formStoreId.trim(),
          productId: row.productId,
          merchantProductId: row.productId,
          unitCode: row.unitCode,
          baseSalePrice: price,
          currencyCode: row.currencyCode?.trim() || 'VND',
          ...(row.storeBaseVersion !== null
            ? { expectedVersion: row.storeBaseVersion } : {}),
          ...(reason ? { reason } : {}),
        });
        success = 'Đã cấu hình giá riêng Điểm Kinh Doanh cho '
          + row.productName + ' (' + row.unitCode + ').';
      } else {
        request = this.api.setMerchantBase(workspace, {
          productId: row.productId,
          merchantProductId: row.productId,
          unitCode: row.unitCode,
          baseSalePrice: price,
          currencyCode: row.currencyCode?.trim() || 'VND',
          pricingMode: 'MANUAL',
          ...(row.merchantBaseVersion !== null
            ? { expectedVersion: row.merchantBaseVersion } : {}),
          ...(reason ? { reason } : {}),
        });
        success = 'Đã cập nhật giá Chuỗi Kinh Doanh cho '
          + row.productName + ' (' + row.unitCode + ').';
      }
    }
    this.saving.set(true);
    this.formError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.saving.set(false);
        this.editorOpen.set(false);
        this.editingRow.set(null);
        this.editingSchedule.set(null);
        this.notice.set(success);
        this.load(true);
      },
      error: (error) => {
        this.saving.set(false);
        this.formError.set(describePricingError(error));
      },
    });
  }

  /** Xóa giá riêng Điểm đã lọc, quay về giá Chuỗi Kinh Doanh. */
  deleteStoreBase(row: PricingRow): void {
    const workspace = this.workspace();
    const storeId = this.storeFilterId();
    if (!workspace || !this.rowWritable(row) || !storeId
      || row.storeBasePrice === null || this.saving()) return;
    if (row.storeBaseVersion === null) {
      this.error.set(
        'Thiếu phiên bản giá riêng Điểm đã đọc. Tải lại bảng giá rồi thử lại.');
      return;
    }
    this.saving.set(true);
    this.api.deleteStoreBase(
      workspace, storeId, row.productId, row.unitCode, row.storeBaseVersion,
    ).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.saving.set(false);
        this.notice.set('Đã xóa giá riêng Điểm Kinh Doanh của '
          + row.productName + ' (' + row.unitCode
          + '), giá quay về Chuỗi Kinh Doanh.');
        this.load(true);
      },
      error: (error) => {
        this.saving.set(false);
        this.error.set(describePricingError(error));
      },
    });
  }

  /** Kích hoạt/hủy/dừng sớm lịch; expectedVersion bắt buộc. */
  scheduleAction(
    scheduleId: string,
    version: number | null,
    action: 'activate' | 'cancel' | 'early-stop',
  ): void {
    const workspace = this.workspace();
    if (!workspace || !this.canManageSchedule() || this.saving()) return;
    if (version === null) {
      this.error.set(
        'Thiếu phiên bản lịch đã đọc. Tải lại bảng giá rồi thử lại.');
      return;
    }
    this.saving.set(true);
    this.api.scheduleAction(workspace, scheduleId, action, version, '').pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.saving.set(false);
        this.notice.set(action === 'activate' ? 'Đã kích hoạt lịch giá.'
          : action === 'cancel' ? 'Đã hủy lịch giá.'
            : 'Đã dừng sớm lịch giá, giá hiệu lực rơi về tầng dưới.');
        this.load(true);
      },
      error: (error) => {
        this.saving.set(false);
        this.error.set(describePricingError(error));
      },
    });
  }

  openAudit(row: PricingRow): void {
    const workspace = this.workspace();
    if (!workspace) return;
    this.auditRow.set(row);
    this.auditRows.set([]);
    this.auditTotal.set(0);
    this.auditOpen.set(true);
    this.auditRequests.next({ workspace, row });
  }

  closeAudit(): void {
    if (!this.auditOpen()) return;
    this.auditRequests.next(null);
    this.auditOpen.set(false);
    this.auditRow.set(null);
  }

  toggleSelected(row: PricingRow, checked: boolean): void {
    const next = new Set(this.selectedKeys());
    const snapshot = new Map(this.selectedRowMap());
    const key = pricingRowKey(row);
    if (checked) {
      if (next.size >= 100 && !next.has(key)) {
        this.error.set('Một lô điều chỉnh tối đa 100 cặp sản phẩm/đơn vị.');
        return;
      }
      next.add(key);
      snapshot.set(key, row);
    } else {
      next.delete(key);
      snapshot.delete(key);
    }
    this.selectedKeys.set(next);
    this.selectedRowMap.set(snapshot);
    this.invalidateBulkPreview();
  }

  /**
   * Lý do nút Áp dụng toàn lô đang khóa / bước tiếp theo, hiện rõ
   * dưới dialog (UAT 2026-12-20: điền đủ thông tin mà nút vẫn
   * disable không rõ vì sao). Form thiếu/sai thì nêu đúng trường
   * theo buildBulkItems; form đủ mà chưa xem trước (hoặc vừa sửa
   * đầu vào làm xem trước cũ hết hiệu lực) thì nhắc bấm Xem trước;
   * xem trước còn dòng lỗi thì nhắc sửa rồi xem trước lại. Rỗng
   * khi xem trước hợp lệ và áp dụng được.
   */
  bulkHint(): string {
    if (this.bulkBusy()) return 'Đang xử lý, vui lòng đợi…';
    const preview = this.bulkPreview();
    if (preview) {
      return preview.invalidCount > 0
        ? 'Còn ' + preview.invalidCount + ' dòng lỗi trong bảng xem trước. '
          + 'Sửa thông tin hoặc bỏ chọn dòng lỗi rồi bấm Xem trước lại.'
        : '';
    }
    const built = buildBulkItems({
      rows: this.selectedRows(),
      scope: this.bulkScope,
      storeId: this.bulkStoreId,
      adjustmentType: this.bulkAdjustmentType,
      adjustmentValue: this.bulkAdjustmentValue,
      roundingMode: this.bulkRoundingMode,
    });
    if (built.error) return built.error;
    return 'Thông tin đã đủ. Bấm Xem trước để kiểm tra, '
      + 'sau đó nút Áp dụng toàn lô sẽ mở.';
  }

  /** Đổi đầu vào bulk (trừ lý do) thì xem trước cũ hết hiệu lực. */
  invalidateBulkPreview(): void {
    this.bulkPreview.set(null);
    this.bulkItems = [];
  }

  isSelected(row: PricingRow): boolean {
    return this.selectedKeys().has(pricingRowKey(row));
  }

  openBulk(): void {
    if (!this.canBulk() || this.selectedCount() === 0) return;
    this.bulkScope = this.storeFilterId() ? 'STORE' : 'MERCHANT';
    this.bulkStoreId = this.storeFilterId();
    this.bulkError.set('');
    this.bulkPreview.set(null);
    this.bulkItems = [];
    this.bulkOpen.set(true);
  }

  closeBulk(): void {
    if (!this.bulkOpen() || this.bulkBusy()) return;
    this.bulkOpen.set(false);
    this.bulkError.set('');
    this.bulkPreview.set(null);
  }

  /** Xem trước bulk items; trùng cặp/thiếu base báo rõ, chưa ghi. */
  previewBulk(): void {
    const workspace = this.workspace();
    if (!workspace || !this.canBulk() || this.bulkBusy()) return;
    const built = buildBulkItems({
      rows: this.selectedRows(),
      scope: this.bulkScope,
      storeId: this.bulkStoreId,
      adjustmentType: this.bulkAdjustmentType,
      adjustmentValue: this.bulkAdjustmentValue,
      roundingMode: this.bulkRoundingMode,
    });
    if (built.error) {
      this.bulkError.set(built.error);
      this.bulkPreview.set(null);
      return;
    }
    this.bulkItems = built.items;
    this.bulkBusy.set(true);
    this.bulkError.set('');
    this.api.bulkPreview(workspace, {
      items: built.items,
      ...(this.bulkReason.trim() ? { reason: this.bulkReason.trim() } : {}),
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (preview) => {
        this.bulkBusy.set(false);
        this.bulkPreview.set(preview);
      },
      error: (error) => {
        this.bulkBusy.set(false);
        this.bulkError.set(describePricingError(error));
      },
    });
  }

  /** Áp dụng bulk nguyên tử; một cặp lỗi rollback toàn lô. */
  commitBulk(): void {
    const workspace = this.workspace();
    const preview = this.bulkPreview();
    if (!workspace || !this.canBulk() || this.bulkBusy()
      || !preview || preview.invalidCount > 0 || !this.bulkItems.length) return;
    this.bulkBusy.set(true);
    this.bulkError.set('');
    this.api.bulkCommit(workspace, {
      items: this.bulkItems,
      ...(this.bulkReason.trim() ? { reason: this.bulkReason.trim() } : {}),
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (result) => {
        this.bulkBusy.set(false);
        this.bulkOpen.set(false);
        this.bulkPreview.set(null);
        this.bulkItems = [];
        this.selectedKeys.set(new Set());
        this.selectedRowMap.set(new Map());
        this.notice.set(result.message
          || 'Đã điều chỉnh ' + result.committedCount + ' giá thành công.');
        this.load(true);
      },
      error: (error) => {
        this.bulkBusy.set(false);
        this.bulkError.set(describePricingError(error));
      },
    });
  }

  toggleMatrixStore(storeId: string, checked: boolean): void {
    const current = [...this.matrixStoreIds()];
    const next = checked
      ? [...new Set([...current, storeId])].slice(0, 10)
      : current.filter((id) => id !== storeId);
    if (!next.length) {
      this.error.set('Ma trận giá cần ít nhất một Điểm Kinh Doanh.');
      return;
    }
    this.matrixStoreIds.set(next);
    this.matrixPage.set(0);
    this.load();
  }

  isMatrixStoreSelected(storeId: string): boolean {
    return this.matrixStoreIds().includes(storeId);
  }

  /** Lịch sửa được khi chưa chạy, chưa hết hạn/hủy/thay thế. */
  scheduleEditable(schedule: ScheduledPriceItem): boolean {
    return this.canManageSchedule()
      && schedule.editable !== false
      && !isScheduleRunning(schedule)
      && schedule.displayStatus !== 'EXPIRED'
      && schedule.status !== 'CANCELLED'
      && schedule.status !== 'SUPERSEDED';
  }

  scheduleRunning(schedule: ScheduledPriceItem): boolean {
    return isScheduleRunning(schedule);
  }
}

/** Chuẩn hóa datetime-local thành LocalDateTime có giây cho Backend. */
function withSeconds(value: string): string {
  return value.length === 16 ? value + ':00' : value;
}

/** Đổi mốc Backend thành giá trị datetime-local của form. */
function toDateTimeLocal(value: string): string {
  const parsed = new Date(value);
  if (!Number.isNaN(parsed.getTime()) && /[TZ]/.test(value)) {
    const pad = (part: number) => String(part).padStart(2, '0');
    return parsed.getFullYear() + '-' + pad(parsed.getMonth() + 1) + '-'
      + pad(parsed.getDate()) + 'T' + pad(parsed.getHours()) + ':'
      + pad(parsed.getMinutes());
  }
  return value.slice(0, 16);
}
