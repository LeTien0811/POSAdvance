import { StoreContextService } from '../merchants/store-context.service';
import { inject, Injectable, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { map } from 'rxjs/operators';
import { ApiService } from '../systems/api.service';
import { NGXLogger } from '../systems/logger.service';
import {
  FinanceOverviewDto,
  PaymentTransactionDto,
  PaymentTransactionDetailDto,
  StoreFinanceSummaryDto,
  PaymentReconciliationDto,
  MerchantBankAccountDto,
} from '../../../shared/interfaces/finance-management.interface';

@Injectable({
  providedIn: 'root',
})
export class FinanceManagementService {
  private readonly context = inject(StoreContextService);
  private readonly apiService = inject(ApiService);
  private readonly logger = inject(NGXLogger);

  private readonly _isLoading = signal<boolean>(false);
  public readonly isLoading = this._isLoading.asReadonly();

  /**
   * 1. Lấy thông tin tổng quan tài chính (Overview KPIs, store breakdowns, payment methods, daily revenues)
   */
  public getOverview(params?: {
    storeId?: string;
    startDate?: string;
    endDate?: string;
  }): Observable<FinanceOverviewDto> {
    return this.apiService
      .get<any>('/api/v1/finance-management/overview', {...params, storeId: this.context.currentStoreId() ?? params?.storeId})
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }

  /**
   * 2. Lấy danh sách giao dịch thanh toán tổng hợp (phân trang, lọc theo chi nhánh, trạng thái, phương thức)
   */
  public getPayments(params: {
    storeId?: string;
    status?: string;
    paymentMethod?: string;
    search?: string;
    startDate?: string;
    endDate?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDirection?: string;
  }): Observable<{ content: PaymentTransactionDto[]; totalElements: number; totalPages: number }> {
    return this.apiService
      .get<any>('/api/v1/finance-management/payments', {...params, storeId: this.context.currentStoreId() ?? params?.storeId})
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }

  /**
   * 3. Lấy chi tiết giao dịch kèm thông tin đơn hàng và tài khoản ngân hàng thụ hưởng (đã che mờ)
   */
  public getPaymentDetail(id: string): Observable<PaymentTransactionDetailDto> {
    return this.apiService
      .get<any>(`/api/v1/finance-management/payments/${id}`)
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }

  /**
   * 4. Báo cáo so sánh tài chính giữa các cửa hàng
   */
  public getStoreSummary(): Observable<StoreFinanceSummaryDto[]> {
    return this.apiService
      .get<any>('/api/v1/finance-management/store-summary')
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }

  /**
   * 5. Báo cáo đối soát độc lập giữa Đơn hàng (Order) và Thanh toán (Payment)
   */
  public getReconciliation(params: {
    storeId?: string;
    status?: string;
    page?: number;
    size?: number;
    sortBy?: string;
    sortDirection?: string;
  }): Observable<{ content: PaymentReconciliationDto[]; totalElements: number; totalPages: number }> {
    return this.apiService
      .get<any>('/api/v1/finance-management/reconciliation', {...params, storeId: this.context.currentStoreId() ?? params?.storeId})
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }

  /**
   * 6. Danh sách cấu hình tài khoản ngân hàng các chi nhánh (số tài khoản che mờ)
   */
  public getBankAccounts(): Observable<MerchantBankAccountDto[]> {
    return this.apiService
      .get<any>('/api/v1/finance-management/bank-accounts')
      .pipe(map((res) => (res && res.data !== undefined ? res.data : res)));
  }
}

