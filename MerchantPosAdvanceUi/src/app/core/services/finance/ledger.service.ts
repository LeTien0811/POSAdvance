import { Injectable, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { FinanceManagementService } from './finance-management.service';
import { PaymentTransactionDto } from '../../../shared/interfaces/finance-management.interface';

@Injectable({
  providedIn: 'root',
})
export class LedgerService {
  private readonly financeService = inject(FinanceManagementService);
  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  private _transactions = signal<PaymentTransactionDto[]>([]);
  public readonly transactions = this._transactions.asReadonly();

  private _totalRecords = signal<number>(0);
  public readonly totalRecords = this._totalRecords.asReadonly();

  clear(): void {
    this._transactions.set([]);
    this._totalRecords.set(0);
    this._isLoading.set(false);
  }

  getTransactions(
    pageOrParams:
      | number
      | {
          storeId?: string;
          status?: string;
          paymentMethod?: string;
          search?: string;
          startDate?: string;
          endDate?: string;
          page?: number;
          size?: number;
        },
    pageSize?: number,
  ): Observable<any> {
    this._isLoading.set(true);

    let queryParams: {
      storeId?: string;
      status?: string;
      paymentMethod?: string;
      search?: string;
      startDate?: string;
      endDate?: string;
      page?: number;
      size?: number;
    };

    if (typeof pageOrParams === 'number') {
      queryParams = {
        page: pageOrParams,
        size: pageSize || 10,
      };
    } else {
      queryParams = { ...pageOrParams };
    }

    return this.financeService.getPayments(queryParams).pipe(
      tap({
        next: (res: any) => {
          this._transactions.set(res?.content || []);
          this._totalRecords.set(res?.totalElements || 0);
          this._isLoading.set(false);
        },
        error: () => {
          this._transactions.set([]);
          this._totalRecords.set(0);
          this._isLoading.set(false);
        },
      }),
    );
  }
}
