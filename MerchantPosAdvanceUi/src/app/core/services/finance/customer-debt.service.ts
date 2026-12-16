import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

export interface DebtBalance { customerId: string; balance: number; entryCount: number; }
export interface DebtAllocation { chargeEntryId: string; amount: number; }
export interface OpenObligation { chargeEntryId: string; orderId?: string | null;
  originalAmount: number; allocatedAmount: number; remainingAmount: number;
  currency: string; note?: string | null; createdAt: string; }
export interface DebtEntry { id: string; customerId: string; orderId?: string | null;
  entryType: 'CHARGE' | 'REPAYMENT'; amount: number; currency: string; note?: string | null; createdAt: string; }

/** FIN-07 sổ nợ khách hàng. BCR-02: trả nợ phân bổ thủ công theo khoản nợ gốc. */
@Injectable({ providedIn: 'root' })
export class CustomerDebtService {
  private readonly api = inject(ApiService);
  private readonly base = '/api/v1/finance/customer-debt';
  balances(): Observable<DebtBalance[]> { return this.api.get<DebtBalance[]>(`${this.base}/balances`); }
  entries(customerId: string): Observable<DebtEntry[]> {
    return this.api.get<DebtEntry[]>(`${this.base}/${customerId}/entries`);
  }
  openObligations(customerId: string): Observable<OpenObligation[]> {
    return this.api.get<OpenObligation[]>(`${this.base}/${customerId}/open-obligations`);
  }
  record(payload: { customerId: string; orderId?: string; entryType: 'CHARGE' | 'REPAYMENT';
    amount: number; idempotencyKey: string; note?: string; moneyAccountId?: string;
    currency?: string; allocations?: DebtAllocation[] }): Observable<{ entryId: string; balance: number; duplicate: boolean; closedOrderIds?: string[] }> {
    return this.api.post(`${this.base}/entries`, payload);
  }
}
