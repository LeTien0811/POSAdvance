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
// Đối soát nghĩa vụ ghi sổ (DEC-ACC-02): snapshot bất biến, thiếu snapshot thì null — không suy diễn 0.
export interface PostingObligationSummary {
  id: string; storeId: string | null; sourceType: string; sourceId: string;
  eventKey: string; status: string; retryCount: number; journalId: string | null;
  recognitionDate: string | null; totalAmount: number | null; vatAmount: number | null;
  createdAt: string; updatedAt: string;
}
export interface PostingObligationDetail extends PostingObligationSummary {
  merchantId: string; failureReason: string | null; policyVersion: string | null;
  cashPayment: boolean | null; actorId: string | null;
}
export interface PostingObligationPage { content: PostingObligationSummary[]; totalElements: number; }
export interface PostingObligationRetryResult { id: string; status: string; }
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
export type TaxFilingPeriod = 'MONTHLY' | 'QUARTERLY';
export type TaxCalculationMethod = 'CREDIT_METHOD' | 'DIRECT_METHOD';
export interface TaxAggregationConfig {
  filingPeriod: TaxFilingPeriod | null;
  calculationMethod: TaxCalculationMethod | null;
}
export interface DirectTurnoverSummary {
  orderCount: number;
  returnCaseCount: number;
  grossTurnoverAmount: number | string | null;
  sellerVatAmount: number | string | null;
  returnsTurnoverAmount: number | string | null;
  returnsSellerVatAmount: number | string | null;
  netTurnoverAmount: number | string | null;
  netSellerVatAmount: number | string | null;
}
export interface TaxAggregation {
  merchantId: string; period: string; periodFrom: string; periodToExclusive: string;
  status: string; classifications: TaxClassification[];
  filingPeriod?: TaxFilingPeriod | null;
  /** Cấu hình hồ sơ hiện hành, không phải phương pháp của chứng từ trong kỳ. */
  calculationMethod?: TaxCalculationMethod | null;
  /** Bằng chứng snapshot của từng phương pháp trong cửa sổ báo cáo. */
  creditEvidence?: boolean;
  directTurnover?: DirectTurnoverSummary | null;
  periodStatus?: 'ENDED' | 'IN_PROGRESS';
  periodAsOf?: string;
  periodZone?: string;
  periodWindowLabel?: string;
  merchantName?: string;
  exceptionCount?: number;
  totals: { taxableRevenue: number; vatAmount: number; nonTaxableAmount: number;
    outsideScopeAmount: number; customerPayable: number; orderCount: number;
    // Cấn trừ trả hàng theo kỳ ghi nhận (approved_at, BCR-03); optional cho tương thích bản cũ.
    returnCaseCount?: number; returnsApprovedAmount?: number; returnsVatAmount?: number;
    returnsNetAmount?: number; netVatAmount?: number; netCustomerPayable?: number };
  completeness: { eligibleOrderCount: number; unclassifiedOrderCount: number;
    unclassifiedOrderIds: string[]; missingTaxPointCount: number;
    returnedOrAdjustedOrderCount: number; returnsVatEvidenceMissingCount?: number; debtAwaitingPaymentOrderCount?: number; debtAwaitingPaymentVatAmount?: number;
    warnings: string[] };
}

export interface TaxReconciliation {
  merchantId: string; period: string; status: string;
  aggregationVatAmount: number; journal33311NetCredit: number; vatAccountCodes?: string[];
  difference: number; matched: boolean; journalEntryCount: number; warnings: string[];
}
