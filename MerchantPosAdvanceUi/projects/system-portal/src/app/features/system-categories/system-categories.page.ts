import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  EMPTY, Observable, Subject, catchError, finalize, map, of, switchMap, takeUntil, tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import {
  CATEGORY_ACTIVITY_CODE_OPTIONS,
  collectAllPages,
  suggestCategoryCode,
} from '@pos-advance/shared';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { SystemSessionService } from '../../core/system-session.service';
import {
  CategoryDependencyBreakdown,
  SystemCategoriesApi,
  SystemCategoryItem,
  SystemCategoryPage,
  SystemCategoryReplacementPreview,
  SystemCategoryStatus,
  dependencyBreakdown,
  describeSystemCategoryError,
  systemCategoryAccess,
} from './system-categories.api';

/** Giới hạn form khớp Backend/DB: code 64, name 120, activityCode 50. */
export const CATEGORY_CODE_MAX = 64;
export const CATEGORY_NAME_MAX = 120;
export const CATEGORY_ACTIVITY_MAX = 50;
export const CATEGORY_REASON_MAX = 500;

/**
 * Validate form tạo/sửa phía FE (Backend vẫn chốt lại): tạo mới mã bắt
 * buộc tiền tố SYS_, tên bắt buộc; sửa không xét mã vì mã bất biến.
 * Trả chuỗi rỗng khi hợp lệ.
 */
export function validateCategoryForm(input: {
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
    if (!/^SYS_.+/i.test(code)) return 'Mã Category hệ thống phải bắt đầu bằng SYS_ (ví dụ SYS_DO_UONG).';
    if (code.length > CATEGORY_CODE_MAX) return 'Mã Category tối đa ' + CATEGORY_CODE_MAX + ' ký tự.';
  }
  if (!name) return 'Cần nhập tên Category.';
  if (name.length > CATEGORY_NAME_MAX) return 'Tên Category tối đa ' + CATEGORY_NAME_MAX + ' ký tự.';
  if (input.activityCode.trim().length > CATEGORY_ACTIVITY_MAX) {
    return 'Mã ngành (activityCode) tối đa ' + CATEGORY_ACTIVITY_MAX + ' ký tự.';
  }
  if (input.sortOrder === null || !Number.isInteger(input.sortOrder)) {
    return 'Thứ tự hiển thị phải là số nguyên.';
  }
  return '';
}

/** Reason kích hoạt/ngưng bắt buộc 1..500 ký tự sau trim (mục 4.4). */
export function validateCategoryReason(reason: string): string {
  const trimmed = reason.trim();
  if (!trimmed) return 'Cần nhập lý do trước khi xác nhận.';
  if (trimmed.length > CATEGORY_REASON_MAX) {
    return 'Lý do tối đa ' + CATEGORY_REASON_MAX + ' ký tự sau khi cắt khoảng trắng.';
  }
  return '';
}

/** Yêu cầu nạp chi tiết trước khi mở modal sửa hoặc đổi trạng thái. */
interface DetailRequest {
  readonly categoryId: string;
  readonly mode: 'edit' | 'status';
}

/**
 * Logic view trang quản trị Category SYSTEM (Commit 5/7, mục 5.1):
 * p-table lazy phân trang phía Backend, tìm kiếm, lọc trạng thái,
 * modal tạo/sửa (mã bất biến khi sửa), modal kích hoạt/ngưng với
 * reason bắt buộc và breakdown 409. HTML ở system-categories.page.html,
 * CSS ở system-categories.page.css, gọi API ở system-categories.api.ts.
 * Guard FE mục 5.3: Subject + switchMap hủy request cũ, đổi lọc đóng
 * modal và hủy nạp chi tiết/lưu đang chờ, keepNotice sau khi lưu,
 * p-table không bắn đúp và [first] đồng bộ page/size.
 */
@Component({
  selector: 'app-system-categories-page',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './system-categories.page.html',
  styleUrls: ['./system-categories.page.css'],
})
export class SystemCategoriesPageComponent {
  private readonly api = inject(SystemCategoriesApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroyRef = inject(DestroyRef);

  readonly rows = signal<readonly SystemCategoryItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  /** Lọc trạng thái: '' = tất cả, hoặc ACTIVE/INACTIVE. */
  readonly statusFilter = signal<'' | SystemCategoryStatus>('');
  readonly editorOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly detailLoading = signal(false);
  readonly editing = signal<SystemCategoryItem | null>(null);
  readonly statusTarget = signal<SystemCategoryItem | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly breakdown = signal<CategoryDependencyBreakdown | null>(null);
  /** Preview + đích thay thế khi ngưng danh mục đang hoạt động. */
  readonly preview = signal<SystemCategoryReplacementPreview | null>(null);
  readonly replacementOptions = signal<readonly SystemCategoryItem[]>([]);
  readonly replacementId = signal('');
  readonly replaceDataLoading = signal(false);
  readonly replaceDataError = signal('');
  /** Reason là signal để bộ đếm ký tự cập nhật theo từng phím gõ. */
  readonly reason = signal('');
  searchText = '';
  formCode = '';
  formName = '';
  formActivityCode = '';
  formDescription = '';
  formSortOrder: number | null = 0;
  /** Mã ngành mẫu chọn nhanh; vẫn nhập tay mã khác được. */
  readonly activityCodeOptions = CATEGORY_ACTIVITY_CODE_OPTIONS;
  /** Người dùng đã tự sửa mã thì gợi ý từ tên không ghi đè nữa. */
  private formCodeManuallyEdited = false;

  private readonly access = computed(() => systemCategoryAccess(this.session.views()));
  readonly canRead = computed(() => this.access().canRead);
  readonly canManage = computed(() => this.access().canManage);
  readonly nextStatus = computed<SystemCategoryStatus>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);
  readonly reasonValid = computed(() => validateCategoryReason(this.reason()) === '');
  readonly replacementRequired = computed(() =>
    this.nextStatus() === 'INACTIVE' && (this.preview()?.replacementRequired ?? false));
  /** Khóa xác nhận khi đang nạp preview/đích, nạp lỗi/thiếu, thiếu đích/reason. */
  readonly canConfirmStatus = computed(() =>
    !this.saving() && this.reasonValid()
    && (this.nextStatus() === 'ACTIVE'
      || (!this.replaceDataLoading() && !this.replaceDataError()
        && this.preview() !== null
        && (!this.replacementRequired() || !!this.replacementId().trim()))));

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly detailRequests = new Subject<DetailRequest | null>();
  private readonly replaceDataRequests = new Subject<string | null>();
  /** Hủy mutation đang chờ khi đổi lọc: không kẹt saving, modal đóng. */
  private readonly cancelMutations = new Subject<void>();

  constructor() {
    this.watchLoadRequests();
    this.watchDetailRequests();
    this.watchReplaceDataRequests();
    // Không quyền đọc thì guard route đã chặn; ở đây cũng không gọi API.
    if (this.canRead()) this.load();
  }

  /** Tải danh sách; keepNotice giữ banner thành công sau khi lưu. */
  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  /** Tìm kiếm từ trang đầu để không kẹt ở trang vượt quá kết quả mới. */
  submitSearch(): void {
    this.applyFilters();
  }

  /** Đổi lọc trạng thái: về trang đầu, đóng modal, hủy request cũ. */
  selectStatus(status: '' | SystemCategoryStatus): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  /**
   * Đổi lọc/tìm kiếm (guard 5.3.1): đóng modal, hủy nạp chi tiết và
   * mutation đang chờ phía FE, reset page/error, không kẹt saving.
   * Hủy HTTP phía FE không hủy transaction Backend nếu request đã tới
   * nơi; danh sách nạp lại ngay sau đó phản ánh trạng thái thật.
   */
  private applyFilters(): void {
    this.cancelMutations.next();
    this.detailRequests.next(null);
    this.replaceDataRequests.next(null);
    this.editorOpen.set(false);
    this.statusOpen.set(false);
    this.editing.set(null);
    this.statusTarget.set(null);
    this.saving.set(false);
    this.detailLoading.set(false);
    this.page.set(0);
    this.error.set('');
    this.formError.set('');
    this.statusError.set('');
    this.breakdown.set(null);
    this.preview.set(null);
    this.replacementOptions.set([]);
    this.replacementId.set('');
    this.replaceDataLoading.set(false);
    this.replaceDataError.set('');
    this.load();
  }

  /**
   * Luồng tải danh sách: switchMap hủy request cũ chưa xong nên
   * response về muộn không đổ dữ liệu của lọc cũ; catchError nằm trong
   * switchMap để một lỗi không giết luồng tải. keepNotice chụp tại
   * thời điểm phát request, tap() không xóa banner thành công.
   */
  private watchLoadRequests(): void {
    this.loadRequests.pipe(
      tap(({ keepNotice }) => {
        this.loading.set(true);
        this.error.set('');
        if (!keepNotice) this.notice.set('');
      }),
      switchMap(({ keepNotice }) => {
        // Chụp lọc/trang tại thời điểm phát request.
        const request = {
          keyword: this.searchText,
          status: this.statusFilter(),
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!this.canRead()) {
          return of({ page: null as SystemCategoryPage | null, error: null as unknown });
        }
        return this.api.list(request.keyword, request.status, request.page, request.size).pipe(
          map(page => ({ page: page as SystemCategoryPage | null, error: null as unknown })),
          catchError(error => of({ page: null as SystemCategoryPage | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        if (error !== null) this.error.set(describeSystemCategoryError(error));
        return;
      }
      this.rows.set(page.rows);
      this.total.set(page.total);
      this.loaded.set(true);
    });
  }

  /**
   * Nạp chi tiết mới nhất trước khi mở modal để expectedVersion đúng
   * phiên bản hiện tại; switchMap hủy lần nạp trước, đổi lọc phát null
   * để hủy hẳn. Nạp lỗi thì không mở modal, hiện lỗi trên trang.
   */
  private watchDetailRequests(): void {
    this.detailRequests.pipe(
      tap(request => {
        this.detailLoading.set(request !== null);
        if (request !== null) this.error.set('');
      }),
      switchMap(request => {
        if (request === null) return EMPTY;
        return this.api.detail(request.categoryId).pipe(
          map(item => ({ request, item: item as SystemCategoryItem | null, error: null as unknown })),
          catchError(error => of({ request, item: null as SystemCategoryItem | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ request, item, error }) => {
      this.detailLoading.set(false);
      if (error !== null || item === null) {
        this.error.set(describeSystemCategoryError(error));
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
      } else {
        this.statusTarget.set(item);
        this.reason.set('');
        this.statusError.set('');
        this.breakdown.set(null);
        this.preview.set(null);
        this.replacementOptions.set([]);
        this.replacementId.set('');
        this.replaceDataError.set('');
        this.statusOpen.set(true);
        // Ngưng danh mục đang hoạt động: nạp preview + đích ACTIVE
        // (đa trang, khử trùng); kích hoạt lại không cần thay thế.
        if (item.status === 'ACTIVE') {
          this.replaceDataRequests.next(item.categoryId);
        }
      }
    });
  }

  /**
   * Nạp preview + danh mục hệ thống ACTIVE làm đích thay thế:
   * Subject + switchMap hủy lần nạp cũ/đổi lọc, collectAllPages dừng
   * đúng tổng, khử trùng, nạp thiếu thì lỗi và khóa xác nhận kèm nút
   * thử lại. Đích loại chính danh mục nguồn.
   */
  private watchReplaceDataRequests(): void {
    this.replaceDataRequests.pipe(
      tap((categoryId) => {
        this.replaceDataLoading.set(categoryId !== null);
        if (categoryId !== null) this.replaceDataError.set('');
      }),
      switchMap((categoryId) => {
        if (categoryId === null) return EMPTY;
        const options = collectAllPages(
          (page) => this.api.list('', 'ACTIVE', page, 100)
            .pipe(map((result) => ({ rows: [...result.rows], total: result.total }))),
          (item) => item.categoryId,
        );
        return this.api.replacementPreview(categoryId).pipe(
          switchMap((preview) => options.pipe(
            map((rows) => ({
              preview: preview as SystemCategoryReplacementPreview | null,
              rows: rows.filter((item) => item.categoryId !== categoryId) as readonly SystemCategoryItem[] | null,
              error: null as unknown,
            })),
          )),
          catchError((error) => of({
            preview: null as SystemCategoryReplacementPreview | null,
            rows: null as readonly SystemCategoryItem[] | null,
            error,
          })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ preview, rows, error }) => {
      this.replaceDataLoading.set(false);
      if (error !== null || preview === null || rows === null) {
        this.preview.set(null);
        this.replacementOptions.set([]);
        this.replaceDataError.set(describeSystemCategoryError(error));
        return;
      }
      this.preview.set(preview);
      this.replacementOptions.set(rows);
    });
  }

  /** Thử nạp lại preview/đích thay thế sau lỗi, giữ nguyên reason. */
  retryReplaceData(): void {
    const target = this.statusTarget();
    if (!target || this.saving() || this.replaceDataLoading()) return;
    this.replaceDataRequests.next(target.categoryId);
  }

  /**
   * p-table lazy load (guard 5.3.3): chặn size <= 0 và bắn đúp lần đầu
   * khi page/size chưa đổi; [first]="page() * size()" trong template
   * đồng bộ thanh phân trang khi đổi lọc reset page về 0.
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

  /** Mở modal tạo mới, mã điền sẵn tiền tố SYS_ bắt buộc. */
  openCreate(): void {
    if (!this.canManage() || this.saving() || this.detailLoading()) return;
    this.editing.set(null);
    this.formCodeManuallyEdited = false;
    this.formCode = 'SYS_';
    this.formName = '';
    this.formActivityCode = '';
    this.formDescription = '';
    this.formSortOrder = 0;
    this.formError.set('');
    this.editorOpen.set(true);
  }

  /** Mở modal sửa: nạp chi tiết mới nhất, mã bất biến trong form. */
  openEdit(item: SystemCategoryItem): void {
    if (!this.canManage() || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ categoryId: item.categoryId, mode: 'edit' });
  }

  /** Mở modal kích hoạt/ngưng: nạp chi tiết, reason để trống bắt buộc nhập. */
  openStatus(item: SystemCategoryItem): void {
    if (!this.canManage() || this.saving() || this.detailLoading()) return;
    this.detailRequests.next({ categoryId: item.categoryId, mode: 'status' });
  }

  /** Người dùng tự gõ mã: từ đây gợi ý từ tên không ghi đè mã nữa. */
  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  /**
   * Hoàn thành nhập tên (rời ô tên) khi tạo mới: tự gợi ý mã
   * SYS_... từ tên, trừ khi người dùng đã tự sửa mã.
   */
  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formCode = suggestCategoryCode(this.formName, 'SYS_');
  }

  /** Đóng modal tạo/sửa; đang lưu thì không đóng để tránh mất ngữ cảnh. */
  onEditorVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.editorOpen.set(visible);
  }

  /** Đóng modal trạng thái; đang lưu thì giữ nguyên reason và breakdown. */
  onStatusVisibleChange(visible: boolean): void {
    if (!visible && this.saving()) return;
    this.statusOpen.set(visible);
  }

  /** Lưu modal tạo/sửa; lỗi giữ nguyên modal và dữ liệu đã nhập. */
  save(): void {
    if (!this.canManage() || this.saving()) return;
    const editing = this.editing();
    const invalid = validateCategoryForm({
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
      // Tạo mới chuẩn hóa mã viết hoa; sửa gửi lại đúng mã hiện tại.
      code: editing ? editing.code : this.formCode.trim().toUpperCase(),
      activityCode: this.formActivityCode.trim(),
      name: this.formName.trim(),
      description: this.formDescription.trim(),
      sortOrder: this.formSortOrder ?? 0,
      ...(editing ? { expectedVersion: editing.version } : {}),
    };
    const request: Observable<SystemCategoryItem> = editing
      ? this.api.update(editing.categoryId, payload)
      : this.api.create(payload);
    this.saving.set(true);
    this.formError.set('');
    request.pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: item => {
        this.editorOpen.set(false);
        this.editing.set(null);
        this.notice.set(editing
          ? 'Đã lưu Category ' + item.name + ' (' + item.code + ').'
          : 'Đã tạo Category ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => this.formError.set(describeSystemCategoryError(e)),
    });
  }

  /**
   * Xác nhận kích hoạt/ngưng với reason bắt buộc. Lỗi 409 còn phụ
   * thuộc: giữ nguyên modal, reason đã nhập và hiện breakdown tổng hợp
   * để admin xử lý rồi thử lại, không phải nhập lại lý do.
   */
  confirmStatus(): void {
    const target = this.statusTarget();
    if (!this.canManage() || !target || this.saving()) return;
    const invalid = validateCategoryReason(this.reason());
    if (invalid) {
      this.statusError.set(invalid);
      return;
    }
    const nextStatus = this.nextStatus();
    if (nextStatus === 'INACTIVE') {
      this.confirmReplace(target);
      return;
    }
    this.saving.set(true);
    this.statusError.set('');
    this.breakdown.set(null);
    this.api.changeStatus(target.categoryId, {
      status: nextStatus,
      reason: this.reason().trim(),
      expectedVersion: target.version,
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: item => {
        this.statusOpen.set(false);
        this.statusTarget.set(null);
        this.reason.set('');
        this.notice.set(nextStatus === 'ACTIVE'
          ? 'Đã kích hoạt Category ' + item.name + ' (' + item.code + ').'
          : 'Đã ngưng Category ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => {
        this.statusError.set(describeSystemCategoryError(e));
        this.breakdown.set(dependencyBreakdown(e));
      },
    });
  }

  /**
   * Ngưng kèm thay thế: bắt chọn đích ACTIVE khi preview còn phụ
   * thuộc, reason bắt buộc, expectedVersion từ chi tiết mới nhất.
   * Lỗi giữ nguyên modal/reason/đích đã chọn; thành công keepNotice
   * kèm số sản phẩm/mẫu đã chuyển.
   */
  private confirmReplace(target: SystemCategoryItem): void {
    if (!this.canConfirmStatus()) return;
    const replacementId = this.replacementId().trim();
    this.saving.set(true);
    this.statusError.set('');
    this.breakdown.set(null);
    this.api.replaceAndInactivate(target.categoryId, {
      ...(replacementId ? { replacementCategoryId: replacementId } : {}),
      expectedVersion: target.version,
      reason: this.reason().trim(),
    }).pipe(
      takeUntil(this.cancelMutations),
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: result => {
        this.statusOpen.set(false);
        this.statusTarget.set(null);
        this.reason.set('');
        this.preview.set(null);
        this.replacementId.set('');
        this.notice.set('Đã ngưng danh mục ' + result.category.name
          + ' (' + result.category.code + '); đã chuyển '
          + result.movedProductCount + ' sản phẩm và '
          + result.movedTemplateCount + ' mẫu sản phẩm sang danh mục thay thế.');
        this.load(true);
      },
      error: e => {
        this.statusError.set(describeSystemCategoryError(e));
        this.breakdown.set(dependencyBreakdown(e));
      },
    });
  }
}
