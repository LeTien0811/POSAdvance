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
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  ImageUploadHandler,
  ImageUploaderComponent,
  ImageUploaderValue,
  productImageThumbnailUrl,
} from '@pos-advance/shared';
import {
  EMPTY,
  Observable,
  Subject,
  catchError,
  finalize,
  forkJoin,
  map,
  of,
  switchMap,
  takeUntil,
  tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { WorkspaceTarget } from '../../../../../../core/authorization/authorization.model';
import { StoreContextService } from '../../../../../../core/services/merchants/store-context.service';
import {
  MerchantProductAccess,
  MerchantProductCapability,
  MerchantProductCategoryOption,
  MerchantProductContextType,
  MerchantProductDetail,
  MerchantProductItem,
  MerchantProductKind,
  MerchantProductMode,
  MerchantProductTemplate,
  MerchantProductUnit,
  MerchantProductUomOption,
  MerchantProductVatOption,
  MerchantProductWorkspaceRef,
  MerchantProductsApi,
  MerchantStoreSetting,
  PRODUCT_ADOPT_PERMISSIONS,
  PRODUCT_CREATE_PERMISSIONS,
  PRODUCT_KIND_LABELS,
  PRODUCT_KIND_OPTIONS,
  PRODUCT_MANAGE_PERMISSIONS,
  PRODUCT_READ_PERMISSIONS,
  PRODUCT_TEMPLATE_READ_PERMISSIONS,
  STORE_SELLING_READ_PERMISSIONS,
  STORE_SELLING_WRITE_PERMISSIONS,
  collectAllPages,
  describeMerchantProductError,
  generateInternalBarcode,
  generateMerchantProductSku,
  imageActionFor,
  missingAdoptFields,
  uomSourceLabel,
  validateMerchantProductForm,
  validateMerchantProductUnit,
} from './merchant-products.api';

/** Nhãn trạng thái chỉ chữ xanh/đỏ, không badge nền. */
export function merchantProductStatusLabel(status: string): string {
  return status === 'ACTIVE' ? 'Đang hoạt động' : 'Đã ngưng';
}

/** Nhãn tiếng Việt của nhóm hoạt động kinh doanh cho hint capability. */
export function capabilityActivityLabels(
  codes: readonly string[],
): readonly string[] {
  const labels: string[] = [];
  for (const code of codes) {
    const label = ['SALES', 'RETAIL', 'GOODS', 'OPERATIONS'].includes(code)
      ? 'bán Hàng hóa'
      : ['SERVICE', 'RENTAL'].includes(code)
        ? 'cung cấp Dịch vụ'
        : code === 'OTHER' ? 'hoạt động khác' : code;
    if (!labels.includes(label)) labels.push(label);
  }
  return labels;
}

export interface MerchantProductContextAccess {
  readonly readOnlyCatalog: boolean;
  readonly canCreate: boolean;
  readonly canAdopt: boolean;
  readonly canManageCatalog: boolean;
  readonly canWriteStoreSetting: boolean;
}

/**
 * Ma trận ba ngữ cảnh: Hệ Thống Kinh Doanh chỉ đọc lọc Chuỗi con;
 * Chuỗi Kinh Doanh ghi catalog + cài đặt Điểm thuộc mình; Điểm Kinh
 * Doanh chỉ đọc catalog kế thừa và chỉnh cài đặt của chính mình.
 */
export function merchantProductContextAccess(
  type: MerchantProductContextType | null,
  access: MerchantProductAccess,
): MerchantProductContextAccess {
  return {
    readOnlyCatalog: type !== 'MERCHANT',
    canCreate: type === 'MERCHANT' && access.canCreate,
    canAdopt: type === 'MERCHANT' && access.canAdopt,
    canManageCatalog: type === 'MERCHANT' && access.canManage,
    canWriteStoreSetting:
      (type === 'MERCHANT' || type === 'STORE')
      && access.canStoreSellingWrite,
  };
}

/** Banner hướng dẫn theo ngữ cảnh, thuật ngữ người dùng thuần Việt. */
export function merchantProductContextBanner(
  type: MerchantProductContextType | null,
  mode: MerchantProductMode,
): string {
  if (type === 'GROUP') {
    return 'Bạn đang ở Hệ Thống Kinh Doanh nên chỉ xem được dữ liệu. '
      + 'Hãy chọn Chuỗi Kinh Doanh con để lọc; muốn tạo, sửa hoặc nhận '
      + 'Sản phẩm mẫu, hãy chuyển sang Chuỗi Kinh Doanh tương ứng.';
  }
  if (type === null) {
    return 'Chưa xác định được nơi làm việc. Hãy chọn Hệ Thống Kinh Doanh, '
      + 'Chuỗi Kinh Doanh hoặc Điểm Kinh Doanh ở thanh điều hướng. '
      + 'Chỉ Chuỗi Kinh Doanh mới tạo, sửa và ngưng sản phẩm.';
  }
  if (type === 'STORE') {
    return mode === 'store-selling'
      ? 'Bạn đang ở Điểm Kinh Doanh: chỉ chỉnh cài đặt bán của chính '
        + 'điểm này, không chạm được Điểm Kinh Doanh khác.'
      : 'Bạn đang ở Điểm Kinh Doanh nên chỉ xem catalog kế thừa từ '
        + 'Chuỗi Kinh Doanh. Tạo, sửa sản phẩm thực hiện ở Chuỗi Kinh '
        + 'Doanh; tại điểm này bạn chỉnh được cài đặt bán của chính mình.';
  }
  return '';
}

interface UnitDraft {
  code: string;
  name: string;
  factor: number | null;
  barcode: string;
  defaultSelling: boolean;
  defaultPurchasing: boolean;
  version: number;
  isBase: boolean;
  status: string;
  referencedByOrders: boolean;
  allowFractional: boolean;
}

interface StoreSettingDraft {
  sellingEnabled: boolean;
  posVisible: boolean;
  displayOrder: number | null;
  localNote: string;
  version: number;
}

/**
 * Trang sản phẩm Merchant Portal (Đợt 3B Commit 4) dùng chung cho
 * ba route sidebar theo route data merchantProductMode: danh sách
 * sản phẩm, thư viện Sản phẩm mẫu nhận một bước, cài đặt tại Điểm
 * Kinh Doanh. Form tạo/sửa gắn app-image-uploader miền Chuỗi Kinh
 * Doanh khóa lưu khi đang upload; ảnh mẫu kế thừa read-only; đa
 * đơn vị Mức 2 ẩn khi Dịch vụ; khóa trường theo cờ Backend khi đã
 * phát sinh giao dịch kèm lý do tiếng Việt; expectedVersion mọi
 * mutation. Guard: Subject+switchMap hủy request cũ, một computed
 * contextType+contextId gắn WORKSPACE_CONTEXT_TARGET ở tầng API,
 * đổi workspace đóng modal/hủy fetch đa trang/reset, onLazyLoad
 * chống bắn đúp, keepNotice sau lưu, collectAllPages danh mục chọn.
 */
@Component({
  selector: 'app-merchant-products',
  standalone: true,
  imports: [
    FormsModule, TableModule, DialogModule, ImageUploaderComponent, RouterLink,
  ],
  templateUrl: './merchant-products.page.html',
  styleUrls: ['./merchant-products.page.css'],
})
export class MerchantProductsPage {
  private readonly route = inject(ActivatedRoute, { optional: true });
  readonly mode: MerchantProductMode =
    this.route?.snapshot.data['merchantProductMode'] === 'templates'
      ? 'templates'
      : this.route?.snapshot.data['merchantProductMode'] === 'store-selling'
        ? 'store-selling'
        : 'list';
  private readonly api = inject(MerchantProductsApi);
  private readonly authorization = inject(AuthorizationFacade);
  private readonly storeContext = inject(StoreContextService);
  private readonly destroyRef = inject(DestroyRef);

  readonly kindOptions = PRODUCT_KIND_OPTIONS;
  readonly kindLabels = PRODUCT_KIND_LABELS;
  readonly uomSourceLabel = uomSourceLabel;
  readonly missingAdoptFields = missingAdoptFields;
  readonly statusLabel = merchantProductStatusLabel;

  readonly rows = signal<readonly MerchantProductItem[]>([]);
  readonly templates = signal<readonly MerchantProductTemplate[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly statusFilter = signal('');
  readonly kindFilter = signal('');
  readonly categoryFilter = signal('');
  searchText = '';

  readonly childMerchantId = signal('');
  readonly childMerchants = signal<readonly WorkspaceTarget[]>([]);
  readonly childStores = signal<readonly WorkspaceTarget[]>([]);
  readonly childLoading = signal(false);
  readonly childError = signal('');
  readonly selectedStoreId = signal('');

  readonly categoryOptions = signal<readonly MerchantProductCategoryOption[]>([]);
  readonly uomOptions = signal<readonly MerchantProductUomOption[]>([]);
  readonly vatOptions = signal<readonly MerchantProductVatOption[]>([]);
  readonly optionsLoading = signal(false);
  readonly optionsError = signal('');
  readonly capability = signal<MerchantProductCapability | null>(null);
  readonly capabilityError = signal('');

  readonly formOpen = signal(false);
  readonly formMode = signal<'create' | 'edit' | 'adopt'>('create');
  readonly editing = signal<MerchantProductDetail | null>(null);
  readonly adoptTemplate = signal<MerchantProductTemplate | null>(null);
  readonly statusOpen = signal(false);
  readonly statusTarget = signal<MerchantProductDetail | null>(null);
  readonly unitsOpen = signal(false);
  readonly unitsProduct = signal<MerchantProductDetail | null>(null);
  readonly unitDrafts = signal<readonly UnitDraft[]>([]);
  readonly unitStatusTarget = signal<UnitDraft | null>(null);
  readonly saving = signal(false);
  readonly detailLoading = signal(false);
  readonly uploading = signal(false);
  readonly imageValue = signal<ImageUploaderValue | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly unitsError = signal('');
  readonly reason = signal('');

  formName = '';
  formDescription = '';
  formSku = '';
  formBarcode = '';
  formCategoryId = '';
  formBaseUomCode = '';
  formVatCode = '';
  formKind: MerchantProductKind | '' = '';
  formTrackInventory = true;
  formLotTracked = false;
  formPickingPolicy: '' | 'FEFO' | 'FIFO' = '';
  formTurnoverActivity: '' | 'DISTRIBUTION_GOODS' = '';

  newUnitCode = '';
  newUnitFactor: number | null = null;
  newUnitBarcode = '';
  newUnitDefaultSelling = false;
  newUnitDefaultPurchasing = false;
  replacementSellingCode = '';
  replacementPurchasingCode = '';

  private readonly settingDrafts = new Map<string, StoreSettingDraft>();
  readonly savingSettingId = signal('');

  /** Một computed contextType + contextId duy nhất của trang. */
  readonly workspace = computed<MerchantProductWorkspaceRef | null>(() => {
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
  }, {
    // workingContext() có thể được ghi object mới cùng type/id khi
    // làm mới quyền; so sánh theo type/id để effect trang và binding
    // contextKey của uploader không chạy lại vô ích mỗi lần render.
    equal: (a, b) => a?.type === b?.type && a?.id === b?.id,
  });
  readonly isGroup = computed(() => this.workspace()?.type === 'GROUP');
  readonly isMerchant = computed(() => this.workspace()?.type === 'MERCHANT');
  readonly isStore = computed(() => this.workspace()?.type === 'STORE');
  readonly banner = computed(() => {
    const base = merchantProductContextBanner(
      this.workspace()?.type ?? null, this.mode);
    return base || this.disabledReason();
  });
  readonly access = computed<MerchantProductAccess>(() => ({
    canRead: this.authorization.canAny([...PRODUCT_READ_PERMISSIONS]),
    canCreate: this.authorization.canAny([...PRODUCT_CREATE_PERMISSIONS]),
    canAdopt: this.authorization.canAny([...PRODUCT_ADOPT_PERMISSIONS]),
    canManage: this.authorization.canAny([...PRODUCT_MANAGE_PERMISSIONS]),
    canStoreSellingRead:
      this.authorization.canAny([...STORE_SELLING_READ_PERMISSIONS]),
    canStoreSellingWrite:
      this.authorization.canAny([...STORE_SELLING_WRITE_PERMISSIONS]),
  }));
  readonly contextAccess = computed(() =>
    merchantProductContextAccess(this.workspace()?.type ?? null, this.access()));
  readonly canCreate = computed(() => this.contextAccess().canCreate);
  readonly canAdopt = computed(() => this.contextAccess().canAdopt);
  readonly canManageCatalog = computed(() =>
    this.contextAccess().canManageCatalog);
  readonly disabledReason = computed(() => {
    const type = this.workspace()?.type ?? null;
    if (type === null) return 'Chưa chọn nơi làm việc';
    if (type === 'GROUP') {
      return 'Đang ở Hệ Thống Kinh Doanh (chỉ xem). Chuyển sang Chuỗi Kinh Doanh để tạo, sửa, ngưng sản phẩm.';
    }
    if (type === 'STORE') {
      return 'Đang ở Điểm Kinh Doanh (chỉ xem catalog). Tạo, sửa sản phẩm ở Chuỗi Kinh Doanh.';
    }
    if (!this.access().canManage && !this.access().canCreate) {
      return 'Tài khoản chưa được cấp quyền quản lý sản phẩm của Chuỗi Kinh Doanh này.';
    }
    return '';
  });
  readonly canWriteStoreSetting = computed(() =>
    this.contextAccess().canWriteStoreSetting);
  readonly canReadTemplates = computed(() =>
    this.authorization.canAny([...PRODUCT_TEMPLATE_READ_PERMISSIONS]));

  readonly needsChildMerchant = computed(() =>
    this.isGroup() && this.mode !== 'templates' && !this.childMerchantId());
  readonly storeOptions = computed<readonly { id: string; name: string }[]>(() => {
    const workspace = this.workspace();
    if (!workspace) return [];
    if (workspace.type === 'STORE') {
      return [{ id: workspace.id, name: this.storeContext.currentStoreName() || 'Điểm Kinh Doanh hiện tại' }];
    }
    if (workspace.type === 'MERCHANT') {
      return this.storeContext.stores().map((store) => ({
        id: store.storeId,
        name: store.storeName,
      }));
    }
    return this.childStores()
      .filter((store) => store.merchantId === this.childMerchantId())
      .map((store) => ({ id: store.id, name: store.name }));
  });
  readonly needsStore = computed(() =>
    this.mode === 'store-selling' && !this.selectedStoreId());
  // Method (không computed): formKind là field thường của form,
  // computed sẽ cache và không thấy lần đổi loại sản phẩm.
  formLocked(): boolean {
    return this.saving() || this.uploading() || this.optionsLoading()
      || !!this.optionsError() || this.capabilityBlocksSave();
  }
  /**
   * Đã biết chắc loại đang chọn không thuộc hoạt động của Chuỗi
   * (tạo mới/nhận mẫu) thì khóa lưu; chưa nạp được capability thì
   * không khóa cứng, Backend vẫn là chốt cuối khi submit.
   */
  capabilityBlocksSave(): boolean {
    const capability = this.capability();
    if (!capability || this.formMode() === 'edit') return false;
    if (!capability.configured) return true;
    return !!this.formKind
      && !capability.allowedKinds.includes(this.formKind);
  }
  capabilityHint(): string {
    const capability = this.capability();
    if (!capability || this.formMode() === 'edit') return '';
    const activities = capabilityActivityLabels(
      capability.activityGroupCodes);
    const current = activities.length
      ? 'Chuỗi Kinh Doanh hiện có hoạt động: ' + activities.join(', ') + '. '
      : '';
    if (!capability.configured) {
      return current + 'Chuỗi Kinh Doanh chưa cấu hình hoạt động bán '
        + 'Hàng hóa hoặc cung cấp Dịch vụ nên chưa tạo/nhận sản phẩm '
        + 'được. Bổ sung hoạt động kinh doanh trong cấu hình Chuỗi '
        + 'Kinh Doanh rồi thử lại.';
    }
    if (this.formKind
      && !capability.allowedKinds.includes(this.formKind)) {
      return current + 'Loại sản phẩm đang chọn chưa thuộc hoạt động '
        + 'của Chuỗi Kinh Doanh. Bổ sung hoạt động kinh doanh tương '
        + 'ứng (bán Hàng hóa hoặc cung cấp Dịch vụ) trong cấu hình '
        + 'Chuỗi Kinh Doanh, hoặc chọn loại sản phẩm được phép.';
    }
    if (capability.allowedKinds.length === 1) {
      return current + 'Chỉ loại sản phẩm được phép mới chọn được; '
        + 'muốn tạo loại còn lại, hãy bổ sung hoạt động kinh doanh '
        + 'tương ứng trong cấu hình Chuỗi Kinh Doanh.';
    }
    return '';
  }
  readonly baseUomLocked = computed(() =>
    this.formMode() === 'edit' && !!this.editing()?.baseUomLocked);
  readonly kindLocked = computed(() =>
    this.formMode() === 'edit' && !!this.editing()?.productKindLocked);
  readonly showMultiUnit = computed(() =>
    !!this.unitsProduct() && this.unitsProduct()?.productKind !== 'SERVICE');
  readonly addableUomOptions = computed(() => {
    const existing = new Set(
      this.unitDrafts().map((unit) => unit.code.toUpperCase()));
    return this.uomOptions().filter(
      (unit) => !existing.has(unit.code.toUpperCase()));
  });
  readonly baseAllowFractional = computed(() => {
    const base = this.unitDrafts().find((unit) => unit.isBase);
    if (base) return base.allowFractional;
    const code = this.unitsProduct()?.baseUomCode ?? '';
    return this.uomOptions().find((unit) => unit.code === code)
      ?.allowFractional ?? true;
  });

  /** Handler upload ảnh miền Chuỗi Kinh Doanh cho uploader. */
  readonly imageUploadHandler: ImageUploadHandler = (file, idempotencyKey) => {
    const workspace = this.workspace();
    if (!workspace) {
      return new Observable<ImageUploaderValue>((subscriber) => {
        subscriber.error(new Error('Chưa xác định được Chuỗi Kinh Doanh.'));
      });
    }
    return this.api.uploadImage(workspace, file, idempotencyKey);
  };

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly childRequests = new Subject<MerchantProductWorkspaceRef | null>();
  private readonly optionsRequests = new Subject<MerchantProductWorkspaceRef | null>();
  private readonly capabilityRequests =
    new Subject<MerchantProductWorkspaceRef | null>();
  private readonly detailRequests = new Subject<{
    workspace: MerchantProductWorkspaceRef;
    productId: string;
    purpose: 'edit' | 'status' | 'units';
  } | null>();
  private readonly cancelMutations = new Subject<void>();
  private lastWorkspaceKey = '';

  constructor() {
    this.watchLoadRequests();
    this.watchChildRequests();
    this.watchOptionsRequests();
    this.watchCapabilityRequests();
    this.watchDetailRequests();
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
        if (workspace.type === 'STORE') this.selectedStoreId.set(workspace.id);
        this.optionsRequests.next(workspace);
        this.load();
      });
    });
  }

  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  submitSearch(): void {
    this.applyFilters();
  }

  selectStatus(status: string): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectKind(kind: string): void {
    if (this.kindFilter() === kind) return;
    this.kindFilter.set(kind);
    this.applyFilters();
  }

  selectCategory(categoryId: string): void {
    if (this.categoryFilter() === categoryId) return;
    this.categoryFilter.set(categoryId);
    this.applyFilters();
  }

  selectChildMerchant(merchantId: string): void {
    if (this.childMerchantId() === merchantId) return;
    this.childMerchantId.set(merchantId);
    this.selectedStoreId.set('');
    const workspace = this.workspace();
    if (workspace) this.optionsRequests.next(workspace);
    this.applyFilters();
  }

  selectStore(storeId: string): void {
    if (this.selectedStoreId() === storeId) return;
    this.selectedStoreId.set(storeId);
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

  /** p-table lazy: chặn size <= 0 và bắn đúp cùng page/size. */
  onLazyLoad(event: TableLazyLoadEvent): void {
    const size = event.rows ?? this.size();
    if (!Number.isFinite(size) || size <= 0) return;
    const page = Math.floor((event.first ?? 0) / size);
    if (page === this.page() && size === this.size()) return;
    this.page.set(page);
    this.size.set(size);
    this.load();
  }

  thumbnail(item: { imageUrl: string | null }): string | null {
    return item.imageUrl ? productImageThumbnailUrl(item.imageUrl, 96, 96) : null;
  }

  openCreate(): void {
    if (!this.canCreate() || this.saving() || this.detailLoading()) return;
    this.formMode.set('create');
    this.editing.set(null);
    this.adoptTemplate.set(null);
    this.resetForm();
    this.formOpen.set(true);
    this.loadCapability();
  }

  openEdit(item: MerchantProductItem): void {
    this.requestDetail(item.productId, 'edit');
  }

  openStatus(item: MerchantProductItem): void {
    this.requestDetail(item.productId, 'status');
  }

  openUnits(item: MerchantProductItem): void {
    if (item.productKind === 'SERVICE') return;
    this.requestDetail(item.productId, 'units');
  }

  /** Nhận mẫu một bước: pre-fill, trường thiếu để trống bắt khai. */
  openAdopt(template: MerchantProductTemplate): void {
    if (!this.canAdopt() || template.alreadyAdopted || this.saving()) return;
    this.formMode.set('adopt');
    this.editing.set(null);
    this.adoptTemplate.set(template);
    this.resetForm();
    this.formName = template.name;
    this.formDescription = template.description ?? '';
    this.formCategoryId = template.categoryId ?? '';
    this.formBaseUomCode = template.baseUomCode ?? '';
    this.formVatCode = template.vatClassificationCode ?? '';
    this.formKind = template.productKind === 'SERVICE'
      ? 'SERVICE'
      : template.productKind === 'GOODS' ? 'GOODS' : '';
    this.formTrackInventory = this.formKind !== 'SERVICE';
    // Ảnh kế thừa read-only: publicId null, gửi KEEP khi lưu.
    this.imageValue.set(template.imageUrl
      ? { publicId: null, secureUrl: template.imageUrl } : null);
    this.formOpen.set(true);
    this.loadCapability();
  }

  /** Loại sản phẩm có được phép theo capability đã nạp không. */
  kindAllowed(kind: MerchantProductKind): boolean {
    const capability = this.capability();
    return !capability || this.formMode() === 'edit'
      || capability.allowedKinds.includes(kind);
  }

  private loadCapability(): void {
    const workspace = this.workspace();
    if (workspace?.type === 'MERCHANT') {
      this.capabilityRequests.next(workspace);
    }
  }

  onImageValueChange(value: ImageUploaderValue | null): void {
    this.imageValue.set(value);
  }

  onUploadingChange(uploading: boolean): void {
    this.uploading.set(uploading);
  }

  onKindChange(kind: MerchantProductKind | ''): void {
    this.formKind = kind;
    if (kind === 'SERVICE') {
      this.setNewInventoryMode('NONE');
      this.formTurnoverActivity = '';
    }
  }

  closeForm(): void {
    // PrimeNG dialog có thể emit visibleChange=false trong change
    // detection; không ghi signal khi dialog đã đóng (NG0101).
    if (!this.formOpen() || this.saving() || this.uploading()) return;
    this.formOpen.set(false);
  }

  generateSku(): void {
    this.formSku = generateMerchantProductSku(this.formName);
  }

  generateBarcode(): void {
    this.formBarcode = generateInternalBarcode();
  }

  newInventoryMode(): 'NONE' | 'QUANTITY' | 'LOT' {
    return this.formLotTracked ? 'LOT' : this.formTrackInventory ? 'QUANTITY' : 'NONE';
  }

  setNewInventoryMode(mode: 'NONE' | 'QUANTITY' | 'LOT'): void {
    this.formTrackInventory = mode !== 'NONE';
    this.formLotTracked = mode === 'LOT';
    if (!this.formLotTracked) this.formPickingPolicy = '';
  }

  submitForm(): void {
    const workspace = this.workspace();
    if (!workspace || this.formLocked()) return;
    const validation = validateMerchantProductForm({
      name: this.formName,
      sku: this.formSku,
      barcode: this.formBarcode,
      categoryId: this.formCategoryId,
      baseUomCode: this.formBaseUomCode,
      vatClassificationCode: this.formVatCode,
      productKind: this.formKind,
      reason: this.reason(),
    });
    if (validation) {
      this.formError.set(validation);
      return;
    }
    const kind = this.formKind as MerchantProductKind;
    const common = {
      name: this.formName.trim(),
      description: this.formDescription.trim() || null,
      sku: this.formSku.trim() || (this.formMode() === 'edit' ? '' : null),
      barcode: this.formBarcode.trim() || null,
      categoryId: this.formCategoryId,
      baseUomCode: this.formBaseUomCode.trim(),
      vatClassificationCode: this.formVatCode,
      productKind: kind,
      trackInventory: kind === 'SERVICE' ? false : this.formTrackInventory,
      reason: this.reason().trim() || undefined,
    };
    const image = this.imageValue();
    const mode = this.formMode();
    let request: Observable<MerchantProductItem>;
    if (mode === 'adopt') {
      const template = this.adoptTemplate();
      if (!template || !this.canAdopt()) return;
      request = this.api.adopt(workspace, {
        ...common,
        templateId: template.templateId,
        imageAction: image ? 'KEEP' : 'REMOVE',
        imagePublicId: null,
        imageSecureUrl: image?.secureUrl ?? null,
      });
    } else if (mode === 'edit') {
      const editing = this.editing();
      if (!editing || !this.canManageCatalog()) return;
      request = this.api.update(workspace, editing.productId, {
        ...common,
        sku: this.formSku.trim(),
        imageAction: imageActionFor(image, 'edit'),
        imagePublicId: image?.publicId ?? null,
        imageSecureUrl: image?.secureUrl ?? null,
        expectedVersion: editing.version,
      });
    } else {
      if (!this.canCreate()) return;
      if (kind !== 'SERVICE' && this.formLotTracked && !this.formPickingPolicy) {
        this.formError.set('Chọn cách xuất lô trước khi lưu.');
        return;
      }
      request = this.api.create(workspace, {
        ...common,
        ...(kind !== 'SERVICE' && this.formLotTracked && this.formPickingPolicy ? {
          trackInventory: true,
          inventoryTrackingMode: 'LOT_TRACKED' as const,
          pickingPolicy: this.formPickingPolicy,
        } : {}),
        ...(kind === 'GOODS' && this.formTurnoverActivity === 'DISTRIBUTION_GOODS'
          ? { turnoverActivityCode: this.formTurnoverActivity } : {}),
        imageAction: imageActionFor(image, 'create') === 'ATTACH'
          ? 'ATTACH' : 'REMOVE',
        imagePublicId: image?.publicId ?? null,
        imageSecureUrl: image?.secureUrl ?? null,
      });
    }
    this.saving.set(true);
    this.formError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.saving.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (saved) => {
        this.formOpen.set(false);
        this.notice.set(mode === 'adopt'
          ? 'Đã nhận Sản phẩm mẫu thành sản phẩm "' + saved.name
            + '". Sản phẩm chưa có tồn kho và chưa cấu hình giá.'
          : 'Đã lưu sản phẩm "' + saved.name + '".');
        this.load(true);
      },
      error: (error: unknown) => {
        this.formError.set(describeMerchantProductError(error));
      },
    });
  }

  submitStatus(): void {
    const workspace = this.workspace();
    const target = this.statusTarget();
    if (!workspace || !target || this.saving() || !this.canManageCatalog()) {
      return;
    }
    if (this.reason().trim().length > 500) {
      this.statusError.set('Lý do tối đa 500 ký tự.');
      return;
    }
    const nextStatus = target.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    this.saving.set(true);
    this.statusError.set('');
    this.api.changeStatus(workspace, target.productId, {
      status: nextStatus,
      expectedVersion: target.version,
      reason: this.reason().trim() || undefined,
    }).pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.saving.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (result) => {
        this.statusOpen.set(false);
        this.notice.set(
          (nextStatus === 'ACTIVE'
            ? 'Đã kích hoạt lại sản phẩm "' + target.name + '".'
            : 'Đã ngưng sản phẩm "' + target.name + '".')
          + (result.stockWarning ? ' ' + result.stockWarning : ''));
        this.load(true);
      },
      error: (error: unknown) => {
        this.statusError.set(describeMerchantProductError(error));
      },
    });
  }

  closeUnits(): void {
    if (!this.unitsOpen() || this.saving()) return;
    this.unitsOpen.set(false);
    this.unitStatusTarget.set(null);
  }

  submitNewUnit(): void {
    const workspace = this.workspace();
    const product = this.unitsProduct();
    if (!workspace || !product || this.saving() || !this.canManageCatalog()) {
      return;
    }
    const validation = validateMerchantProductUnit({
      uomCode: this.newUnitCode,
      conversionFactor: this.newUnitFactor,
      barcode: this.newUnitBarcode,
      baseAllowFractional: this.baseAllowFractional(),
      isBase: false,
    });
    if (validation) {
      this.unitsError.set(validation);
      return;
    }
    this.saving.set(true);
    this.unitsError.set('');
    this.api.createUnit(workspace, product.productId, {
      uomCode: this.newUnitCode.trim(),
      conversionFactor: this.newUnitFactor as number,
      barcode: this.newUnitBarcode.trim() || null,
      isDefaultSelling: this.newUnitDefaultSelling,
      isDefaultPurchasing: this.newUnitDefaultPurchasing,
      expectedVersion: product.version,
      reason: this.reason().trim() || undefined,
    }).pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.saving.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.newUnitCode = '';
        this.newUnitFactor = null;
        this.newUnitBarcode = '';
        this.newUnitDefaultSelling = false;
        this.newUnitDefaultPurchasing = false;
        this.notice.set('Đã thêm đơn vị phụ cho sản phẩm "' + product.name + '".');
        this.refreshUnits(product.productId);
        this.load(true);
      },
      error: (error: unknown) => {
        this.unitsError.set(describeMerchantProductError(error));
      },
    });
  }

  submitUnitRow(draft: UnitDraft): void {
    const workspace = this.workspace();
    const product = this.unitsProduct();
    if (!workspace || !product || this.saving() || !this.canManageCatalog()) {
      return;
    }
    const validation = validateMerchantProductUnit({
      uomCode: draft.code,
      conversionFactor: draft.factor,
      barcode: draft.barcode,
      baseAllowFractional: this.baseAllowFractional(),
      isBase: draft.isBase,
    });
    if (validation) {
      this.unitsError.set(validation);
      return;
    }
    this.saving.set(true);
    this.unitsError.set('');
    this.api.updateUnit(workspace, product.productId, draft.code, {
      uomCode: draft.code,
      conversionFactor: draft.factor as number,
      barcode: draft.barcode.trim() || null,
      isDefaultSelling: draft.defaultSelling,
      isDefaultPurchasing: draft.defaultPurchasing,
      expectedVersion: draft.version,
      reason: this.reason().trim() || undefined,
    }).pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.saving.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.notice.set('Đã lưu đơn vị ' + draft.code + ' của sản phẩm "'
          + product.name + '".');
        this.refreshUnits(product.productId);
        this.load(true);
      },
      error: (error: unknown) => {
        this.unitsError.set(describeMerchantProductError(error));
      },
    });
  }

  openUnitStatus(draft: UnitDraft): void {
    if (draft.isBase && draft.status === 'ACTIVE') {
      this.unitsError.set(
        'Không ngưng được đơn vị cơ sở. Hãy đổi đơn vị cơ sở trước khi sản phẩm có giao dịch.');
      return;
    }
    this.unitStatusTarget.set(draft);
    this.replacementSellingCode = '';
    this.replacementPurchasingCode = '';
    this.unitsError.set('');
  }

  submitUnitStatus(): void {
    const workspace = this.workspace();
    const product = this.unitsProduct();
    const target = this.unitStatusTarget();
    if (!workspace || !product || !target || this.saving()
      || !this.canManageCatalog()) return;
    const nextStatus = target.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    if (nextStatus === 'INACTIVE' && target.defaultSelling
      && !this.replacementSellingCode) {
      this.unitsError.set(
        'Đơn vị này đang là mặc định bán, cần chọn đơn vị thay thế hoặc để mặc định quay về đơn vị cơ sở.');
      return;
    }
    if (nextStatus === 'INACTIVE' && target.defaultPurchasing
      && !this.replacementPurchasingCode) {
      this.unitsError.set(
        'Đơn vị này đang là mặc định nhập, cần chọn đơn vị thay thế hoặc để mặc định quay về đơn vị cơ sở.');
      return;
    }
    this.saving.set(true);
    this.unitsError.set('');
    this.api.changeUnitStatus(workspace, product.productId, target.code, {
      status: nextStatus,
      expectedVersion: target.version,
      replacementDefaultSellingUomCode:
        this.replacementSellingCode || undefined,
      replacementDefaultPurchasingUomCode:
        this.replacementPurchasingCode || undefined,
      reason: this.reason().trim() || undefined,
    }).pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.saving.set(false)),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: () => {
        this.unitStatusTarget.set(null);
        this.notice.set(nextStatus === 'ACTIVE'
          ? 'Đã kích hoạt lại đơn vị ' + target.code + '.'
          : 'Đã ngưng đơn vị ' + target.code + '.');
        this.refreshUnits(product.productId);
        this.load(true);
      },
      error: (error: unknown) => {
        this.unitsError.set(describeMerchantProductError(error));
      },
    });
  }

  /** Đơn vị thay thế mặc định: đang hoạt động, khác dòng sắp ngưng. */
  replacementOptions(): readonly UnitDraft[] {
    const target = this.unitStatusTarget();
    return this.unitDrafts().filter(
      (unit) => unit.status === 'ACTIVE' && unit.code !== target?.code);
  }

  settingDraft(item: MerchantProductItem): StoreSettingDraft {
    let draft = this.settingDrafts.get(item.productId);
    if (!draft) {
      draft = {
        sellingEnabled: true,
        posVisible: true,
        displayOrder: null,
        localNote: '',
        version: 0,
      };
      this.settingDrafts.set(item.productId, draft);
    }
    return draft;
  }

  submitStoreSetting(item: MerchantProductItem): void {
    const workspace = this.workspace();
    const storeId = this.selectedStoreId();
    if (!workspace || !storeId || this.savingSettingId()
      || !this.canWriteStoreSetting()) return;
    const draft = this.settingDraft(item);
    if (draft.localNote.trim().length > 500) {
      this.error.set('Ghi chú tại Điểm Kinh Doanh tối đa 500 ký tự.');
      return;
    }
    if (draft.displayOrder !== null
      && !Number.isInteger(draft.displayOrder)) {
      this.error.set('Thứ tự hiển thị phải là số nguyên hoặc để trống.');
      return;
    }
    this.savingSettingId.set(item.productId);
    this.error.set('');
    this.api.updateStoreSetting(workspace, {
      storeId,
      productId: item.productId,
      sellingEnabled: draft.sellingEnabled,
      posVisible: draft.posVisible,
      displayOrder: draft.displayOrder,
      localNote: draft.localNote.trim() || null,
      expectedVersion: draft.version,
      reason: this.reason().trim() || undefined,
    }).pipe(
      takeUntil(this.cancelMutations),
      finalize(() => this.savingSettingId.set('')),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (saved) => {
        this.settingDrafts.set(item.productId, {
          sellingEnabled: saved.sellingEnabled,
          posVisible: saved.posVisible,
          displayOrder: saved.displayOrder,
          localNote: saved.localNote ?? '',
          version: saved.version,
        });
        this.notice.set('Đã lưu cài đặt của "' + item.name
          + '" tại Điểm Kinh Doanh đã chọn.');
        this.load(true);
      },
      error: (error: unknown) => {
        this.error.set(describeMerchantProductError(error));
      },
    });
  }

  private requestDetail(
    productId: string,
    purpose: 'edit' | 'status' | 'units',
  ): void {
    const workspace = this.workspace();
    if (!workspace || this.saving() || this.detailLoading()) return;
    if (purpose !== 'units' && !this.canManageCatalog()) return;
    this.detailRequests.next({ workspace, productId, purpose });
  }

  private refreshUnits(productId: string): void {
    const workspace = this.workspace();
    if (workspace) {
      this.detailRequests.next({ workspace, productId, purpose: 'units' });
    }
  }

  private resetForm(): void {
    this.formName = '';
    this.formDescription = '';
    this.formSku = '';
    this.formBarcode = '';
    this.formCategoryId = '';
    this.formBaseUomCode = '';
    this.formVatCode = '';
    this.formKind = '';
    this.setNewInventoryMode('QUANTITY');
    this.formTurnoverActivity = '';
    this.imageValue.set(null);
    this.uploading.set(false);
    this.formError.set('');
    this.reason.set('');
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
    this.optionsRequests.next(null);
    this.capabilityRequests.next(null);
    this.capability.set(null);
    this.capabilityError.set('');
    this.childMerchantId.set('');
    this.childMerchants.set([]);
    this.childStores.set([]);
    this.childLoading.set(false);
    this.childError.set('');
    this.selectedStoreId.set('');
    this.searchText = '';
    this.statusFilter.set('');
    this.kindFilter.set('');
    this.categoryFilter.set('');
    this.page.set(0);
    this.rows.set([]);
    this.templates.set([]);
    this.total.set(0);
    this.loaded.set(false);
    this.error.set('');
    this.notice.set('');
    this.categoryOptions.set([]);
    this.uomOptions.set([]);
    this.vatOptions.set([]);
    this.optionsError.set('');
    this.settingDrafts.clear();
  }

  private closeAllModals(): void {
    this.cancelMutations.next();
    this.detailRequests.next(null);
    this.formOpen.set(false);
    this.statusOpen.set(false);
    this.unitsOpen.set(false);
    this.editing.set(null);
    this.adoptTemplate.set(null);
    this.statusTarget.set(null);
    this.unitsProduct.set(null);
    this.unitDrafts.set([]);
    this.unitStatusTarget.set(null);
    this.saving.set(false);
    this.savingSettingId.set('');
    this.detailLoading.set(false);
    this.uploading.set(false);
    this.formError.set('');
    this.statusError.set('');
    this.unitsError.set('');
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
        const snapshot = {
          mode: this.mode,
          keyword: this.searchText,
          categoryId: this.categoryFilter(),
          status: this.isStore() ? '' : this.statusFilter(),
          productKind: this.kindFilter(),
          merchantId: this.isGroup()
            ? this.childMerchantId() || undefined : undefined,
          storeId: this.selectedStoreId(),
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        const skipped = {
          rows: [] as readonly MerchantProductItem[],
          templates: [] as readonly MerchantProductTemplate[],
          settings: [] as readonly MerchantStoreSetting[],
          total: 0,
          error: null as unknown,
          skipped: true,
        };
        if (!workspace || !this.authorization.ready()
          || this.needsChildMerchant()
          || (snapshot.mode === 'store-selling' && !snapshot.storeId)) {
          return of(skipped);
        }
        if (snapshot.mode === 'templates') {
          return this.api.templates(workspace, snapshot.keyword).pipe(
            map((templates) => ({
              ...skipped, templates, total: templates.length, skipped: false,
            })),
            catchError((error) => of({ ...skipped, error, skipped: false })),
          );
        }
        const products = this.api.list(workspace, snapshot);
        if (snapshot.mode !== 'store-selling') {
          return products.pipe(
            map((result) => ({
              ...skipped, rows: result.rows, total: result.total,
              skipped: false,
            })),
            catchError((error) => of({ ...skipped, error, skipped: false })),
          );
        }
        return forkJoin({
          products,
          settings: this.api.storeSettings(
            workspace, snapshot.storeId, snapshot.merchantId),
        }).pipe(
          map(({ products: result, settings }) => ({
            ...skipped, rows: result.rows, total: result.total,
            settings, skipped: false,
          })),
          catchError((error) => of({ ...skipped, error, skipped: false })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ rows, templates, settings, total, error, skipped }) => {
      this.loading.set(false);
      if (skipped) {
        this.rows.set([]);
        this.templates.set([]);
        this.total.set(0);
        this.loaded.set(false);
        return;
      }
      if (error !== null) {
        this.error.set(describeMerchantProductError(error));
        return;
      }
      this.rows.set(rows);
      this.templates.set(templates);
      this.total.set(total);
      this.loaded.set(true);
      if (this.mode === 'store-selling') {
        this.settingDrafts.clear();
        // Tạo sẵn draft mặc định cho mọi dòng ngay khi nạp dữ liệu:
        // template không tạo/ghi Map trong lúc render qua
        // settingDraft(item) của [(ngModel)] (NG0101).
        for (const row of rows) {
          this.settingDrafts.set(row.productId, {
            sellingEnabled: true,
            posVisible: true,
            displayOrder: null,
            localNote: '',
            version: 0,
          });
        }
        for (const setting of settings) {
          this.settingDrafts.set(setting.productId, {
            sellingEnabled: setting.sellingEnabled,
            posVisible: setting.posVisible,
            displayOrder: setting.displayOrder,
            localNote: setting.localNote ?? '',
            version: setting.version,
          });
        }
      }
    });
  }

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
            (page) => this.api.childMerchants(workspace, page, 100),
            (row) => row.id,
          ),
          stores: collectAllPages(
            (page) => this.api.childStores(workspace, page, 100),
            (row) => row.id,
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
          'Không tải đủ Chuỗi Kinh Doanh con. Hãy thử lại.');
        return;
      }
      this.childMerchants.set(result.merchants);
      this.childStores.set(result.stores);
    });
  }

  /**
   * Danh mục chọn nạp đa trang đầy đủ (danh mục hệ thống + riêng,
   * đơn vị hệ thống + riêng của đúng Chuỗi, VAT hiệu lực); thiếu
   * thì khóa lưu kèm thử lại, không lưu với dropdown chưa trọn.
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
        // Điểm Kinh Doanh chỉ đọc catalog và trang cài đặt không cần
        // dropdown ghi; tránh khóa/lỗi options do quyền đọc đơn vị.
        if (this.mode === 'store-selling' || workspace.type === 'STORE'
          || (workspace.type === 'GROUP' && !merchantId)) {
          return of({ result: null, error: null as unknown, skipped: true });
        }
        const categories = (source: 'MERCHANT' | 'SYSTEM') => collectAllPages(
          (page) => this.api.categories(workspace, source, page, 100, merchantId),
          (row) => row.categoryId,
        );
        return forkJoin({
          systemCategories: categories('SYSTEM'),
          merchantCategories: categories('MERCHANT'),
          units: this.api.selectableUnits(workspace, merchantId),
          vats: this.api.vatClassifications(workspace),
        }).pipe(
          map((result) => ({ result, error: null as unknown, skipped: false })),
          catchError((error) => of({ result: null, error, skipped: false })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ result, error, skipped }) => {
      this.optionsLoading.set(false);
      if (skipped) return;
      if (error !== null || result === null) {
        this.optionsError.set(
          'Chưa tải đủ danh mục, đơn vị hoặc thuế VAT để chọn nên chưa lưu được. '
          + describeMerchantProductError(error));
        return;
      }
      const byId = new Map<string, MerchantProductCategoryOption>();
      for (const category of [
        ...result.systemCategories, ...result.merchantCategories,
      ]) {
        if (!byId.has(category.categoryId)) byId.set(category.categoryId, category);
      }
      this.categoryOptions.set([...byId.values()]);
      this.uomOptions.set(result.units.filter(
        (unit) => unit.status === 'ACTIVE'));
      this.vatOptions.set(result.vats);
    });
  }

  private watchCapabilityRequests(): void {
    this.capabilityRequests.pipe(
      switchMap((workspace) => {
        if (workspace === null) return EMPTY;
        return this.api.capabilities(workspace).pipe(
          map((capability) => ({ capability, error: null as unknown })),
          catchError((error) => of({ capability: null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ capability, error }) => {
      if (error !== null || capability === null) {
        // Không khóa cứng form: Backend vẫn chốt capability khi
        // submit, FE chỉ cảnh báo nhẹ.
        this.capability.set(null);
        this.capabilityError.set(
          'Chưa kiểm tra được hoạt động kinh doanh của Chuỗi Kinh '
          + 'Doanh; bạn vẫn lưu được và hệ thống sẽ kiểm tra lại khi lưu.');
        return;
      }
      this.capability.set(capability);
      this.capabilityError.set('');
      if (this.formOpen() && this.formMode() === 'create'
        && !this.formKind && capability.defaultKind) {
        this.onKindChange(capability.defaultKind);
      }
    });
  }

  private watchDetailRequests(): void {
    this.detailRequests.pipe(
      tap((request) => this.detailLoading.set(request !== null)),
      switchMap((request) => {
        if (request === null) return EMPTY;
        const merchantId = request.workspace.type === 'GROUP'
          ? this.childMerchantId() || undefined : undefined;
        return this.api.detail(
          request.workspace, request.productId, merchantId,
        ).pipe(
          map((detail) => ({ request, detail, error: null as unknown })),
          catchError((error) => of({ request, detail: null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ request, detail, error }) => {
      this.detailLoading.set(false);
      if (error !== null || detail === null) {
        this.error.set(describeMerchantProductError(error));
        return;
      }
      if (request.purpose === 'edit') {
        this.formMode.set('edit');
        this.editing.set(detail);
        this.adoptTemplate.set(null);
        this.resetForm();
        this.formName = detail.name;
        this.formDescription = detail.description ?? '';
        this.formSku = detail.sku ?? '';
        this.formBarcode = detail.barcode ?? '';
        this.formCategoryId = detail.categoryId ?? '';
        this.formBaseUomCode = detail.baseUomCode ?? '';
        this.formVatCode = detail.vatClassificationCode ?? '';
        this.formKind = detail.productKind === 'SERVICE'
          ? 'SERVICE' : detail.productKind === 'GOODS' ? 'GOODS' : '';
        this.formTrackInventory = detail.trackInventory;
        this.imageValue.set(detail.imageUrl
          ? { publicId: null, secureUrl: detail.imageUrl } : null);
        this.formOpen.set(true);
      } else if (request.purpose === 'status') {
        this.statusTarget.set(detail);
        this.statusError.set('');
        this.reason.set('');
        this.statusOpen.set(true);
      } else {
        this.unitsProduct.set(detail);
        this.unitDrafts.set(detail.units.map((unit) => this.toDraft(unit)));
        this.unitsError.set('');
        this.unitsOpen.set(true);
      }
    });
  }

  private toDraft(unit: MerchantProductUnit): UnitDraft {
    return {
      code: unit.sellingUnitCode,
      name: unit.sellingUnitName ?? unit.sellingUnitCode,
      factor: unit.conversionFactor,
      barcode: unit.barcode ?? '',
      defaultSelling: unit.isDefaultSelling,
      defaultPurchasing: unit.isDefaultPurchasing,
      version: unit.version,
      isBase: unit.isBase,
      status: unit.status,
      referencedByOrders: unit.referencedByOrders,
      allowFractional: unit.allowFractional,
    };
  }
}
