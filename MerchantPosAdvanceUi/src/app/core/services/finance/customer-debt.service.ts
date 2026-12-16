import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

export interface DebtBalance { customerId: string; balance: number; entryCount: number; }
export interface DebtEntry { id: string; customerId: string; orderId?: string | null;
  entryType: 'CHARGE' | 'REPAYMENT'; amount: number; currency: string; note?: string | null; createdAt: string; }

/** FIN-07 sổ nợ khách hàng. */
@Injectable({ providedIn: 'root' })
export class CustomerDebtService {
  private readonly api = inject(ApiService);
  private readonly base = '/api/v1/finance/customer-debt';
  balances(): Observable<DebtBalance[]> { return this.api.get<DebtBalance[]>(`${this.base}/balances`); }
  entries(customerId: string): Observable<DebtEntry[]> {
    return this.api.get<DebtEntry[]>(`${this.base}/${customerId}/entries`);
  }
  record(payload: { customerId: string; orderId?: string; entryType: 'CHARGE' | 'REPAYMENT';
    amount: number; idempotencyKey: string; note?: string; moneyAccountId?: string }): Observable<{ entryId: string; balance: number; duplicate: boolean }> {
    return this.api.post(`${this.base}/entries`, payload);
  }
}
