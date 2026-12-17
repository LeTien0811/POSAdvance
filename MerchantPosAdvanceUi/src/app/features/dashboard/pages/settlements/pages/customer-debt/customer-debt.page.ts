import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CustomerDebtService, DebtAllocation, DebtBalance, DebtEntry, LegacyUnallocatedEntry, OpenObligation } from '../../../../../../core/services/finance/customer-debt.service';
import { CustomersService, CustomerView } from '../../../../../../core/services/customers/customers.service';
import { MoneyAccount, MoneyService } from '../../../../../../core/services/finance/money.service';

/** FIN-07: khách chọn qua lookup tên + SĐT trong Merchant của WorkingContext,
 *  không nhập UUID thủ công; Backend vẫn validate khách thuộc Merchant. */
@Component({
  selector: 'app-customer-debt-page', standalone: true, imports: [FormsModule],
  templateUrl: './customer-debt.page.html',
})
export class CustomerDebtPage implements OnInit {
  private readonly service = inject(CustomerDebtService);
  private readonly customers = inject(CustomersService);
  private readonly money = inject(MoneyService);
  readonly balances = signal<DebtBalance[]>([]);
  readonly entries = signal<DebtEntry[]>([]);
  readonly accounts = signal<MoneyAccount[]>([]);
  readonly obligations = signal<OpenObligation[]>([]);
  readonly legacy = signal<LegacyUnallocatedEntry[]>([]);
  legacyAmounts: Record<string, Record<string, number | null>> = {};
  allocationAmounts: Record<string, number | null> = {};
  readonly candidates = signal<CustomerView[]>([]);
  readonly selected = signal<CustomerView | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  lookupName = ''; lookupPhone = '';
  customerId = ''; moneyAccountId = ''; amount: number | null = null; entryType: 'CHARGE' | 'REPAYMENT' = 'REPAYMENT'; note = '';
  private intentKey = '';
  private intentFingerprint = '';

  ngOnInit(): void { this.load();
    this.money.listAccounts().subscribe({ next: (a) => { this.accounts.set((a ?? []).filter(x => x.status === 'ACTIVE')); if (!this.moneyAccountId && this.accounts().length) this.moneyAccountId = this.accounts()[0].id; }, error: () => this.error.set('Không tải được tài khoản tiền.') });
  }
  load(): void {
    this.service.balances().subscribe({ next: (b) => this.balances.set(b ?? []),
      error: () => this.error.set('Không tải được sổ nợ.') });
  }
  lookup(): void {
    this.error.set(''); this.notice.set('');
    if (!this.lookupName.trim() || !this.lookupPhone.trim()) {
      this.error.set('Nhập tên và số điện thoại để tra cứu khách.'); return;
    }
    this.customers.lookup(this.lookupName.trim(), this.lookupPhone.trim()).subscribe({
      next: (r) => {
        const all = [...(r.exactMatches ?? []), ...(r.samePhoneDifferentName ?? [])];
        this.candidates.set(all);
        if (!all.length) this.notice.set('Không tìm thấy khách trong doanh nghiệp hiện tại.');
        else if (all.length === 1) this.pick(all[0]);
      },
      error: (e) => this.error.set(e?.error?.message ?? 'Tra cứu khách thất bại.'),
    });
  }
  pick(customer: CustomerView): void { this.selected.set(customer); this.select(customer.id); }
  select(customerId: string): void {
    if (this.customerId !== customerId) { this.intentKey = ''; this.intentFingerprint = ''; }
    this.customerId = customerId;
    this.service.entries(customerId).subscribe({ next: (e) => this.entries.set(e ?? []),
      error: () => this.error.set('Không tải được lịch sử nợ.') });
    this.loadObligations(customerId);
    this.loadLegacy(customerId);
  }
  loadObligations(customerId: string): void {
    this.service.openObligations(customerId).subscribe({
      next: (o) => { this.obligations.set(o ?? []); this.allocationAmounts = {}; },
      error: () => this.error.set('Không tải được khoản nợ còn mở.') });
  }
  loadLegacy(customerId: string): void {
    this.service.legacyUnallocated(customerId).subscribe({
      next: (l) => { this.legacy.set(l ?? []);
        this.legacyAmounts = Object.fromEntries(this.legacy().map(e => [e.entryId, {}])); },
      error: () => this.error.set('Không tải được khoản trả nợ lịch sử chưa phân bổ.') });
  }
  legacyAllocations(entry: LegacyUnallocatedEntry): DebtAllocation[] {
    return this.obligations()
      .map(o => ({ chargeEntryId: o.chargeEntryId,
        amount: Number(this.legacyAmounts[entry.entryId]?.[o.chargeEntryId] ?? 0) }))
      .filter(a => a.amount > 0);
  }
  legacyTotal(entry: LegacyUnallocatedEntry): number {
    return this.legacyAllocations(entry).reduce((sum, a) => sum + a.amount, 0);
  }
  allocateLegacy(entry: LegacyUnallocatedEntry): void {
    const allocations = this.legacyAllocations(entry);
    if (!allocations.length) { this.error.set('Chọn thủ công khoản nợ để đối soát khoản lịch sử.'); return; }
    if (allocations.some(a => a.amount > (this.obligations().find(o => o.chargeEntryId === a.chargeEntryId)?.remainingAmount ?? 0))) {
      this.error.set('Phân bổ đối soát vượt số còn lại của khoản nợ đã chọn.'); return;
    }
    if (this.legacyTotal(entry) !== entry.unallocatedAmount) {
      this.error.set('Tổng phân bổ phải bằng đúng phần chưa phân bổ của khoản lịch sử.'); return;
    }
    this.service.allocateLegacy(this.customerId, entry.entryId, allocations).subscribe({
      next: (r) => { this.notice.set(r.closedOrderIds?.length
          ? `Đối soát xong, đã đóng ${r.closedOrderIds.length} đơn.` : 'Đối soát khoản lịch sử xong.');
        this.load(); this.select(this.customerId); },
      error: (e) => this.error.set(e?.error?.message ?? 'Đối soát khoản lịch sử thất bại.') });
  }
  allocations(): DebtAllocation[] {
    return this.obligations()
      .map(o => ({ chargeEntryId: o.chargeEntryId, amount: Number(this.allocationAmounts[o.chargeEntryId] ?? 0) }))
      .filter(a => a.amount > 0);
  }
  allocatedTotal(): number { return this.allocations().reduce((sum, a) => sum + a.amount, 0); }
  record(): void {
    if (!this.customerId || !this.amount || this.amount <= 0) {
      this.error.set('Chọn khách qua tra cứu và nhập số tiền > 0.'); return;
    }
    if (this.entryType === 'REPAYMENT' && this.legacy().length) {
      this.error.set('Khách còn khoản trả nợ lịch sử chưa phân bổ; đối soát thủ công bên dưới trước khi thu mới.'); return;
    }
    const allocations = this.entryType === 'REPAYMENT' ? this.allocations() : [];
    if (this.entryType === 'REPAYMENT') {
      if (!this.moneyAccountId) { this.error.set('Chọn tài khoản tiền nhận trả nợ.'); return; }
      if (!allocations.length) { this.error.set('Chọn thủ công khoản nợ và nhập số tiền phân bổ.'); return; }
      const over = allocations.some(a => a.amount > (this.obligations().find(o => o.chargeEntryId === a.chargeEntryId)?.remainingAmount ?? 0));
      if (over) { this.error.set('Phân bổ vượt số còn lại của khoản nợ đã chọn.'); return; }
      if (this.allocatedTotal() !== this.amount) {
        this.error.set('Tổng phân bổ phải bằng đúng số tiền thu.'); return;
      }
    }
    const fingerprint = [this.customerId, this.entryType, this.amount, this.note,
      this.moneyAccountId, JSON.stringify(allocations)].join('|');
    if (!this.intentKey || this.intentFingerprint !== fingerprint) {
      this.intentKey = crypto.randomUUID(); this.intentFingerprint = fingerprint;
    }
    this.service.record({ customerId: this.customerId, entryType: this.entryType,
      amount: this.amount, idempotencyKey: this.intentKey, note: this.note || undefined,
      moneyAccountId: this.entryType === 'REPAYMENT' ? this.moneyAccountId : undefined,
      currency: 'VND',
      allocations: this.entryType === 'REPAYMENT' ? allocations : undefined }).subscribe({
      next: () => { this.intentKey = ''; this.intentFingerprint = ''; this.amount = null; this.load(); this.select(this.customerId); },
      error: (e) => this.error.set(e?.error?.message ?? 'Ghi sổ nợ thất bại; giữ nguyên nội dung để thử lại an toàn.'),
    });
  }
}
