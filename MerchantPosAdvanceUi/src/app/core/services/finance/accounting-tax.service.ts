import { Injectable, inject } from '@angular/core';
import { timeout } from 'rxjs';
import { ApiService } from '../systems/api.service';
import {
  ChartOfAccounts, JournalDetail, JournalPage, TaxAggregation,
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
  chartOfAccounts() {
    return this.api.get<ChartOfAccounts>('/api/v1/accounting/chart-of-accounts').pipe(timeout(20000));
  }
  taxAggregation(period: string) {
    return this.api.get<TaxAggregation>('/api/v1/tax/aggregation', { period }).pipe(timeout(30000));
  }
  /** CSV dữ liệu hỗ trợ khai thuế (không phải tờ khai chính thức). */
  exportTaxCsv(period: string) {
    return this.api.getBlob(`/api/v1/tax/aggregation/export?period=${encodeURIComponent(period)}`);
  }
}
