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
import { ActivatedRoute } from '@angular/router';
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
import {
  CATEGORY_ACTIVITY_CODE_OPTIONS,
  suggestCategoryCode,
} from '@pos-advance/shared';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  CategoryCopyCustomizePayload,
  CategoryListApi,
  CategoryProductOption,
  CategoryReplacementPreview,
  CategorySource,
  CategoryStatusValue,
  CategoryWorkspaceRef,
  MerchantCategoryItem,
  MerchantCategoryPage,
  collectAllPages,
  describeMerchantCategoryError,
} from './category-list.api';

/** Giới hạn form khớp Backend/DB: code 64, name 120, activityCode 50. */
export const MERCHANT_CATEGORY_CODE_MAX = 64;
export const MERCHANT_CATEGORY_NAME_MAX = 120;
export const MERCHANT_CATEGORY_ACTIVITY_MAX = 50;
export const MERCHANT_CATEGORY_REASON_MAX = 500;

/**
 * Validate form tạo/sửa/copy phía FE (Backend vẫn chốt lại 400):
 * mã mới của doanh nghiệp không được bắt đầu SYS_ (không phân biệt
 * hoa/thường); sửa không xét mã vì mã bất biến. Trả rỗng khi hợp lệ.
 */
export function validateMerchantCategoryForm(input: {
  readonly creating: boolean;
  readonly code: string;
  readonly name: string;
  readonly activityCode: string;
  readonly sortOrder: number | null;
}): string {
  const code = input.code.trim();
  const name = input.name.trim();
  if (input.creating) {
    if (!code) return 'Cần nhập mã Category.';
    if (/^SYS_/i.test(code)) {
      return 'Mã danh mục của Chuỗi Kinh Doanh không được bắt đầu bằng SYS_ (tiền tố dành cho hệ thống).';
    }
    if (code.length > MERCHANT_CATEGORY_CODE_MAX) {
      return 'Mã Category tối đa ' + MERCHANT_CATEGORY_CODE_MAX + ' ký tự.';
    }
  }
  if (!name) return 'Cần nhập tên Category.';
  if (name.length > MERCHANT_CATEGORY_NAME_MAX) {
    return 'Tên Category tối đa ' + MERCHANT_CATEGORY_NAME_MAX + ' ký tự.';
  }
  if (input.activityCode.trim().length > MERCHANT_CATEGORY_ACTIVITY_MAX) {
    return 'Mã ngành (activityCode) tối đa ' + MERCHANT_CATEGORY_ACTIVITY_MAX + ' ký tự.';
  }
  if (input.sortOrder === null || !Number.isInteger(input.sortOrder)) {
    return 'Thứ tự hiển thị phải là số nguyên.';
  }
  return '';
}

/** Reason Merchant Portal tùy chọn; nếu nhập thì tối đa 500 sau trim. */
export function validateMerchantCategoryReason(reason: string): string {
  return reason.trim().length > MERCHANT_CATEGORY_REASON_MAX
    ? 'Lý do tối đa ' + MERCHANT_CATEGORY_REASON_MAX + ' ký tự sau khi cắt khoảng trắng.'
    : '';
}

/** Yêu cầu nạp chi tiết trước khi mở modal sửa/copy/ngưng-thay thế. */
interface DetailRequest {
  readonly workspace: CategoryWorkspaceRef;
  readonly categoryId: string;
  readonly mode: 'edit' | 'copy' | 'replace' | 'status';
}

/**
 * Logic view trang Category Merchant Portal (Commit 6/7, mục 5.2):
 * hai trang sidebar riêng dùng chung component theo route data
 * categorySourceMode (MERCHANT = danh mục doanh nghiệp,
 * SYSTEM = danh mục mẫu hệ thống), p-table lazy
 * phân trang phía Backend, nút thao tác theo cờ Backend
 * editable/copyable/statusEditable/disabledReason. GROUP lọc Merchant
 * con và chỉ đọc kèm banner; STORE chỉ đọc ẩn nút ghi; MERCHANT tạo
 * (chặn SYS_ ở form), sửa, modal Tùy chỉnh bản sao thay
 * category-adopt-modal, modal Ngưng dùng & Thay thế bắt chọn đích
 * ACTIVE khi totalCount > 0. HTML ở category-list.page.html, CSS ở
 * category-list.page.css, gọi API ở category-list.api.ts, route ở
 * category-list.routes.ts. Guard FE mục 5.3: Subject + switchMap hủy
 * request cũ khi đổi WorkingContext/lọc, đóng modal, hủy nạp đa
 * trang, reset filter/page/error, không kẹt saving; keepNotice sau
 * lưu/copy/thay thế; p-table không bắn đúp, [first] đồng bộ.
 */
@Component({
  selector: 'app-category-list',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './category-list.page.html',
  styleUrls: ['./category-list.page.css'],
})
export class CategoryListPage {
  private readonly route = inject(ActivatedRoute, { optional: true });
  /**
   * Nguồn danh mục khóa theo route: trang danh mục doanh nghiệp
   * (MERCHANT) và trang danh mục mẫu hệ thống (SYSTEM) là hai view
   * sidebar riêng, không còn tab chuyển nguồn trong cùng trang.
   */
  readonly pageMode: CategorySource =
    this.route?.snapshot.data['categorySourceMode'] === 'SYSTEM'
      ? 'SYSTEM'
      : 'MERCHANT';
  readonly isSystemTemplatePage = this.pageMode === 'SYSTEM';
  private readonly api = inject(CategoryListApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rows = signal<readonly MerchantCategoryItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  /** Nguồn danh mục của trang, khóa theo route data (không đổi tab). */
  readonly sourceTab = signal<CategorySource>(this.pageMode);
  /** Lọc trạng thái: '' = tất cả, hoặc ACTIVE/INACTIVE. */
  readonly statusFilter = signal<'' | CategoryStatusValue>('');
  searchText = '';

  /** Merchant con được lọc khi GROUP; rỗng = chưa chọn. */
  readonly childMerchantId = signal('');
  readonly childMerchants = signal<readonly WorkspaceTarget[]>([]);
  readonly childMerchantsLoading = signal(false);
  readonly childMerchantsError = signal('');

  readonly editorOpen = signal(false);
  readonly copyOpen = signal(false);
  readonly replaceOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly detailLoading = signal(false);
  readonly editing = signal<MerchantCategoryItem | null>(null);
  readonly copySource = signal<MerchantCategoryItem | null>(null);
  readonly replaceTarget = signal<MerchantCategoryItem | null>(null);
  readonly statusTarget = signal<MerchantCategoryItem | null>(null);
  readonly formError = signal('');
  readonly copyError = signal('');
  readonly replaceError = signal('');
  readonly statusError = signal('');
  formCode = '';
  formName = '';
  formActivityCode = '';
  formDescription = '';
  formSortOrder: number | null = 0;
  copyCode = '';
  copyName = '';
  copyActivityCode = '';
  copyDescription = '';
  copySortOrder: number | null = 0;
  /** Mã ngành mẫu chọn nhanh; vẫn nhập tay mã khác được. */
  readonly activityCodeOptions = CATEGORY_ACTIVITY_CODE_OPTIONS;
  /** Người dùng đã tự sửa mã thì gợi ý từ tên không ghi đè nữa. */
  private formCodeManuallyEdited = false;
  private copyCodeManuallyEdited = false;
  /** Sản phẩm chọn chuyển khi copy; nạp đa trang đầy đủ mới cho lưu. */
  readonly copyProducts = signal<readonly CategoryProductOption[]>([]);
  readonly copyProductsLoading = signal(false);
  readonly copyProductsError = signal('');
  readonly selectedProductIds = signal<ReadonlySet<string>>(new Set());
  /** Xem trước + đích thay thế; đích gồm SYSTEM và riêng ACTIVE. */
  readonly preview = signal<CategoryReplacementPreview | null>(null);
  readonly previewLoading = signal(false);
  readonly replacementOptions = signal<readonly MerchantCategoryItem[]>([]);
  readonly replacementOptionsLoading = signal(false);
  readonly replacementOptionsError = signal('');
  readonly replacementId = signal('');
  readonly reason = signal('');

  /**
   * Workspace của trang từ một computed contextType + contextId
   * (WorkingContext Backend là nguồn sự thật, không suy từ
   * merchantId/membershipScope client). Mọi request chụp ref này và
   * gắn WORKSPACE_CONTEXT_TARGET ở tầng API.
   */
  readonly workspace = computed<CategoryWorkspaceRef | null>(() => {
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
  /** Chỉ MERCHANT mới ghi; GROUP/STORE chỉ đọc (Backend vẫn ép 403). */
  readonly canWriteContext = computed(() => this.isMerchant());
  readonly canCreate = computed(() =>
    this.canWriteContext()
    && this.authorization.canAny([
      'CATEGORY_MANAGE', 'CATEGORY_CREATE', 'CATEGORY_MANAGEMENT',
    ]));
  /**
   * GROUP trang doanh nghiệp chưa chọn Merchant con: không gọi list
   * (Backend trả 400), hiện gợi ý chọn Merchant con thay vì bảng rỗng.
   */
  readonly needsChildMerchant = computed(() =>
    this.isGroup() && this.sourceTab() === 'MERCHANT' && !this.childMerchantId());
  /** GROUP trang hệ thống chưa chọn con: productCount null, hiện "—". */
  readonly productCountUnknown = computed(() =>
    this.isGroup() && this.sourceTab() === 'SYSTEM' && !this.childMerchantId());
  readonly nextStatus = computed<CategoryStatusValue>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);
  readonly selectedProductCount = computed(() => this.selectedProductIds().size);
  /** Bắt chọn đích thay thế khi còn Product (ACTIVE + INACTIVE). */
  readonly replacementRequired = computed(() => (this.preview()?.totalCount ?? 0) > 0);
  readonly canConfirmReplace = computed(() =>
    !this.saving()
    && !this.previewLoading()
    && this.preview() !== null
    && !this.replacementOptionsLoading()
    && !this.replacementOptionsError()
    && (!this.replacementRequired() || !!this.replacementId().trim()));

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly detailRequests = new Subject<DetailRequest | null>();
  private readonly childRequests = new Subject<CategoryWorkspaceRef | null>();
  private readonly copyProductRequests = new Subject<{
    workspace: CategoryWorkspaceRef;
    categoryId: string;
  } | null>();
  private readonly replaceDataRequests = new Subject<{
    workspace: CategoryWorkspaceRef;
    categoryId: string;
  } | null>();
  /** Hủy mutation đang chờ khi đổi context/lọc: không kẹt saving. */
  private readonly cancelMutations = new Subject<void>();
  private lastWorkspaceKey = '';

  constructor() {
    this.watchLoadRequests();
    this.watchDetailRequests();
    this.watchChildRequests();
    this.watchCopyProductRequests();
    this.watchReplaceDataRequests();
    // Đổi WorkingContext (kể cả F5 nạp lại quyền): reset toàn bộ trạng
    // thái trang rồi nạp lại theo context mới; chưa sẵn sàng thì dọn
    // dữ liệu cũ, không hiện Category của context trước.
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

  /** Tải danh sách; keepNotice giữ banner thành công sau khi lưu. */
  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  /**
   * Nguồn đã khóa theo route của từng trang sidebar riêng; giữ method
   * để caller cũ không vỡ nhưng không cho chuyển nguồn trong trang.
   */
  selectTab(source: CategorySource): void {
    if (source !== this.pageMode || this.sourceTab() === source) return;
    this.sourceTab.set(source);
    this.applyFilters();
  }

  submitSearch(): void {
    this.applyFilters();
  }

  selectStatus(status: '' | CategoryStatusValue): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  /** GROUP chọn Merchant con để lọc; rỗng = chưa chọn (không tự chọn). */
  selectChildMerchant(merchantId: string): void {
    if (this.childMerchantId() === merchantId) return;
    this.childMerchantId.set(merchantId);
    this.applyFilters();
  }

  retryChildMerchants(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'GROUP') this.childRequests.next(workspace);
  }

  /**
   * Đổi tab/lọc/Merchant con (guard 5.3.1): đóng modal, hủy nạp chi
   * tiết/đa trang và mutation đang chờ phía FE, reset page/error,
   * không kẹt saving. Hủy HTTP phía FE không hủy transaction Backend
   * nếu request đã tới nơi; danh sách nạp lại phản ánh trạng thái thật.
   */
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
    this.copyProductRequests.next(null);
    this.replaceDataRequests.next(null);
    this.editorOpen.set(false);
    this.copyOpen.set(false);
    this.replaceOpen.set(false);
    this.statusOpen.set(false);
    this.editing.set(null);
    this.copySource.set(null);
    this.replaceTarget.set(null);
    this.statusTarget.set(null);
    this.saving.set(false);
    this.detailLoading.set(false);
    this.copyProductsLoading.set(false);
    this.previewLoading.set(false);
    this.replacementOptionsLoading.set(false);
    this.formError.set('');
    this.copyError.set('');
    this.replaceError.set('');
    this.statusError.set('');
  }

  /**
   * Luồng tải danh sách: switchMap hủy request cũ nên response về
   * muộn không đổ dữ liệu của tab/lọc/context cũ; catchError trong
   * switchMap để một lỗi không giết luồng. Chụp tab/lọc/workspace tại
   * thời điểm phát request; keepNotice không bị tap() xóa banner.
   * GROUP trang doanh nghiệp chưa chọn Merchant con thì không gọi list.
   */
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
          status: this.statusFilter(),
          source: this.sourceTab(),
          merchantId: this.isGroup() ? this.childMerchantId() || undefined : undefined,
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!workspace || !this.authorization.ready() || this.needsChildMerchant()) {
          return of({
            page: null as MerchantCategoryPage<MerchantCategoryItem> | null,
            error: null as unknown,
            skipped: true,
          });
        }
        return this.api.list(workspace, request).pipe(
          map((page) => ({
            page: page as MerchantCategoryPage<MerchantCategoryItem> | null,
            error: null as unknown,
            skipped: false,
          })),
          catchError((error) => of({
            page: null as MerchantCategoryPage<MerchantCategoryItem> | null,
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
        if (error !== null) this.error.set(describeMerchantCategoryError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  /** Nạp Merchant con của GROUP đa trang; lỗi hiện kèm nút thử lại. */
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
          'Không tải được danh sách Chuỗi Kinh Doanh con. ' + describeMerchantCategoryError(error));
        return;
      }
      this.childMerchants.set(rows);
    });
  }

  /**
   * Nạp chi tiết mới nhất trước khi mở modal để expectedVersion đúng
   * và cờ Backend còn hiệu lực; switchMap hủy lần nạp trước, đổi
   * context/tab/lọc phát null để hủy hẳn.
   */
  private watchDetailRequests(): void {
    this.detailRequests.pipe(
      tap((request) => {
        this.detailLoading.set(request !== null);
        if (request !== null) this.error.set('');
      }),
      switchMap((request) => {
        if (request === null) return EMPTY;
        const merchantId = request.workspace.type === 'GROUP'
          ? this.childMerchantId() || undefined
          : undefined;
        return this.api.detail(request.workspace, request.categoryId, merchantId).pipe(
          map((item) => ({ request, item: item as MerchantCategoryItem | null, error: null as unknown })),
          catchError((error) => of({ request, item: null as MerchantCategoryItem | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ request, item, error }) => {
      this.detailLoading.set(false);
      if (error !== null || item === null) {
        this.error.set(describeMerchantCategoryError(error));
        return;
      }
      if (request.mode === 'edit') {
        this.editing.set(item);
        this.formCodeManuallyEdited = true;
        this.formCode = item.code;
        this.formName = item.name;
        this.formActivityCode = item.activityCode ?? '';
        this.formDescription = item.description ?? '';
        this.formSortOrder = item.sortOrder;
        this.formError.set('');
        this.editorOpen.set(true);
      } else if (request.mode === 'copy') {
        this.copySource.set(item);
        this.copyCodeManuallyEdited = false;
        this.copyName = item.name;
        // Gợi ý sẵn mã bản sao từ tên mẫu; tự sửa mã thì không ghi đè.
        this.copyCode = suggestCategoryCode(item.name);
        this.copyActivityCode = item.activityCode ?? '';
        this.copyDescription = item.description ?? '';
        this.copySortOrder = item.sortOrder;
        this.copyError.set('');
        this.selectedProductIds.set(new Set());
        this.copyProducts.set([]);
        this.copyOpen.set(true);
        this.copyProductRequests.next({
          workspace: request.workspace,
          categoryId: item.categoryId,
        });
      } else if (request.mode === 'replace') {
        this.replaceTarget.set(item);
        this.replacementId.set('');
        this.reason.set('');
        this.replaceError.set('');
        this.preview.set(null);
        this.replacementOptions.set([]);
        this.replaceOpen.set(true);
        this.replaceDataRequests.next({
          workspace: request.workspace,
          categoryId: item.categoryId,
        });
      } else {
        this.statusTarget.set(item);
        this.reason.set('');
        this.statusError.set('');
        this.statusOpen.set(true);
      }
    });
  }

  /**
   * Nạp đa trang sản phẩm của Category nguồn cho modal copy (guard
   * 5.3.2): collectAllPages dừng khi trang rỗng/đủ tổng, khử trùng
   * productId; nạp dở/lỗi thì khóa nút Lưu kèm nút thử lại, không
   * cho lưu với danh sách chọn thiếu.
   */
  private watchCopyProductRequests(): void {
    this.copyProductRequests.pipe(
      tap((request) => {
        this.copyProductsLoading.set(request !== null);
        if (request !== null) this.copyProductsError.set('');
      }),
      switchMap((request) => {
        if (request === null) return EMPTY;
        return collectAllPages(
          (page) => this.api.productsOfCategory(
            request.workspace, request.categoryId, page, 100)
            .pipe(map((result) => ({ rows: [...result.rows], total: result.total }))),
          (product) => product.productId,
        ).pipe(
          map((rows) => ({ rows: rows as readonly CategoryProductOption[] | null, error: null as unknown })),
          catchError((error) => of({ rows: null as readonly CategoryProductOption[] | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ rows, error }) => {
      this.copyProductsLoading.set(false);
      if (error !== null || rows === null) {
        this.copyProductsError.set(
          'Chưa nạp đủ sản phẩm của danh mục nguồn nên chưa lưu được. '
          + describeMerchantCategoryError(error));
        return;
      }
      this.copyProducts.set(rows);
    });
  }

  retryCopyProducts(): void {
    const workspace = this.workspace();
    const source = this.copySource();
    if (workspace && source) {
      this.copyProductRequests.next({ workspace, categoryId: source.categoryId });
    }
  }

  /**
   * Nạp xem trước + đích thay thế (SYSTEM ACTIVE dùng trực tiếp và
   * Category riêng ACTIVE của Merchant, khác nguồn) đa trang; lỗi
   * nạp đích khóa nút xác nhận kèm thử lại (guard 5.3.2).
   */
  private watchReplaceDataRequests(): void {
    this.replaceDataRequests.pipe(
      tap((request) => {
        this.previewLoading.set(request !== null);
        this.replacementOptionsLoading.set(request !== null);
        if (request !== null) {
          this.replaceError.set('');
          this.replacementOptionsError.set('');
        }
      }),
      switchMap((request) => {
        if (request === null) return EMPTY;
        const options = (source: CategorySource) => collectAllPages(
          (page) => this.api.list(request.workspace, {
            keyword: '',
            status: 'ACTIVE',
            source,
            page,
            size: 100,
          }).pipe(map((result) => ({ rows: [...result.rows], total: result.total }))),
          (item) => item.categoryId,
        );
        return this.api.replacementPreview(request.workspace, request.categoryId).pipe(
          switchMap((preview) => options('SYSTEM').pipe(
            switchMap((system) => options('MERCHANT').pipe(
              map((own) => ({
                preview: preview as CategoryReplacementPreview | null,
                rows: [...system, ...own]
                  .filter((item) => item.categoryId !== request.categoryId) as readonly MerchantCategoryItem[] | null,
                error: null as unknown,
              })),
            )),
          )),
          catchError((error) => of({
            preview: null as CategoryReplacementPreview | null,
            rows: null as readonly MerchantCategoryItem[] | null,
            error,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ preview, rows, error }) => {
      this.previewLoading.set(false);
      this.replacementOptionsLoading.set(false);
      if (error !== null || preview === null || rows === null) {
        this.replacementOptionsError.set(
          'Chưa nạp đủ dữ liệu thay thế nên chưa xác nhận được. '
          + describeMerchantCategoryError(error));
        return;
      }
      this.preview.set(preview);
      this.replacementOptions.set(rows);
    });
  }

  retryReplaceData(): void {
    const workspace = this.workspace();
    const target = this.replaceTarget();
    if (workspace && target) {
      this.replaceDataRequests.next({ workspace, categoryId: target.categoryId });
    }
  }

  /**
   * p-table lazy load (guard 5.3.3): chặn size <= 0 và bắn đúp khi
   * page/size chưa đổi; [first]="page() * size()" đồng bộ phân trang.
   */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (!Number.isFinite(size) || size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  /** Mở modal tạo mới: chỉ MERCHANT đủ quyền, mã không SYS_. */
  openCreate(): void {
    if (!this.canCreate() || this.saving() || this.detailLoading()) return;
    this.editing.set(null);
    this.formCodeManuallyEdited = false;
    this.formCode = '';
    this.formName = '';
    this.formActivityCode = '';
    this.formDescription = '';
    this.formSortOrder = 0;
    this.formError.set('');
    this.editorOpen.set(true);
  }

  /** Sửa metadata: chỉ khi cờ editable Backend cho phép. */
  openEdit(item: MerchantCategoryItem): void {
    const workspace = this.workspace();
    if (!workspace || !item.editable || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ workspace, categoryId: item.categoryId, mode: 'edit' });
  }

  /** Tùy chỉnh bản sao: chỉ khi cờ copyable (SYSTEM ACTIVE ở MERCHANT). */
  openCopy(item: MerchantCategoryItem): void {
    const workspace = this.workspace();
    if (!workspace || !item.copyable || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ workspace, categoryId: item.categoryId, mode: 'copy' });
  }

  /** Ngưng dùng & thay thế: Category riêng đang hoạt động, cờ statusEditable. */
  openReplace(item: MerchantCategoryItem): void {
    const workspace = this.workspace();
    if (!workspace || !item.statusEditable || item.status !== 'ACTIVE'
      || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ workspace, categoryId: item.categoryId, mode: 'replace' });
  }

  /** Kích hoạt lại Category riêng đã ngưng, cờ statusEditable. */
  openStatus(item: MerchantCategoryItem): void {
    const workspace = this.workspace();
    if (!workspace || !item.statusEditable || item.status === 'ACTIVE'
      || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ workspace, categoryId: item.categoryId, mode: 'status' });
  }

  /** Người dùng tự gõ mã: từ đây gợi ý từ tên không ghi đè mã nữa. */
  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  onCopyCodeInput(): void {
    this.copyCodeManuallyEdited = true;
  }

  /**
   * Hoàn thành nhập tên (rời ô tên) khi tạo mới/Sao chép: tự gợi ý
   * mã từ tên, trừ khi người dùng đã tự sửa mã.
   */
  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formCode = suggestCategoryCode(this.formName);
  }

  onCopyNameBlur(): void {
    if (this.copyCodeManuallyEdited) return;
    this.copyCode = suggestCategoryCode(this.copyName);
  }

  onEditorVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.editorOpen.set(visible);
  }

  onCopyVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    if (!visible) this.copyProductRequests.next(null);
    this.copyOpen.set(visible);
  }

  onReplaceVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    if (!visible) this.replaceDataRequests.next(null);
    this.replaceOpen.set(visible);
  }

  onStatusVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.statusOpen.set(visible);
  }

  toggleProduct(productId: string, checked: boolean): void {
    const next = new Set(this.selectedProductIds());
    if (checked) next.add(productId);
    else next.delete(productId);
    this.selectedProductIds.set(next);
  }

  isProductSelected(productId: string): boolean {
    return this.selectedProductIds().has(productId);
  }

  /** Lưu modal tạo/sửa; lỗi giữ nguyên modal và dữ liệu đã nhập. */
  save(): void {
    const workspace = this.workspace();
    if (!workspace || !this.canWriteContext() || this.saving()) return;
    const editing = this.editing();
    const invalid = validateMerchantCategoryForm({
      creating: editing === null,
      code: this.formCode,
      name: this.formName,
      activityCode: this.formActivityCode,
      sortOrder: this.formSortOrder,
    });
    if (invalid) {
      this.formError.set(invalid);
      return;
    }
    const payload = {
      code: editing ? editing.code : this.formCode.trim().toUpperCase(),
      activityCode: this.formActivityCode.trim(),
      name: this.formName.trim(),
      description: this.formDescription.trim(),
      sortOrder: this.formSortOrder ?? 0,
      ...(editing ? { expectedVersion: editing.version } : {}),
    };
    const request: Observable<MerchantCategoryItem> = editing
      ? this.api.update(workspace, editing.categoryId, payload)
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
          ? 'Đã lưu danh mục ' + item.name + ' (' + item.code + ').'
          : 'Đã tạo danh mục ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: (e) => this.formError.set(describeMerchantCategoryError(e)),
    });
  }

  /**
   * Xác nhận tùy chỉnh bản sao: mã mới không SYS_, chỉ chuyển sản
   * phẩm đã chọn; nạp sản phẩm chưa đủ thì khóa lưu (guard 5.3.2).
   */
  confirmCopy(): void {
    const workspace = this.workspace();
    const source = this.copySource();
    if (!workspace || !source || !source.copyable || this.saving()
      || this.copyProductsLoading() || this.copyProductsError()) return;
    const invalid = validateMerchantCategoryForm({
      creating: true,
      code: this.copyCode,
      name: this.copyName,
      activityCode: this.copyActivityCode,
      sortOrder: this.copySortOrder,
    });
    if (invalid) {
      this.copyError.set(invalid);
      return;
    }
    const payload: CategoryCopyCustomizePayload = {
      code: this.copyCode.trim().toUpperCase(),
      name: this.copyName.trim(),
      description: this.copyDescription.trim(),
      activityCode: this.copyActivityCode.trim(),
      sortOrder: this.copySortOrder ?? 0,
      productIds: [...this.selectedProductIds()],
    };
    this.saving.set(true);
    this.copyError.set('');
    this.api.copyCustomize(workspace, source.categoryId, payload).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (item) => {
        this.copyOpen.set(false);
        this.copySource.set(null);
        this.notice.set(
          'Đã Sao chép thành danh mục ' + item.name + ' (' + item.code + '), chuyển '
          + (item.movedProductCount ?? 0) + ' sản phẩm. Danh mục hệ thống gốc không đổi.');
        this.load(true);
      },
      error: (e) => this.copyError.set(describeMerchantCategoryError(e)),
    });
  }

  /**
   * Xác nhận ngưng + thay thế: totalCount > 0 bắt chọn đích ACTIVE;
   * replacementCategoryId trim, rỗng gửi undefined (guard 5.3.5).
   */
  confirmReplace(): void {
    const workspace = this.workspace();
    const target = this.replaceTarget();
    if (!workspace || !target || !this.canConfirmReplace()) return;
    const invalidReason = validateMerchantCategoryReason(this.reason());
    if (invalidReason) {
      this.replaceError.set(invalidReason);
      return;
    }
    if (this.replacementRequired() && !this.replacementId().trim()) {
      this.replaceError.set(
        'Danh mục còn ' + (this.preview()?.totalCount ?? 0)
        + ' sản phẩm nên bắt buộc chọn danh mục thay thế đang hoạt động.');
      return;
    }
    this.saving.set(true);
    this.replaceError.set('');
    this.api.replaceAndInactivate(
      workspace,
      target.categoryId,
      this.replacementId().trim() || '',
      target.version,
      this.reason(),
    ).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (moved) => {
        this.replaceOpen.set(false);
        this.replaceTarget.set(null);
        this.notice.set(
          'Đã ngưng danh mục ' + target.name + ' và chuyển ' + moved + ' sản phẩm.');
        this.load(true);
      },
      error: (e) => this.replaceError.set(describeMerchantCategoryError(e)),
    });
  }

  /** Kích hoạt lại với reason tùy chọn; lỗi giữ nguyên modal. */
  confirmStatus(): void {
    const workspace = this.workspace();
    const target = this.statusTarget();
    if (!workspace || !target || this.saving()) return;
    const invalidReason = validateMerchantCategoryReason(this.reason());
    if (invalidReason) {
      this.statusError.set(invalidReason);
      return;
    }
    const nextStatus = this.nextStatus();
    const reason = this.reason().trim();
    this.saving.set(true);
    this.statusError.set('');
    this.api.changeStatus(workspace, target.categoryId, {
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
        this.notice.set('Đã kích hoạt danh mục ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: (e) => this.statusError.set(describeMerchantCategoryError(e)),
    });
  }
}
