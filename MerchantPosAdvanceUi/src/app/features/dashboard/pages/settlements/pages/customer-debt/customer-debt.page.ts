import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CustomerDebtService, DebtAllocation, DebtBalance, DebtEntry, OpenObligation } from '../../../../../../core/services/finance/customer-debt.service';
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
  }
  loadObligations(customerId: string): void {
    this.service.openObligations(customerId).subscribe({
      next: (o) => { this.obligations.set(o ?? []); this.allocationAmounts = {}; },
      error: () => this.error.set('Không tải được khoản nợ còn mở.') });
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
