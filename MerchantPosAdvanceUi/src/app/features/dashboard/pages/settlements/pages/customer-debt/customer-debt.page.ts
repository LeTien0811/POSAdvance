import { CommonModule } from '@angular/common';
import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { TableModule } from 'primeng/table';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import { AuthorizationFacade } from '../../../../../../core/authorization/authorization.facade';
import { PERMISSIONS } from '../../../../../../core/authorization/permissions';
import { CustomersService, CustomerView } from '../../../../../../core/services/customers/customers.service';
import { CustomerDebtService, DebtAllocation, DebtBalance, DebtEntry, LegacyUnallocatedEntry, OpenObligation } from '../../../../../../core/services/finance/customer-debt.service';
import { MoneyAccount, MoneyService } from '../../../../../../core/services/finance/money.service';

type DebtFilter = 'ALL' | 'OPEN' | 'SETTLED';
type BalanceSort = 'DESC' | 'ASC';

interface DebtCustomer {
  id: string;
  name: string | null;
}

@Component({
  selector: 'app-customer-debt-page',
  standalone: true,
  imports: [CommonModule, FormsModule, DialogModule, InputTextModule, TableModule],
  templateUrl: './customer-debt.page.html',
  styleUrl: './customer-debt.page.css',
})
export class CustomerDebtPage {
  private readonly auth = inject(AuthorizationFacade);
  private readonly service = inject(CustomerDebtService);
  private readonly customers = inject(CustomersService);
  private readonly money = inject(MoneyService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly scope = computed(() => {
    const merchant = this.auth.merchantId();
    return this.auth.ready() && merchant && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY)
      ? JSON.stringify([merchant, this.auth.context.contextType(), this.auth.context.currentStoreId(), this.auth.membershipId()])
      : null;
  });
  private revision = 0;
  private listSequence = 0;
  private detailSequence = 0;
  private lookupSequence = 0;
  private readonly balanceRows = signal<DebtBalance[]>([]);
  readonly canRead = computed(() => this.auth.ready() && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_DIRECTORY));
  readonly hasScope = computed(() => this.scope() !== null);
  readonly canWrite = computed(() => this.hasScope() && this.auth.can(PERMISSIONS.FINANCE.PAYMENT_OPERATION));
  readonly filter = signal<DebtFilter>('ALL');
  readonly balanceSort = signal<BalanceSort>('DESC');
  readonly first = signal(0);
  readonly balances = computed(() => {
    const filter = this.filter();
    const direction = this.balanceSort() === 'DESC' ? -1 : 1;
    return this.balanceRows().filter(row => {
      const balance = Number(row.balance);
      if (row.hasDebtHistory === false) return false;
      return filter === 'ALL' || (filter === 'OPEN' ? balance > 0
        : balance === 0 && Number(row.legacyUnallocatedAmount ?? 0) === 0);
    }).sort((a, b) => direction * (Number(a.balance) - Number(b.balance)) ||
      (a.customerName ?? '').localeCompare(b.customerName ?? '', 'vi') ||
      a.customerId.localeCompare(b.customerId));
  });
  readonly canRecordSelected = computed(() => {
    const balance = this.balance();
    return this.canWrite() && !!this.selected() && (balance === null || Number(balance) > 0);
  });
  readonly balance = computed(() => this.updatedBalance() ??
    this.balanceRows().find(row => row.customerId === this.selected()?.id)?.balance ?? null);
  readonly entries = signal<DebtEntry[]>([]);
  readonly accounts = signal<MoneyAccount[]>([]);
  readonly obligations = signal<OpenObligation[]>([]);
  readonly legacy = signal<LegacyUnallocatedEntry[]>([]);
  readonly selected = signal<DebtCustomer | null>(null);
  readonly candidates = signal<CustomerView[]>([]);
  readonly listError = signal('');
  readonly error = signal('');
  readonly notice = signal('');
  readonly listLoading = signal(false);
  readonly detailLoading = signal(false);
  readonly detailLoaded = signal(false);
  readonly lookupLoading = signal(false);
  readonly busy = signal(false);
  readonly lookupOpen = signal(false);
  readonly updatedBalance = signal<number | null>(null);
  lookupName = '';
  lookupPhone = '';
  moneyAccountId = '';
  amount: number | null = null;
  entryType: 'CHARGE' | 'REPAYMENT' = 'REPAYMENT';
  note = '';
  legacyAmounts: Record<string, Record<string, number | null>> = {};
  allocationAmounts: Record<string, number | null> = {};
  private intentKey = '';
  private intentFingerprint = '';

  constructor() {
    effect(() => {
      const scope = this.scope();
      const mayWrite = this.canWrite();
      untracked(() => {
        this.revision++;
        this.balanceRows.set([]);
        this.filter.set('ALL');
        this.balanceSort.set('DESC');
        this.first.set(0);
        this.listLoading.set(false);
        this.listError.set('');
        this.accounts.set([]);
        this.lookupOpen.set(false);
        this.lookupLoading.set(false);
        this.lookupName = '';
        this.lookupPhone = '';
        this.candidates.set([]);
        this.resetDetail();
        // The old mutation, if already dispatched, is still server-authorized
        // against its original context; its result is never rendered here.
        this.busy.set(false);
        if (!scope) return;
        this.load();
        if (!mayWrite) return;
        const current = this.snapshot();
        this.money.listAccounts().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
          next: rows => {
            if (this.matches(current)) this.accounts.set((rows ?? []).filter(row =>
              row.status === 'ACTIVE' && row.merchantId === this.auth.merchantId(),
            ));
          },
          error: () => { /* Only affects collection; ledger remains readable. */ },
        });
      });
    });
  }

  private snapshot() { return { scope: this.scope(), revision: this.revision }; }
  private matches(at: ReturnType<CustomerDebtPage['snapshot']>): boolean {
    return !!at.scope && at.scope === this.scope() && at.revision === this.revision;
  }

  load(): void {
    const at = this.snapshot();
    if (!at.scope) return;
    const sequence = ++this.listSequence;
    this.listError.set('');
    this.listLoading.set(true);
    this.service.balances(true).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.matches(at) && sequence === this.listSequence) this.listLoading.set(false); }),
    ).subscribe({
      next: rows => { if (this.matches(at) && sequence === this.listSequence) this.balanceRows.set(rows ?? []); },
      error: () => { if (this.matches(at) && sequence === this.listSequence) this.listError.set('Không tải được sổ nợ. Hãy thử lại.'); },
    });
  }

  setFilter(value: DebtFilter): void {
    this.filter.set(value);
    this.first.set(0);
  }

  setSort(value: BalanceSort): void {
    this.balanceSort.set(value);
    this.first.set(0);
  }

  balanceLabel(row: DebtBalance): string {
    const balance = Number(row.balance);
    if (balance > 0) return 'Còn nợ';
    if (balance === 0) {
      return Number(row.legacyUnallocatedAmount ?? 0) === 0 ? 'Đã hết nợ' : 'Cần đối soát';
    }
    return Number.isFinite(balance) ? 'Số dư âm' : 'Chưa xác định';
  }

  toggleLookup(): void {
    if (!this.hasScope() || this.busy()) return;
    this.lookupOpen.update(open => !open);
    this.candidates.set([]);
    this.lookupName = '';
    this.lookupPhone = '';
    this.lookupSequence++;
    this.lookupLoading.set(false);
    this.error.set('');
    this.notice.set('');
  }

  lookup(): void {
    if (!this.hasScope() || !this.lookupOpen() || this.busy()) return;
    this.error.set('');
    this.notice.set('');
    if (!this.lookupName.trim() || !this.lookupPhone.trim()) {
      this.error.set('Nhập tên và số điện thoại để tra cứu khách.'); return;
    }
    const at = this.snapshot();
    const sequence = ++this.lookupSequence;
    this.candidates.set([]);
    this.lookupLoading.set(true);
    this.customers.lookup(this.lookupName.trim(), this.lookupPhone.trim()).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.matches(at) && sequence === this.lookupSequence) this.lookupLoading.set(false); }),
    ).subscribe({
      next: result => {
        if (!this.matches(at) || sequence !== this.lookupSequence) return;
        const rows = [...(result.exactMatches ?? []), ...(result.samePhoneDifferentName ?? [])]
          .filter(customer => customer.merchantId === this.auth.merchantId());
        this.candidates.set(rows);
        if (!rows.length) this.notice.set('Không tìm thấy khách trong Chuỗi đang chọn.');
      },
      error: () => { if (this.matches(at) && sequence === this.lookupSequence) this.error.set('Không tra cứu được khách.'); },
    });
  }

  pick(customer: CustomerView): void {
    if (customer.merchantId !== this.auth.merchantId()) return;
    this.open({ id: customer.id, name: customer.name });
  }

  select(row: DebtBalance, collect = false): void {
    const visible = this.balances().find(value => value.customerId === row.customerId);
    if (!visible || (collect && (!this.canWrite() || Number(visible.balance) <= 0))) return;
    this.open({ id: visible.customerId, name: visible.customerName ?? null });
    if (collect) this.focusCollection();
  }

  private focusCollection(): void {
    const customer = this.selected()?.id;
    const at = this.snapshot();
    setTimeout(() => {
      if (!this.matches(at) || this.selected()?.id !== customer) return;
      const collection = document.getElementById('debt-collection');
      collection?.scrollIntoView?.({ block: 'nearest' });
      collection?.querySelector<HTMLElement>('input[name="amount"]')?.focus();
    }, 0);
  }

  private open(customer: DebtCustomer): void {
    if (!this.hasScope() || this.busy()) return;
    this.resetDetail();
    this.lookupOpen.set(false);
    this.lookupSequence++;
    this.lookupLoading.set(false);
    this.lookupName = '';
    this.lookupPhone = '';
    this.candidates.set([]);
    this.selected.set(customer);
    this.loadDetail();
  }

  closeDetail(): void {
    if (!this.busy()) this.resetDetail();
  }

  private resetDetail(): void {
    this.detailSequence++;
    this.selected.set(null);
    this.entries.set([]);
    this.obligations.set([]);
    this.legacy.set([]);
    this.updatedBalance.set(null);
    this.error.set('');
    this.notice.set('');
    this.detailLoading.set(false);
    this.detailLoaded.set(false);
    this.allocationAmounts = {};
    this.legacyAmounts = {};
    this.moneyAccountId = '';
    this.amount = null;
    this.note = '';
    this.entryType = 'REPAYMENT';
    this.intentKey = '';
    this.intentFingerprint = '';
  }

  loadDetail(): void {
    const customer = this.selected();
    const at = this.snapshot();
    if (!at.scope || !customer) return;
    const sequence = ++this.detailSequence;
    const isCurrent = () => this.matches(at) && sequence === this.detailSequence && this.selected()?.id === customer.id;
    this.detailLoaded.set(false);
    this.detailLoading.set(true);
    this.error.set('');
    const missing = () => of(null);
    forkJoin({
      entries: this.service.entries(customer.id).pipe(catchError(missing)),
      obligations: this.service.openObligations(customer.id).pipe(catchError(missing)),
      legacy: this.service.legacyUnallocated(customer.id).pipe(catchError(missing)),
    }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (isCurrent()) this.detailLoading.set(false); }),
    ).subscribe(({ entries, obligations, legacy }) => {
      if (!isCurrent()) return;
      this.entries.set((entries ?? []).filter(row => row.customerId === customer.id));
      this.obligations.set(obligations ?? []);
      this.legacy.set(legacy ?? []);
      this.allocationAmounts = {};
      this.legacyAmounts = Object.fromEntries(this.legacy().map(row => [row.entryId, {}]));
      this.detailLoaded.set(!!entries && !!obligations && !!legacy);
      if (this.detailLoaded()) this.prefillSingleObligation();
      if (!this.detailLoaded()) this.error.set('Chưa tải đủ lịch sử và khoản nợ. Hãy thử lại trước khi ghi sổ.');
    });
  }

  legacyAllocations(entry: LegacyUnallocatedEntry): DebtAllocation[] {
    return this.obligations()
      .map(o => ({ chargeEntryId: o.chargeEntryId, amount: Number(this.legacyAmounts[entry.entryId]?.[o.chargeEntryId] ?? 0) }))
      .filter(a => Number.isFinite(a.amount) && a.amount > 0);
  }
  legacyTotal(entry: LegacyUnallocatedEntry): number {
    return this.legacyAllocations(entry).reduce((sum, a) => sum + a.amount, 0);
  }

  private exceedsOpenAllocation(rows: DebtAllocation[]): boolean {
    return rows.some(a => a.amount > (this.obligations().find(o => o.chargeEntryId === a.chargeEntryId)?.remainingAmount ?? 0));
  }

  allocateLegacy(entry: LegacyUnallocatedEntry): void {
    const customer = this.selected();
    if (!customer || !this.canWrite() || this.busy() || !this.detailLoaded() ||
      !this.legacy().some(current => current.entryId === entry.entryId)) return;
    const allocations = this.legacyAllocations(entry);
    if (!allocations.length || this.exceedsOpenAllocation(allocations) || this.legacyTotal(entry) !== Number(entry.unallocatedAmount)) {
      this.error.set('Phân bổ thủ công đúng phần chưa phân bổ và không vượt khoản còn nợ.'); return;
    }
    const at = this.snapshot();
    this.error.set('');
    this.busy.set(true);
    this.service.allocateLegacy(customer.id, entry.entryId, allocations).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.matches(at)) this.busy.set(false); }),
    ).subscribe({
      next: result => {
        if (!this.matches(at) || this.selected()?.id !== customer.id) return;
        this.updatedBalance.set(result.balance);
        this.notice.set(result.closedOrderIds?.length
          ? `Đã đối soát và đóng ${result.closedOrderIds.length} đơn.` : 'Đã đối soát khoản lịch sử.');
        this.load(); this.loadDetail();
      },
      error: () => { if (this.matches(at)) this.error.set('Chưa xác nhận được đối soát. Hãy tải lại chi tiết trước khi thử lại.'); },
    });
  }

  changeAmount(value: number | null): void {
    this.amount = value;
    this.prefillSingleObligation();
  }

  changeEntryType(type: 'CHARGE' | 'REPAYMENT'): void {
    this.entryType = type;
    this.prefillSingleObligation();
  }

  private prefillSingleObligation(): void {
    if (this.entryType !== 'REPAYMENT' || this.obligations().length !== 1) return;
    const obligation = this.obligations()[0];
    this.allocationAmounts = this.amount != null && Number.isFinite(this.amount) &&
      this.amount > 0 && this.amount <= Number(obligation.remainingAmount)
      ? { [obligation.chargeEntryId]: this.amount } : {};
  }

  allocateFull(obligation: OpenObligation): void {
    if (this.busy() || !this.canWrite() || !this.detailLoaded() || this.legacy().length ||
        !this.obligations().some(row => row.chargeEntryId === obligation.chargeEntryId)) return;
    const amount = this.amount;
    if (!amount || !Number.isFinite(amount) || amount <= 0 || amount > Number(obligation.remainingAmount)) {
      this.error.set('Nhập số tiền thu không vượt số còn nợ của khoản này.'); return;
    }
    this.error.set('');
    this.allocationAmounts = { [obligation.chargeEntryId]: amount };
  }

  allocations(): DebtAllocation[] {
    return this.obligations()
      .map(o => ({ chargeEntryId: o.chargeEntryId, amount: Number(this.allocationAmounts[o.chargeEntryId] ?? 0) }))
      .filter(a => Number.isFinite(a.amount) && a.amount > 0);
  }
  allocatedTotal(): number { return this.allocations().reduce((sum, a) => sum + a.amount, 0); }

  record(): void {
    const customer = this.selected();
    const amount = this.amount;
    if (!customer || !this.canRecordSelected() || this.busy() || !this.detailLoaded()) return;
    if (amount === null || !Number.isFinite(amount) || amount <= 0) {
      this.error.set('Nhập số tiền lớn hơn 0.'); return;
    }
    const collects = this.entryType === 'REPAYMENT';
    const allocations = collects ? this.allocations() : [];
    if (collects) {
      const balance = this.balance();
      if (balance !== null && amount > Number(balance)) {
        this.error.set('Số tiền thu không được vượt số dư nợ hiện tại.'); return;
      }
      if (this.legacy().length) {
        this.error.set('Đối soát các khoản lịch sử trước khi thu nợ mới.'); return;
      }
      if (!this.accounts().some(account => account.id === this.moneyAccountId)) {
        this.error.set('Chọn tài khoản tiền nhận trả nợ.'); return;
      }
      if (!allocations.length || this.exceedsOpenAllocation(allocations) || this.allocatedTotal() !== amount) {
        this.error.set('Phân bổ thủ công đúng số tiền thu, không vượt khoản còn nợ.'); return;
      }
    }
    const keyParts = [customer.id, this.entryType, amount, this.note, collects ? this.moneyAccountId : null, allocations];
    const fingerprint = JSON.stringify(keyParts);
    if (!this.intentKey || this.intentFingerprint !== fingerprint) {
      this.intentKey = crypto.randomUUID(); this.intentFingerprint = fingerprint;
    }
    const at = this.snapshot();
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    this.service.record({
      customerId: customer.id, entryType: this.entryType, amount, idempotencyKey: this.intentKey,
      note: this.note.trim() || undefined, moneyAccountId: collects ? this.moneyAccountId : undefined,
      currency: 'VND', allocations: collects ? allocations : undefined,
    }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => { if (this.matches(at)) this.busy.set(false); }),
    ).subscribe({
      next: result => {
        if (!this.matches(at) || this.selected()?.id !== customer.id) return;
        this.updatedBalance.set(result.balance);
        this.intentKey = ''; this.intentFingerprint = ''; this.amount = null; this.note = '';
        this.notice.set(collects ? 'Đã ghi nhận thu nợ.' : 'Đã ghi nhận khoản nợ.');
        this.load(); this.loadDetail();
      },
      error: () => {
        if (this.matches(at)) this.error.set('Chưa ghi nhận được. Giữ nguyên nội dung nếu cần thử lại cùng yêu cầu.');
      },
    });
  }

  typeLabel(type: string): string {
    switch (type) {
      case 'CHARGE': return 'Ghi nợ';
      case 'REPAYMENT': return 'Thu nợ';
      case 'RETURN_ADJUSTMENT': return 'Giảm nợ do trả hàng';
      default: return 'Bút toán khác';
    }
  }

  formatTime(timestamp: string | null | undefined, dateOnly = false): string {
    if (!timestamp) return '—';
    // PostgreSQL timestamptz text may have a space separator and a trailing +00.
    const normalized = timestamp.trim().replace(' ', 'T').replace(/([+-]\d{2})$/, '$1:00');
    const time = Date.parse(normalized);
    if (!Number.isFinite(time)) return '—';
    return new Intl.DateTimeFormat('vi-VN', {
      dateStyle: 'short', ...(dateOnly ? {} : { timeStyle: 'short' }), timeZone: 'Asia/Ho_Chi_Minh',
    }).format(time);
  }

  formatMoney(amount: number | string, currency: string | null | undefined): string {
    const value = Number(amount);
    if (!Number.isFinite(value)) return '—';
    const rendered = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 4 }).format(value);
    return currency === 'VND' ? rendered + ' ₫' : currency ? rendered + ' ' + currency : rendered;
  }
}
