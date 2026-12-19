import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  CATEGORY_ACTIVITY_CODE_OPTIONS,
  ImageUploadHandler,
  ImageUploaderComponent,
  ImageUploaderValue,
  productImageThumbnailUrl,
  suggestCategoryCode,
} from '@pos-advance/shared';
import {
  EMPTY, Observable, Subject, catchError, exhaustMap, finalize, forkJoin,
  map, of, switchMap, takeUntil, tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { SystemSessionService } from '../../core/system-session.service';
import { SystemCategoriesApi } from '../system-categories/system-categories.api';
import { SystemUnitsApi } from '../system-units/system-units.api';
import {
  SystemVatClassificationsApi,
} from '../system-vat-classifications/system-vat-classifications.api';
import {
  PRODUCT_KIND_LABELS,
  PRODUCT_KIND_OPTIONS,
  SystemProductAdoptions,
  SystemProductItem,
  SystemProductPage,
  SystemProductStatus,
  SystemProductsApi,
  collectAllPages,
  describeSystemProductError,
  systemProductAccess,
} from './system-products.api';

export const SYSTEM_PRODUCT_CODE_MAX = 64;
export const SYSTEM_PRODUCT_NAME_MAX = 255;
export const SYSTEM_PRODUCT_REASON_MAX = 500;

/** Một lựa chọn dropdown danh mục hệ thống. */
export interface SystemProductOption {
  readonly value: string;
  readonly label: string;
}

/** Validate form tạo/sửa phía FE (Backend vẫn chốt lại 400/409). */
export function validateSystemProductForm(input: {
  readonly creating: boolean;
  readonly templateCode: string;
  readonly name: string;
  readonly categoryId: string;
  readonly description: string;
  readonly businessActivityCode: string;
  readonly reason: string;
}): string {
  const code = input.templateCode.trim();
  if (input.creating) {
    if (!code) return 'Cần nhập mã mẫu sản phẩm.';
    if (!/^SYS_.+/i.test(code)) {
      return 'Mã mẫu sản phẩm hệ thống phải bắt đầu bằng SYS_ (ví dụ SYS_CA_PHE_SUA).';
    }
    if (code.length > SYSTEM_PRODUCT_CODE_MAX) {
      return 'Mã mẫu tối đa ' + SYSTEM_PRODUCT_CODE_MAX + ' ký tự.';
    }
  }
  if (!input.name.trim()) return 'Cần nhập tên mẫu sản phẩm.';
  if (input.name.trim().length > SYSTEM_PRODUCT_NAME_MAX) {
    return 'Tên mẫu tối đa ' + SYSTEM_PRODUCT_NAME_MAX + ' ký tự.';
  }
  if (!input.categoryId.trim()) {
    return 'Cần chọn danh mục hệ thống cho mẫu.';
  }
  if (input.description.length > 5000) return 'Mô tả tối đa 5000 ký tự.';
  if (input.businessActivityCode.trim().length > 64) {
    return 'Mã ngành kinh doanh tối đa 64 ký tự.';
  }
  return validateSystemProductReason(input.reason);
}

export function validateSystemProductReason(reason: string): string {
  const trimmed = reason.trim();
  if (!trimmed) return 'Cần nhập lý do trước khi xác nhận.';
  if (trimmed.length > SYSTEM_PRODUCT_REASON_MAX) {
    return 'Lý do tối đa ' + SYSTEM_PRODUCT_REASON_MAX
      + ' ký tự sau khi cắt khoảng trắng.';
  }
  return '';
}

/**
 * Logic view trang mẫu sản phẩm hệ thống (Đợt 3B Commit 3): p-table
 * lazy phân trang Backend kèm thumbnail Media, CRUD mẫu với
 * app-image-uploader handler miền SYSTEM (khóa lưu khi đang upload),
 * template_code SYS_ gợi ý từ tên không ghi đè sửa tay và bất biến
 * khi sửa, Category SYSTEM bắt buộc, UOM/VAT/loại tùy chọn bổ sung
 * dần để gợi ý khi Chuỗi Kinh Doanh nhận mẫu, modal ngưng/kích hoạt
 * reason bắt buộc kèm cảnh báo lượt nhận mẫu dạng thông tin (không
 * chặn 409, không cascade bản sao Chuỗi Kinh Doanh). HTML/CSS/API/
 * route tách file riêng. Guard FE: Subject + switchMap hủy request
 * cũ, đổi lọc đóng modal/hủy mutation, keepNotice sau lưu,
 * onLazyLoad không bắn đúp + guard size, [first] đồng bộ, danh mục
 * chọn nạp đa trang thiếu thì khóa lưu kèm thử lại, lỗi 409 giữ
 * modal và lý do đã nhập.
 */
@Component({
  selector: 'app-system-products-page',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule, ImageUploaderComponent],
  templateUrl: './system-products.page.html',
  styleUrls: ['./system-products.page.css'],
})
export class SystemProductsPageComponent {
  private readonly api = inject(SystemProductsApi);
  private readonly categoriesApi = inject(SystemCategoriesApi);
  private readonly unitsApi = inject(SystemUnitsApi);
  private readonly vatApi = inject(SystemVatClassificationsApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroyRef = inject(DestroyRef);

  readonly activityOptions = CATEGORY_ACTIVITY_CODE_OPTIONS;
  readonly kindOptions = PRODUCT_KIND_OPTIONS;
  readonly kindLabels = PRODUCT_KIND_LABELS;
  readonly rows = signal<readonly SystemProductItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly statusFilter = signal<'' | SystemProductStatus>('');
  readonly activityFilter = signal('');
  readonly editorOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly uploading = signal(false);
  readonly editing = signal<SystemProductItem | null>(null);
  readonly statusTarget = signal<SystemProductItem | null>(null);
  readonly statusAdoptions = signal<SystemProductAdoptions | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly reason = signal('');
  readonly imageValue = signal<ImageUploaderValue | null>(null);
  readonly editorContextKey = signal('SYSTEM:CREATE');
  readonly categoryOptions = signal<readonly SystemProductOption[]>([]);
  readonly unitOptions = signal<readonly SystemProductOption[]>([]);
  readonly vatOptions = signal<readonly SystemProductOption[]>([]);
  readonly optionsLoading = signal(false);
  readonly optionsReady = signal(false);
  readonly optionsError = signal('');
  searchText = '';
  formTemplateCode = '';
  formName = '';
  formDescription = '';
  formActivityCode = '';
  formCategoryId = '';
  formBaseUomCode = '';
  formVatCode = '';
  formKind = '';
  formReason = '';
  private formCodeManuallyEdited = false;

  private readonly access = computed(() => systemProductAccess(this.session.views()));
  readonly canRead = computed(() => this.access().canRead);
  readonly canManage = computed(() => this.access().canManage);
  readonly nextStatus = computed<SystemProductStatus>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);
  /** Khóa lưu khi đang lưu/upload hoặc danh mục chọn chưa nạp đủ. */
  readonly saveLocked = computed(() =>
    this.saving() || this.uploading()
    || this.optionsLoading() || !this.optionsReady());

  /** Handler upload ảnh miền SYSTEM cho app-image-uploader. */
  readonly imageUploadHandler: ImageUploadHandler = (file, idempotencyKey) =>
    this.api.uploadImage(file, idempotencyKey);

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly optionsRequests = new Subject<void>();
  private readonly cancelMutations = new Subject<void>();

  constructor() {
    this.watchLoadRequests();
    this.watchOptionsRequests();
    if (this.canRead()) this.load();
  }

  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  submitSearch(): void {
    this.applyFilters();
  }

  selectStatus(status: '' | SystemProductStatus): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectActivity(activityCode: string): void {
    if (this.activityFilter() === activityCode) return;
    this.activityFilter.set(activityCode);
    this.applyFilters();
  }

  private applyFilters(): void {
    this.cancelMutations.next();
    this.editorOpen.set(false);
    this.statusOpen.set(false);
    this.editing.set(null);
    this.statusTarget.set(null);
    this.statusAdoptions.set(null);
    this.saving.set(false);
    this.uploading.set(false);
    this.page.set(0);
    this.error.set('');
    this.formError.set('');
    this.statusError.set('');
    this.load();
  }

  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(({ keepNotice }) => {
        this.loading.set(true);
        this.error.set('');
        if (!keepNotice) this.notice.set('');
      }),
      switchMap(({ keepNotice }) => {
        // Snapshot bộ lọc/phân trang tại thời điểm gửi; request cũ bị
        // switchMap hủy nên kết quả về muộn không ghi đè trang mới.
        const request = {
          keyword: this.searchText,
          status: this.statusFilter(),
          activityCode: this.activityFilter(),
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!this.canRead()) {
          return of({ page: null as SystemProductPage | null, error: null as unknown });
        }
        return this.api.list(request.keyword, request.status,
          request.activityCode, request.page, request.size).pipe(
          map(page => ({ page: page as SystemProductPage | null, error: null as unknown })),
          catchError(error => of({ page: null as SystemProductPage | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        if (error !== null) this.error.set(describeSystemProductError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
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

  /** Thumbnail danh sách qua helper Media dùng chung. */
  thumbnailUrl(item: SystemProductItem): string | null {
    return item.imageUrl ? productImageThumbnailUrl(item.imageUrl, 96, 96) : null;
  }

  /** Mẫu còn thiếu UOM/VAT/loại thì nhắc bổ sung dần, không chặn lưu. */
  missingHints(item: SystemProductItem): string {
    const missing: string[] = [];
    if (!item.baseUomCode) missing.push('đơn vị cơ sở');
    if (!item.vatClassificationCode) missing.push('thuế GTGT');
    if (!item.productKind) missing.push('loại sản phẩm');
    return missing.length
      ? 'Chưa khai ' + missing.join(', ')
        + ' — bổ sung dần để gợi ý khi Chuỗi Kinh Doanh nhận mẫu.'
      : '';
  }

  openCreate(): void {
    if (!this.canManage() || this.saving()) return;
    this.editing.set(null);
    this.formCodeManuallyEdited = false;
    this.formTemplateCode = 'SYS_';
    this.formName = '';
    this.formDescription = '';
    this.formActivityCode = '';
    this.formCategoryId = '';
    this.formBaseUomCode = '';
    this.formVatCode = '';
    this.formKind = '';
    this.formReason = '';
    this.imageValue.set(null);
    this.uploading.set(false);
    this.editorContextKey.set('SYSTEM:CREATE');
    this.formError.set('');
    this.editorOpen.set(true);
    this.loadOptions();
  }

  openEdit(item: SystemProductItem): void {
    if (!this.canManage() || this.saving()) return;
    this.editing.set(item);
    this.formCodeManuallyEdited = true;
    this.formTemplateCode = item.templateCode;
    this.formName = item.name;
    this.formDescription = item.description ?? '';
    this.formActivityCode = item.businessActivityCode ?? '';
    this.formCategoryId = item.categoryId ?? '';
    this.formBaseUomCode = item.baseUomCode ?? '';
    this.formVatCode = item.vatClassificationCode ?? '';
    this.formKind = item.productKind ?? '';
    this.formReason = '';
    // Ảnh hiện tại là ảnh cũ read-only (publicId null): giữ nguyên
    // thì gửi KEEP, upload ảnh mới thì ATTACH, gỡ thì REMOVE.
    this.imageValue.set(item.imageUrl
      ? { publicId: null, secureUrl: item.imageUrl } : null);
    this.uploading.set(false);
    this.editorContextKey.set('SYSTEM:' + item.productId);
    this.formError.set('');
    this.editorOpen.set(true);
    this.loadOptions();
  }

  openStatus(item: SystemProductItem): void {
    if (!this.canManage() || this.saving()) return;
    this.statusTarget.set(item);
    this.statusAdoptions.set({
      productId: item.productId,
      adoptionCount: item.adoptionCount,
      activeAdoptionCount: item.activeAdoptionCount,
      inactiveAdoptionCount: Math.max(0, item.adoptionCount - item.activeAdoptionCount),
    });
    this.reason.set('');
    this.statusError.set('');
    this.statusOpen.set(true);
    // Làm mới lượt nhận mẫu để cảnh báo đúng số hiện tại; lỗi tải
    // không chặn thao tác vì lượt nhận chỉ là thông tin.
    this.api.adoptions(item.productId).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      catchError(() => EMPTY),
    ).subscribe((adoptions) => {
      if (this.statusTarget()?.productId === item.productId) {
        this.statusAdoptions.set(adoptions);
      }
    });
  }

  /** Mã ngành hiện tại có nằm trong danh sách gợi ý không. */
  activityKnown(code: string): boolean {
    return this.activityOptions.some((activity) => activity.code === code);
  }

  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formTemplateCode = suggestCategoryCode(this.formName, 'SYS_')
      .slice(0, SYSTEM_PRODUCT_CODE_MAX).replace(/_+$/g, '');
  }

  onImageValueChange(value: ImageUploaderValue | null): void {
    this.imageValue.set(value);
  }

  onUploadingChange(uploading: boolean): void {
    this.uploading.set(uploading);
  }

  onEditorVisibleChange(visible: boolean): void {
    if (!visible && (this.saving() || this.uploading())) return;
    this.editorOpen.set(visible);
  }

  onStatusVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.statusOpen.set(visible);
  }

  /**
   * Nạp danh mục chọn khi mở form/tải thiếu/lỗi; khóa lưu tới khi đủ.
   * Options là request phụ cùng tham số: dedupe bằng exhaustMap ở
   * watchOptionsRequests (request đang chạy thì bỏ qua lần gọi trùng,
   * không hủy/abort request cũ gây NS_BINDING_ABORTED nhiễu). Đây
   * không phải page load chính nên không dùng switchMap hủy stale.
   */
  loadOptions(): void {
    this.optionsRequests.next();
  }

  private watchOptionsRequests(): void {
    this.optionsRequests.pipe(
      tap(() => {
        this.optionsLoading.set(true);
        this.optionsReady.set(false);
        this.optionsError.set('');
      }),
      exhaustMap(() => forkJoin({
        categories: collectAllPages(
          (page, size) => this.categoriesApi.list('', 'ACTIVE', page, size),
          (row) => row.categoryId),
        units: collectAllPages(
          (page, size) => this.unitsApi.list('', '', 'ACTIVE', page, size),
          (row) => row.code),
        vats: collectAllPages(
          (page, size) => this.vatApi.list('', 'ACTIVE', '', page, size),
          (row) => row.code),
      }).pipe(
        map((options) => ({ options, error: null as unknown })),
        catchError((error) => of({ options: null, error })),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ options, error }) => {
      this.optionsLoading.set(false);
      if (error !== null || options === null) {
        this.optionsReady.set(false);
        this.optionsError.set(
          'Chưa tải đủ danh mục hệ thống, đơn vị tính hoặc thuế GTGT nên chưa lưu được. '
          + describeSystemProductError(error)
          + ' Hãy bấm Tải lại danh mục chọn.');
        return;
      }
      const editing = this.editing();
      this.categoryOptions.set(withCurrent(
        options.categories.map((row) => ({
          value: row.categoryId,
          label: row.name + ' (' + row.code + ')',
        })),
        editing?.categoryId,
        editing?.categoryName
          ? editing.categoryName + ' (' + (editing.categoryCode ?? '') + ')'
          : null));
      this.unitOptions.set(withCurrent(
        options.units.map((row) => ({
          value: row.code,
          label: row.displayName + ' (' + row.code + ')',
        })),
        editing?.baseUomCode,
        editing?.baseUomName
          ? editing.baseUomName + ' (' + editing.baseUomCode + ')' : null));
      this.vatOptions.set(withCurrent(
        options.vats.map((row) => ({
          value: row.code,
          label: row.name + ' (' + row.code + ')',
        })),
        editing?.vatClassificationCode,
        editing?.vatClassificationName
          ? editing.vatClassificationName + ' (' + editing.vatClassificationCode + ')'
          : null));
      this.optionsReady.set(true);
    });
  }

  save(): void {
    if (!this.canManage() || this.saveLocked()) return;
    const editing = this.editing();
    const invalid = validateSystemProductForm({
      creating: editing === null,
      templateCode: this.formTemplateCode,
      name: this.formName,
      categoryId: this.formCategoryId,
      description: this.formDescription,
      businessActivityCode: this.formActivityCode,
      reason: this.formReason,
    });
    if (invalid) {
      this.formError.set(invalid);
      return;
    }
    const image = this.imageValue();
    const payload = {
      templateCode: editing
        ? editing.templateCode
        : this.formTemplateCode.trim().toUpperCase(),
      name: this.formName.trim(),
      description: this.formDescription.trim() || null,
      businessActivityCode: this.formActivityCode.trim() || null,
      categoryId: this.formCategoryId,
      baseUomCode: this.formBaseUomCode || null,
      vatClassificationCode: this.formVatCode || null,
      productKind: this.formKind || null,
      imageAction: (image === null
        ? 'REMOVE'
        : image.publicId ? 'ATTACH' : 'KEEP') as 'ATTACH' | 'KEEP' | 'REMOVE',
      imagePublicId: image?.publicId ?? null,
      imageSecureUrl: image?.secureUrl ?? null,
      ...(editing ? { expectedVersion: editing.version } : {}),
      reason: this.formReason.trim(),
    };
    const request: Observable<SystemProductItem> = editing
      ? this.api.update(editing.productId, payload)
      : this.api.create(payload);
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
          ? 'Đã lưu mẫu ' + item.name + ' (' + item.templateCode + ').'
          : 'Đã tạo mẫu ' + item.name + ' (' + item.templateCode + ').');
        this.load(true);
      },
      // Lỗi (kể cả 409 trùng mã/xung đột phiên bản) giữ nguyên modal,
      // dữ liệu và lý do đã nhập để sửa rồi lưu lại.
      error: (e) => this.formError.set(describeSystemProductError(e)),
    });
  }

  confirmStatus(): void {
    const target = this.statusTarget();
    if (!this.canManage() || !target || this.saving()) return;
    const invalid = validateSystemProductReason(this.reason());
    if (invalid) {
      this.statusError.set(invalid);
      return;
    }
    const nextStatus = this.nextStatus();
    this.saving.set(true);
    this.statusError.set('');
    this.api.changeStatus(target.productId, {
      status: nextStatus,
      reason: this.reason().trim(),
      expectedVersion: target.version,
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: (item) => {
        this.statusOpen.set(false);
        this.statusTarget.set(null);
        this.statusAdoptions.set(null);
        this.reason.set('');
        this.notice.set(nextStatus === 'ACTIVE'
          ? 'Đã kích hoạt mẫu ' + item.name + ' (' + item.templateCode + ').'
          : 'Đã ngưng mẫu ' + item.name + ' (' + item.templateCode
            + '). Sản phẩm Chuỗi Kinh Doanh đã nhận mẫu không bị ảnh hưởng.');
        this.load(true);
      },
      // Lỗi giữ nguyên modal và lý do đã nhập; lượt nhận mẫu không
      // bao giờ là lý do Backend chặn ngưng.
      error: (e) => this.statusError.set(describeSystemProductError(e)),
    });
  }
}

/**
 * Giữ lựa chọn hiện tại của mẫu đang sửa trong dropdown kể cả khi
 * danh mục/đơn vị/thuế đó đã ngưng (Backend cho giữ tham chiếu không
 * đổi), tránh select trống làm mất giá trị khi lưu.
 */
function withCurrent(
  options: readonly SystemProductOption[],
  currentValue: string | null | undefined,
  currentLabel: string | null,
): readonly SystemProductOption[] {
  if (!currentValue || options.some((option) => option.value === currentValue)) {
    return options;
  }
  return [{ value: currentValue, label: currentLabel ?? currentValue }, ...options];
}
