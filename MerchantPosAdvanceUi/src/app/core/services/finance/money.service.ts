import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../systems/api.service';

export interface MoneyOutcome {
  status: 'COMMITTED' | 'NOT_FOUND_UNKNOWN';
  movementId?: string | null; movementStatus?: string | null; detail?: string | null;
}

export interface PosCashAccount { id: string; name: string; storeId?: string; accountType: 'CASH'; status: string; }
export type MoneyAccountType = 'CASH' | 'BANK' | 'E_WALLET' | 'OTHER';

/** DTO thật MoneyAccount (entity trả trực tiếp từ MoneyController). */
export interface MoneyAccount {
  id: string; merchantId: string; storeId?: string; accountType: MoneyAccountType;
  name: string; currency: string; provider?: string; providerAccountRef?: string;
  status: string; balance: number; version: number;
}

/** DTO thật MoneyMovementApi.ConfirmResult; tiền là số thập phân từ Backend. */
export interface MoneyConfirmResult {
  movementId: string; status: string;
  allocatedAmount: number; excessAmount: number; duplicate: boolean;
}

/**
 * Contract thật MoneyController /api/v1/finance/money (FIN, DEC-11).
 * Cashbook thủ công không cần ca; idempotencyKey do caller sinh một lần
 * cho mỗi chứng từ để retry không ghi hai movement.
 */
@Injectable({ providedIn: 'root' })
export class MoneyService {
  private readonly api = inject(ApiService);
  private readonly base = '/api/v1/finance/money';

  listPosCashAccounts(): Observable<PosCashAccount[]> {
    return this.api.get<PosCashAccount[]>(`${this.base}/pos-cash-accounts`);
  }

  listAccounts(): Observable<MoneyAccount[]> {
    return this.api.get<MoneyAccount[]>(`${this.base}/accounts`);
  }

  createAccount(payload: { storeId?: string; type: MoneyAccountType; name: string;
    currency: string; provider?: string; providerAccountRef?: string }): Observable<MoneyAccount> {
    return this.api.post<MoneyAccount>(`${this.base}/accounts`, payload);
  }

  cashbook(payload: { accountId: string; direction: 'IN' | 'OUT'; amount: number;
    currency: string; idempotencyKey: string; reference?: string;
    obligationId?: string; note?: string }): Observable<MoneyConfirmResult> {
    return this.api.post<MoneyConfirmResult>(`${this.base}/cashbook`, payload);
  }

  transfer(payload: { fromAccountId: string; toAccountId: string; amount: number;
    fee: number; currency: string; idempotencyKey: string }): Observable<string> {
    return this.api.post<string>(`${this.base}/transfers`, payload);
  }

  /** Tra cứu kết quả theo idempotencyKey; NOT_FOUND_UNKNOWN không chứng minh chưa ghi. */
  outcome(idempotencyKey: string): Observable<MoneyOutcome> {
    return this.api.get<MoneyOutcome>(`${this.base}/outcome?idempotencyKey=${encodeURIComponent(idempotencyKey)}`);
  }

  confirmTransferReceipt(idempotencyKey: string): Observable<MoneyConfirmResult> {
    return this.api.post<MoneyConfirmResult>(
      `${this.base}/transfers/${encodeURIComponent(idempotencyKey)}/confirm-receipt`, {});
  }
}
