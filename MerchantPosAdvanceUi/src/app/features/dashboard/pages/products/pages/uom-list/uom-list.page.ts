import {
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  EMPTY,
  Observable,
  Subject,
  catchError,
  finalize,
  map,
  of,
  switchMap,
  takeUntil,
  tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { suggestCategoryCode } from '@pos-advance/shared';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  UNIT_GROUPS,
  UNIT_GROUP_LABELS,
  UOM_READ_PERMISSIONS,
  UOM_WRITE_PERMISSIONS,
  UomDependencyBreakdown,
  UomItem,
  UomListApi,
  UomPage,
  UomSource,
  UomStatusValue,
  UomWorkspaceRef,
  collectAllPages,
  describeUomError,
  uomDependencyBreakdown,
} from './uom-list.api';

/** Giới hạn form khớp Backend Đợt 3B Commit 2a: mã mới tối đa 32 ký tự. */
export const MERCHANT_UOM_CODE_MAX = 32;
export const MERCHANT_UOM_NAME_MAX = 120;
export const MERCHANT_UOM_SYMBOL_MAX = 24;
export const MERCHANT_UOM_REASON_MAX = 500;

/**
 * Validate form tạo/sửa đơn vị riêng phía FE (Backend chốt lại):
 * mã mới cấm tiền tố SYS_ không phân biệt hoa/thường, tối đa 32 ký
 * tự; sửa không xét mã vì mã bất biến. Số chữ số thập phân 0..4 và
 * chỉ > 0 khi cho phép số thập phân. Trả rỗng khi hợp lệ.
 */
export function validateMerchantUomForm(input: {
  readonly creating: boolean;
  readonly code: string;
  readonly displayName: string;
  readonly symbol: string;
  readonly unitGroup: string;
  readonly decimalPrecision: number | null;
  readonly allowFractional: boolean;
}): string {
  const code = input.code.trim();
  if (input.creating) {
    if (!code) return 'Cần nhập mã đơn vị tính.';
    if (/^SYS_/i.test(code)) {
      return 'Mã đơn vị của Chuỗi Kinh Doanh không được bắt đầu bằng SYS_ (tiền tố dành cho hệ thống).';
    }
    if (code.length > MERCHANT_UOM_CODE_MAX) {
      return 'Mã đơn vị tính tạo mới tối đa ' + MERCHANT_UOM_CODE_MAX + ' ký tự.';
    }
  }
  if (!input.displayName.trim()) return 'Cần nhập tên đơn vị tính.';
  if (input.displayName.trim().length > MERCHANT_UOM_NAME_MAX) {
    return 'Tên đơn vị tính tối đa ' + MERCHANT_UOM_NAME_MAX + ' ký tự.';
  }
  if (!input.symbol.trim()) return 'Cần nhập ký hiệu đơn vị tính.';
  if (input.symbol.trim().length > MERCHANT_UOM_SYMBOL_MAX) {
    return 'Ký hiệu đơn vị tính tối đa ' + MERCHANT_UOM_SYMBOL_MAX + ' ký tự.';
  }
  if (!(UNIT_GROUPS as readonly string[]).includes(input.unitGroup)) {
    return 'Cần chọn nhóm đơn vị tính hợp lệ.';
  }
  const precision = input.decimalPrecision;
  if (precision === null || !Number.isInteger(precision)
    || precision < 0 || precision > 4) {
    return 'Số chữ số thập phân phải là số nguyên từ 0 đến 4.';
  }
  if (!input.allowFractional && precision > 0) {
    return 'Đơn vị không cho phép số thập phân thì số chữ số thập phân phải bằng 0.';
  }
  return '';
}

/** Reason Chuỗi Kinh Doanh tùy chọn; nếu nhập tối đa 500 sau trim. */
export function validateMerchantUomReason(reason: string): string {
  return reason.trim().length > MERCHANT_UOM_REASON_MAX
    ? 'Lý do tối đa ' + MERCHANT_UOM_REASON_MAX + ' ký tự sau khi cắt khoảng trắng.'
    : '';
}

/**
 * Logic view trang đơn vị tính Chuỗi Kinh Doanh (Đợt 3A Commit 4):
 * hai tab Đơn vị của doanh nghiệp / Đơn vị hệ thống, p-table lazy
 * phân trang Backend qua GET /api/v1/units/manage. Hệ Thống Kinh
 * Doanh tab doanh nghiệp phải chọn Chuỗi Kinh Doanh con, chỉ đọc
 * kèm banner, xem ACTIVE+INACTIVE của Chuỗi đã chọn; Điểm Kinh
 * Doanh chỉ đọc ACTIVE, ẩn nút ghi; Chuỗi Kinh Doanh tạo/sửa/ngưng/
 * kích hoạt đơn vị riêng khi có UOM_MANAGE hoặc PRODUCT_MANAGEMENT,
 * chặn SYS_ ở form, khóa nhóm/thập phân theo fieldsLocked Backend,
 * gợi ý mã từ tên không ghi đè mã sửa tay. Menu/route guard dùng
 * UOM_READ_PERMISSIONS khớp 1–1 @RequirePermission Backend. Guard
 * FE: một computed contextType+contextId, Subject+switchMap hủy
 * request cũ, snapshot context/tab/lọc, catchError trong switchMap,
 * đổi workspace đóng modal/hủy mutation/reset, keepNotice sau lưu,
 * onLazyLoad không bắn đúp. HTML/CSS/API/routes/spec tách file.
 */
@Component({
  selector: 'app-uom-list',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './uom-list.page.html',
  styleUrls: ['./uom-list.page.css'],
})
export class UomListPage {
  private readonly api = inject(UomListApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly unitGroups = UNIT_GROUPS;
  readonly groupLabels = UNIT_GROUP_LABELS;
  readonly readPermissions = UOM_READ_PERMISSIONS;

  readonly rows = signal<readonly UomItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly sourceTab = signal<UomSource>('MERCHANT');
  readonly statusFilter = signal<'' | UomStatusValue>('');
  searchText = '';

  readonly childMerchantId = signal('');
  readonly childMerchants = signal<readonly WorkspaceTarget[]>([]);
  readonly childMerchantsLoading = signal(false);
  readonly childMerchantsError = signal('');

  readonly editorOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly editing = signal<UomItem | null>(null);
  readonly statusTarget = signal<UomItem | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly dependencyBreakdown = signal<UomDependencyBreakdown | null>(null);
  readonly reason = signal('');
  formCode = '';
  formDisplayName = '';
  formSymbol = '';
  formUnitGroup = 'COUNT';
  formDecimalPrecision: number | null = 0;
  formAllowFractional = false;
  formDescription = '';
  formReason = '';
  private formCodeManuallyEdited = false;

  /**
   * Workspace từ một computed contextType + contextId; mọi request
   * chụp ref này và gắn WORKSPACE_CONTEXT_TARGET ở tầng API.
   */
  readonly workspace = computed<UomWorkspaceRef | null>(() => {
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
  /** Chỉ Chuỗi Kinh Doanh ghi đơn vị riêng; còn lại chỉ đọc. */
  readonly canWrite = computed(() =>
    this.isMerchant()
    && this.authorization.canAny([...UOM_WRITE_PERMISSIONS]));
  readonly canCreate = computed(() =>
    this.canWrite() && this.sourceTab() === 'MERCHANT');
  readonly needsChildMerchant = computed(() =>
    this.isGroup() && this.sourceTab() === 'MERCHANT' && !this.childMerchantId());
  readonly fieldsLocked = computed(() => this.editing()?.fieldsLocked ?? false);
  readonly nextStatus = computed<UomStatusValue>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly childRequests = new Subject<UomWorkspaceRef | null>();
  private readonly cancelMutations = new Subject<void>();
  private lastWorkspaceKey = '';

  constructor() {
    this.watchLoadRequests();
    this.watchChildRequests();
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
        this.load();
      });
    });
  }

  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  selectTab(source: UomSource): void {
    if (this.sourceTab() === source) return;
    this.sourceTab.set(source);
    this.applyFilters();
  }

  submitSearch(): void {
    this.applyFilters();
  }

  selectStatus(status: '' | UomStatusValue): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectChildMerchant(merchantId: string): void {
    if (this.childMerchantId() === merchantId) return;
    this.childMerchantId.set(merchantId);
    this.applyFilters();
  }

  retryChildMerchants(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'GROUP') this.childRequests.next(workspace);
  }

  private applyFilters(): void {
    this.closeAllModals();
    this.page.set(0);
    this.error.set('');
    this.load();
  }

  private resetForContextChange(): void {
    this.closeAllModals();
    this.childRequests.next(null);
    this.childMerchantId.set('');
    this.childMerchants.set([]);
    this.childMerchantsLoading.set(false);
    this.childMerchantsError.set('');
    this.searchText = '';
    this.statusFilter.set('');
    this.sourceTab.set('MERCHANT');
    this.page.set(0);
    this.rows.set([]);
    this.total.set(0);
    this.loaded.set(false);
    this.error.set('');
    this.notice.set('');
  }

  private closeAllModals(): void {
    this.cancelMutations.next();
    this.editorOpen.set(false);
    this.statusOpen.set(false);
    this.editing.set(null);
    this.statusTarget.set(null);
    this.saving.set(false);
    this.formError.set('');
    this.statusError.set('');
    this.dependencyBreakdown.set(null);
  }

  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(({ keepNotice }) => {
        this.loading.set(true);
        this.error.set('');
        if (!keepNotice) this.notice.set('');
      }),
      switchMap(({ keepNotice }) => {
        const workspace = this.workspace();
        const request = {
          keyword: this.searchText,
          status: this.isStore() ? 'ACTIVE' : this.statusFilter(),
          source: this.sourceTab(),
          merchantId: this.isGroup() && this.sourceTab() === 'MERCHANT'
            ? this.childMerchantId() || undefined
            : undefined,
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!workspace || !this.authorization.ready() || this.needsChildMerchant()) {
          return of({
            page: null as UomPage<UomItem> | null,
            error: null as unknown,
            skipped: true,
          });
        }
        return this.api.list(workspace, request).pipe(
          map((page) => ({
            page: page as UomPage<UomItem> | null,
            error: null as unknown,
            skipped: false,
          })),
          catchError((error) => of({
            page: null as UomPage<UomItem> | null,
            error,
            skipped: false,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error, skipped }) => {
      this.loading.set(false);
      if (skipped) {
        this.rows.set([]);
        this.total.set(0);
        this.loaded.set(false);
        return;
      }
      if (error !== null || page === null) {
        if (error !== null) this.error.set(describeUomError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  private watchChildRequests(): void {
    this.childRequests.pipe(
      tap((workspace) => {
        this.childMerchantsLoading.set(workspace !== null);
        if (workspace !== null) this.childMerchantsError.set('');
      }),
      switchMap((workspace) => {
        if (workspace === null) return EMPTY;
        return collectAllPages(
          (page) => this.api.childMerchants(workspace, page, 100)
            .pipe(map((result) => ({ rows: [...result.rows], total: result.total }))),
          (target) => target.id,
        ).pipe(
          map((rows) => ({ rows: rows as readonly WorkspaceTarget[] | null, error: null as unknown })),
          catchError((error) => of({ rows: null as readonly WorkspaceTarget[] | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ rows, error }) => {
      this.childMerchantsLoading.set(false);
      if (error !== null || rows === null) {
        this.childMerchantsError.set(
          'Không tải được danh sách Chuỗi Kinh Doanh con. ' + describeUomError(error));
        return;
      }
      this.childMerchants.set(rows);
    });
  }

  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (!Number.isFinite(size) || size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  openCreate(): void {
    if (!this.canCreate() || this.saving()) return;
    this.editing.set(null);
    this.formCodeManuallyEdited = false;
    this.formCode = '';
    this.formDisplayName = '';
    this.formSymbol = '';
    this.formUnitGroup = 'COUNT';
    this.formDecimalPrecision = 0;
    this.formAllowFractional = false;
    this.formDescription = '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openEdit(item: UomItem): void {
    if (!this.canWrite() || item.source !== 'MERCHANT' || this.saving()) return;
    this.editing.set(item);
    this.formCodeManuallyEdited = true;
    this.formCode = item.code;
    this.formDisplayName = item.displayName;
    this.formSymbol = item.symbol;
    this.formUnitGroup = item.unitGroup;
    this.formDecimalPrecision = item.decimalPrecision;
    this.formAllowFractional = item.allowFractional;
    this.formDescription = item.description ?? '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openStatus(item: UomItem): void {
    if (!this.canWrite() || item.source !== 'MERCHANT' || this.saving()) return;
    this.statusTarget.set(item);
    this.reason.set('');
    this.statusError.set('');
    this.dependencyBreakdown.set(null);
    this.statusOpen.set(true);
  }

  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formCode = suggestCategoryCode(this.formDisplayName)
      .slice(0, MERCHANT_UOM_CODE_MAX).replace(/_+$/g, '');
  }

  onEditorVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.editorOpen.set(visible);
  }

  onStatusVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.statusOpen.set(visible);
  }

  save(): void {
    const workspace = this.workspace();
    if (!workspace || !this.canWrite() || this.saving()) return;
    const editing = this.editing();
    const invalid = validateMerchantUomForm({
      creating: editing === null,
      code: this.formCode,
      displayName: this.formDisplayName,
      symbol: this.formSymbol,
      unitGroup: this.formUnitGroup,
      decimalPrecision: this.formDecimalPrecision,
      allowFractional: this.formAllowFractional,
    }) || validateMerchantUomReason(this.formReason);
    if (invalid) {
      this.formError.set(invalid);
      return;
    }
    const reason = this.formReason.trim();
    const payload = {
      ...(editing ? {} : { code: this.formCode.trim().toUpperCase() }),
      displayName: this.formDisplayName.trim(),
      symbol: this.formSymbol.trim(),
      unitGroup: this.formUnitGroup,
      decimalPrecision: this.formDecimalPrecision ?? 0,
      allowFractional: this.formAllowFractional,
      description: this.formDescription.trim(),
      ...(reason ? { reason } : {}),
      ...(editing ? { expectedVersion: editing.version } : {}),
    };
    const request: Observable<UomItem> = editing
      ? this.api.update(workspace, editing.code, payload)
      : this.api.create(workspace, payload);
    this.saving.set(true);
    this.formError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (item) => {
        this.editorOpen.set(false);
        this.editing.set(null);
        this.notice.set(editing
          ? 'Đã lưu đơn vị tính ' + item.displayName + ' (' + item.code + ').'
          : 'Đã tạo đơn vị tính ' + item.displayName + ' (' + item.code + ').');
        this.load(true);
      },
      error: (e) => this.formError.set(describeUomError(e)),
    });
  }

  confirmStatus(): void {
    const workspace = this.workspace();
    const target = this.statusTarget();
    if (!workspace || !target || !this.canWrite() || this.saving()) return;
    const invalidReason = validateMerchantUomReason(this.reason());
    if (invalidReason) {
      this.statusError.set(invalidReason);
      return;
    }
    const nextStatus = this.nextStatus();
    const reason = this.reason().trim();
    this.saving.set(true);
    this.statusError.set('');
    this.dependencyBreakdown.set(null);
    this.api.changeStatus(workspace, target.code, {
      status: nextStatus,
      ...(reason ? { reason } : {}),
      expectedVersion: target.version,
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (item) => {
        this.statusOpen.set(false);
        this.statusTarget.set(null);
        this.reason.set('');
        this.notice.set((nextStatus === 'ACTIVE'
          ? 'Đã kích hoạt đơn vị tính '
          : 'Đã ngưng đơn vị tính ') + item.displayName + ' (' + item.code + ').');
        this.load(true);
      },
      error: (e) => {
        this.dependencyBreakdown.set(uomDependencyBreakdown(e));
        this.statusError.set(describeUomError(e));
      },
    });
  }
}
