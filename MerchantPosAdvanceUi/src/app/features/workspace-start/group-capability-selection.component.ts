import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { ApiService } from '../../core/services/systems/api.service';
import { RouterLink } from '@angular/router';

/**
 * WP-01 (DEC-GRAD-01/09): danh mục capability lấy từ backend, không hardcode
 * ở frontend. GET /api/v1/groups/{groupId}/capability-selection trả `states`
 * cho mọi capability_definition đang ACTIVE (gồm ACCOUNTING từ V5_75) cộng
 * các capability đã chọn; frontend chỉ trình bày theo dữ liệu đó.
 * Backend hiện chưa trả name/description/dependencies trong View — các trường
 * optional dưới đây sẵn sàng dùng khi backend bổ sung; trong lúc chờ, nhãn
 * tiếng Việt lấy từ bảng trình bày theo code (chỉ là nhãn, không quyết định
 * capability nào tồn tại hay sẵn sàng).
 */
type Capability = string;

interface CapabilityState {
  capability: Capability;
  selected: boolean;
  enabled: boolean;
  readiness: boolean;
  effective: boolean;
  readinessReason?: string | null;
  remediationAction?: string | null;
  /** Chưa có trong contract hiện tại; dùng ngay khi backend bổ sung. */
  name?: string | null;
  description?: string | null;
  dependencies?: string[] | null;
}

interface CapabilityOption {
  code: Capability;
  label: string;
  description: string;
  dependencyHint: string | null;
  state: CapabilityState | null;
}

/** Nhãn trình bày theo code đã biết; code lạ vẫn hiển thị theo catalogue. */
const CAPABILITY_PRESENTATION: Readonly<Record<string, { label: string; description: string; dependencyHint: string | null }>> = {
  SALES: {
    label: 'Bán hàng & Đơn hàng',
    description: 'Quầy bán hàng POS, đơn hàng và thanh toán tại điểm bán.',
    dependencyHint: 'Cần điểm kinh doanh (Store) đang hoạt động.',
  },
  INVENTORY: {
    label: 'Quản lý kho',
    description: 'Theo dõi tồn kho, nhập hàng và kiểm kê tại các điểm bán.',
    dependencyHint: 'Cần chi nhánh hoạt động và dữ liệu tồn kho hợp lệ.',
  },
  FINANCE: {
    label: 'Thu chi & Dòng tiền',
    description: 'Tài khoản tiền, thu chi và đối soát dòng tiền.',
    dependencyHint: 'Cần tài khoản tiền hoặc tài khoản ngân hàng đang hoạt động.',
  },
  ACCOUNTING: {
    label: 'Kế toán & Thuế',
    description: 'Sổ kế toán, bút toán và tổng hợp dữ liệu phục vụ khai thuế.',
    dependencyHint: 'Cần thiết lập hệ thống tài khoản (COA) và hồ sơ thuế đã phê duyệt trước khi kích hoạt.',
  },
};

/** Diễn giải remediationAction của backend thành hướng dẫn tiếng Việt. */
const REMEDIATION_LABELS: Readonly<Record<string, string>> = {
  OPEN_MERCHANT_STORES: 'Mở quản lý cửa hàng để kiểm tra điểm kinh doanh.',
  OPEN_INVENTORY: 'Mở quản lý kho để kiểm tra chi nhánh và tồn kho.',
  CONFIGURE_PAYMENT_ACCOUNT: 'Thiết lập tài khoản tiền trong đơn vị kinh doanh.',
  CONFIGURE_ACCOUNTING: 'Thiết lập hệ thống tài khoản và hồ sơ thuế trong phân hệ Kế toán.',
};

interface CapabilitySelection {
  selected: Capability[];
  configured: Capability[];
  actions: string[];
  states?: CapabilityState[];
}

@Component({
  selector: 'app-group-capability-selection',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <section class="pos-surface p-4 space-y-3">
      <div class="flex items-center justify-between gap-2">
        <h2 class="text-sm font-semibold text-greyScale-900 m-0">Nhu cầu vận hành của hệ thống</h2>
        <span class="text-xs text-greyScale-500">Điều kiện sẵn sàng áp dụng theo dữ liệu thực tế</span>
      </div>
      @if (busy()) {
        <p role="status" aria-live="polite" class="text-xs text-greyScale-600 m-0">Đang cập nhật phân hệ...</p>
      }
      @if (error()) {
        <div role="alert" class="pos-alert pos-alert--error flex-wrap items-center justify-between gap-2">
          <span class="text-xs">{{ error() }}</span>
          <button type="button" class="btn-sm btn-secondary" [disabled]="busy()" (click)="load()">Thử lại</button>
        </div>
      }
      @if (snapshot(); as selection) {
        <ul class="divide-y divide-greyScale-100 m-0 p-0 list-none">
          @for (option of optionsOf(selection); track option.code) {
            <li class="py-3 flex flex-col gap-1.5 text-sm">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <label class="inline-flex items-center gap-2 text-greyScale-800 cursor-pointer">
                  <input
                    type="checkbox"
                    class="h-4 w-4 accent-primary-300"
                    [checked]="selection.selected.includes(option.code)"
                    [disabled]="busy() || !canEdit() || selection.configured.includes(option.code)"
                    (change)="toggle(option.code, $event)"
                  />
                  <span class="font-medium">{{ option.label }}</span>
                </label>
                <span class="sr-only">{{ option.code }}</span>
                <div class="flex items-center gap-2">
                  @if (stateOf(selection, option.code); as capState) {
                    @if (capState.effective) {
                      <span class="pos-status pos-status--success">Đang hoạt động</span>
                      @if (canEdit()) {
                        <button
                          type="button"
                          class="btn-sm btn-tertiary"
                          [disabled]="busy()"
                          (click)="configure(option.code, false)"
                        >
                          Ngừng chức năng
                        </button>
                      }
                    } @else if (capState.selected && capState.enabled && !capState.readiness) {
                      <span class="pos-status pos-status--warning">Chưa sẵn sàng</span>
                      @if (canEdit()) {
                        <button
                          type="button"
                          class="btn-sm btn-secondary"
                          [disabled]="busy()"
                          (click)="configure(option.code, true)"
                        >
                          Kiểm tra lại
                        </button>
                      }
                    } @else if (capState.selected) {
                      <span class="pos-status">Đã chọn — Chờ cấu hình, chưa kích hoạt</span>
                      @if (canEdit()) {
                        <button
                          type="button"
                          class="btn-sm btn-secondary"
                          [disabled]="busy() || !capState.readiness"
                          [title]="capState.readiness ? '' : 'Chưa đủ điều kiện sẵn sàng nên chưa thể kích hoạt'"
                          (click)="configure(option.code, true)"
                        >
                          Kiểm tra &amp; kích hoạt
                        </button>
                      }
                    } @else {
                      <span class="text-xs text-greyScale-400">Chưa chọn</span>
                    }
                  } @else {
                    @if (selection.selected.includes(option.code)) {
                      @if (selection.configured.includes(option.code)) {
                        <span class="pos-status pos-status--success">Đang hoạt động</span>
                        @if (canEdit()) {
                          <button
                            type="button"
                            class="btn-sm btn-tertiary"
                            [disabled]="busy()"
                            (click)="configure(option.code, false)"
                          >
                            Ngừng chức năng
                          </button>
                        }
                      } @else if (canEdit()) {
                        <span class="pos-status">Đã chọn — Chờ cấu hình, chưa kích hoạt</span>
                        <button
                          type="button"
                          class="btn-sm btn-secondary"
                          [disabled]="busy()"
                          (click)="configure(option.code, true)"
                        >
                          Kiểm tra &amp; kích hoạt
                        </button>
                      }
                    } @else {
                      <span class="text-xs text-greyScale-400">Chưa chọn</span>
                    }
                  }
                </div>
              </div>
              <p class="text-xs text-greyScale-500 m-0">{{ option.description }}</p>
              @if (option.dependencyHint) {
                <p class="text-xs text-greyScale-500 m-0">Điều kiện: {{ option.dependencyHint }}</p>
              }
              @if (option.state; as capState) {
                @if (!capState.readiness && (capState.readinessReason || option.dependencyHint)) {
                  <p class="text-xs text-amber-700 bg-amber-50/70 rounded px-2.5 py-1.5 m-0">
                    Chưa sẵn sàng{{ capState.readinessReason ? ': ' + capState.readinessReason : '.' }}
                    @if (remediationLabel(capState.remediationAction); as remediation) {
                      {{ remediation }}
                    }
                    @if (capState.remediationAction === 'CONFIGURE_PAYMENT_ACCOUNT') {
                      <a class="underline font-medium" routerLink="/dashboard/settlements/money-accounts">
                        Thiết lập tài khoản tiền
                      </a>
                    }
                  </p>
                }
              }
            </li>
          }
        </ul>
      }
    </section>
  `,
})
export class GroupCapabilitySelectionComponent {
  readonly groupId = input.required<string>();
  readonly snapshot = signal<CapabilitySelection | null>(null);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly canEdit = computed(() => this.snapshot()?.actions.includes('EDIT_CAPABILITY_SELECTION') === true);
  /**
   * Danh sách hiển thị = catalogue backend (`states`: definition ACTIVE +
   * đã chọn). Nếu backend cũ chưa trả `states`, suy ra từ selected/configured
   * để không mất trạng thái đã lưu; capability mới chỉ xuất hiện khi backend
   * có definition ACTIVE tương ứng.
   */
  optionsOf(selection: CapabilitySelection): CapabilityOption[] {
    const states = selection.states ?? [];
    const codes = states.length
      ? states.map((item) => item.capability)
      : [...new Set([...selection.selected, ...selection.configured])];
    return codes.map((code) => {
      const state = this.stateOf(selection, code);
      const presentation = CAPABILITY_PRESENTATION[code];
      return {
        code,
        label: state?.name?.trim() || presentation?.label || code,
        description: state?.description?.trim() || presentation?.description || 'Phân hệ vận hành của hệ thống.',
        dependencyHint: state?.dependencies?.length
          ? `Phụ thuộc: ${state.dependencies.join(', ')}`
          : presentation?.dependencyHint ?? null,
        state,
      };
    });
  }

  stateOf(selection: CapabilitySelection, code: Capability): CapabilityState | null {
    return selection.states?.find((item) => item.capability === code) ?? null;
  }

  remediationLabel(action: string | null | undefined): string | null {
    return action ? REMEDIATION_LABELS[action] ?? null : null;
  }

  private readonly api = inject(ApiService);
  private readonly destroyRef = inject(DestroyRef);

  constructor() {
    effect((onCleanup) => {
      const subscription = this.read(this.groupId());
      onCleanup(() => subscription.unsubscribe());
    });
  }

  load(): void {
    this.read(this.groupId());
  }

  private read(groupId: string) {
    this.snapshot.set(null);
    this.busy.set(true);
    this.error.set('');
    return this.api.get<CapabilitySelection>(this.path(groupId)).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.groupId() === groupId) this.busy.set(false); }),
    ).subscribe({
      next: (value) => { if (this.groupId() === groupId) this.snapshot.set(value); },
      error: () => { if (this.groupId() === groupId) this.error.set('Không thể tải nhu cầu vận hành.'); },
    });
  }

  toggle(capability: Capability, event: Event): void {
    if (event.target instanceof HTMLInputElement) this.save(capability, event.target.checked);
  }

  configure(capability: Capability, enabled: boolean): void {
    this.write(capability, { enabled }, '/configuration');
  }

  private save(capability: Capability, selected: boolean): void {
    this.write(capability, { selected }, '');
  }

  private write(capability: Capability, change: { selected: boolean } | { enabled: boolean }, suffix: string): void {
    if (this.busy() || !this.canEdit()) return;
    const groupId = this.groupId();
    this.error.set('');
    this.busy.set(true);
    this.api.put<CapabilitySelection>(`${this.path(groupId)}/${capability}${suffix}`, change).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.groupId() === groupId) this.busy.set(false); }),
    ).subscribe({
      next: (value) => { if (this.groupId() === groupId) this.snapshot.set(value); },
      error: () => {
        if (this.groupId() !== groupId) return;
        this.snapshot.set(null);
        this.error.set('Không thể cập nhật nhu cầu. Tải lại để kiểm tra quyền và dữ liệu hiện tại.');
      },
    });
  }

  private path(groupId: string): string {
    return `/api/v1/groups/${encodeURIComponent(groupId)}/capability-selection`;
  }
}

