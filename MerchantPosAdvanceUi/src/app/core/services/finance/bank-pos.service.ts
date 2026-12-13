import { StoreContextService } from '../merchants/store-context.service';
import { Injectable, inject } from '@angular/core';
import { ApiService } from '../systems/api.service';
import { Observable, throwError } from 'rxjs';
import { map } from 'rxjs/operators';
import {
  BankAccount,
  BankAccountPayload,
  PosKey,
} from '../../../shared/interfaces/bank-post.interface';
import { FinanceManagementService } from './finance-management.service';
import { MerchantBankAccountDto } from '../../../shared/interfaces/finance-management.interface';

@Injectable({
  providedIn: 'root',
})
export class BankPosService {
  private readonly apiService = inject(ApiService);
  private readonly context = inject(StoreContextService);
  private readonly financeService = inject(FinanceManagementService);

  getBankAccount(storeId?: string): Observable<BankAccount> {
    const selectedStoreId = storeId ?? this.context.currentStoreId();
    if (!selectedStoreId) return throwError(() => new Error('STORE_REQUIRED'));
    return this.financeService.getBankAccounts().pipe(
      map((accounts: MerchantBankAccountDto[]) => {
        if (!accounts || accounts.length === 0) {
          return { bankCode: '', bankAccountNumber: '', payosStatus: 'UNLINKED' };
        }
        const acc = accounts.find(a => a.storeId === selectedStoreId);
        if (!acc) return { bankCode: '', bankAccountNumber: '', payosStatus: 'UNLINKED' };
        return {
          bankCode: acc.bankCode,
          bankAccountNumber: acc.bankAccountNumberMasked,
          payosStatus: acc.payosStatus,
        };
      }),
    );
  }

  getAllBankAccounts(): Observable<MerchantBankAccountDto[]> {
    return this.financeService.getBankAccounts();
  }

  addBankAccount(payload: BankAccountPayload): Observable<BankAccount> {
    const storeId = this.context.currentStoreId();
    if (!storeId) throw new Error('STORE_REQUIRED');
    return this.apiService.post<{bankCode: string; bankAccountNumberMasked: string; payosStatus: string}>('/api/v1/finances/banks', {...payload, storeId})
      .pipe(map(account => ({ bankCode: account.bankCode, bankAccountNumber: account.bankAccountNumberMasked, payosStatus: account.payosStatus }))); 
  }

  getPosKeys(): Observable<PosKey[]> {
    return throwError(() => new Error('POS_KEY_API_UNAVAILABLE'));
  }

  lockPosKey(id: string): Observable<{ success: boolean }> {
    return throwError(() => new Error('POS_KEY_API_UNAVAILABLE'));
  }
}
