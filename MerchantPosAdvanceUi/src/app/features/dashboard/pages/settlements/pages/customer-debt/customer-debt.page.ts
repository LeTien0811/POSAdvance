import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CustomerDebtService, DebtBalance, DebtEntry } from '../../../../../../core/services/finance/customer-debt.service';
import { MoneyAccount, MoneyService } from '../../../../../../core/services/finance/money.service';

/** FIN-07: danh sách khách còn nợ, lịch sử ghi/trả, ghi bút toán mới. */
@Component({
  selector: 'app-customer-debt-page', standalone: true, imports: [FormsModule],
  templateUrl: './customer-debt.page.html',
})
export class CustomerDebtPage implements OnInit {
  private readonly service = inject(CustomerDebtService);
  private readonly money = inject(MoneyService);
  readonly accounts = signal<MoneyAccount[]>([]);
  readonly balances = signal<DebtBalance[]>([]);
  readonly entries = signal<DebtEntry[]>([]);
  readonly error = signal('');
  customerId = ''; moneyAccountId = ''; amount: number | null = null; entryType: 'CHARGE' | 'REPAYMENT' = 'REPAYMENT'; note = '';
  private intentKey = '';

  ngOnInit(): void { this.load(); this.money.listAccounts().subscribe({ next: (a) => { this.accounts.set((a ?? []).filter(x => x.status === 'ACTIVE')); if (!this.moneyAccountId && this.accounts().length) this.moneyAccountId = this.accounts()[0].id; }, error: () => this.error.set('Không tải được tài khoản tiền.') }); }
  load(): void {
    this.service.balances().subscribe({ next: (b) => this.balances.set(b ?? []),
      error: () => this.error.set('Không tải được sổ nợ.') });
  }
  select(customerId: string): void {
    this.customerId = customerId;
    this.service.entries(customerId).subscribe({ next: (e) => this.entries.set(e ?? []),
      error: () => this.error.set('Không tải được lịch sử nợ.') });
  }
  record(): void {
    if (!this.customerId || !this.amount || this.amount <= 0) { this.error.set('Nhập khách và số tiền > 0.'); return; }
    if (this.entryType === 'REPAYMENT' && !this.moneyAccountId) { this.error.set('Chọn tài khoản tiền nhận trả nợ.'); return; }
    if (!this.intentKey) this.intentKey = crypto.randomUUID();
    this.service.record({ customerId: this.customerId, entryType: this.entryType,
      amount: this.amount, idempotencyKey: this.intentKey, note: this.note || undefined,
      moneyAccountId: this.entryType === 'REPAYMENT' ? this.moneyAccountId : undefined }).subscribe({
      next: () => { this.intentKey = ''; this.amount = null; this.load(); this.select(this.customerId); },
      error: (e) => this.error.set(e?.error?.message ?? 'Ghi sổ nợ thất bại; giữ nguyên nội dung để thử lại an toàn.'),
    });
  }
}
