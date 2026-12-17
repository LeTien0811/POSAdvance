import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule } from 'primeng/table';
import { SkeletonModule } from 'primeng/skeleton';
import { Observable, Subscription, finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { CashShiftService } from '../../../../../../core/services/finance/cash-shift.service';
import {
  CashFunding,
  CashShift,
  FloatDefault,
  FundingRequest,
} from '../../../../../../shared/interfaces/cash-shift.interface';
import { parseSafeAmount } from '../../../../../../shared/utils/financial-input';

@Component({
  selector: 'app-cash-funding-panel',
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, SkeletonModule],
  templateUrl: './cash-funding-panel.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CashFundingPanelComponent {
  readonly shift = input<CashShift | null>(null);
  readonly updated = output<CashShift>();
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(CashShiftService);
  private readonly destroy = inject(DestroyRef);
  readonly funding = signal<CashFunding[]>([]);
  readonly configuration = signal<FloatDefault | null>(null);
  readonly busy = signal(false);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly proposalUncertain = signal(false);
  readonly configurationLoaded = signal(false);
  kind: 'OPENING_FLOAT' | 'CASH_IN' = 'OPENING_FLOAT';
  amount = '';
  currency = '';
  note = '';
  defaultAmount = '';
  defaultCurrency = '';
  confirmation = signal<CashFunding | null>(null);
  receivedAmount = '';
  confirmationAccepted = false;
  private subscriptions: Subscription[] = [];
  private generation = 0;
  private attempt?: { shift: string; body: string; key: string };
  constructor() {
    effect(() => {
      this.auth.context.currentStoreId();
      this.auth.context.merchantId();
      this.shift();
      untracked(() => {
        this.generation++;
        this.subscriptions.forEach((s) => s.unsubscribe());
        this.subscriptions = [];
        this.funding.set([]);
        this.configuration.set(null);
        this.configurationLoaded.set(false);
        this.busy.set(false);
        this.loading.set(false);
        this.error.set(null);
        this.notice.set(null);
        this.confirmation.set(null);
        this.amount = '';
        this.currency = '';
        this.note = '';
        this.defaultAmount = '';
        this.defaultCurrency = '';
        this.load();
      });
    });
    this.destroy.onDestroy(() => this.subscriptions.forEach((s) => s.unsubscribe()));
  }
  private store() {
    return this.auth.context.currentStoreId();
  }
  canRead() {
    return this.auth.canAtStore(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY, this.store());
  }
  canFund() {
    const s = this.shift();
    return (
      !!s &&
      s.status === 'OPEN' &&
      s.storeId === this.store() &&
      s.merchantId === this.auth.merchantId() &&
      this.auth.canAtStore('CASH_SHIFT_FUND', s.storeId)
    );
  }
  canConfigure() {
    return (
      this.configurationLoaded() && this.auth.canAtStore('CASH_SHIFT_FLOAT_CONFIGURE', this.store())
    );
  }
  isConfirmed(f: CashFunding) {
    return !!this.shift()?.cashPosition?.entries.some((e) => e.sourceKey === `FUND:${f.id}`);
  }
  canConfirm(f: CashFunding) {
    const s = this.shift();
    return (
      !!s &&
      s.status === 'OPEN' &&
      s.id === f.shiftId &&
      s.storeId === this.store() &&
      f.storeId === s.storeId &&
      s.merchantId === this.auth.merchantId() &&
      f.merchantId === s.merchantId &&
      f.cashierId === s.cashierId &&
      s.cashierId === this.auth.membershipId() &&
      this.canRead() &&
      !s.cashPosition?.entries.some((e) => e.sourceKey === `FUND:${f.id}`)
    );
  }
  load() {
    const store = this.store();
    if (!store || !this.canRead()) return;
    const g = this.generation;
    this.loading.set(true);
    this.subscriptions.push(
      this.api
        .floatDefault(store)
        .pipe(
          finalize(() => {
            if (g === this.generation) this.loading.set(false);
          }),
          takeUntilDestroyed(this.destroy),
        )
        .subscribe({
          next: (c) => {
            if (g !== this.generation) return;
            if (c && (c.storeId !== store || c.merchantId !== this.auth.merchantId())) {
              this.error.set('Cấu hình không đúng Merchant/Store.');
              return;
            }
            this.configuration.set(c);
            this.configurationLoaded.set(true);
            this.defaultAmount = c ? String(c.amount) : '';
            this.defaultCurrency = c?.currencyCode ?? '';
          },
          error: () => {
            if (g === this.generation)
              this.error.set('Không tải được cấu hình quỹ. Không suy cấu hình lỗi là quỹ bằng 0.');
          },
        }),
    );
    const s = this.shift();
    if (!s || s.storeId !== store || s.merchantId !== this.auth.merchantId()) return;
    this.subscriptions.push(
      this.api
        .funding(s.id)
        .pipe(takeUntilDestroyed(this.destroy))
        .subscribe({
          next: (rows) => {
            if (g !== this.generation) return;
            if (
              rows.some(
                (f) => f.shiftId !== s.id || f.storeId !== store || f.merchantId !== s.merchantId,
              )
            ) {
              this.error.set('Dữ liệu bàn giao sai phạm vi.');
              return;
            }
            this.funding.set(rows);
          },
          error: () => {
            if (g === this.generation)
              this.error.set('Không tải được đề xuất bàn giao; kiểm tra quyền và thử lại.');
          },
        }),
    );
  }
  propose() {
    const s = this.shift();
    if (!s || this.busy() || !this.canFund() || this.proposalUncertain()) return;
    try {
      if (!this.note.trim() || !/^[A-Z]{3}$/.test(this.currency))
        throw new Error('Nhập ghi chú và mã tiền tệ gồm 3 chữ hoa.');
      const body: FundingRequest = {
        kind: this.kind,
        amount: parseSafeAmount(this.amount),
        currencyCode: this.currency,
        note: this.note.trim(),
      };
      const signature = JSON.stringify(body);
      if (!this.attempt || this.attempt.shift !== s.id || this.attempt.body !== signature)
        this.attempt = { shift: s.id, body: signature, key: crypto.randomUUID() };
      this.command(
        this.api.proposeFunding(s.id, body, this.attempt.key),
        () => {
          this.notice.set('Đã lưu đề xuất. Chưa ghi nhận tiền thực nhận; cashier phải xác nhận.');
          this.load();
        },
        true,
      );
    } catch (e) {
      this.error.set(e instanceof Error ? e.message : 'Số tiền không hợp lệ.');
    }
  }
  beginConfirm(f: CashFunding) {
    if (this.busy() || !this.canConfirm(f)) return;
    this.confirmation.set(f);
    this.receivedAmount = '';
    this.confirmationAccepted = false;
  }
  confirm() {
    const f = this.confirmation();
    if (!f || !this.confirmationAccepted || this.busy() || !this.canConfirm(f)) return;
    try {
      const received = parseSafeAmount(this.receivedAmount);
      if (received !== f.amount) throw new Error('Số thực nhận phải khớp chứng từ bàn giao.');
      this.command(this.api.confirmFunding(f.shiftId, f.id, received), (s) => {
        if (
          s.id !== f.shiftId ||
          s.storeId !== this.store() ||
          s.merchantId !== this.auth.merchantId()
        ) {
          this.error.set('Server trả ca sai phạm vi.');
          return;
        }
        this.confirmation.set(null);
        this.notice.set('Server đã xác nhận thực nhận; đang tải lại chứng cứ ca.');
        const g = this.generation;
        this.subscriptions.push(
          this.api
            .read(s.id)
            .pipe(takeUntilDestroyed(this.destroy))
            .subscribe({
              next: (fresh) => {
                if (
                  g === this.generation &&
                  fresh.id === s.id &&
                  fresh.storeId === this.store() &&
                  fresh.merchantId === this.auth.merchantId()
                )
                  this.updated.emit(fresh);
              },
              error: () => {
                if (g === this.generation)
                  this.error.set(
                    'Đã nhận phản hồi xác nhận nhưng chưa tải lại được ca. Không xác nhận chứng từ mới; tải lại ca để đối chiếu.',
                  );
              },
            }),
        );
      });
    } catch (e) {
      this.error.set(e instanceof Error ? e.message : 'Số thực nhận không hợp lệ.');
    }
  }
  configure() {
    if (this.busy() || !this.canConfigure()) return;
    const store = this.store();
    if (!store) return;
    try {
      if (!/^[A-Z]{3}$/.test(this.defaultCurrency)) throw new Error('Nhập mã tiền tệ 3 chữ hoa.');
      this.command(
        this.api.configureFloat(
          store,
          this.configuration()?.revision ?? 0,
          parseSafeAmount(this.defaultAmount),
          this.defaultCurrency,
        ),
        (c) => {
          if (c.storeId !== store || c.merchantId !== this.auth.merchantId()) {
            this.error.set('Cấu hình không đúng Store.');
            return;
          }
          this.configuration.set(c);
          this.notice.set('Đã lưu phiên bản cấu hình mới. Chưa tạo tiền mặt hay doanh thu.');
          this.load();
        },
      );
    } catch (e) {
      this.error.set(e instanceof Error ? e.message : 'Cấu hình không hợp lệ.');
    }
  }
  private command<T>(request: Observable<T>, next: (value: T) => void, proposal = false) {
    const g = this.generation;
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.subscriptions.push(
      request
        .pipe(
          finalize(() => {
            if (g === this.generation) this.busy.set(false);
          }),
          takeUntilDestroyed(this.destroy),
        )
        .subscribe({
          next: (v) => {
            if (g === this.generation) next(v);
          },
          error: (e: { status?: number }) => {
            if (g !== this.generation) return;
            if (proposal && (!e.status || e.status >= 500)) this.proposalUncertain.set(true);
            this.error.set(
              e.status === 409
                ? 'Phiên bản đã thay đổi hoặc ca đã khóa. Tải lại trước khi thao tác.'
                : 'Chưa xác nhận được kết quả. Tải lại ca và lịch sử; không tự gửi lại chứng từ mới.',
            );
          },
        }),
    );
  }
}
