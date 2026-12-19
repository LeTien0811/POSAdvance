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
  PROMOTION_CREATE_PERMISSIONS, PROMOTION_DELETE_PERMISSIONS,
  PROMOTION_UPDATE_PERMISSIONS, Promotion, PromotionConflictPolicy,
  PromotionHistoryItem, PromotionListApi, PromotionMethod,
  PromotionProductOption, PromotionScopeType, PromotionUnitOption,
  PromotionWorkspaceRef, collectAllPages, describePromotionError,
  formatPromotionDateTime, promotionHistoryActionLabel,
  promotionMethodLabel, promotionMethodsSummary, promotionPolicyLabel,
  promotionScopeLabel, promotionStatusLabel, validateCancelReason,
  validatePromotionForm,
} from './promotion-list.api';

export {
  describePromotionError, validateCancelReason, validatePromotionForm,
};

/** Thao tác vòng đời mở modal xác nhận riêng. */
export type PromotionActionMode = 'publish' | 'cancel' | 'clone' | 'delete';

/** Một dòng item đang nhập trong modal tạo/sửa DRAFT. */
export interface PromotionFormItem {
  merchantProductId: string;
  unitCode: string;
  pricingMethod: PromotionMethod;
  value: number | null;
  minQuantity: number | null;
  units: readonly PromotionUnitOption[];
  unitsLoading: boolean;
  unitsError: string;
}

/** Định dạng tiền rõ ràng; null hiện "—", 0 hiện "0". */
export function formatPromotionMoney(
  value: number | null | undefined,
): string {
  if (value === null || value === undefined) return '—';
  return new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 })
    .format(value) + ' VND';
}

/**
 * Logic view promotion-list (Đợt 5 Commit 3): bảng lazy server-side
 * lọc keyword/trạng thái/phạm vi/Điểm/thời gian/Chuỗi con, cột
 * tên/phạm vi/phương thức/hiệu lực/trạng thái chữ xanh-đỏ/ngân sách
 * đã dùng; modal tạo/sửa DRAFT chọn sản phẩm + đơn vị tường minh,
 * phạm vi Chuỗi/Điểm, BEST_PRICE/PRIORITY không cộng dồn, ba
 * phương thức không BUY_X_GET_Y, trần 50% + chương trình tập trung
 * kèm căn cứ pháp lý; publish/cancel/clone/xóa nháp theo cờ Backend
 * + disabledReason, chi tiết + lịch sử audit. Hệ Thống chỉ đọc kèm
 * banner chuyển Chuỗi, Điểm chỉ đọc chương trình áp cho chính mình
 * ẩn nút ghi, Chuỗi quản trị. Guard FE: một computed
 * contextType+contextId, Subject+switchMap hủy request cũ, effect
 * đổi workspace chỉ đọc key rồi ghi trong untracked kèm khóa chống
 * lặp (kỷ luật NG0101 a327be6), đóng dialog khi đã đóng không ghi
 * signal, onLazyLoad chống bắn đúp, keepNotice sau lưu, nạp đa
 * trang sản phẩm/Chuỗi con khóa lưu khi thiếu kèm thử lại.
 * HTML/CSS/API/route/spec tách file trong feature.
 */
@Component({
  selector: 'app-promotion-list',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './promotion-list.page.html',
  styleUrls: ['./promotion-list.page.css'],
})
export class PromotionListPage {
  private readonly api = inject(PromotionListApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly statusLabel = promotionStatusLabel;
  readonly scopeLabel = promotionScopeLabel;
  readonly methodLabel = promotionMethodLabel;
  readonly policyLabel = promotionPolicyLabel;
  readonly historyLabel = promotionHistoryActionLabel;
  readonly methodsSummary = promotionMethodsSummary;
  readonly formatDateTime = formatPromotionDateTime;
  readonly formatMoney = formatPromotionMoney;

  readonly rows = signal<readonly Promotion[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  searchText = '';
  readonly statusFilter = signal('');
  readonly scopeFilter = signal('');
  readonly storeFilterId = signal('');
  fromDate = '';
  toDate = '';

  readonly childMerchantId = signal('');
  readonly childMerchants = signal<readonly WorkspaceTarget[]>([]);
  readonly childStores = signal<readonly WorkspaceTarget[]>([]);
  readonly childLoading = signal(false);
  readonly childError = signal('');

  readonly productOptions = signal<readonly PromotionProductOption[]>([]);
  readonly optionsLoading = signal(false);
  readonly optionsError = signal('');

  readonly editorOpen = signal(false);
  readonly editing = signal<Promotion | null>(null);
  readonly saving = signal(false);
  readonly formError = signal('');
  formName = '';
  formDescription = '';
  formScopeType: PromotionScopeType = 'MERCHANT';
  readonly formStoreIds = signal<readonly string[]>([]);
  formStartsAt = '';
  formEndsAt = '';
  formConflictPolicy: PromotionConflictPolicy = 'BEST_PRICE';
  formPriority: number | null = 0;
  formBudgetAmount: number | null = null;
  formConcentrated = false;
  formLegalReference = '';
  formReason = '';
  readonly formItems = signal<readonly PromotionFormItem[]>([]);

  readonly actionOpen = signal(false);
  readonly actionMode = signal<PromotionActionMode>('publish');
  readonly actionTarget = signal<Promotion | null>(null);
  readonly actionError = signal('');
  actionReason = '';
  cloneName = '';

  readonly detailOpen = signal(false);
  readonly detail = signal<Promotion | null>(null);
  readonly historyRows = signal<readonly PromotionHistoryItem[]>([]);
  readonly historyTotal = signal(0);
  readonly detailLoading = signal(false);
  readonly detailError = signal('');

  /**
   * Workspace từ một computed contextType + contextId
   * (WorkingContext Backend là nguồn sự thật). Mọi request chụp ref
   * này và gắn WORKSPACE_CONTEXT_TARGET ở tầng API.
   */
  readonly workspace = computed<PromotionWorkspaceRef | null>(() => {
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
  /** Chỉ cấp Chuỗi Kinh Doanh quản trị; Hệ Thống/Điểm chỉ đọc. */
  readonly canWriteContext = computed(() => this.isMerchant());
  readonly canCreate = computed(() =>
    this.canWriteContext()
    && this.authorization.canAny([...PROMOTION_CREATE_PERMISSIONS]));
  readonly canUpdate = computed(() =>
    this.canWriteContext()
    && this.authorization.canAny([...PROMOTION_UPDATE_PERMISSIONS]));
  readonly canDelete = computed(() =>
    this.canWriteContext()
    && this.authorization.canAny([...PROMOTION_DELETE_PERMISSIONS]));
  /** Hệ Thống chưa chọn Chuỗi con: không gọi danh sách, hiện gợi ý. */
  readonly needsChildMerchant = computed(() =>
    this.isGroup() && !this.childMerchantId());
  /** Khóa lưu khi danh mục sản phẩm nạp thiếu (collectAllPages). */
  readonly formLocked = computed(() =>
    this.saving() || this.optionsLoading() || !!this.optionsError()
    || this.formItems().some((item) => item.unitsLoading || !!item.unitsError));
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
  private readonly childRequests = new Subject<PromotionWorkspaceRef | null>();
  private readonly optionsRequests = new Subject<PromotionWorkspaceRef | null>();
  private readonly detailRequests = new Subject<{
    workspace: PromotionWorkspaceRef;
    row: Promotion;
  } | null>();
  /** Hủy mutation đang chờ khi đổi context/lọc: không kẹt saving. */
  private readonly cancelMutations = new Subject<void>();
  private lastWorkspaceKey = '';

  constructor() {
    this.watchLoadRequests();
    this.watchChildRequests();
    this.watchOptionsRequests();
    this.watchDetailRequests();
    // Đổi WorkingContext: effect chỉ đọc key, mọi ghi signal nằm
    // trong untracked và khóa lastWorkspaceKey chặn chạy lại cùng
    // key nên không vòng NG0101; đóng modal, hủy đa trang/mutation,
    // reset filter/page/form/error/saving rồi nạp lại context mới.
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
        if (workspace.type === 'MERCHANT') this.optionsRequests.next(workspace);
        this.load();
      });
    });
  }

  /** Tải danh sách; keepNotice giữ banner thành công sau lưu. */
  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  submitSearch(): void { this.applyFilters(); }

  selectStatus(status: string): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectScope(scope: string): void {
    if (this.scopeFilter() === scope) return;
    this.scopeFilter.set(scope);
    this.applyFilters();
  }

  selectStoreFilter(storeId: string): void {
    this.storeFilterId.set(storeId);
    this.applyFilters();
  }

  applyTimeFilter(): void { this.applyFilters(); }

  /** Hệ Thống chọn Chuỗi con để lọc; rỗng = chưa chọn. */
  selectChildMerchant(merchantId: string): void {
    if (this.childMerchantId() === merchantId) return;
    this.childMerchantId.set(merchantId);
    this.storeFilterId.set('');
    this.applyFilters();
  }

  retryChildMerchants(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'GROUP') this.childRequests.next(workspace);
  }

  retryOptions(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'MERCHANT') this.optionsRequests.next(workspace);
  }

  /** Đổi lọc: đóng modal, hủy detail/mutation, reset page/error. */
  private applyFilters(): void {
    this.closeAllModals();
    this.page.set(0);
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
    this.productOptions.set([]);
    this.optionsLoading.set(false);
    this.optionsError.set('');
    this.searchText = '';
    this.statusFilter.set('');
    this.scopeFilter.set('');
    this.storeFilterId.set('');
    this.fromDate = '';
    this.toDate = '';
    this.page.set(0);
    this.rows.set([]);
    this.total.set(0);
    this.loaded.set(false);
    this.error.set('');
    this.notice.set('');
  }

  private closeAllModals(): void {
    this.cancelMutations.next();
    this.detailRequests.next(null);
    if (this.editorOpen()) this.editorOpen.set(false);
    if (this.actionOpen()) this.actionOpen.set(false);
    if (this.detailOpen()) this.detailOpen.set(false);
    this.editing.set(null);
    this.actionTarget.set(null);
    this.detail.set(null);
    this.historyRows.set([]);
    this.historyTotal.set(0);
    this.detailLoading.set(false);
    this.detailError.set('');
    this.saving.set(false);
    this.formError.set('');
    this.actionError.set('');
    this.resetForm();
  }

  private resetForm(): void {
    this.formName = '';
    this.formDescription = '';
    this.formScopeType = 'MERCHANT';
    this.formStoreIds.set([]);
    this.formStartsAt = '';
    this.formEndsAt = '';
    this.formConflictPolicy = 'BEST_PRICE';
    this.formPriority = 0;
    this.formBudgetAmount = null;
    this.formConcentrated = false;
    this.formLegalReference = '';
    this.formReason = '';
    this.formItems.set([]);
    this.actionReason = '';
    this.cloneName = '';
  }

  /**
   * Luồng tải: switchMap hủy request cũ, catchError trong switchMap,
   * chụp lọc/workspace tại thời điểm phát request; keepNotice
   * không bị tap() xóa banner sau lưu. Hệ Thống chưa chọn Chuỗi
   * con thì danh sách rỗng, không gọi Backend.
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
        const merchantId = this.isGroup()
          ? this.childMerchantId() || undefined : undefined;
        if (!workspace || !this.authorization.ready()
          || this.needsChildMerchant()) {
          return of({ skipped: true, error: null as unknown });
        }
        return this.api.list(workspace, {
          keyword: this.searchText,
          status: this.statusFilter(),
          scopeType: this.scopeFilter(),
          storeId: this.isStore() ? '' : this.storeFilterId(),
          from: this.fromDate ? withSeconds(this.fromDate) : '',
          to: this.toDate ? withSeconds(this.toDate) : '',
          merchantId,
          page: this.page(),
          size: this.size(),
        }).pipe(
          tap((result) => {
            this.rows.set(result.rows);
            this.total.set(result.total);
            this.loaded.set(true);
          }),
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
      if (error !== null) this.error.set(describePromotionError(error));
    });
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
          'Không tải đủ Chuỗi Kinh Doanh con. ' + describePromotionError(error));
        return;
      }
      this.childMerchants.set(result.merchants);
      this.childStores.set(result.stores);
    });
  }

  /**
   * Sản phẩm ACTIVE nạp đa trang đầy đủ cho modal; thiếu thì khóa
   * lưu kèm thử lại, không âm thầm thiếu lựa chọn.
   */
  private watchOptionsRequests(): void {
    this.optionsRequests.pipe(
      tap((workspace) => {
        this.optionsLoading.set(workspace !== null);
        if (workspace !== null) this.optionsError.set('');
      }),
      switchMap((workspace) => {
        if (workspace === null) return EMPTY;
        return collectAllPages(
          (page) => this.api.productOptions(workspace, page, 100)
            .pipe(map((result) => ({
              rows: [...result.rows], total: result.total,
            }))),
          (row) => row.productId,
        ).pipe(
          map((rows) => ({
            rows: rows as readonly PromotionProductOption[] | null,
            error: null as unknown,
          })),
          catchError((error) => of({
            rows: null as readonly PromotionProductOption[] | null, error,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ rows, error }) => {
      this.optionsLoading.set(false);
      if (error !== null || rows === null) {
        this.optionsError.set(
          'Chưa tải đủ danh sách sản phẩm nên chưa lưu chương trình được. '
          + describePromotionError(error));
        return;
      }
      this.productOptions.set(rows);
    });
  }

  /** Chi tiết + lịch sử: switchMap hủy lần mở trước/đổi context. */
  private watchDetailRequests(): void {
    this.detailRequests.pipe(
      tap((request) => {
        this.detailLoading.set(request !== null);
        if (request !== null) this.detailError.set('');
      }),
      switchMap((request) => {
        if (request === null) return EMPTY;
        const merchantId = request.workspace.type === 'GROUP'
          ? this.childMerchantId() || undefined : undefined;
        return forkJoin({
          detail: this.api.detail(
            request.workspace, request.row.id, merchantId),
          history: this.api.history(
            request.workspace, request.row.id, merchantId, 0, 50),
        }).pipe(
          map((result) => ({ result, error: null as unknown })),
          catchError((error) => of({ result: null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ result, error }) => {
      this.detailLoading.set(false);
      if (error !== null || result === null) {
        this.detailError.set(describePromotionError(error));
        return;
      }
      this.detail.set(result.detail);
      this.historyRows.set(result.history.rows);
      this.historyTotal.set(result.history.total);
    });
  }

  /**
   * p-table lazy: chặn size <= 0 và bắn đúp khi page/size chưa đổi;
   * [first]="page() * size()" đồng bộ phân trang.
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (!Number.isFinite(size) || size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.size.set(size);
    this.page.set(page);
    this.load();
  }

  /** Lý do khóa một thao tác theo Backend, hiện ở title/ghi chú. */
  disabledReasonFor(row: Promotion, action: string): string {
    return row.disabledReasons?.[action] ?? row.disabledReason ?? '';
  }

  /** Ngân sách đã dùng / tối đa; null tối đa = không giới hạn. */
  budgetLabel(row: Promotion): string {
    const claimed = formatPromotionMoney(row.budgetClaimedAmount ?? 0);
    return row.budgetAmount === null
      ? claimed + ' / Không giới hạn'
      : claimed + ' / ' + formatPromotionMoney(row.budgetAmount);
  }

  /** Phạm vi hiển thị kèm tên Điểm khi phạm vi STORE. */
  scopeSummary(row: Promotion): string {
    if (row.scopeType !== 'STORE') return promotionScopeLabel(row.scopeType);
    const names = (row.stores ?? [])
      .map((store) => store.storeName || store.storeId)
      .join(', ');
    return names
      ? 'Điểm Kinh Doanh: ' + names
      : promotionScopeLabel(row.scopeType);
  }

  openCreate(): void {
    if (!this.canCreate() || this.saving()) return;
    this.resetForm();
    this.editing.set(null);
    this.formError.set('');
    this.formItems.set([emptyFormItem()]);
    this.editorOpen.set(true);
  }

  /** Chỉ sửa DRAFT khi Backend cờ editable; PUBLISHED không nút sửa. */
  openEdit(row: Promotion): void {
    if (!this.canUpdate() || !row.editable || this.saving()) return;
    this.resetForm();
    this.editing.set(row);
    this.formName = row.name;
    this.formDescription = row.description ?? '';
    this.formScopeType = row.scopeType;
    this.formStoreIds.set([...(row.storeIds ?? [])]);
    this.formStartsAt = toDateTimeLocal(row.startsAt);
    this.formEndsAt = toDateTimeLocal(row.endsAt);
    this.formConflictPolicy = row.conflictPolicy === 'PRIORITY'
      ? 'PRIORITY' : 'BEST_PRICE';
    this.formPriority = row.priority ?? 0;
    this.formBudgetAmount = row.budgetAmount;
    this.formConcentrated = row.concentratedProgram;
    this.formLegalReference = row.legalReference ?? '';
    this.formItems.set((row.items ?? []).map((item) => ({
      merchantProductId: item.productId || item.merchantProductId,
      unitCode: item.unitCode,
      pricingMethod: (item.pricingMethod === 'PERCENT_OFF'
        || item.pricingMethod === 'AMOUNT_OFF'
        ? item.pricingMethod : 'FIXED_PRICE') as PromotionMethod,
      value: item.value,
      minQuantity: item.minQuantity,
      units: [],
      unitsLoading: false,
      unitsError: '',
    })));
    if (this.formItems().length === 0) this.formItems.set([emptyFormItem()]);
    this.formError.set('');
    this.editorOpen.set(true);
    for (const item of this.formItems()) {
      if (item.merchantProductId) this.loadUnitsFor(item);
    }
  }

  /** Đóng modal; đã đóng thì không ghi signal (kỷ luật NG0101). */
  closeEditor(): void {
    if (!this.editorOpen() || this.saving()) return;
    this.editorOpen.set(false);
    this.editing.set(null);
    this.formError.set('');
  }

  onFormScopeChange(scope: PromotionScopeType): void {
    this.formScopeType = scope;
    if (scope === 'MERCHANT') this.formStoreIds.set([]);
  }

  toggleFormStore(storeId: string, checked: boolean): void {
    const next = new Set(this.formStoreIds());
    if (checked) next.add(storeId);
    else next.delete(storeId);
    this.formStoreIds.set([...next]);
  }

  isFormStoreSelected(storeId: string): boolean {
    return this.formStoreIds().includes(storeId);
  }

  addFormItem(): void {
    this.formItems.set([...this.formItems(), emptyFormItem()]);
  }

  removeFormItem(index: number): void {
    this.formItems.set(
      this.formItems().filter((_, position) => position !== index));
  }

  /** Đổi sản phẩm: xóa đơn vị cũ, nạp dropdown đơn vị của sản phẩm mới. */
  onItemProductChange(item: PromotionFormItem, productId: string): void {
    item.merchantProductId = productId;
    item.unitCode = '';
    item.units = [];
    item.unitsError = '';
    this.formItems.set([...this.formItems()]);
    if (productId) this.loadUnitsFor(item);
  }

  retryItemUnits(item: PromotionFormItem): void {
    if (item.merchantProductId) this.loadUnitsFor(item);
  }

  private loadUnitsFor(item: PromotionFormItem): void {
    const workspace = this.workspace();
    if (!workspace || workspace.type !== 'MERCHANT') return;
    const productId = item.merchantProductId;
    item.unitsLoading = true;
    item.unitsError = '';
    this.formItems.set([...this.formItems()]);
    this.api.productUnits(workspace, productId).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (units) => {
        if (item.merchantProductId !== productId) return;
        item.units = units;
        item.unitsLoading = false;
        if (item.unitCode
          && !units.some((unit) => unit.unitCode === item.unitCode)) {
          item.unitsError = 'Đơn vị ' + item.unitCode
            + ' không còn gắn ACTIVE trên sản phẩm này. Hãy chọn đơn vị khác.';
        }
        this.formItems.set([...this.formItems()]);
      },
      error: (error) => {
        if (item.merchantProductId !== productId) return;
        item.unitsLoading = false;
        item.unitsError = 'Chưa tải được đơn vị của sản phẩm nên chưa lưu được. '
          + describePromotionError(error);
        this.formItems.set([...this.formItems()]);
      },
    });
  }

  /**
   * Lưu tạo/sửa DRAFT: sửa kèm expectedVersion từ bản đã đọc;
   * lỗi 400/409 (kể cả trần pháp lý) giữ modal và dữ liệu đang nhập.
   */
  saveEditor(): void {
    const workspace = this.workspace();
    const editing = this.editing();
    if (!workspace || this.formLocked()) return;
    if (editing ? !this.canUpdate() : !this.canCreate()) return;
    const validation = validatePromotionForm({
      name: this.formName,
      scopeType: this.formScopeType,
      storeIds: this.formStoreIds(),
      startsAt: this.formStartsAt,
      endsAt: this.formEndsAt,
      conflictPolicy: this.formConflictPolicy,
      items: this.formItems(),
      concentratedProgram: this.formConcentrated,
      legalReference: this.formLegalReference,
      budgetAmount: this.formBudgetAmount,
    });
    if (validation) {
      this.formError.set(validation);
      return;
    }
    if (editing && editing.version === null) {
      this.formError.set(
        'Thiếu phiên bản chương trình đã đọc. Tải lại danh sách rồi thử lại.');
      return;
    }
    const payload = {
      name: this.formName.trim(),
      ...(this.formDescription.trim()
        ? { description: this.formDescription.trim() } : {}),
      scopeType: this.formScopeType,
      startsAt: withSeconds(this.formStartsAt),
      endsAt: withSeconds(this.formEndsAt),
      storeIds: this.formScopeType === 'STORE' ? this.formStoreIds() : [],
      items: this.formItems().map((item) => ({
        merchantProductId: item.merchantProductId.trim(),
        unitCode: item.unitCode.trim(),
        pricingMethod: item.pricingMethod,
        value: item.value as number,
        minQuantity: item.minQuantity as number,
      })),
      conflictPolicy: this.formConflictPolicy,
      priority: this.formPriority ?? 0,
      concentratedProgram: this.formConcentrated,
      ...(this.formConcentrated
        ? { legalReference: this.formLegalReference.trim() } : {}),
      ...(editing ? { expectedVersion: editing.version as number } : {}),
      ...(editing && this.formReason.trim()
        ? { reason: this.formReason.trim() } : {}),
      // budgetAmount null khi sửa = giữ nguyên phía Backend nên chỉ
      // gửi khi người dùng nhập số; tạo mới để trống = không giới hạn.
      ...(this.formBudgetAmount !== null
        ? { budgetAmount: this.formBudgetAmount } : {}),
    };
    const request: Observable<Promotion> = editing
      ? this.api.update(workspace, editing.id, payload)
      : this.api.create(workspace, payload);
    this.saving.set(true);
    this.formError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (saved) => {
        this.saving.set(false);
        this.editorOpen.set(false);
        this.editing.set(null);
        this.notice.set(editing
          ? 'Đã cập nhật bản nháp "' + saved.name + '".'
          : 'Đã tạo bản nháp "' + saved.name + '".');
        this.load(true);
      },
      error: (error) => {
        this.saving.set(false);
        this.formError.set(describePromotionError(error));
      },
    });
  }

  /** Mở modal publish/cancel/clone/delete theo cờ Backend. */
  openAction(row: Promotion, mode: PromotionActionMode): void {
    if (this.saving()) return;
    const allowed = mode === 'publish' ? this.canUpdate() && row.publishable
      : mode === 'cancel' ? this.canUpdate() && row.cancellable
        : mode === 'clone' ? this.canUpdate() && row.cloneable
          : this.canDelete() && row.deletable;
    if (!allowed) return;
    this.actionMode.set(mode);
    this.actionTarget.set(row);
    this.actionReason = '';
    this.cloneName = '';
    this.actionError.set('');
    this.actionOpen.set(true);
  }

  closeAction(): void {
    if (!this.actionOpen() || this.saving()) return;
    this.actionOpen.set(false);
    this.actionTarget.set(null);
    this.actionError.set('');
  }

  /**
   * Xác nhận publish (reason tùy chọn), cancel (reason bắt buộc
   * 1..500 + counter ở template), clone (name tùy chọn), xóa nháp.
   * Lỗi giữ modal và reason/name đang nhập.
   */
  confirmAction(): void {
    const workspace = this.workspace();
    const target = this.actionTarget();
    const mode = this.actionMode();
    if (!workspace || !target || this.saving()) return;
    if (target.version === null) {
      this.actionError.set(
        'Thiếu phiên bản chương trình đã đọc. Tải lại danh sách rồi thử lại.');
      return;
    }
    if (mode === 'cancel') {
      const validation = validateCancelReason(this.actionReason);
      if (validation) {
        this.actionError.set(validation);
        return;
      }
    }
    if (this.actionReason.trim().length > 500) {
      this.actionError.set('Lý do tối đa 500 ký tự.');
      return;
    }
    const reason = this.actionReason.trim() || undefined;
    const request: Observable<Promotion> = mode === 'delete'
      ? this.api.deleteDraft(
        workspace, target.id, target.version, this.actionReason)
      : this.api.action(workspace, target.id, mode, {
        expectedVersion: target.version,
        ...(reason ? { reason } : {}),
        ...(mode === 'clone' && this.cloneName.trim()
          ? { name: this.cloneName.trim() } : {}),
      });
    this.saving.set(true);
    this.actionError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (result) => {
        this.saving.set(false);
        this.actionOpen.set(false);
        this.actionTarget.set(null);
        this.notice.set(mode === 'publish'
          ? 'Đã xuất bản chương trình "' + result.name + '".'
          : mode === 'cancel'
            ? 'Đã hủy chương trình "' + result.name + '".'
            : mode === 'clone'
              ? 'Đã nhân bản thành bản nháp "' + result.name + '".'
              : 'Đã xóa bản nháp "' + target.name + '".');
        this.load(true);
      },
      error: (error) => {
        this.saving.set(false);
        this.actionError.set(describePromotionError(error));
      },
    });
  }

  openDetail(row: Promotion): void {
    const workspace = this.workspace();
    if (!workspace) return;
    this.detail.set(row);
    this.historyRows.set([]);
    this.historyTotal.set(0);
    this.detailError.set('');
    this.detailOpen.set(true);
    this.detailRequests.next({ workspace, row });
  }

  closeDetail(): void {
    if (!this.detailOpen()) return;
    this.detailRequests.next(null);
    this.detailOpen.set(false);
    this.detail.set(null);
  }
}

function emptyFormItem(): PromotionFormItem {
  return {
    merchantProductId: '',
    unitCode: '',
    pricingMethod: 'PERCENT_OFF',
    value: null,
    minQuantity: 1,
    units: [],
    unitsLoading: false,
    unitsError: '',
  };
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
