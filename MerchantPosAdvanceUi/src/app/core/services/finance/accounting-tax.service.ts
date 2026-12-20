import { Injectable, inject } from '@angular/core';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import {
  ChartOfAccounts, JournalDetail, JournalPage, PostingObligationDetail,
  PostingObligationPage, PostingObligationRetryResult, TaxAggregation, TaxAggregationConfig, TaxReconciliation,
} from '../../../shared/interfaces/accounting-tax.interface';

/** WP-08/10: client đọc sổ kế toán và tổng hợp thuế; không gửi merchantId từ client. */
@Injectable({ providedIn: 'root' })
export class AccountingTaxService {
  private readonly api = inject(ApiService);

  journalEntries(page: number, size: number, status?: string, fromDate?: string, toDate?: string) {
    const params: Record<string, string | number> = { page, size };
    if (status) params['status'] = status;
    if (fromDate) params['fromDate'] = fromDate;
    if (toDate) params['toDate'] = toDate;
    return this.api.get<JournalPage>('/api/v1/accounting/journal-entries', params).pipe(timeout(20000));
  }
  journalEntry(id: string) {
    return this.api.get<JournalDetail>(`/api/v1/accounting/journal-entries/${id}`).pipe(timeout(20000));
  }
  /** Đối soát nghĩa vụ ghi sổ: đọc bằng ACCOUNTING_RECONCILIATION phía server. */
  postingObligations(page: number, size: number, status?: string, sourceType?: string) {
    const params: Record<string, string | number> = { page, size };
    if (status) params['status'] = status;
    if (sourceType) params['sourceType'] = sourceType;
    return this.api.get<PostingObligationPage>('/api/v1/accounting/posting-obligations', params)
      .pipe(timeout(20000));
  }
  postingObligation(id: string) {
    return this.api.get<PostingObligationDetail>(`/api/v1/accounting/posting-obligations/${id}`)
      .pipe(timeout(20000));
  }
  /** Thử lại ghi sổ từ snapshot đã persist; không gửi số tiền từ client. */
  retryPostingObligation(id: string) {
    return this.api.post<PostingObligationRetryResult>(
      `/api/v1/accounting/posting-obligations/${id}/retry`, {}).pipe(timeout(30000));
  }
  chartOfAccounts() {
    return this.api.get<ChartOfAccounts>('/api/v1/accounting/chart-of-accounts').pipe(timeout(20000));
  }
  taxAggregationConfig() {
    return this.api.get<TaxAggregationConfig>('/api/v1/tax/aggregation/config').pipe(timeout(20000));
  }
  taxAggregation(period: string) {
    return this.api.get<TaxAggregation>('/api/v1/tax/aggregation', { period }).pipe(timeout(30000));
  }
  taxReconciliation(period: string) {
    return this.api.get<TaxReconciliation>('/api/v1/tax/aggregation/reconciliation', { period })
      .pipe(timeout(30000));
  }
  /** CSV dữ liệu hỗ trợ khai thuế (không phải tờ khai chính thức). */
  exportTaxCsv(period: string) {
    return this.api.getBlob(`/api/v1/tax/aggregation/export?period=${encodeURIComponent(period)}`);
  }
  /** Bảng kê bán ra để tham chiếu; không tạo hồ sơ nộp thuế. */
  exportTaxExcel(period: string) {
    return this.api.getBlob(`/api/v1/tax/aggregation/export.xlsx?period=${encodeURIComponent(period)}`)
      .pipe(timeout(60000));
  }
}
