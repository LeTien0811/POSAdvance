import { Component, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CustomerDebtService, DebtBalance, DebtEntry } from '../../../../../../core/services/finance/customer-debt.service';
import { CustomersService, CustomerView } from '../../../../../../core/services/customers/customers.service';

/** FIN-07: khách chọn qua lookup tên + SĐT trong Merchant của WorkingContext,
 *  không nhập UUID thủ công; Backend vẫn validate khách thuộc Merchant. */
@Component({
  selector: 'app-customer-debt-page', standalone: true, imports: [FormsModule],
  templateUrl: './customer-debt.page.html',
})
export class CustomerDebtPage implements OnInit {
  private readonly service = inject(CustomerDebtService);
  private readonly customers = inject(CustomersService);
  readonly balances = signal<DebtBalance[]>([]);
  readonly entries = signal<DebtEntry[]>([]);
  readonly candidates = signal<CustomerView[]>([]);
  readonly selected = signal<CustomerView | null>(null);
  readonly error = signal('');
  readonly notice = signal('');
  lookupName = ''; lookupPhone = '';
  customerId = ''; amount: number | null = null; entryType: 'CHARGE' | 'REPAYMENT' = 'REPAYMENT'; note = '';
  private intentKey = '';
  private intentFingerprint = '';

  ngOnInit(): void { this.load(); }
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
  }
  record(): void {
    if (!this.customerId || !this.amount || this.amount <= 0) {
      this.error.set('Chọn khách qua tra cứu và nhập số tiền > 0.'); return;
    }
    const fingerprint = [this.customerId, this.entryType, this.amount, this.note].join('|');
    if (!this.intentKey || this.intentFingerprint !== fingerprint) {
      this.intentKey = crypto.randomUUID(); this.intentFingerprint = fingerprint;
    }
    this.service.record({ customerId: this.customerId, entryType: this.entryType,
      amount: this.amount, idempotencyKey: this.intentKey, note: this.note || undefined }).subscribe({
      next: () => { this.intentKey = ''; this.intentFingerprint = ''; this.amount = null; this.load(); this.select(this.customerId); },
      error: (e) => this.error.set(e?.error?.message ?? 'Ghi sổ nợ thất bại; giữ nguyên nội dung để thử lại an toàn.'),
    });
  }
}
