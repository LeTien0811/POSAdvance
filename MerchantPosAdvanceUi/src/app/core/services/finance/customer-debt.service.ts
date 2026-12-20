import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

export interface DebtBalance { customerId: string; customerName?: string | null; balance: number; entryCount: number;
  legacyUnallocatedAmount?: number; hasDebtHistory?: boolean; }
export interface LegacyUnallocatedEntry { entryId: string; entryType: string; amount: number;
  allocatedAmount: number; unallocatedAmount: number; currency: string; createdAt: string; }
export interface DebtAllocation { chargeEntryId: string; amount: number; }
export interface OpenObligation { chargeEntryId: string; orderId?: string | null;
  originalAmount: number; allocatedAmount: number; remainingAmount: number;
  currency: string; note?: string | null; createdAt: string; }
export interface DebtEntry { id: string; customerId: string; orderId?: string | null; moneyAccountId?: string | null;
  entryType: 'CHARGE' | 'REPAYMENT' | 'RETURN_ADJUSTMENT'; amount: number; currency: string; note?: string | null; createdAt: string; }

/** FIN-07 sổ nợ khách hàng. BCR-02: trả nợ phân bổ thủ công theo khoản nợ gốc. */
@Injectable({ providedIn: 'root' })
export class CustomerDebtService {
  private readonly api = inject(ApiService);
  private readonly base = '/api/v1/finance/customer-debt';
  balances(includeSettled = false): Observable<DebtBalance[]> {
    return includeSettled
      ? this.api.get<DebtBalance[]>(`${this.base}/balances`, { includeSettled: true })
      : this.api.get<DebtBalance[]>(`${this.base}/balances`);
  }
  entries(customerId: string): Observable<DebtEntry[]> {
    return this.api.get<DebtEntry[]>(`${this.base}/${customerId}/entries`);
  }
  openObligations(customerId: string): Observable<OpenObligation[]> {
    return this.api.get<OpenObligation[]>(`${this.base}/${customerId}/open-obligations`);
  }
  legacyUnallocated(customerId: string): Observable<LegacyUnallocatedEntry[]> {
    return this.api.get<LegacyUnallocatedEntry[]>(`${this.base}/${customerId}/legacy-unallocated`);
  }
  allocateLegacy(customerId: string, entryId: string, allocations: DebtAllocation[]):
      Observable<{ entryId: string; balance: number; duplicate: boolean; closedOrderIds?: string[] }> {
    return this.api.post(`${this.base}/${customerId}/legacy-unallocated/${entryId}/allocations`,
      { allocations });
  }
  record(payload: { customerId: string; orderId?: string; entryType: 'CHARGE' | 'REPAYMENT';
    amount: number; idempotencyKey: string; note?: string; moneyAccountId?: string;
    currency?: string; allocations?: DebtAllocation[] }): Observable<{ entryId: string; balance: number; duplicate: boolean; closedOrderIds?: string[] }> {
    return this.api.post(`${this.base}/entries`, payload);
  }
}
