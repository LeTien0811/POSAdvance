import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import {
  EMPTY, Observable, Subject, catchError, finalize, map, of, switchMap, takeUntil, tap,
} from 'rxjs';
import { DialogModule } from 'primeng/dialog';
import { TableLazyLoadEvent, TableModule } from 'primeng/table';
import { suggestCategoryCode } from '@pos-advance/shared';
import { SystemSessionService } from '../../core/system-session.service';
import {
  SystemUnitItem,
  SystemUnitPage,
  SystemUnitStatus,
  SystemUnitsApi,
  UNIT_GROUPS,
  UNIT_GROUP_LABELS,
  UnitDependencyBreakdown,
  describeSystemUnitError,
  systemUnitAccess,
  unitDependencyBreakdown,
} from './system-units.api';

export const SYSTEM_UNIT_CODE_MAX = 32;
export const SYSTEM_UNIT_NAME_MAX = 120;
export const SYSTEM_UNIT_SYMBOL_MAX = 24;
export const SYSTEM_UNIT_REASON_MAX = 500;

/** Validate form tạo/sửa phía FE (Backend vẫn chốt lại 400/409). */
export function validateSystemUnitForm(input: {
  readonly creating: boolean;
  readonly code: string;
  readonly displayName: string;
  readonly symbol: string;
  readonly allowFractional: boolean;
  readonly decimalPrecision: number | null;
  readonly reason: string;
  readonly unitGroup?: string;
  readonly standardBaseCode?: string;
  readonly standardFactor?: number | null;
  readonly standardBaseGroup?: string | null;
}): string {
  const code = input.code.trim();
  if (input.creating) {
    if (!code) return 'Cần nhập mã đơn vị.';
    if (!/^SYS_.+/i.test(code)) {
      return 'Mã đơn vị hệ thống phải bắt đầu bằng SYS_ (ví dụ SYS_KET).';
    }
    if (code.length > SYSTEM_UNIT_CODE_MAX) {
      return 'Mã đơn vị tạo mới tối đa ' + SYSTEM_UNIT_CODE_MAX + ' ký tự.';
    }
  }
  if (!input.displayName.trim()) return 'Cần nhập tên hiển thị.';
  if (input.displayName.trim().length > SYSTEM_UNIT_NAME_MAX) {
    return 'Tên hiển thị tối đa ' + SYSTEM_UNIT_NAME_MAX + ' ký tự.';
  }
  if (!input.symbol.trim()) return 'Cần nhập ký hiệu.';
  if (input.symbol.trim().length > SYSTEM_UNIT_SYMBOL_MAX) {
    return 'Ký hiệu tối đa ' + SYSTEM_UNIT_SYMBOL_MAX + ' ký tự.';
  }
  const precision = input.decimalPrecision ?? 0;
  if (!Number.isInteger(precision) || precision < 0 || precision > 4) {
    return 'Số chữ số thập phân phải là số nguyên từ 0 đến 4.';
  }
  if (!input.allowFractional && precision !== 0) {
    return 'Đơn vị không cho phép số thập phân thì số chữ số thập phân phải bằng 0.';
  }
  const standardBaseCode = (input.standardBaseCode ?? '').trim().toUpperCase();
  const standardFactor = input.standardFactor ?? null;
  if (standardBaseCode && (standardFactor === null
    || !Number.isFinite(standardFactor) || standardFactor <= 0)) {
    return 'Đã nhập mã đơn vị chuẩn quy đổi thì cần nhập hệ số quy đổi lớn hơn 0.';
  }
  if (!standardBaseCode && standardFactor !== null) {
    return 'Đã nhập hệ số quy đổi thì cần nhập mã đơn vị chuẩn quy đổi, '
      + 'hoặc xóa hệ số nếu không dùng quy đổi chuẩn.';
  }
  if (standardBaseCode && standardBaseCode === code.toUpperCase()) {
    return 'Đơn vị chuẩn quy đổi không được trùng chính đơn vị đang tạo/sửa.';
  }
  if (standardBaseCode && input.unitGroup && input.standardBaseGroup
    && input.standardBaseGroup !== input.unitGroup) {
    const groupLabel = UNIT_GROUP_LABELS[input.unitGroup] ?? input.unitGroup;
    const baseGroupLabel = UNIT_GROUP_LABELS[input.standardBaseGroup]
      ?? input.standardBaseGroup;
    return 'Nhóm đo lường ' + groupLabel + ' không khớp đơn vị chuẩn '
      + standardBaseCode + ' thuộc nhóm ' + baseGroupLabel
      + '. Đơn vị chuẩn phải cùng nhóm đo lường; hãy giữ nguyên nhóm '
      + baseGroupLabel + ', hoặc xóa quy đổi chuẩn rồi chọn đơn vị chuẩn '
      + 'thuộc nhóm ' + groupLabel + '.';
  }
  return validateSystemUnitReason(input.reason);
}

export function validateSystemUnitReason(reason: string): string {
  const trimmed = reason.trim();
  if (!trimmed) return 'Cần nhập lý do trước khi xác nhận.';
  if (trimmed.length > SYSTEM_UNIT_REASON_MAX) {
    return 'Lý do tối đa ' + SYSTEM_UNIT_REASON_MAX + ' ký tự sau khi cắt khoảng trắng.';
  }
  return '';
}

/**
 * Logic view trang đơn vị tính hệ thống (Đợt 3A Commit 3): p-table
 * lazy phân trang Backend, lọc nhóm/trạng thái, tìm kiếm literal,
 * modal tạo/sửa (mã SYS_ bất biến khi sửa, gợi ý mã từ tên, khóa
 * nhóm/thập phân/quy đổi chuẩn theo fieldsLocked của Backend), modal
 * ngưng/kích hoạt reason bắt buộc + breakdown phụ thuộc khi 409.
 * HTML/CSS/API/route tách file riêng. Guard FE: Subject + switchMap
 * hủy request cũ, đổi lọc đóng modal, keepNotice sau lưu, onLazyLoad
 * không bắn đúp, [first] đồng bộ.
 */
@Component({
  selector: 'app-system-units-page',
  standalone: true,
  imports: [FormsModule, TableModule, DialogModule],
  templateUrl: './system-units.page.html',
  styleUrls: ['./system-units.page.css'],
})
export class SystemUnitsPageComponent {
  private readonly api = inject(SystemUnitsApi);
  private readonly session = inject(SystemSessionService);
  private readonly destroyRef = inject(DestroyRef);

  readonly unitGroups = UNIT_GROUPS;
  readonly groupLabels = UNIT_GROUP_LABELS;
  readonly rows = signal<readonly SystemUnitItem[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly loading = signal(false);
  readonly loaded = signal(false);
  readonly error = signal('');
  readonly notice = signal('');
  readonly statusFilter = signal<'' | SystemUnitStatus>('');
  readonly groupFilter = signal('');
  readonly editorOpen = signal(false);
  readonly statusOpen = signal(false);
  readonly saving = signal(false);
  readonly editing = signal<SystemUnitItem | null>(null);
  readonly statusTarget = signal<SystemUnitItem | null>(null);
  readonly formError = signal('');
  readonly statusError = signal('');
  readonly breakdown = signal<UnitDependencyBreakdown | null>(null);
  readonly reason = signal('');
  searchText = '';
  formCode = '';
  formDisplayName = '';
  formSymbol = '';
  formGroup = 'COUNT';
  formAllowFractional = false;
  formPrecision: number | null = 0;
  formStandardBaseCode = '';
  formStandardFactor: number | null = null;
  formDescription = '';
  formReason = '';
  private formCodeManuallyEdited = false;

  private readonly access = computed(() => systemUnitAccess(this.session.views()));
  readonly canRead = computed(() => this.access().canRead);
  readonly canManage = computed(() => this.access().canManage);
  readonly nextStatus = computed<SystemUnitStatus>(() =>
    this.statusTarget()?.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE');
  readonly reasonLength = computed(() => this.reason().trim().length);
  readonly fieldsLocked = computed(() => this.editing()?.fieldsLocked ?? false);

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

  selectStatus(status: '' | SystemUnitStatus): void {
    if (this.statusFilter() === status) return;
    this.statusFilter.set(status);
    this.applyFilters();
  }

  selectGroup(group: string): void {
    if (this.groupFilter() === group) return;
    this.groupFilter.set(group);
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
    this.breakdown.set(null);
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
          unitGroup: this.groupFilter(),
          status: this.statusFilter(),
          page: this.page(),
          size: this.size(),
          keepNotice,
        };
        if (!this.canRead()) {
          return of({ page: null as SystemUnitPage | null, error: null as unknown });
        }
        return this.api.list(request.keyword, request.unitGroup, request.status,
          request.page, request.size).pipe(
          map(page => ({ page: page as SystemUnitPage | null, error: null as unknown })),
          catchError(error => of({ page: null as SystemUnitPage | null, error })),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(({ page, error }) => {
      this.loading.set(false);
      if (error !== null || page === null) {
        if (error !== null) this.error.set(describeSystemUnitError(error));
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
    this.formCode = 'SYS_';
    this.formDisplayName = '';
    this.formSymbol = '';
    this.formGroup = 'COUNT';
    this.formAllowFractional = false;
    this.formPrecision = 0;
    this.formStandardBaseCode = '';
    this.formStandardFactor = null;
    this.formDescription = '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openEdit(item: SystemUnitItem): void {
    if (!this.canManage() || this.saving()) return;
    this.editing.set(item);
    this.formCodeManuallyEdited = true;
    this.formCode = item.code;
    this.formDisplayName = item.displayName;
    this.formSymbol = item.symbol;
    this.formGroup = item.unitGroup;
    this.formAllowFractional = item.allowFractional;
    this.formPrecision = item.decimalPrecision;
    this.formStandardBaseCode = item.standardBaseCode ?? '';
    this.formStandardFactor = item.standardFactor;
    this.formDescription = item.description ?? '';
    this.formReason = '';
    this.formError.set('');
    this.editorOpen.set(true);
  }

  openStatus(item: SystemUnitItem): void {
    if (!this.canManage() || this.saving()) return;
    this.statusTarget.set(item);
    this.reason.set('');
    this.statusError.set('');
    this.breakdown.set(null);
    this.statusOpen.set(true);
  }

  onFormCodeInput(): void {
    this.formCodeManuallyEdited = true;
  }

  onFormNameBlur(): void {
    if (this.editing() || this.formCodeManuallyEdited) return;
    this.formCode = suggestCategoryCode(this.formDisplayName, 'SYS_')
      .slice(0, SYSTEM_UNIT_CODE_MAX).replace(/_+$/g, '');
  }

  /**
   * Nhóm đo lường khóa theo đơn vị chuẩn quy đổi: còn mã chuẩn (ví dụ
   * CM quy đổi về METER thuộc Chiều dài) thì không đổi nhóm sang
   * Diện tích được, tránh gửi cặp lệch dimension lên Backend. Muốn
   * đổi nhóm phải xóa mã/hệ số chuẩn trước; fieldsLocked của Backend
   * (đã có dữ liệu tham chiếu) vẫn khóa toàn bộ như cũ.
   */
  groupLocked(): boolean {
    return this.fieldsLocked() || this.formStandardBaseCode.trim().length > 0;
  }

  onStandardBaseCodeChange(value: string): void {
    this.formStandardBaseCode = value;
    // Xóa mã chuẩn thì xóa luôn hệ số để mở khóa nhóm đo lường,
    // không để lại cặp quy đổi dở dang bị Backend chặn 400.
    if (!value.trim()) this.formStandardFactor = null;
  }

  onFractionalToggle(checked: boolean): void {
    this.formAllowFractional = checked;
    if (!checked) this.formPrecision = 0;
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
    const invalid = validateSystemUnitForm({
      creating: editing === null,
      code: this.formCode,
      displayName: this.formDisplayName,
      symbol: this.formSymbol,
      allowFractional: this.formAllowFractional,
      decimalPrecision: this.formPrecision,
      reason: this.formReason,
      unitGroup: this.formGroup,
      standardBaseCode: this.formStandardBaseCode,
      standardFactor: this.formStandardFactor,
      standardBaseGroup: this.rows().find(item =>
        item.code.toUpperCase()
          === this.formStandardBaseCode.trim().toUpperCase())?.unitGroup ?? null,
    });
    if (invalid) {
      this.formError.set(invalid);
      return;
    }
    const payload = {
      ...(editing ? {} : { code: this.formCode.trim().toUpperCase() }),
      displayName: this.formDisplayName.trim(),
      symbol: this.formSymbol.trim(),
      unitGroup: this.formGroup,
      decimalPrecision: this.formAllowFractional ? (this.formPrecision ?? 0) : 0,
      allowFractional: this.formAllowFractional,
      standardBaseCode: this.formStandardBaseCode.trim()
        ? this.formStandardBaseCode.trim().toUpperCase() : null,
      standardFactor: this.formStandardBaseCode.trim() ? this.formStandardFactor : null,
      description: this.formDescription.trim(),
      reason: this.formReason.trim(),
      ...(editing ? { expectedVersion: editing.version } : {}),
    };
    const request: Observable<SystemUnitItem> = editing
      ? this.api.update(editing.code, payload)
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
          ? 'Đã lưu đơn vị ' + item.displayName + ' (' + item.code + ').'
          : 'Đã tạo đơn vị ' + item.displayName + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => this.formError.set(describeSystemUnitError(e)),
    });
  }

  confirmStatus(): void {
    const target = this.statusTarget();
    if (!this.canManage() || !target || this.saving()) return;
    const invalid = validateSystemUnitReason(this.reason());
    if (invalid) {
      this.statusError.set(invalid);
      return;
    }
    const nextStatus = this.nextStatus();
    this.saving.set(true);
    this.statusError.set('');
    this.breakdown.set(null);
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
          ? 'Đã kích hoạt đơn vị ' + item.displayName + ' (' + item.code + ').'
          : 'Đã ngưng đơn vị ' + item.displayName + ' (' + item.code + ').');
        this.load(true);
      },
      error: e => {
        this.statusError.set(describeSystemUnitError(e));
        this.breakdown.set(unitDependencyBreakdown(e));
      },
    });
  }
}
