import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  Observable, Subject, catchError, finalize, map, of, switchMap, takeUntil, tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { suggestCategoryCode } from '@pos-advance/shared';
import { SystemSessionService } from '../../core/system-session.service';
import {
  SystemVatClassificationsApi,
  SystemVatItem,
  SystemVatPage,
  SystemVatStatus,
  VAT_IMMUTABLE_NOTE,
  VAT_TREATMENT_LABELS,
  describeSystemVatError,
  systemVatAccess,
  vatDependencyCount,
} from './system-vat-classifications.api';

export const SYSTEM_VAT_CODE_MAX = 32;
export const SYSTEM_VAT_NAME_MAX = 120;
export const SYSTEM_VAT_REASON_MAX = 500;

/** Validate form tạo/sửa phía FE (Backend vẫn chốt lại 400/409). */
export function validateSystemVatForm(input: {
  readonly creating: boolean;
  readonly code: string;
  readonly name: string;
  readonly taxTreatment: string;
  readonly ratePercent: number | null;
  readonly effectiveFrom: string;
  readonly effectiveTo: string;
  readonly reason: string;
}): string {
  if (input.creating) {
    const code = input.code.trim();
    if (!code) return 'Cần nhập mã phân loại thuế.';
    if (!/^[A-Z0-9_]+$/i.test(code)) {
      return 'Mã chỉ gồm chữ, số và gạch dưới.';
    }
    if (code.length > SYSTEM_VAT_CODE_MAX) {
      return 'Mã tối đa ' + SYSTEM_VAT_CODE_MAX + ' ký tự.';
    }
    if (input.taxTreatment === 'TAXABLE') {
      if (input.ratePercent === null || !Number.isFinite(input.ratePercent)
        || input.ratePercent < 0 || input.ratePercent > 100) {
        return 'Mã chịu thuế cần thuế suất từ 0 đến 100%.';
      }
    } else if (input.ratePercent !== null) {
      return 'Mã không chịu thuế/không kê khai không có thuế suất.';
    }
  }
  if (!input.name.trim()) return 'Cần nhập tên phân loại thuế.';
  if (input.name.trim().length > SYSTEM_VAT_NAME_MAX) {
    return 'Tên tối đa ' + SYSTEM_VAT_NAME_MAX + ' ký tự.';
  }
  if (input.effectiveFrom && input.effectiveTo
    && input.effectiveTo < input.effectiveFrom) {
    return 'Ngày hết hiệu lực phải từ ngày bắt đầu hiệu lực trở đi.';
  }
  return validateSystemVatReason(input.reason);
}

export function validateSystemVatReason(reason: string): string {
  const trimmed = reason.trim();
  if (!trimmed) return 'Cần nhập lý do trước khi xác nhận.';
  if (trimmed.length > SYSTEM_VAT_REASON_MAX) {
    return 'Lý do tối đa ' + SYSTEM_VAT_REASON_MAX + ' ký tự sau khi cắt khoảng trắng.';
  }
  return '';
}

/**
 * Logic view trang phân loại thuế GTGT hệ thống (Đợt 3A Commit 3):
 * p-table lazy, lọc trạng thái/loại thuế, modal tạo/sửa khóa
 * code/treatment/rate khi sửa kèm chú thích bất biến, ô
 * effectiveFrom khóa/mở theo effectiveFromEditable của Backend,
 * modal ngưng/kích hoạt reason bắt buộc + số sản phẩm đang dùng khi
 * 409. Thay đổi chỉ áp dụng giao dịch mới, lịch sử giữ nguyên.
 * Guard FE: Subject + switchMap, đổi lọc đóng modal, keepNotice,
 * onLazyLoad không bắn đúp.
 */
@Component({
  selector: 'app-system-vat-classifications-page',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './system-vat-classifications.page.html',
  styleUrls: ['./system-vat-classifications.page.css'],
})
export class SystemVatClassificationsPageComponent {
  private readonly api = inject(SystemVatClassificationsApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroyRef = inject(DestroyRef);

  readonly treatmentLabels = VAT_TREATMENT_LABELS;
  readonly immutableNote = VAT_IMMUTABLE_NOTE;
  readonly rows = signal<readonly SystemVatItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly statusFilter = signal<'' | SystemVatStatus>('');
  readonly treatmentFilter = signal('');
  readonly editorOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly editing = signal<SystemVatItem | null>(null);
  readonly statusTarget = signal<SystemVatItem | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly dependencyCount = signal<number | null>(null);
  readonly reason = signal('');
  searchText = '';
  formCode = '';
  formName = '';
  formDescription = '';
  formTreatment = 'TAXABLE';
  formRatePercent: number | null = null;
  formEinvoiceTaxCode = '';
  formEffectiveFrom = '';
  formEffectiveTo = '';
  formReason = '';
  private formCodeManuallyEdited = false;

  private readonly access = computed(() => systemVatAccess(this.session.views()));
  readonly canRead = computed(() => this.access().canRead);
  readonly canManage = computed(() => this.access().canManage);
  readonly nextStatus = computed<SystemVatStatus>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);
  /** Ô effectiveFrom khóa khi Backend báo đã có phụ thuộc. */
  readonly effectiveFromLocked = computed(() => {
    const editing = this.editing();
    return editing !== null && !editing.effectiveFromEditable;
  });

  private readonly loadRequests = new Subject<{ keepNotice: boolean }>();
  private readonly cancelMutations = new Subject<void>();

  constructor() {
    this.watchLoadRequests();
    if (this.canRead()) this.load();
  }

  load(keepNotice = false): void {
    this.loadRequests.next({ keepNotice });
  }

  submitSearch(): void {
    this.applyFilters();
  }

  selectStatus(status: '' | SystemVatStatus): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectTreatment(treatment: string): void {
    if (this.treatmentFilter() === treatment) return;
    this.treatmentFilter.set(treatment);
    this.applyFilters();
  }

  private applyFilters(): void {
    this.cancelMutations.next();
    this.editorOpen.set(false);
    this.statusOpen.set(false);
    this.editing.set(null);
    this.statusTarget.set(null);
    this.saving.set(false);
    this.page.set(0);
    this.error.set('');
    this.formError.set('');
    this.statusError.set('');
    this.dependencyCount.set(null);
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
        const request = {
          keyword: this.searchText,
          status: this.statusFilter(),
          taxTreatment: this.treatmentFilter(),
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!this.canRead()) {
          return of({ page: null as SystemVatPage | null, error: null as unknown });
        }
        return this.api.list(request.keyword, request.status, request.taxTreatment,
          request.page, request.size).pipe(
          map(page => ({ page: page as SystemVatPage | null, error: null as unknown })),
          catchError(error => of({ page: null as SystemVatPage | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        if (error !== null) this.error.set(describeSystemVatError(error));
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

  openCreate(): void {
    if (!this.canManage() || this.saving()) return;
    this.editing.set(null);
    this.formCodeManuallyEdited = false;
    this.formCode = '';
    this.formName = '';
    this.formDescription = '';
    this.formTreatment = 'TAXABLE';
    this.formRatePercent = null;
    this.formEinvoiceTaxCode = '';
    this.formEffectiveFrom = '';
    this.formEffectiveTo = '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openEdit(item: SystemVatItem): void {
    if (!this.canManage() || this.saving()) return;
    this.editing.set(item);
    this.formCodeManuallyEdited = true;
    this.formCode = item.code;
    this.formName = item.name;
    this.formDescription = item.description ?? '';
    this.formTreatment = item.taxTreatment;
    this.formRatePercent = item.ratePercent;
    this.formEinvoiceTaxCode = item.einvoiceTaxCode ?? '';
    this.formEffectiveFrom = item.effectiveFrom ?? '';
    this.formEffectiveTo = item.effectiveTo ?? '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openStatus(item: SystemVatItem): void {
    if (!this.canManage() || this.saving()) return;
    this.statusTarget.set(item);
    this.reason.set('');
    this.statusError.set('');
    this.dependencyCount.set(null);
    this.statusOpen.set(true);
  }

  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formCode = suggestCategoryCode(this.formName)
      .slice(0, SYSTEM_VAT_CODE_MAX).replace(/_+$/g, '');
  }

  onTreatmentChange(treatment: string): void {
    this.formTreatment = treatment;
    if (treatment !== 'TAXABLE') this.formRatePercent = null;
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
    if (!this.canManage() || this.saving()) return;
    const editing = this.editing();
    const invalid = validateSystemVatForm({
      creating: editing === null,
      code: this.formCode,
      name: this.formName,
      taxTreatment: this.formTreatment,
      ratePercent: this.formRatePercent,
      effectiveFrom: this.formEffectiveFrom,
      effectiveTo: this.formEffectiveTo,
      reason: this.formReason,
    });
    if (invalid) {
      this.formError.set(invalid);
      return;
    }
    const request: Observable<SystemVatItem> = editing
      ? this.api.update(editing.code, {
          name: this.formName.trim(),
          description: this.formDescription.trim(),
          einvoiceTaxCode: this.formEinvoiceTaxCode.trim(),
          effectiveFrom: this.formEffectiveFrom || null,
          effectiveTo: this.formEffectiveTo || null,
          clearEffectiveFrom: !this.formEffectiveFrom && editing.effectiveFrom !== null,
          clearEffectiveTo: !this.formEffectiveTo && editing.effectiveTo !== null,
          reason: this.formReason.trim(),
          expectedVersion: editing.version,
        })
      : this.api.create({
          code: this.formCode.trim().toUpperCase(),
          name: this.formName.trim(),
          description: this.formDescription.trim(),
          taxTreatment: this.formTreatment,
          ratePercent: this.formTreatment === 'TAXABLE' ? this.formRatePercent : null,
          einvoiceTaxCode: this.formEinvoiceTaxCode.trim(),
          effectiveFrom: this.formEffectiveFrom || null,
          effectiveTo: this.formEffectiveTo || null,
          reason: this.formReason.trim(),
        });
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
          ? 'Đã lưu phân loại thuế ' + item.name + ' (' + item.code + ').'
          : 'Đã tạo phân loại thuế ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => this.formError.set(describeSystemVatError(e)),
    });
  }

  confirmStatus(): void {
    const target = this.statusTarget();
    if (!this.canManage() || !target || this.saving()) return;
    const invalid = validateSystemVatReason(this.reason());
    if (invalid) {
      this.statusError.set(invalid);
      return;
    }
    const nextStatus = this.nextStatus();
    this.saving.set(true);
    this.statusError.set('');
    this.dependencyCount.set(null);
    this.api.changeStatus(target.code, {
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
          ? 'Đã kích hoạt phân loại thuế ' + item.name + ' (' + item.code + ').'
          : 'Đã ngưng phân loại thuế ' + item.name + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => {
        this.statusError.set(describeSystemVatError(e));
        this.dependencyCount.set(vatDependencyCount(e));
      },
    });
  }
}
