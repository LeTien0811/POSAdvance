import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, Subscription, finalize, forkJoin, timer } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  EffectiveShiftStatus,
  OperationalShift,
  OperationalShiftExtensionAudit,
  OperationalShiftService,
  ShiftStaff,
  formatInStoreZone,
  toStoreDeadlineIso,
} from '../../../../../../core/services/finance/operational-shift.service';
import { CashShift } from '../../../../../../shared/interfaces/cash-shift.interface';

@Component({
  selector: 'app-operational-shifts',
  imports: [FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="space-y-4 border border-greyScale-200 rounded-lg p-4 bg-white">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h2 class="title-h3 m-0">Phiên vận hành</h2>
          <p class="text-xs text-greyScale-600 m-0">
            Store: <span class="font-mono">{{ storeId() }}</span> · Múi giờ:
            <span class="font-mono font-semibold">{{ effectiveZone() }}</span>
          </p>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <label class="text-xs flex items-center gap-1.5">
            <input type="checkbox" [ngModel]="backlogOnly()" (ngModelChange)="toggleBacklog($event)" />
            Ca tồn đọng / đang mở ({{ backlogCount() }})
          </label>
          <button class="btn-md btn-secondary" type="button" (click)="load()" [disabled]="busy()">Tải lại</button>
        </div>
      </div>

      @if (error()) {
        <p role="alert" class="text-sm text-alertError-200 bg-alertError-25 border border-alertError-100 rounded p-2 m-0">
          {{ error() }}
        </p>
      }

      <div class="space-y-2 border-t border-greyScale-100 pt-3">
        <p class="text-xs font-semibold text-greyScale-700 m-0">Mở ca vận hành cho nhân viên</p>
        @if (!staff().length) {
          <p class="text-xs text-greyScale-500 m-0">Không có nhân viên cần mở ca tại chi nhánh này.</p>
        }
        @for (member of staff(); track member.membershipDomain + member.membershipId) {
          <div class="flex flex-wrap items-end gap-2 p-2.5 border border-greyScale-100 rounded-md">
            <div class="min-w-44 text-xs">
              <div class="font-mono font-semibold text-greyScale-800">{{ member.membershipId }}</div>
              <div class="text-greyScale-500">{{ member.membershipDomain }}</div>
            </div>
            <label class="text-xs flex flex-col gap-1">
              <span>Ngày hết hạn ({{ effectiveZone() }})</span>
              <input class="p-inputtext p-component" type="date" [(ngModel)]="openDates[memberKey(member)]" />
            </label>
            <label class="text-xs flex flex-col gap-1">
              <span>Giờ hết hạn</span>
              <input class="p-inputtext p-component" type="time" [(ngModel)]="openTimes[memberKey(member)]" />
            </label>
            <button
              class="btn-md btn-primary"
              type="button"
              (click)="open(member)"
              [disabled]="busy() || !openDates[memberKey(member)] || !openTimes[memberKey(member)]"
            >
              Mở ca
            </button>
          </div>
        }
      </div>

      <div class="space-y-2 border-t border-greyScale-100 pt-3">
        @for (shift of shifts(); track shift.id) {
          <div class="border border-greyScale-100 rounded-md p-3 space-y-2">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="space-y-0.5 text-xs">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="font-mono font-semibold text-greyScale-800">{{ shift.membershipId }}</span>
                  <span class="px-2 py-0.5 rounded font-semibold" [class]="statusClass(effectiveStatusOf(shift))">
                    {{ statusLabel(effectiveStatusOf(shift)) }}
                  </span>
                  @if (remainingLabel(shift); as rem) {
                    <span class="text-greyScale-600">{{ rem }}</span>
                  }
                </div>
                <div class="text-greyScale-600">
                  Mở lúc: {{ formatZone(shift.openedAt) }} · Hạn: {{ formatZone(shift.authorizedUntil) }} · Người mở:
                  <span class="font-mono">{{ shift.openedBy }}</span>
                </div>
                @if (effectiveStatusOf(shift) === 'EXPIRED') {
                  <p class="text-alertWarning-200 font-semibold m-0">
                    Ca đã hết thời hạn quyền vận hành nhưng chưa đối chiếu/kết ca. Bạn có thể gia hạn hoặc bắt đầu kết ca.
                  </p>
                }
              </div>

              <div class="flex flex-wrap gap-2">
                @if (shift.status === 'OPEN') {
                  <button class="btn-md btn-secondary" type="button" (click)="toggleExtend(shift)" [disabled]="busy()">
                    Gia hạn
                  </button>
                  <button class="btn-md btn-secondary" type="button" (click)="startClosing(shift)" [disabled]="busy()">
                    Bắt đầu kết ca
                  </button>
                }
                @if (shift.status === 'CLOSING' && canReconcile()) {
                  <button class="btn-md btn-primary" type="button" (click)="select(shift)" [disabled]="busy()">
                    Đối chiếu và kết ca
                  </button>
                }
                <button class="btn-md btn-secondary" type="button" (click)="toggleAudit(shift)" [disabled]="busy()">
                  Lịch sử gia hạn
                </button>
              </div>
            </div>

            @if (extending()?.id === shift.id) {
              <div class="border-t border-greyScale-100 pt-2 flex flex-wrap items-end gap-2 bg-greyScale-25 p-2 rounded">
                <div class="w-full text-xs text-greyScale-600">
                  Thời hạn hiện hữu: <span class="font-semibold">{{ formatZone(shift.authorizedUntil) }}</span>
                </div>
                <label class="text-xs flex flex-col gap-1">
                  <span>Ngày gia hạn ({{ effectiveZone() }})</span>
                  <input class="p-inputtext p-component" type="date" [(ngModel)]="extendDate" />
                </label>
                <label class="text-xs flex flex-col gap-1">
                  <span>Giờ gia hạn</span>
                  <input class="p-inputtext p-component" type="time" [(ngModel)]="extendTime" />
                </label>
                <label class="text-xs flex flex-col gap-1 flex-1 min-w-44">
                  <span>Lý do gia hạn (bắt buộc)</span>
                  <input class="p-inputtext p-component" type="text" [(ngModel)]="extendReason" maxlength="1000" />
                </label>
                <button
                  class="btn-md btn-primary"
                  type="button"
                  (click)="confirmExtend(shift)"
                  [disabled]="busy() || !extendDate || !extendTime || !extendReason.trim()"
                >
                  Xác nhận gia hạn
                </button>
              </div>
            }

            @if (auditShiftId() === shift.id) {
              <div class="border-t border-greyScale-100 pt-2 text-xs space-y-1">
                <p class="font-semibold text-greyScale-700 m-0">Audit gia hạn ca:</p>
                @if (!auditRows().length) {
                  <p class="text-greyScale-500 m-0">Chưa có lần gia hạn nào.</p>
                }
                @for (a of auditRows(); track a.id) {
                  <p class="m-0 text-greyScale-700">
                    {{ formatZone(a.extendedAt) }} · {{ formatZone(a.previousAuthorizedUntil) }} →
                    {{ formatZone(a.newAuthorizedUntil) }} · Lý do: {{ a.reason }} · Bởi
                    <span class="font-mono">{{ a.extendedBySubject }}</span> (v{{ a.previousVersion }} → v{{ a.newVersion }})
                  </p>
                }
              </div>
            }
          </div>
        }
      </div>

      <div class="flex gap-2">
        <button class="btn-md btn-secondary" type="button" (click)="paginate(-1)" [disabled]="page() === 0 || busy()">
          Trang trước
        </button>
        <button class="btn-md btn-secondary" type="button" (click)="paginate(1)" [disabled]="shifts().length < 50 || busy()">
          Trang sau
        </button>
      </div>

      @if (selected(); as shift) {
        <div class="grid gap-2 border-t border-greyScale-200 pt-3">
          <p class="text-xs font-semibold m-0">Đối chiếu &amp; kết ca {{ shift.id }}</p>
          <div class="flex flex-wrap items-center gap-2">
            <label class="text-xs">Ngày kiểm tiền <input type="date" [(ngModel)]="date" /></label>
            <button type="button" class="btn-md btn-secondary" (click)="reconcile(shift)" [disabled]="!date || busy()">
              Tải số liệu CASH
            </button>
          </div>
          @if (period(); as cash) {
            <p class="text-xs m-0">CASH dự kiến {{ cash.expected }} · Đã đếm {{ cash.counted ?? 'Chưa đếm' }}</p>
            @if (cash.status === 'OPEN') {
              <div class="flex flex-wrap gap-2 items-end">
                <label class="text-xs">Tiền thực đếm <input type="text" inputmode="decimal" [(ngModel)]="counted" /></label>
                <label class="text-xs">Lý do <input type="text" [(ngModel)]="reason" maxlength="1000" /></label>
                <label class="text-xs"><input type="checkbox" [(ngModel)]="lastCustomerHandled" /> Đã xử lý khách cuối</label>
                <button
                  type="button"
                  class="btn-md btn-primary"
                  (click)="count(shift, cash)"
                  [disabled]="busy() || !lastCustomerHandled || !counted.trim() || !reason.trim()"
                >
                  Xác nhận kiểm tiền
                </button>
              </div>
            }
          }
          <button type="button" class="btn-md btn-primary w-fit" (click)="close(shift)" [disabled]="busy() || period()?.status === 'OPEN'">
            Xác nhận đóng ca
          </button>
        </div>
      }
    </section>
  `,
})
export class OperationalShiftsComponent {
  readonly storeId = input.required<string>();
  readonly zoneId = input<string | null>(null);
  private readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(OperationalShiftService);
  private readonly destroy = inject(DestroyRef);

  readonly effectiveZone = computed(() => this.zoneId() || 'Asia/Ho_Chi_Minh');
  readonly shifts = signal<OperationalShift[]>([]);
  readonly staff = signal<ShiftStaff[]>([]);
  readonly selected = signal<OperationalShift | null>(null);
  readonly extending = signal<OperationalShift | null>(null);
  readonly auditShiftId = signal<string | null>(null);
  readonly auditRows = signal<OperationalShiftExtensionAudit[]>([]);
  readonly period = signal<CashShift | null>(null);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly page = signal(0);
  readonly backlogOnly = signal(false);
  readonly nowMs = signal(Date.now());
  readonly backlogCount = computed(
    () => this.shifts().filter((s) => this.effectiveStatusOf(s) !== 'CLOSED').length,
  );

  openDates: Record<string, string> = {};
  openTimes: Record<string, string> = {};
  extendDate = '';
  extendTime = '';
  extendReason = '';
  date = '';
  counted = '';
  reason = '';
  lastCustomerHandled = false;
  private request?: Subscription;
  private attempt?: { payload: string; key: string };
  private openAttempt?: { payload: string; key: string };
  private extendAttempt?: { payload: string; key: string };

  constructor() {
    timer(10000, 10000)
      .pipe(takeUntilDestroyed(this.destroy))
      .subscribe(() => this.nowMs.set(Date.now()));

    effect(() => {
      this.auth.membershipId();
      this.auth.context.merchantId();
      this.storeId();
      untracked(() => {
        this.request?.unsubscribe();
        this.shifts.set([]);
        this.staff.set([]);
        this.selected.set(null);
        this.extending.set(null);
        this.auditShiftId.set(null);
        this.auditRows.set([]);
        this.period.set(null);
        this.error.set(null);
        this.openDates = {};
        this.openTimes = {};
        this.extendDate = '';
        this.extendTime = '';
        this.extendReason = '';
        this.date = '';
        this.counted = '';
        this.reason = '';
        this.lastCustomerHandled = false;
        this.attempt = undefined;
        this.openAttempt = undefined;
        this.extendAttempt = undefined;
        this.page.set(0);
        this.load();
      });
    });
  }

  memberKey(member: ShiftStaff): string {
    return `${member.membershipDomain}:${member.membershipId}`;
  }

  canReconcile() {
    return this.auth.can(PERMISSIONS.FINANCE.CASH_SHIFT_RECONCILIATION);
  }

  toggleBacklog(value: boolean) {
    this.backlogOnly.set(value);
    this.page.set(0);
    this.load();
  }

  load() {
    this.run(
      forkJoin({
        shifts: this.api.list(this.storeId(), this.page(), this.backlogOnly()),
        staff: this.api.staff(this.storeId()),
      }),
      (result) => {
        this.shifts.set(result.shifts);
        this.staff.set(result.staff);
      },
    );
  }

  paginate(delta: number) {
    this.page.update((page) => page + delta);
    this.load();
  }

  open(member: ShiftStaff) {
    const k = this.memberKey(member);
    const d = this.openDates[k];
    const t = this.openTimes[k];
    if (!d || !t) return;
    let deadlineIso: string;
    try {
      deadlineIso = toStoreDeadlineIso(d, t, this.effectiveZone());
    } catch (ex) {
      this.error.set(ex instanceof Error ? ex.message : 'Thời hạn ca không hợp lệ.');
      return;
    }
    const payload = JSON.stringify([this.storeId(), member.membershipId, member.membershipDomain, deadlineIso]);
    if (this.openAttempt?.payload !== payload) {
      this.openAttempt = { payload, key: crypto.randomUUID() };
    }
    this.run(this.api.open(this.storeId(), member, deadlineIso, this.openAttempt.key), () => {
      this.openAttempt = undefined;
      this.api.notifyShiftChanged(this.storeId());
      this.load();
    });
  }

  toggleExtend(shift: OperationalShift) {
    if (this.extending()?.id === shift.id) {
      this.extending.set(null);
      return;
    }
    this.extending.set(shift);
    this.extendDate = '';
    this.extendTime = '';
    this.extendReason = '';
    this.extendAttempt = undefined;
  }

  confirmExtend(shift: OperationalShift) {
    if (!this.extendDate || !this.extendTime || !this.extendReason.trim()) return;
    let deadlineIso: string;
    try {
      deadlineIso = toStoreDeadlineIso(this.extendDate, this.extendTime, this.effectiveZone());
    } catch (ex) {
      this.error.set(ex instanceof Error ? ex.message : 'Thời hạn gia hạn không hợp lệ.');
      return;
    }
    const reason = this.extendReason.trim();
    const payload = JSON.stringify([shift.id, shift.version, deadlineIso, reason]);
    if (this.extendAttempt?.payload !== payload) {
      this.extendAttempt = { payload, key: crypto.randomUUID() };
    }
    this.run(this.api.extend(shift, deadlineIso, reason, this.extendAttempt.key), () => {
      this.extendAttempt = undefined;
      this.extending.set(null);
      this.api.notifyShiftChanged(this.storeId());
      if (this.auditShiftId() === shift.id) {
        this.loadAudits(shift.id);
      }
      this.load();
    });
  }

  toggleAudit(shift: OperationalShift) {
    if (this.auditShiftId() === shift.id) {
      this.auditShiftId.set(null);
      this.auditRows.set([]);
      return;
    }
    this.loadAudits(shift.id);
  }

  private loadAudits(shiftId: string) {
    this.run(this.api.extensions(this.storeId(), shiftId), (rows) => {
      this.auditShiftId.set(shiftId);
      this.auditRows.set(rows);
    });
  }

  startClosing(shift: OperationalShift) {
    this.run(this.api.change(shift, 'start-closing'), () => {
      this.extending.set(null);
      this.api.notifyShiftChanged(this.storeId());
      this.load();
    });
  }

  select(shift: OperationalShift) {
    this.selected.set(shift);
    this.period.set(null);
    this.date = '';
    this.counted = '';
    this.reason = '';
    this.lastCustomerHandled = false;
    this.attempt = undefined;
  }

  reconcile(shift: OperationalShift) {
    this.run(this.api.reconcile(shift, this.date), (period) => this.period.set(period));
  }

  count(shift: OperationalShift, cash: CashShift) {
    if (!this.lastCustomerHandled) return;
    const payload = JSON.stringify([shift.id, cash.id, cash.revision, this.counted, this.reason]);
    if (this.attempt?.payload !== payload) this.attempt = { payload, key: crypto.randomUUID() };
    this.run(
      this.api.count(shift, cash, this.counted.trim(), this.reason.trim(), this.attempt.key),
      (period) => this.period.set(period),
    );
  }

  close(shift: OperationalShift) {
    this.run(this.api.change(shift, 'close', this.period()?.id), () => {
      this.api.notifyShiftChanged(this.storeId());
      this.selected.set(null);
      this.period.set(null);
      this.load();
    });
  }

  effectiveStatusOf(shift: OperationalShift): EffectiveShiftStatus {
    if (shift.effectiveStatus) {
      if (shift.effectiveStatus === 'OPEN' && shift.authorizedUntil) {
        const untilMs = Date.parse(shift.authorizedUntil);
        const nowRef = shift.serverTime ? this.nowMs() : this.nowMs();
        if (!Number.isNaN(untilMs) && nowRef >= untilMs) {
          return 'EXPIRED';
        }
      }
      return shift.effectiveStatus;
    }
    if (shift.status === 'OPEN' && (!shift.authorizedUntil || this.nowMs() >= Date.parse(shift.authorizedUntil))) {
      return 'EXPIRED';
    }
    return shift.status;
  }

  statusLabel(status: EffectiveShiftStatus): string {
    switch (status) {
      case 'OPEN':
        return 'Đang hoạt động';
      case 'EXPIRED':
        return 'Hết thời hạn (chưa kết ca)';
      case 'CLOSING':
        return 'Đang kết ca';
      case 'CLOSED':
        return 'Đã kết ca (đã đối chiếu)';
      default:
        return status;
    }
  }

  statusClass(status: EffectiveShiftStatus): string {
    switch (status) {
      case 'OPEN':
        return 'bg-alertSuccess-25 text-alertSuccess-200 border border-alertSuccess-100';
      case 'EXPIRED':
        return 'bg-alertWarning-25 text-alertWarning-200 border border-alertWarning-100';
      case 'CLOSING':
        return 'bg-primary-25 text-primary-300 border border-primary-100';
      default:
        return 'bg-greyScale-100 text-greyScale-700';
    }
  }

  remainingLabel(shift: OperationalShift): string | null {
    if (shift.status !== 'OPEN' || !shift.authorizedUntil) return null;
    const diffMin = Math.round((Date.parse(shift.authorizedUntil) - this.nowMs()) / 60000);
    if (Number.isNaN(diffMin)) return null;
    if (diffMin <= 0) return `Quá hạn ${Math.abs(diffMin)} phút`;
    const h = Math.floor(diffMin / 60);
    const m = diffMin % 60;
    return h > 0 ? `Còn ${h}g ${m}p` : `Còn ${m} phút`;
  }

  formatZone(iso: string | null | undefined): string {
    return formatInStoreZone(iso, this.effectiveZone());
  }

  private run<T>(request: Observable<T>, success: (result: T) => void) {
    this.request?.unsubscribe();
    this.busy.set(true);
    this.error.set(null);
    this.request = request
      .pipe(
        takeUntilDestroyed(this.destroy),
        finalize(() => this.busy.set(false)),
      )
      .subscribe({
        next: success,
        error: (error) => this.error.set(error?.error?.message ?? 'Không thể xử lý ca.'),
      });
  }
}
