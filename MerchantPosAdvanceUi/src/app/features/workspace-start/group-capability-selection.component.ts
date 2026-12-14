import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { ApiService } from '../../core/services/systems/api.service';

type Capability = 'FINANCE' | 'SALES' | 'INVENTORY';

interface CapabilityState {
  capability: Capability;
  selected: boolean;
  enabled: boolean;
  readiness: boolean;
  effective: boolean;
  readinessReason?: string | null;
  remediationAction?: string | null;
}

interface CapabilitySelection {
  selected: Capability[];
  configured: Capability[];
  actions: string[];
  states?: CapabilityState[];
}

@Component({
  selector: 'app-group-capability-selection',
  changeDetection: ChangeDetectionStrategy.OnPush,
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
          @for (option of options; track option.code) {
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
                      <span class="pos-status">Đã chọn — Chưa kích hoạt</span>
                      @if (canEdit()) {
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
                        <span class="pos-status">Đã chọn — Chưa kích hoạt</span>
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
              @if (stateOf(selection, option.code); as capState) {
                @if (capState.selected && !capState.readiness && capState.readinessReason) {
                  <p class="text-xs text-amber-700 bg-amber-50/70 rounded px-2.5 py-1.5 m-0">
                    {{ capState.readinessReason }}
                    @if (capState.remediationAction) {
                      — {{ capState.remediationAction }}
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
  readonly options: ReadonlyArray<{ code: Capability; label: string }> = [
    { code: 'SALES', label: 'Bán hàng & Đơn hàng' },
    { code: 'INVENTORY', label: 'Quản lý kho' },
    { code: 'FINANCE', label: 'Thu chi & Dòng tiền' },
  ];

  stateOf(selection: CapabilitySelection, code: Capability): CapabilityState | null {
    return selection.states?.find((item) => item.capability === code) ?? null;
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
