export type PaymentReconciliationStatus =
  | 'MATCHED'
  | 'PENDING'
  | 'AMOUNT_MISMATCH'
  | 'UNMATCHED_PAYMENT'
  | 'MISSING_PAYMENT_EVIDENCE'
  | 'SETTLEMENT_PENDING';

export interface PaymentTransactionDto {
  id: string;
  storeId: string;
  storeName: string;
  orderId: string;
  orderCode: string | null;
  orderStatus: string | null;
  orderTotalAmount: number | null;
  payosOrderCode: number | null;
  grossAmount: number;
  refundAmount: number;
  netAmount: number;
  paymentMethod: string;
  status: string;
  reconciliationStatus: PaymentReconciliationStatus;
  createdAt: string;
  paidAt: string | null;
}

export interface PaymentTransactionDetailDto {
  id: string;
  merchantId: string;
  storeId: string;
  storeName: string;
  storeAddress: string | null;
  orderId: string;
  orderCode: string | null;
  orderStatus: string | null;
  orderTotalAmount: number | null;
  orderCreatedAt: string | null;
  payosOrderCode: number | null;
  grossAmount: number;
  refundAmount: number;
  netAmount: number;
  paymentMethod: string;
  status: string;
  reconciliationStatus: PaymentReconciliationStatus;
  reconciliationNote: string;
  bankCode: string | null;
  bankAccountNumberMasked: string | null;
  bankAccountName: string | null;
  createdAt: string;
  paidAt: string | null;
}

export interface StoreFinanceSummaryDto {
  storeId: string;
  storeName: string;
  totalSuccessAmount: number;
  totalSuccessCount: number;
  totalPendingAmount: number;
  totalPendingCount: number;
  totalFailedAmount: number;
  totalFailedCount: number;
  payosStatus: string;
  maskedBankAccount: string | null;
}

export interface PaymentMethodBreakdownDto {
  paymentMethod: string;
  label: string;
  totalAmount: number;
  transactionCount: number;
  percentage: number;
}

export interface DailyRevenueDto {
  date: string;
  totalAmount: number;
  transactionCount: number;
}

export interface FinanceOverviewDto {
  merchantId: string;
  storeId: string | null;
  storeName: string | null;
  totalSuccessfulAmount: number;
  totalSuccessfulCount: number;
  totalPendingAmount: number;
  totalPendingCount: number;
  totalFailedAmount: number;
  totalFailedCount: number;
  confirmedRefundAmount: number;
  confirmedRefundCount: number;
  storeBreakdowns: StoreFinanceSummaryDto[];
  paymentMethodBreakdowns: PaymentMethodBreakdownDto[];
  dailyRevenues: DailyRevenueDto[];
}

export interface PaymentReconciliationDto {
  orderId: string;
  orderCode: string | null;
  storeId: string;
  storeName: string;
  orderTotalAmount: number | null;
  orderStatus: string;
  paymentTransactionId: string;
  paymentAmount: number;
  paymentStatus: string;
  paymentMethod: string;
  payosOrderCode: number | null;
  difference: number;
  reconciliationStatus: PaymentReconciliationStatus;
  note: string;
  occurredAt: string;
}

export interface MerchantBankAccountDto {
  id: string;
  storeId: string;
  storeName: string;
  bankCode: string;
  bankAccountNumberMasked: string;
  bankAccountName: string;
  payosStatus: string;
  isLinked: boolean;
}

