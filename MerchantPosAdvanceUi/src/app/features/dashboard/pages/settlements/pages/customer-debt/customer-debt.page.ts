import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CustomerDebtService, DebtBalance, DebtEntry } from '../../../../../../core/services/finance/customer-debt.service';

/** FIN-07: danh sách khách còn nợ, lịch sử ghi/trả, ghi bút toán mới. */
@Component({
  selector: 'app-customer-debt-page', standalone: true, imports: [FormsModule],
  templateUrl: './customer-debt.page.html',
})
export class CustomerDebtPage implements OnInit {
  private readonly service = inject(CustomerDebtService);
  readonly balances = signal<DebtBalance[]>([]);
  readonly entries = signal<DebtEntry[]>([]);
  readonly error = signal('');
  customerId = ''; amount: number | null = null; entryType: 'CHARGE' | 'REPAYMENT' = 'REPAYMENT'; note = '';
  private intentKey = '';

  ngOnInit(): void { this.load(); }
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
    if (!this.intentKey) this.intentKey = crypto.randomUUID();
    this.service.record({ customerId: this.customerId, entryType: this.entryType,
      amount: this.amount, idempotencyKey: this.intentKey, note: this.note || undefined }).subscribe({
      next: () => { this.intentKey = ''; this.amount = null; this.load(); this.select(this.customerId); },
      error: (e) => this.error.set(e?.error?.message ?? 'Ghi sổ nợ thất bại; giữ nguyên nội dung để thử lại an toàn.'),
    });
  }
}
