import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { OperationalShiftsComponent } from './operational-shifts.component';
import { CashFundingPanelComponent } from './cash-funding-panel.component';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { TableModule, TableLazyLoadEvent } from 'primeng/table';
import { Observable, Subscription, finalize } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { CashShiftService } from '../../../../../../core/services/finance/cash-shift.service';
import {
  CashShift,
  CashShiftCapability,
  CashShiftReview,
} from '../../../../../../shared/interfaces/cash-shift.interface';
import {
  StoreManagementService,
  StoreResponse,
} from '../../../../../../core/services/merchants/store-management.service';
@Component({
  standalone: true,
  imports: [CommonModule, FormsModule, TableModule, CashFundingPanelComponent, OperationalShiftsComponent],
  templateUrl: './cash-shifts.page.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CashShiftsPage {
  readonly permissions = PERMISSIONS;
  readonly auth = inject(AuthorizationFacade);
  private readonly api = inject(CashShiftService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly stores = inject(StoreManagementService);
  readonly storeDetails = signal<StoreResponse | null>(null);
  storeZone = '';
  readonly pendingRows = signal<
    {
      id: string;
      cashierId: string | null;
      orderId: string;
      amount: string;
      occurredAt: string;
      reason: string;
    }[]
  >([]);
  readonly pendingTotal = signal(0);
  readonly capability = signal<CashShiftCapability | null>(null);
  readonly rows = signal<CashShift[]>([]);
  readonly total = signal(0);
  readonly current = signal<CashShift | null>(null);
  readonly history = signal<CashShiftReview[]>([]);
  readonly loading = signal(false);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  businessDate = '';
  counted = '';
  reason = '';
  reviewReason = '';
  decision = 'APPROVE_VARIANCE';
  managerView = false;
  lastCustomerHandled = false;
  page = 0;
  size = 10;
  private stableScope: string | undefined;
  private reads: Subscription[] = [];
  private mutations: Subscription[] = [];
  private openAttempt?: { store: string; date: string; key: string };
  private closeAttempt?: { id: string; revision: number; key: string };
  private reviewAttempt?: { id: string; decision: string; reason: string; key: string };
  constructor() {
    effect(() => {
      const ready = this.auth.ready(),
        store = this.auth.context.currentStoreId(),
        merchant = this.auth.context.merchantId();
      this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY);
      this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY);
      this.auth.can(PERMISSIONS.FINANCE.PAYMENT_RECONCILIATION);
      const key = `${merchant}:${store}`;
      untracked(() => {
        if (this.stableScope === key && (!ready || this.canRead())) return;
        this.stableScope = ready && this.canRead() ? key : undefined;
        this.reads.forEach((s) => s.unsubscribe());
        this.mutations.forEach((s) => s.unsubscribe());
        this.rows.set([]);
        this.total.set(0);
        this.pendingRows.set([]);
        this.pendingTotal.set(0);
        this.storeDetails.set(null);
        this.notice.set(null);
        this.error.set(null);
        this.current.set(null);
        this.history.set([]);
        this.loading.set(false);
        this.busy.set(false);
        this.capability.set(null);
        this.openAttempt = undefined;
        this.closeAttempt = undefined;
        this.loadCapability();
      });
    });
  }
  private store() {
    return this.auth.context.currentStoreId();
  }
  canRead() {
    return (
      this.auth.ready() &&
      (this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY) ||
        this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY))
    );
  }
  loadCapability() {
    const store = this.store();
    if (!store || !this.canRead()) return;
    this.loading.set(true);
    this.error.set(null);
    this.reads.push(
      this.api
        .capability(store)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (c) => {
            this.loading.set(false);
            this.capability.set(c);
            this.businessDate = c.businessDate ?? '';
            if (c.enabled) {
              this.load();
              this.pending();
            }
            if (this.auth.isOwner() && this.auth.can(PERMISSIONS.STORE.CONFIGURATION))
              this.loadStore();
          },
          error: () => {
            this.loading.set(false);
            this.fail('Không thể kiểm tra quyền/cấu hình ca.');
          },
        }),
    );
  }
  lazy(e: TableLazyLoadEvent) {
    this.page = Math.floor((e.first ?? 0) / (e.rows ?? 10));
    this.size = e.rows ?? 10;
    this.load();
  }
  load() {
    const store = this.store();
    if (!store || !this.capability()?.enabled || !this.canRead()) return;
    this.loading.set(true);
    this.error.set(null);
    this.reads.push(
      this.api
        .list(store, this.managerView, this.page, this.size)
        .pipe(
          finalize(() => this.loading.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (p) => {
            if (
              p.content.some(
                (s) => s.storeId !== this.store() || s.merchantId !== this.auth.merchantId(),
              )
            ) {
              this.rows.set([]);
              this.total.set(0);
              this.fail('Dữ liệu ca không đúng Merchant/Store.');
              return;
            }
            this.rows.set(p.content);
            this.total.set(p.totalElements);
          },
          error: () => this.fail('Không tải được ca; kiểm tra quyền và thử lại.'),
        }),
    );
  }
  select(s: CashShift) {
    if (s.storeId !== this.store() || s.merchantId !== this.auth.merchantId()) return;
    this.current.set(s);
    this.counted = s.counted ?? '';
    this.reason = s.countReason ?? '';
    this.lastCustomerHandled = false;
    this.history.set([]);
    this.loadHistory(s.id);
  }
  private loadHistory(id: string) {
    this.reads.push(
      this.api
        .reviews(id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (r) => {
            if (this.current()?.id === id) this.history.set(r);
          },
          error: () => this.fail('Không tải được lịch sử duyệt.'),
        }),
    );
  }
  canWriteShift(s: CashShift) {
    return (
      this.canRead() &&
      this.capability()?.enabled === true &&
      s.status === 'OPEN' &&
      s.storeId === this.store() &&
      s.merchantId === this.auth.merchantId() &&
      s.cashierId === this.auth.membershipId()
    );
  }
  open() {
    const store = this.store();
    if (!store || !this.businessDate || !this.capability()?.enabled || !this.canRead()) return;
    if (
      !this.openAttempt ||
      this.openAttempt.store !== store ||
      this.openAttempt.date !== this.businessDate
    )
      this.openAttempt = { store, date: this.businessDate, key: crypto.randomUUID() };
    this.mutate(
      this.api.open(store, this.businessDate, this.openAttempt.key),
      'Server đã xác nhận ca.',
    );
  }
  refresh() {
    const s = this.current();
    if (s && this.canWriteShift(s))
      this.mutate(this.api.refresh(s), 'Đã làm mới snapshot. Hãy kiểm đếm lại.');
  }
  count() {
    const s = this.current();
    if (s && this.canWriteShift(s))
      this.mutate(
        this.api.count(s, this.counted, this.reason),
        'Đã lưu số đếm và chênh lệch từ server.',
      );
  }
  close() {
    const s = this.current();
    if (!s || !this.canWriteShift(s) || !this.lastCustomerHandled) return;
    if (
      !this.closeAttempt ||
      this.closeAttempt.id !== s.id ||
      this.closeAttempt.revision !== s.revision
    )
      this.closeAttempt = { id: s.id, revision: s.revision, key: crypto.randomUUID() };
    this.mutate(
      this.api.close(s, this.closeAttempt.key, this.lastCustomerHandled),
      'Server đã khóa ca. Không thể mở lại hoặc chỉnh sửa.',
    );
  }
  private mutate(request: Observable<CashShift>, message: string) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.mutations.push(
      request
        .pipe(
          finalize(() => this.busy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (s) => {
            if (s.storeId !== this.store()) return;
            this.select(s);
            this.notice.set(message);
            this.load();
          },
          error: () =>
            this.fail(
              'Thao tác chưa được xác nhận. Có thể thiếu quyền, ca đã khóa hoặc phiên bản thay đổi; tải lại trước khi thử.',
            ),
        }),
    );
  }
  reloadCurrent() {
    const s = this.current();
    if (!s) return;
    this.reads.push(
      this.api
        .read(s.id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (r) => this.select(r),
          error: () => this.fail('Không tải lại được ca.'),
        }),
    );
  }
  upload(event: Event) {
    const file = (event.target as HTMLInputElement).files?.[0],
      s = this.current();
    if (!file || !s || !this.canWriteShift(s)) return;
    if (file.size > 262144 || !file.name.toLowerCase().endsWith('.xlsx')) {
      this.fail('Chỉ nhận XLSX tối đa 256KB.');
      return;
    }
    this.mutate(this.api.upload(s.id, file), 'Server đã kiểm tra và lưu kết quả Excel.');
  }
  download() {
    const s = this.current();
    if (!s || this.busy()) return;
    this.busy.set(true);
    this.notice.set(null);
    this.mutations.push(
      this.api
        .workbook(s.id)
        .pipe(
          finalize(() => this.busy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: (file) => {
            const bytes = Uint8Array.from(atob(file.base64), (c) => c.charCodeAt(0));
            const url = URL.createObjectURL(new Blob([bytes], { type: file.contentType }));
            const link = document.createElement('a');
            link.href = url;
            link.download = file.filename;
            link.click();
            URL.revokeObjectURL(url);
            this.notice.set(
              'Đã nhận mẫu Excel từ server. Chỉ sửa B6/B7; khóa ca là thao tác riêng.',
            );
          },
          error: () =>
            this.fail(
              'Không tải được mẫu Excel. Kiểm tra Owner đã cấp đúng phiên bản SHIFT_CLOSE còn hiệu lực cho Store.',
            ),
        }),
    );
  }
  review() {
    const s = this.current();
    if (
      !s ||
      s.status !== 'LOCKED' ||
      !this.auth.can(PERMISSIONS.FINANCE.PAYMENT_RECONCILIATION) ||
      this.busy()
    )
      return;
    if (
      !this.reviewAttempt ||
      this.reviewAttempt.id !== s.id ||
      this.reviewAttempt.reason !== this.reviewReason ||
      this.reviewAttempt.decision !== this.decision
    )
      this.reviewAttempt = {
        id: s.id,
        reason: this.reviewReason,
        decision: this.decision,
        key: crypto.randomUUID(),
      };
    this.busy.set(true);
    this.notice.set(null);
    this.mutations.push(
      this.api
        .review(s.id, this.decision, this.reviewReason, this.reviewAttempt.key)
        .pipe(
          finalize(() => this.busy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.notice.set('Đã thêm quyết định vào lịch sử; snapshot ca không đổi.');
            this.loadHistory(s.id);
          },
          error: () => this.fail('Không lưu được quyết định.'),
        }),
    );
  }
  private fail(message: string) {
    this.error.set(message);
  }
  private loadStore() {
    const id = this.store();
    if (!id) return;
    this.reads.push(
      this.stores
        .getStoreById(id)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (s) => {
            this.storeDetails.set(s);
            this.storeZone = s.timeZoneId ?? '';
          },
          error: () => this.fail('Không tải được cấu hình Store.'),
        }),
    );
  }
  setStoreZone() {
    const s = this.storeDetails();
    if (
      !s ||
      s.timeZoneId ||
      !this.auth.isOwner() ||
      !this.auth.can(PERMISSIONS.STORE.CONFIGURATION) ||
      this.busy()
    )
      return;
    this.busy.set(true);
    this.mutations.push(
      this.stores
        .updateStore(s.storeId, {
          storeName: s.storeName,
          storeAddress: s.storeAddress,
          storePhone: s.storePhone,
          storeType: s.storeType,
          receiptHeader: s.receiptHeader,
          receiptFooter: s.receiptFooter,
          timeZoneId: this.storeZone,
        })
        .pipe(
          finalize(() => this.busy.set(false)),
          takeUntilDestroyed(this.destroyRef),
        )
        .subscribe({
          next: () => {
            this.notice.set('Server đã lưu múi giờ Store; không dùng timezone trình duyệt.');
            this.loadCapability();
          },
          error: () =>
            this.fail('Không lưu được timezone. Kiểm tra quyền Owner và tên múi giờ IANA.'),
        }),
    );
  }
  pending(event?: TableLazyLoadEvent) {
    const store = this.store();
    if (!store || !this.capability()?.enabled) return;
    const size = event?.rows ?? 10,
      page = Math.floor((event?.first ?? 0) / size);
    this.reads.push(
      this.api
        .pending(store, this.managerView, page, size)
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe({
          next: (p) => {
            this.pendingRows.set(p.content);
            this.pendingTotal.set(p.totalElements);
          },
          error: () => this.fail('Không tải được khoản chờ đối soát.'),
        }),
    );
  }
}
