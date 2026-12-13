import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs/operators';
import { ApiService } from '../../core/services/systems/api.service';

type Capability = 'FINANCE' | 'SALES' | 'INVENTORY';

interface CapabilitySelection {
  selected: Capability[];
  configured: Capability[];
  actions: string[];
}

@Component({
  selector: 'app-group-capability-selection',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-2">
      <h2 class="font-semibold">Nhu cầu vận hành</h2>
      @if (busy()) {
        <p aria-live="polite">Đang cập nhật nhu cầu...</p>
      }
      @if (error()) {
        <p role="alert">{{ error() }}</p>
        <button type="button" class="btn-md border" [disabled]="busy()" (click)="load()">Thử lại</button>
      }
      @if (snapshot(); as selection) {
        <ul>
          @for (option of options; track option.code) {
            <li>
              <label>
                <input type="checkbox" [checked]="selection.selected.includes(option.code)"
                  [disabled]="busy() || !canEdit() || selection.configured.includes(option.code)"
                  (change)="toggle(option.code, $event)" />
                {{ option.label }}
              </label>
              @if (selection.selected.includes(option.code)) {
                @if (selection.configured.includes(option.code)) {
                  <span> · Đã cấu hình</span>
                  @if (canEdit()) {
                    <button type="button" class="btn-md border" [disabled]="busy()"
                      (click)="configure(option.code, false)">Ngừng chức năng</button>
                  }
                } @else if (canEdit()) {
                  <button type="button" class="btn-md border" [disabled]="busy()"
                    (click)="configure(option.code, true)">Kiểm tra và kích hoạt</button>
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
    { code: 'FINANCE', label: 'Thu chi' },
    { code: 'SALES', label: 'Bán hàng' },
    { code: 'INVENTORY', label: 'Quản lý kho' },
  ];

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
