// WP-08/09/10: hợp đồng đọc sổ kế toán + tổng hợp thuế, khớp DTO backend.
// Không suy diễn số 0 khi thiếu dữ liệu; merchant xác định từ WorkingContext phía server.
export interface JournalSummary {
  id: string; entryNumber: string | null; entryType: string; status: string;
  entryDate: string; storeId: string | null;
}
export interface JournalLine {
  lineNumber: number; accountId: string; accountCode: string; accountName: string;
  debitAmount: number; creditAmount: number; currencyCode: string; description: string | null;
}
export interface JournalDetail extends JournalSummary {
  totalDebit: number; totalCredit: number; lines: JournalLine[];
}
export interface JournalPage { content: JournalSummary[]; totalElements: number; }
export interface ChartOfAccounts {
  merchantId: string; configured: boolean; chartOfAccountsId?: string;
  accounts: { id: string; code: string; name: string }[];
}
export interface TaxClassification {
  taxCategory: string; taxRateCode: string; vatRate: number | null;
  taxableRevenue: number; vatAmount: number; nonTaxableAmount: number;
  outsideScopeAmount: number; lineCount: number; orderCount: number;
  sourceOrderIds: string[];
}
export interface TaxAggregation {
  merchantId: string; period: string; periodFrom: string; periodToExclusive: string;
  status: string; classifications: TaxClassification[];
  totals: { taxableRevenue: number; vatAmount: number; nonTaxableAmount: number;
    outsideScopeAmount: number; customerPayable: number; orderCount: number };
  completeness: { eligibleOrderCount: number; unclassifiedOrderCount: number;
    unclassifiedOrderIds: string[]; missingTaxPointCount: number;
    returnedOrAdjustedOrderCount: number; warnings: string[] };
}
